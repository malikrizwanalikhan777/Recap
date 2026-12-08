package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.gemini.GeminiApiClient
import com.example.data.local.RenderedProjectEntity
import com.example.data.local.StudioDao
import com.example.data.ytdlp.YtDlpRepository
import com.example.domain.model.AspectFormat
import com.example.domain.model.CaptionAnimationStyle
import com.example.domain.model.CaptionColorTheme
import com.example.domain.model.CaptionFontOption
import com.example.domain.model.CropRect
import com.example.domain.model.FetchedVideoPart
import com.example.domain.model.GeneratedRecapScript
import com.example.domain.model.MotionEffectMode
import com.example.domain.model.NarrationSegment
import com.example.domain.model.RenderJobRequest
import com.example.domain.model.RenderProgressState
import com.example.domain.model.TransitionEffectMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import java.io.File
import java.io.FileInputStream
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private data class TimedCaptionPhrase(
    val text: String,
    val startFraction: Float,
    val endFraction: Float
)

private data class TimelineBeat(
    val beatIndex: Int,
    val segment: NarrationSegment,
    val captionPhrases: List<TimedCaptionPhrase>,
    val bitmap: Bitmap,
    val startMs: Long,
    val endMs: Long,
    val pcm44kMono: ShortArray
)

private data class PendingSample(
    val isVideo: Boolean,
    val data: ByteBuffer,
    val info: MediaCodec.BufferInfo
)

class VideoRenderPipeline(
    private val context: Context,
    private val ytDlpRepository: YtDlpRepository,
    private val geminiApiClient: GeminiApiClient,
    private val studioDao: StudioDao
) {
    private val _state = MutableStateFlow<RenderProgressState>(RenderProgressState.Idle)
    val state: StateFlow<RenderProgressState> = _state.asStateFlow()

    @Volatile
    private var activeJob: Job? = null

    fun attachJob(job: Job) {
        activeJob = job
    }

    fun cancelCurrentRender() {
        activeJob?.cancel()
        _state.value = RenderProgressState.Cancelled
    }

    fun resetState() {
        _state.value = RenderProgressState.Idle
    }

    suspend fun executeRender(
        request: RenderJobRequest,
        onNotificationUpdate: (title: String, progress: Int) -> Unit = { _, _ -> }
    ) = withContext(Dispatchers.IO) {
        val workDir = File(context.cacheDir, "render_${request.projectId}").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            val keys = studioDao.getAllApiKeysOnce()
            if (keys.isEmpty()) {
                _state.value = RenderProgressState.Failed(
                    message = "Please add a free AI Studio key to generate narration & voiceover.",
                    needsApiKey = true
                )
                return@withContext
            }

            // STEP 1: Fetch Video & Story Context
            updateProgress(
                stepTitle = "Fetching Video & Story Context",
                detail = "Reading story context for ${request.parts.size} video part(s)...",
                percent = 8,
                stepIndex = 1,
                onNotificationUpdate = onNotificationUpdate
            )
            val enrichedParts = mutableListOf<FetchedVideoPart>()
            for (part in request.parts) {
                currentCoroutineContext().ensureActive()
                if (part.transcriptSummaryText.isNotBlank()) {
                    enrichedParts.add(part)
                } else {
                    updateProgress(
                        stepTitle = "Fetching Video & Story Context",
                        detail = "Listening to audio for Part ${part.partNumber} storyline...",
                        percent = 14,
                        stepIndex = 1,
                        onNotificationUpdate = onNotificationUpdate
                    )
                    val audioFile = ytDlpRepository.downloadCompactAudio(part, workDir).getOrThrow()
                    val transcript = geminiApiClient.transcribeAudioWithGemini(keys, audioFile, part.partNumber)
                        .getOrElse { "Video title: ${part.title}. Duration: ${part.durationSeconds.toInt()} seconds." }
                    enrichedParts.add(part.copy(transcriptSummaryText = transcript))
                }
            }

            // STEP 2: Generate Title, Hook & Narration
            updateProgress(
                stepTitle = "Generating Title, Hook & Narration",
                detail = "Crafting ${request.presetMode.shortBadge} script & SEO title in ${request.language.displayName}...",
                percent = 24,
                stepIndex = 2,
                onNotificationUpdate = onNotificationUpdate
            )
            val script: GeneratedRecapScript = request.customScript ?: geminiApiClient.generateRecapScript(
                keys = keys,
                parts = enrichedParts,
                mode = request.presetMode,
                language = request.language,
                targetDuration = request.targetDuration,
                creatorAttributionName = request.creatorAttributionName
            ).getOrThrow()

            // STEP 3: Preparing Video Scenes (Fast parallel remote frame-source probe; local download only if needed)
            updateProgress(
                stepTitle = "Generating Visuals",
                detail = "Preparing high-clarity frames for ${enrichedParts.size} part(s)...",
                percent = 31,
                stepIndex = 3,
                script = script,
                onNotificationUpdate = onNotificationUpdate
            )

            val thumbnailBitmap = downloadThumbnailBitmap(enrichedParts.firstOrNull()?.thumbnailUrl)
            val retrievers = mutableMapOf<Int, MediaMetadataRetriever>()
            val isRemoteRetriever = mutableMapOf<Int, Boolean>()
            val completedVisualParts = AtomicInteger(0)

            val preparedParts = coroutineScope {
                enrichedParts.mapIndexed { idx, part ->
                    async {
                        currentCoroutineContext().ensureActive()
                        var readyMmr: MediaMetadataRetriever? = null
                        var remoteUsed = false

                        // Fast Tier: probe direct MP4 streams via remote HTTP range-seek (avoids downloading full long videos)
                        val candidates = ytDlpRepository.resolveVisualStreamCandidates(part, request.renderQuality)
                        val probeUs = (min(15.0, (part.durationSeconds * 0.25).coerceAtLeast(2.0)) * 1_000_000.0).toLong()
                        for (candidateUrl in candidates) {
                            currentCoroutineContext().ensureActive()
                            val mmr = MediaMetadataRetriever()
                            val probeOk = runCatching {
                                mmr.setDataSource(
                                    candidateUrl,
                                    com.example.data.ytdlp.StreamPlaybackHelper.headersForUrl(candidateUrl)
                                )
                                val testFrame = mmr.getFrameAtTime(probeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                                if (testFrame != null) {
                                    testFrame.recycle()
                                    true
                                } else {
                                    false
                                }
                            }.getOrDefault(false)
                            if (probeOk) {
                                readyMmr = mmr
                                remoteUsed = true
                                break
                            } else {
                                runCatching { mmr.release() }
                            }
                        }

                        // Fallback Tier: only if remote range-seek failed, download lightweight video-only/progressive MP4 with live UI %
                        if (readyMmr == null) {
                            val basePct = 32 + (idx * 15 / max(1, enrichedParts.size))
                            var lastUiPct = basePct
                            updateProgress(
                                stepTitle = "Generating Visuals",
                                detail = "Buffering fallback stream for Part ${part.partNumber}...",
                                percent = basePct,
                                stepIndex = 3,
                                script = script,
                                onNotificationUpdate = onNotificationUpdate
                            )
                            val localFile = ytDlpRepository.downloadVideoForProcessing(
                                part = part,
                                outputDir = workDir,
                                quality = request.renderQuality,
                                allowAdaptiveVideoOnly = true,
                                onProgress = { dlPct ->
                                    val combined = (basePct + ((dlPct / 100f) * (15f / max(1, enrichedParts.size))).toInt())
                                        .coerceIn(32, 48)
                                    if (abs(combined - lastUiPct) >= 2 || combined == 48) {
                                        lastUiPct = combined
                                        updateProgress(
                                            stepTitle = "Generating Visuals",
                                            detail = "Preparing frames for Part ${part.partNumber} (${dlPct.toInt().coerceIn(1, 100)}%)...",
                                            percent = combined,
                                            stepIndex = 3,
                                            script = script,
                                            onNotificationUpdate = onNotificationUpdate
                                        )
                                    }
                                }
                            ).getOrNull()

                            if (localFile != null && localFile.exists()) {
                                val mmr = MediaMetadataRetriever()
                                val localOk = runCatching {
                                    mmr.setDataSource(localFile.absolutePath)
                                    true
                                }.getOrDefault(false)
                                if (localOk) {
                                    readyMmr = mmr
                                    remoteUsed = false
                                } else {
                                    runCatching { mmr.release() }
                                }
                            }
                        }

                        val doneParts = completedVisualParts.incrementAndGet()
                        val stepPct = (32 + (doneParts * 16) / max(1, enrichedParts.size)).coerceIn(32, 48)
                        updateProgress(
                            stepTitle = "Generating Visuals",
                            detail = "High-clarity frame source ready ($doneParts/${enrichedParts.size})...",
                            percent = stepPct,
                            stepIndex = 3,
                            script = script,
                            onNotificationUpdate = onNotificationUpdate
                        )
                        Triple(part.partNumber, readyMmr, remoteUsed)
                    }
                }.awaitAll()
            }

            for ((partNo, mmr, remoteFlag) in preparedParts) {
                if (mmr != null) {
                    retrievers[partNo] = mmr
                    isRemoteRetriever[partNo] = remoteFlag
                }
            }

            val timelineBeats = mutableListOf<TimelineBeat>()
            var cursorMs = 0L

            try {
                // STEP 4: Generating Voiceover & Visual Sync (max 5.5s per screenshot!)
                updateProgress(
                    stepTitle = "Generating Voiceover",
                    detail = "Recording ${request.selectedVoice} narration & syncing ${script.segments.size} scenes...",
                    percent = 50,
                    stepIndex = 4,
                    script = script,
                    onNotificationUpdate = onNotificationUpdate
                )

                // Tighter ~360-char chunks for razor-sharp voice + word-caption synchronization
                val segmentGroups = mutableListOf<List<NarrationSegment>>()
                var currentGroup = mutableListOf<NarrationSegment>()
                var currentChars = 0
                for (seg in script.segments) {
                    val segLen = seg.narrationText.length + 1
                    if (currentGroup.isNotEmpty() && currentChars + segLen > 360) {
                        segmentGroups.add(currentGroup)
                        currentGroup = mutableListOf()
                        currentChars = 0
                    }
                    currentGroup.add(seg)
                    currentChars += segLen
                }
                if (currentGroup.isNotEmpty()) segmentGroups.add(currentGroup)

                // Track ALL previously captured timestamps per part so no screenshot ever repeats
                val usedTimestampsPerPart = mutableMapOf<Int, MutableList<Double>>()
                val consecutiveRemoteMisses = mutableMapOf<Int, Int>()
                val totalPlannedSegments = script.segments.size.coerceAtLeast(1)
                var globalSegmentCursor = 0
                var beatCounter = 0

                val effectiveCrop = if (request.aspectFormat == AspectFormat.SHORTS_9_16) {
                    CropRect(0f, 0f, 1f, 1f)
                } else {
                    request.cropRect
                }

                val totalChunks = segmentGroups.size
                val completedChunks = AtomicInteger(0)
                val ttsSemaphore = Semaphore(2)
                val synthesizedChunks = coroutineScope {
                    segmentGroups.mapIndexed { chunkIdx, group ->
                        async {
                            ttsSemaphore.withPermit {
                                currentCoroutineContext().ensureActive()
                                val combinedText = group.joinToString(" ") { it.narrationText.trim() }
                                val wavFile = File(workDir, "voice_chunk_$chunkIdx.wav")
                                val audioRes = geminiApiClient.synthesizeVoiceSegment(
                                    keys = keys,
                                    text = combinedText,
                                    voiceName = request.selectedVoice,
                                    outputWavFile = wavFile,
                                    language = request.language
                                ).getOrThrow()
                                val done = completedChunks.incrementAndGet()
                                val pct = 50 + ((done * 18) / max(1, totalChunks))
                                updateProgress(
                                    stepTitle = "Generating Voiceover",
                                    detail = "Voiceover $done/$totalChunks: ${group.first().narrationText.take(54)}",
                                    percent = pct,
                                    stepIndex = 4,
                                    script = script,
                                    onNotificationUpdate = onNotificationUpdate
                                )
                                audioRes
                            }
                        }
                    }.awaitAll()
                }

                updateProgress(
                    stepTitle = "Generating Voiceover",
                    detail = "Capturing crisp scene frames (0/${totalPlannedSegments})...",
                    percent = 69,
                    stepIndex = 4,
                    script = script,
                    onNotificationUpdate = onNotificationUpdate
                )

                segmentGroups.forEachIndexed { chunkIdx, group ->
                    currentCoroutineContext().ensureActive()
                    val audioRes = synthesizedChunks[chunkIdx]
                    val decodedChunkPcm = decodeWavToMono44k(audioRes.wavFile)
                    val totalGroupChars = group.sumOf { it.narrationText.length.coerceAtLeast(1) }.coerceAtLeast(1)
                    var chunkSampleCursor = 0

                    group.forEachIndexed { segPosInGroup, seg ->
                        val remainingSamples = (decodedChunkPcm.size - chunkSampleCursor).coerceAtLeast(0)
                        val segSamplesTarget = if (segPosInGroup == group.lastIndex) {
                            remainingSamples
                        } else {
                            ((seg.narrationText.length.toDouble() / totalGroupChars.toDouble()) * decodedChunkPcm.size)
                                .roundToInt()
                                .coerceIn(0, remainingSamples)
                        }
                        val segPcm = decodedChunkPcm.copyOfRange(
                            chunkSampleCursor,
                            (chunkSampleCursor + segSamplesTarget).coerceAtMost(decodedChunkPcm.size)
                        )
                        chunkSampleCursor += segPcm.size

                        val segDurationMs = max(1400L, (segPcm.size * 1000L) / TARGET_SAMPLE_RATE)
                        val part = enrichedParts.firstOrNull { it.partNumber == seg.sourcePartNumber }
                            ?: enrichedParts.first()
                        var retriever = retrievers[part.partNumber] ?: retrievers.values.firstOrNull()

                        // Strict 5-6s cap: split any beat > 5.5s so no screenshot stays longer than 5.5s!
                        val maxBeatMs = 5500L
                        val subCount = ((segDurationMs + maxBeatMs - 1) / maxBeatMs).toInt().coerceAtLeast(1)
                        val samplesPerSub = segPcm.size / subCount

                        // Split the exact spoken narration into sub-slices so captions always match spoken audio
                        val spokenSubTexts = splitSpokenTextIntoSubBeats(seg.narrationText, subCount)

                        // Exclude both intro (first ~9s+) and outro/promo end-cards (last ~12%)
                        val (introSkipSec, outroLimitSec) = computeUsableWindow(part)
                        val spanSec = (outroLimitSec - introSkipSec).coerceAtLeast(1.0)
                        val progressFraction = globalSegmentCursor.toDouble() / totalPlannedSegments.toDouble()
                        val distributedFallbackTs = introSkipSec + progressFraction * spanSec
                        val usedList = usedTimestampsPerPart.getOrPut(part.partNumber) { mutableListOf() }
                        val minDistinctGap = (spanSec / max(6, totalPlannedSegments * 2)).coerceIn(2.5, 9.0)

                        for (sub in 0 until subCount) {
                            val offsetSampleStart = sub * samplesPerSub
                            val offsetSampleEnd = if (sub == subCount - 1) segPcm.size else (sub + 1) * samplesPerSub
                            val subPcm = segPcm.copyOfRange(offsetSampleStart, offsetSampleEnd)
                            val subDurMs = (subPcm.size * 1000L) / TARGET_SAMPLE_RATE

                            val isCharacterShot = seg.speakerRole.equals("PLAINTIFF", true) ||
                                seg.speakerRole.equals("DEFENDANT", true)
                            val candidateBase = if (isCharacterShot && seg.sourceTimestampSec in introSkipSec..outroLimitSec) {
                                seg.sourceTimestampSec
                            } else if (seg.sourceTimestampSec in introSkipSec..outroLimitSec &&
                                abs(seg.sourceTimestampSec - distributedFallbackTs) < spanSec * 0.30
                            ) {
                                seg.sourceTimestampSec
                            } else {
                                distributedFallbackTs
                            }

                            val resolvedTs = resolveDistinctTimestamp(
                                candidate = candidateBase + (sub * max(6.0, minDistinctGap)),
                                minSec = introSkipSec,
                                maxSec = outroLimitSec,
                                minGap = minDistinctGap,
                                usedTimestamps = usedList
                            )
                            usedList.add(resolvedTs)

                            var rawFrame = extractCroppedFrame(
                                retriever = retriever,
                                timestampSec = resolvedTs,
                                cropRect = effectiveCrop
                            )
                            if (rawFrame == null && isRemoteRetriever[part.partNumber] == true) {
                                val misses = (consecutiveRemoteMisses[part.partNumber] ?: 0) + 1
                                consecutiveRemoteMisses[part.partNumber] = misses
                                if (misses >= 2) {
                                    // Transparently upgrade this part to a local fast file if remote seek drops mid-stream
                                    val fallbackLocal = ytDlpRepository.downloadVideoForProcessing(
                                        part = part,
                                        outputDir = workDir,
                                        quality = request.renderQuality,
                                        allowAdaptiveVideoOnly = true,
                                        onProgress = { _ -> }
                                    ).getOrNull()
                                    if (fallbackLocal != null && fallbackLocal.exists()) {
                                        val localMmr = MediaMetadataRetriever()
                                        if (runCatching { localMmr.setDataSource(fallbackLocal.absolutePath); true }.getOrDefault(false)) {
                                            retrievers[part.partNumber]?.let { old -> runCatching { old.release() } }
                                            retrievers[part.partNumber] = localMmr
                                            isRemoteRetriever[part.partNumber] = false
                                            retriever = localMmr
                                            rawFrame = extractCroppedFrame(localMmr, resolvedTs, effectiveCrop)
                                        } else {
                                            runCatching { localMmr.release() }
                                        }
                                    }
                                }
                            } else if (rawFrame != null) {
                                consecutiveRemoteMisses[part.partNumber] = 0
                            }

                            val finalBeatBitmap = rawFrame
                                ?: thumbnailBitmap?.let { cropBitmap(it, effectiveCrop) }
                                ?: createFallbackSlateBitmap()

                            val subSpokenText = spokenSubTexts.getOrElse(sub) { seg.narrationText }
                            val phrases = buildNarrationPhrases(subSpokenText)

                            timelineBeats.add(
                                TimelineBeat(
                                    beatIndex = beatCounter++,
                                    segment = seg,
                                    captionPhrases = phrases,
                                    bitmap = finalBeatBitmap,
                                    startMs = cursorMs,
                                    endMs = cursorMs + subDurMs,
                                    pcm44kMono = subPcm
                                )
                            )
                            cursorMs += subDurMs
                        }
                        globalSegmentCursor++
                        val framePct = (69 + ((globalSegmentCursor * 10) / totalPlannedSegments)).coerceIn(69, 79)
                        updateProgress(
                            stepTitle = "Generating Voiceover",
                            detail = "Captured scenes $globalSegmentCursor/$totalPlannedSegments...",
                            percent = framePct,
                            stepIndex = 4,
                            script = script,
                            onNotificationUpdate = onNotificationUpdate
                        )
                    }
                }
            } finally {
                retrievers.values.forEach { runCatching { it.release() } }
            }

            // STEP 5: Encode 30 FPS Video + Colorful Word Captions + Transitions + Audio into MP4
            updateProgress(
                stepTitle = "Rendering Transitions & Effects",
                detail = "Applying ${request.motionEffect.displayName}, ${request.transitionEffect.displayName} & colorful captions...",
                percent = 80,
                stepIndex = 5,
                script = script,
                onNotificationUpdate = onNotificationUpdate
            )

            val outputMp4 = File(workDir, "RecapCut_${request.projectId}.mp4")
            encodeTimelineToMp4(
                beats = timelineBeats,
                thumbnailBitmap = thumbnailBitmap,
                request = request,
                outputFile = outputMp4
            ) { encPct ->
                val overall = 80 + (encPct * 0.15f).toInt()
                updateProgress(
                    stepTitle = "Rendering Transitions & Effects",
                    detail = "Encoding crisp ${request.renderQuality.label} frames ($encPct%)...",
                    percent = overall.coerceIn(80, 95),
                    stepIndex = 5,
                    script = script,
                    onNotificationUpdate = onNotificationUpdate
                )
            }

            timelineBeats.forEach { if (!it.bitmap.isRecycled) it.bitmap.recycle() }
            thumbnailBitmap?.let { if (!it.isRecycled) it.recycle() }

            // STEP 6: Export cleanly to Movies/RecapCut via MediaStore & persist project
            updateProgress(
                stepTitle = "Saving Final Video",
                detail = "Exporting to device gallery (Movies/RecapCut)...",
                percent = 97,
                stepIndex = 6,
                script = script,
                onNotificationUpdate = onNotificationUpdate
            )

            val permanentDir = File(context.filesDir, "rendered_projects").apply { mkdirs() }
            val permanentMp4 = File(permanentDir, "recap_${request.projectId}.mp4")
            outputMp4.copyTo(permanentMp4, overwrite = true)

            val mediaStoreUri = saveMp4ToMediaStore(permanentMp4, script.title)
            val totalSec = cursorMs / 1000.0

            val seoTagsText = script.seoTags.joinToString(" ")
            val finalSeoTitle = script.seoTitle.ifBlank { script.title }
            val finalSeoDescription = buildString {
                append(script.seoDescription.ifBlank { script.hook })
                if (seoTagsText.isNotBlank()) {
                    append("\n\n")
                    append(seoTagsText)
                }
            }.trim()

            studioDao.insertRenderedProject(
                RenderedProjectEntity(
                    id = request.projectId,
                    title = script.title,
                    modeName = request.presetMode.displayName,
                    aspectFormatName = request.aspectFormat.label,
                    qualityLabel = request.renderQuality.label,
                    durationSec = totalSec,
                    outputFilePath = permanentMp4.absolutePath,
                    mediaStoreUri = mediaStoreUri,
                    thumbnailUrl = enrichedParts.firstOrNull()?.thumbnailUrl.orEmpty(),
                    hookSummary = script.hook,
                    seoTitle = finalSeoTitle,
                    seoDescription = finalSeoDescription,
                    seoTags = seoTagsText
                )
            )

            onNotificationUpdate("Render Complete!", 100)
            _state.value = RenderProgressState.Completed(
                projectId = request.projectId,
                title = script.title,
                outputFilePath = permanentMp4.absolutePath,
                mediaStoreUri = mediaStoreUri,
                durationSec = totalSec,
                seoTitle = finalSeoTitle,
                seoDescription = finalSeoDescription,
                seoTags = seoTagsText,
                script = script
            )
        } catch (ce: CancellationException) {
            _state.value = RenderProgressState.Cancelled
            throw ce
        } catch (e: Throwable) {
            _state.value = RenderProgressState.Failed(
                message = e.message ?: "Unexpected rendering error occurred."
            )
        } finally {
            workDir.deleteRecursively()
        }
    }

    private fun computeUsableWindow(part: FetchedVideoPart): Pair<Double, Double> {
        val dur = part.durationSeconds.coerceAtLeast(5.0)
        if (dur <= 18.0) return 1.0 to (dur - 1.0).coerceAtLeast(2.0)

        val firstRealCue = part.transcriptCues.firstOrNull { it.startSec >= 8.0 }?.startSec
        val safeIntroPercent = (dur * 0.07).coerceIn(9.0, 22.0)
        val introStart = (firstRealCue ?: safeIntroPercent)
            .coerceIn(9.0, (dur * 0.45).coerceAtLeast(9.0))

        // Exclude trailing outro promo cards (Judge Judy end card, channel subscribe screen, etc.)
        val outroSkip = if (dur > 60.0) (dur * 0.13).coerceIn(12.0, 28.0) else 2.5
        val outroLimit = (dur - outroSkip).coerceAtLeast(introStart + 4.0)
        return introStart to outroLimit
    }

    private fun resolveDistinctTimestamp(
        candidate: Double,
        minSec: Double,
        maxSec: Double,
        minGap: Double,
        usedTimestamps: List<Double>
    ): Double {
        val span = (maxSec - minSec).coerceAtLeast(1.0)
        var probe = candidate.coerceIn(minSec, maxSec)
        if (usedTimestamps.none { abs(it - probe) < minGap }) {
            return probe
        }

        // Step through unused windows inside [minSec, maxSec] so screenshots never repeat
        val step = max(minGap * 1.15, span / 18.0)
        val maxSteps = 28
        for (attempt in 1..maxSteps) {
            val offset = (probe - minSec + attempt * step) % span
            val testTs = minSec + offset
            if (usedTimestamps.none { abs(it - testTs) < minGap }) {
                return testTs
            }
        }

        // Last resort: pick midpoint of the largest unused gap inside [minSec, maxSec]
        val sorted = (listOf(minSec) + usedTimestamps + listOf(maxSec)).sorted()
        var bestTs = probe
        var bestGap = -1.0
        for (i in 0 until sorted.lastIndex) {
            val gap = sorted[i + 1] - sorted[i]
            if (gap > bestGap) {
                bestGap = gap
                bestTs = (sorted[i] + sorted[i + 1]) / 2.0
            }
        }
        return bestTs.coerceIn(minSec, maxSec)
    }

    private fun splitSpokenTextIntoSubBeats(narration: String, subCount: Int): List<String> {
        val words = narration.trim().split(Regex("""\s+""")).filter { it.isNotBlank() }
        if (words.isEmpty()) return List(subCount) { "" }
        if (subCount <= 1 || words.size <= subCount) return List(subCount) { narration.trim() }

        val result = mutableListOf<String>()
        val perSlice = words.size.toDouble() / subCount.toDouble()
        for (i in 0 until subCount) {
            val start = (i * perSlice).roundToInt().coerceIn(0, words.lastIndex)
            val end = if (i == subCount - 1) words.size else ((i + 1) * perSlice).roundToInt().coerceIn(start + 1, words.size)
            result.add(words.subList(start, end).joinToString(" "))
        }
        return result
    }

    private fun buildNarrationPhrases(spokenText: String): List<TimedCaptionPhrase> {
        val words = spokenText.trim().split(Regex("""\s+""")).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()

        // Group spoken words into natural 3-4 word phrase chunks
        val chunks = mutableListOf<String>()
        var idx = 0
        while (idx < words.size) {
            val remaining = words.size - idx
            val takeCount = when {
                remaining <= 4 -> remaining
                remaining == 5 -> 3
                else -> 4
            }
            chunks.add(words.subList(idx, idx + takeCount).joinToString(" "))
            idx += takeCount
        }

        val totalChars = chunks.sumOf { it.length.coerceAtLeast(1) }.coerceAtLeast(1)
        var cursor = 0f
        return chunks.mapIndexed { i, chunk ->
            val frac = chunk.length.toFloat() / totalChars.toFloat()
            val end = if (i == chunks.lastIndex) 1f else (cursor + frac).coerceIn(cursor, 1f)
            TimedCaptionPhrase(
                text = chunk,
                startFraction = cursor,
                endFraction = end
            ).also { cursor = end }
        }
    }

    private fun updateProgress(
        stepTitle: String,
        detail: String,
        percent: Int,
        stepIndex: Int,
        script: GeneratedRecapScript? = null,
        onNotificationUpdate: (String, Int) -> Unit
    ) {
        onNotificationUpdate(stepTitle, percent)
        _state.value = RenderProgressState.Running(
            stepTitle = stepTitle,
            detail = detail,
            progressPercent = percent,
            stepIndex = stepIndex,
            generatedScript = script
        )
    }

    private suspend fun encodeTimelineToMp4(
        beats: List<TimelineBeat>,
        thumbnailBitmap: Bitmap?,
        request: RenderJobRequest,
        outputFile: File,
        onEncodePercent: (Int) -> Unit
    ) {
        val width = if (request.aspectFormat == AspectFormat.LANDSCAPE_16_9) {
            request.renderQuality.longSide
        } else {
            request.renderQuality.shortSide
        }
        val height = if (request.aspectFormat == AspectFormat.LANDSCAPE_16_9) {
            request.renderQuality.shortSide
        } else {
            request.renderQuality.longSide
        }

        val fps = 30
        val totalDurationMs = beats.lastOrNull()?.endMs ?: 3000L
        val totalFrames = ((totalDurationMs * fps) / 1000L).toInt().coerceAtLeast(1)

        val typeface = loadCaptionTypeface(request.captionFont)

        // Prepare Video MediaCodec with EGL Surface for exact presentation timestamps
        val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, request.renderQuality.bitrateMbps)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val videoEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        videoEncoder.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val inputSurface = videoEncoder.createInputSurface()
        videoEncoder.start()

        val eglRenderer = EglSurfaceRenderer(inputSurface, width, height)
        val frameBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val frameCanvas = Canvas(frameBitmap)

        // Prepare Audio MediaCodec (AAC 44.1kHz mono)
        val audioFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, TARGET_SAMPLE_RATE, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val audioEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        audioEncoder.configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        audioEncoder.start()

        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var videoTrackIndex = -1
        var audioTrackIndex = -1
        var muxerStarted = false
        val pendingSamples = mutableListOf<PendingSample>()

        val videoBufferInfo = MediaCodec.BufferInfo()
        val audioBufferInfo = MediaCodec.BufferInfo()

        val mergedPcm = mergeBeatPcm(beats)
        var pcmOffset = 0
        var audioDone = false
        var audioEosSent = false
        var videoDone = false
        var frameIndex = 0
        var beatCursor = 0

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        try {
            while (!videoDone || !audioDone) {
                currentCoroutineContext().ensureActive()

                // 1) Render & Feed Video Frame with exact PTS in microseconds
                if (frameIndex < totalFrames) {
                    val ptsUs = (frameIndex.toLong() * 1_000_000L) / fps
                    val ptsMs = ptsUs / 1000L
                    while (beatCursor < beats.lastIndex && ptsMs >= beats[beatCursor].endMs) {
                        beatCursor++
                    }
                    val currentBeat = beats[beatCursor]
                    val nextBeat = beats.getOrNull(beatCursor + 1)

                    drawCompositeFrame(
                        canvas = frameCanvas,
                        width = width,
                        height = height,
                        ptsMs = ptsMs,
                        beat = currentBeat,
                        nextBeat = nextBeat,
                        thumbnailBitmap = thumbnailBitmap,
                        request = request,
                        typeface = typeface,
                        paint = paint
                    )
                    eglRenderer.renderBitmapFrame(frameBitmap, ptsUs)

                    frameIndex++
                    if (frameIndex % 15 == 0 || frameIndex == totalFrames) {
                        onEncodePercent(((frameIndex * 100) / totalFrames).coerceIn(0, 100))
                    }
                    if (frameIndex >= totalFrames) {
                        videoEncoder.signalEndOfInputStream()
                    }
                }

                // 2) Feed Audio PCM Chunks
                if (!audioEosSent) {
                    val inIdx = audioEncoder.dequeueInputBuffer(2_000)
                    if (inIdx >= 0) {
                        val inputBuf = audioEncoder.getInputBuffer(inIdx)!!
                        inputBuf.clear()
                        if (pcmOffset >= mergedPcm.size) {
                            val ptsUs = (pcmOffset.toLong() * 1_000_000L) / TARGET_SAMPLE_RATE
                            audioEncoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            audioEosSent = true
                        } else {
                            val maxSamples = inputBuf.remaining() / 2
                            val count = min(maxSamples, mergedPcm.size - pcmOffset)
                            val bb = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
                            for (k in 0 until count) {
                                bb.putShort(mergedPcm[pcmOffset + k])
                            }
                            inputBuf.put(bb.array())
                            val ptsUs = (pcmOffset.toLong() * 1_000_000L) / TARGET_SAMPLE_RATE
                            audioEncoder.queueInputBuffer(inIdx, 0, count * 2, ptsUs, 0)
                            pcmOffset += count
                        }
                    }
                }

                // 3) Drain Video Encoder (queue pre-muxer samples until both tracks are added)
                while (!videoDone) {
                    val outIdx = videoEncoder.dequeueOutputBuffer(videoBufferInfo, 1_500)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> break
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (videoTrackIndex == -1) {
                                videoTrackIndex = muxer.addTrack(videoEncoder.outputFormat)
                                if (audioTrackIndex != -1 && !muxerStarted) {
                                    muxer.start()
                                    muxerStarted = true
                                    flushPendingSamples(muxer, pendingSamples, videoTrackIndex, audioTrackIndex)
                                }
                            }
                        }
                        outIdx >= 0 -> {
                            val encoded = videoEncoder.getOutputBuffer(outIdx)!!
                            if ((videoBufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                videoBufferInfo.size = 0
                            }
                            if (videoBufferInfo.size > 0) {
                                encoded.position(videoBufferInfo.offset)
                                encoded.limit(videoBufferInfo.offset + videoBufferInfo.size)
                                if (muxerStarted) {
                                    muxer.writeSampleData(videoTrackIndex, encoded, videoBufferInfo)
                                } else {
                                    val copyBuf = ByteBuffer.allocateDirect(videoBufferInfo.size)
                                    copyBuf.put(encoded)
                                    copyBuf.flip()
                                    val copyInfo = MediaCodec.BufferInfo().apply {
                                        set(0, videoBufferInfo.size, videoBufferInfo.presentationTimeUs, videoBufferInfo.flags)
                                    }
                                    pendingSamples.add(PendingSample(isVideo = true, data = copyBuf, info = copyInfo))
                                }
                            }
                            videoEncoder.releaseOutputBuffer(outIdx, false)
                            if ((videoBufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                videoDone = true
                                break
                            }
                        }
                    }
                }

                // 4) Drain Audio Encoder
                while (!audioDone) {
                    val outIdx = audioEncoder.dequeueOutputBuffer(audioBufferInfo, 1_500)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> break
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (audioTrackIndex == -1) {
                                audioTrackIndex = muxer.addTrack(audioEncoder.outputFormat)
                                if (videoTrackIndex != -1 && !muxerStarted) {
                                    muxer.start()
                                    muxerStarted = true
                                    flushPendingSamples(muxer, pendingSamples, videoTrackIndex, audioTrackIndex)
                                }
                            }
                        }
                        outIdx >= 0 -> {
                            val encoded = audioEncoder.getOutputBuffer(outIdx)!!
                            if ((audioBufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                audioBufferInfo.size = 0
                            }
                            if (audioBufferInfo.size > 0) {
                                encoded.position(audioBufferInfo.offset)
                                encoded.limit(audioBufferInfo.offset + audioBufferInfo.size)
                                if (muxerStarted) {
                                    muxer.writeSampleData(audioTrackIndex, encoded, audioBufferInfo)
                                } else {
                                    val copyBuf = ByteBuffer.allocateDirect(audioBufferInfo.size)
                                    copyBuf.put(encoded)
                                    copyBuf.flip()
                                    val copyInfo = MediaCodec.BufferInfo().apply {
                                        set(0, audioBufferInfo.size, audioBufferInfo.presentationTimeUs, audioBufferInfo.flags)
                                    }
                                    pendingSamples.add(PendingSample(isVideo = false, data = copyBuf, info = copyInfo))
                                }
                            }
                            audioEncoder.releaseOutputBuffer(outIdx, false)
                            if ((audioBufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                audioDone = true
                                break
                            }
                        }
                    }
                }
            }
        } finally {
            runCatching { eglRenderer.release() }
            if (!frameBitmap.isRecycled) frameBitmap.recycle()
            runCatching { videoEncoder.stop() }
            runCatching { videoEncoder.release() }
            runCatching { audioEncoder.stop() }
            runCatching { audioEncoder.release() }
            runCatching { inputSurface.release() }
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
            runCatching { muxer.release() }
        }
    }

    private fun flushPendingSamples(
        muxer: MediaMuxer,
        pending: MutableList<PendingSample>,
        videoTrackIndex: Int,
        audioTrackIndex: Int
    ) {
        for (sample in pending) {
            val track = if (sample.isVideo) videoTrackIndex else audioTrackIndex
            if (track >= 0) {
                muxer.writeSampleData(track, sample.data, sample.info)
            }
        }
        pending.clear()
    }

    private fun easeInOutCubic(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return if (x < 0.5f) 4f * x * x * x else 1f - ((-2f * x + 2f) * (-2f * x + 2f) * (-2f * x + 2f)) / 2f
    }

    private fun drawCompositeFrame(
        canvas: Canvas,
        width: Int,
        height: Int,
        ptsMs: Long,
        beat: TimelineBeat,
        nextBeat: TimelineBeat?,
        thumbnailBitmap: Bitmap?,
        request: RenderJobRequest,
        typeface: Typeface,
        paint: Paint
    ) {
        canvas.drawColor(Color.rgb(18, 22, 29))

        val beatDuration = max(1L, beat.endMs - beat.startMs)
        val localProgress = ((ptsMs - beat.startMs).toFloat() / beatDuration.toFloat()).coerceIn(0f, 1f)
        val eased = easeInOutCubic(localProgress)

        // Snappier Zoom In, Zoom Out & Pan motion choreography (30 FPS smooth curve)
        val motionType = when (request.motionEffect) {
            MotionEffectMode.ZOOM_IN -> 0
            MotionEffectMode.ZOOM_OUT -> 1
            MotionEffectMode.PAN_SWEEP -> if (beat.beatIndex % 2 == 0) 2 else 3
            MotionEffectMode.AUTO_MIX -> beat.beatIndex % 5
        }

        val kenBurnsScale: Float
        val panFractionX: Float
        val panFractionY: Float

        when (motionType) {
            0 -> { // Snappy Zoom In
                kenBurnsScale = 1.00f + (eased * 0.24f)
                panFractionX = (eased - 0.5f) * 0.03f
                panFractionY = 0f
            }
            1 -> { // Snappy Zoom Out
                kenBurnsScale = 1.24f - (eased * 0.24f)
                panFractionX = (0.5f - eased) * 0.03f
                panFractionY = 0f
            }
            2 -> { // Smooth Left -> Right Pan
                kenBurnsScale = 1.20f
                panFractionX = -0.085f + (eased * 0.170f)
                panFractionY = 0f
            }
            3 -> { // Smooth Right -> Left Pan
                kenBurnsScale = 1.20f
                panFractionX = 0.085f - (eased * 0.170f)
                panFractionY = 0f
            }
            else -> { // Tilt Pan + Dynamic Push
                kenBurnsScale = 1.16f + (eased * 0.08f)
                panFractionX = (eased - 0.5f) * 0.04f
                panFractionY = -0.055f + (eased * 0.110f)
            }
        }

        // Select transition effect for the last 380ms of the beat
        val fadeWindowMs = 380L
        val timeRemaining = beat.endMs - ptsMs
        val transProgress = if (nextBeat != null && timeRemaining in 0..fadeWindowMs) {
            easeInOutCubic(1f - (timeRemaining.toFloat() / fadeWindowMs.toFloat()))
        } else {
            0f
        }
        val activeTransitionType = when (request.transitionEffect) {
            TransitionEffectMode.CROSS_DISSOLVE -> 0
            TransitionEffectMode.SLIDE_WIPE -> 1
            TransitionEffectMode.ZOOM_FLASH -> 2
            TransitionEffectMode.AUTO_MIX -> beat.beatIndex % 3
        }

        if (request.aspectFormat == AspectFormat.SHORTS_9_16) {
            val centerWidth = width.toFloat()
            val centerHeight = (centerWidth * 2f) / 3f // Exact 3:2 aspect ratio
            val centerTop = (height - centerHeight) / 2f
            val centerBottom = centerTop + centerHeight
            val centerRect = RectF(0f, centerTop, centerWidth, centerBottom)

            if (thumbnailBitmap != null && !thumbnailBitmap.isRecycled) {
                val topBand = RectF(0f, 0f, width.toFloat(), centerTop)
                val bottomBand = RectF(0f, centerBottom, width.toFloat(), height.toFloat())
                drawBitmapCenterCrop(canvas, thumbnailBitmap, topBand, 1.06f, 0f, 0f, 255, paint)
                drawBitmapCenterCrop(canvas, thumbnailBitmap, bottomBand, 1.06f, 0f, 0f, 255, paint)

                val scrimPaint = Paint().apply {
                    color = Color.argb(125, 14, 18, 26)
                }
                canvas.drawRect(topBand, scrimPaint)
                canvas.drawRect(bottomBand, scrimPaint)
            }

            canvas.save()
            canvas.clipRect(centerRect)
            drawBeatViewportWithTransition(
                canvas = canvas,
                viewport = centerRect,
                currentBitmap = beat.bitmap,
                nextBitmap = nextBeat?.bitmap,
                kenBurnsScale = kenBurnsScale,
                panFractionX = panFractionX,
                panFractionY = panFractionY,
                transProgress = transProgress,
                transitionType = activeTransitionType,
                paint = paint
            )
            canvas.restore()

            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(210, 224, 82, 54)
                strokeWidth = max(3f, width * 0.005f)
            }
            canvas.drawLine(0f, centerTop, width.toFloat(), centerTop, borderPaint)
            canvas.drawLine(0f, centerBottom, width.toFloat(), centerBottom, borderPaint)
        } else {
            val fullRect = RectF(0f, 0f, width.toFloat(), height.toFloat())
            drawBeatViewportWithTransition(
                canvas = canvas,
                viewport = fullRect,
                currentBitmap = beat.bitmap,
                nextBitmap = nextBeat?.bitmap,
                kenBurnsScale = kenBurnsScale,
                panFractionX = panFractionX,
                panFractionY = panFractionY,
                transProgress = transProgress,
                transitionType = activeTransitionType,
                paint = paint
            )
        }

        // Pick exact spoken caption phrase matching the narrator's timing within this beat
        val activePhrase = beat.captionPhrases.firstOrNull {
            localProgress >= it.startFraction && localProgress <= it.endFraction
        } ?: beat.captionPhrases.lastOrNull()
        val captionDisplayText = activePhrase?.text ?: beat.segment.captionText
        val phraseSpan = if (activePhrase != null) {
            max(0.01f, activePhrase.endFraction - activePhrase.startFraction)
        } else {
            1f
        }
        val phraseProgress = if (activePhrase != null) {
            ((localProgress - activePhrase.startFraction) / phraseSpan).coerceIn(0f, 1f)
        } else {
            localProgress
        }

        drawAnimatedCaption(
            canvas = canvas,
            width = width,
            height = height,
            captionText = captionDisplayText,
            localProgress = phraseProgress,
            request = request,
            typeface = typeface
        )
    }

    private fun drawBeatViewportWithTransition(
        canvas: Canvas,
        viewport: RectF,
        currentBitmap: Bitmap,
        nextBitmap: Bitmap?,
        kenBurnsScale: Float,
        panFractionX: Float,
        panFractionY: Float,
        transProgress: Float,
        transitionType: Int,
        paint: Paint
    ) {
        if (transProgress <= 0.01f || nextBitmap == null) {
            drawBitmapCenterCrop(canvas, currentBitmap, viewport, kenBurnsScale, panFractionX, panFractionY, 255, paint)
            return
        }

        when (transitionType) {
            1 -> { // SLIDE_WIPE: Incoming frame glides smoothly from right into viewport
                val currentShiftPx = -viewport.width() * 0.25f * transProgress
                val outRect = RectF(viewport.left + currentShiftPx, viewport.top, viewport.right + currentShiftPx, viewport.bottom)
                drawBitmapCenterCrop(canvas, currentBitmap, outRect, kenBurnsScale, panFractionX, panFractionY, 255, paint)

                val incomingLeft = viewport.left + viewport.width() * (1f - transProgress)
                val inRect = RectF(incomingLeft, viewport.top, incomingLeft + viewport.width(), viewport.bottom)
                drawBitmapCenterCrop(canvas, nextBitmap, inRect, 1.06f, 0f, 0f, 255, paint)
            }
            2 -> { // ZOOM_FLASH: Punchy zoom + subtle bright flash cut
                val punchOutScale = kenBurnsScale + (transProgress * 0.14f)
                drawBitmapCenterCrop(canvas, currentBitmap, viewport, punchOutScale, panFractionX, panFractionY, 255, paint)
                val inScale = 1.18f - (transProgress * 0.14f)
                drawBitmapCenterCrop(canvas, nextBitmap, viewport, inScale, 0f, 0f, (transProgress * 255).roundToInt(), paint)
                val flashPeak = (1f - abs(transProgress - 0.5f) * 2f).coerceIn(0f, 1f)
                if (flashPeak > 0.02f) {
                    val flashPaint = Paint().apply {
                        color = Color.argb((flashPeak * 85).roundToInt(), 255, 250, 240)
                    }
                    canvas.drawRect(viewport, flashPaint)
                }
            }
            else -> { // CROSS_DISSOLVE: Smooth cinematic dissolve
                drawBitmapCenterCrop(canvas, currentBitmap, viewport, kenBurnsScale, panFractionX, panFractionY, 255, paint)
                drawBitmapCenterCrop(
                    canvas,
                    nextBitmap,
                    viewport,
                    1.08f - (transProgress * 0.05f),
                    0f,
                    0f,
                    (transProgress * 255).roundToInt(),
                    paint
                )
            }
        }
    }

    private fun drawBitmapCenterCrop(
        canvas: Canvas,
        bitmap: Bitmap,
        dest: RectF,
        scaleMultiplier: Float,
        panFractionX: Float,
        panFractionY: Float,
        alpha: Int,
        paint: Paint
    ) {
        if (bitmap.isRecycled || dest.width() <= 0f || dest.height() <= 0f) return
        val bw = bitmap.width.toFloat()
        val bh = bitmap.height.toFloat()
        val baseScale = max(dest.width() / bw, dest.height() / bh) * scaleMultiplier
        val scaledW = bw * baseScale
        val scaledH = bh * baseScale
        val maxShiftX = max(0f, (scaledW - dest.width()) / 2f)
        val maxShiftY = max(0f, (scaledH - dest.height()) / 2f)
        val shiftX = (dest.width() * panFractionX).coerceIn(-maxShiftX, maxShiftX)
        val shiftY = (dest.height() * panFractionY).coerceIn(-maxShiftY, maxShiftY)

        val dx = dest.centerX() - scaledW / 2f + shiftX
        val dy = dest.centerY() - scaledH / 2f + shiftY

        val matrix = Matrix().apply {
            postScale(baseScale, baseScale)
            postTranslate(dx, dy)
        }
        paint.alpha = alpha.coerceIn(0, 255)
        canvas.save()
        canvas.clipRect(dest)
        canvas.drawBitmap(bitmap, matrix, paint)
        canvas.restore()
        paint.alpha = 255
    }

    private fun safeClamp(value: Float, minVal: Float, maxVal: Float): Float {
        return if (minVal <= maxVal) {
            value.coerceIn(minVal, maxVal)
        } else {
            (minVal + maxVal) / 2f
        }
    }

    private fun drawAnimatedCaption(
        canvas: Canvas,
        width: Int,
        height: Int,
        captionText: String,
        localProgress: Float,
        request: RenderJobRequest,
        typeface: Typeface
    ) {
        if (captionText.isBlank()) return

        val fadeIn = (localProgress / 0.12f).coerceIn(0f, 1f)
        val fadeOut = ((1f - localProgress) / 0.10f).coerceIn(0f, 1f)
        val opacity = min(fadeIn, fadeOut).coerceIn(0.78f, 1f)

        val isPortrait = width < height
        val rawBase = if (isPortrait) width * 0.068f else min(width, height) * 0.080f
        val sizeScale = request.captionSizeScale.coerceIn(0.75f, 1.45f)
        val baseSize = rawBase * sizeScale

        val displayWords = if (request.captionStyle == CaptionAnimationStyle.KARAOKE_POP) {
            captionText.uppercase()
        } else {
            captionText
        }

        // Locate word spans weighted by character length so the active highlight tracks speech cadence
        val wordRanges = Regex("""\S+""").findAll(displayWords).map { it.range }.toList()
        val activeWordIndex = if (wordRanges.isNotEmpty()) {
            val totalChars = wordRanges.sumOf { (it.last - it.first + 1).coerceAtLeast(1) }.coerceAtLeast(1)
            val targetChar = (localProgress.coerceIn(0f, 0.999f) * totalChars).toInt()
            var acc = 0
            var found = 0
            for ((idx, r) in wordRanges.withIndex()) {
                acc += (r.last - r.first + 1)
                if (targetChar < acc) {
                    found = idx
                    break
                }
            }
            found.coerceIn(0, wordRanges.lastIndex)
        } else {
            0
        }

        val rainbowPalette = intArrayOf(
            Color.rgb(255, 224, 66),   // Gold
            Color.rgb(44, 234, 163),   // Mint
            Color.rgb(56, 189, 248),   // Sky Cyan
            Color.rgb(255, 118, 87)    // Coral
        )
        val activeHighlightColor = if (request.captionColorTheme == CaptionColorTheme.RAINBOW_MIX) {
            rainbowPalette[activeWordIndex % rainbowPalette.size]
        } else {
            request.captionColorTheme.highlightArgb
        }

        val styledText = SpannableStringBuilder(displayWords).apply {
            val activeRange = wordRanges.getOrNull(activeWordIndex)
            if (activeRange != null) {
                setSpan(
                    ForegroundColorSpan(activeHighlightColor),
                    activeRange.first,
                    activeRange.last + 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            // Subtle pop color on already-spoken words for dynamic colorful feel
            for (idx in 0 until activeWordIndex) {
                val r = wordRanges[idx]
                val spokenTint = if (request.captionColorTheme == CaptionColorTheme.RAINBOW_MIX) {
                    rainbowPalette[idx % rainbowPalette.size]
                } else {
                    Color.rgb(235, 245, 255)
                }
                setSpan(
                    ForegroundColorSpan(spokenTint),
                    r.first,
                    r.last + 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = baseSize
            color = Color.WHITE
            alpha = (opacity * 255).roundToInt()
            textAlign = Paint.Align.LEFT
        }

        val maxTextWidth = (width * 0.84f).roundToInt().coerceAtLeast(160)
        val layout = StaticLayout.Builder
            .obtain(styledText, 0, styledText.length, textPaint, maxTextWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, 1.10f)
            .build()

        var maxLineWidth = 0f
        for (line in 0 until layout.lineCount) {
            maxLineWidth = max(maxLineWidth, layout.getLineWidth(line))
        }
        val boxPadX = baseSize * 0.50f
        val boxPadY = baseSize * 0.30f
        val boxW = (maxLineWidth + boxPadX * 2f).coerceAtMost(width - 16f)
        val boxH = (layout.height + boxPadY * 2f).coerceAtMost(height - 24f)

        val slideOffsetY = if (request.captionStyle == CaptionAnimationStyle.SLIDE_UP_FADE) {
            (1f - fadeIn) * (baseSize * 0.70f)
        } else {
            0f
        }

        val centerX = safeClamp(
            request.captionPosition.xFraction * width,
            boxW / 2f + 8f,
            width - boxW / 2f - 8f
        )
        val centerY = safeClamp(
            request.captionPosition.yFraction * height + slideOffsetY,
            boxH / 2f + 16f,
            height - boxH / 2f - 16f
        )

        val bgRect = RectF(
            (centerX - boxW / 2f).coerceAtLeast(6f),
            (centerY - boxH / 2f).coerceAtLeast(6f),
            (centerX + boxW / 2f).coerceAtMost(width - 6f),
            (centerY + boxH / 2f).coerceAtMost(height - 6f)
        )

        val bgAlpha = when (request.captionStyle) {
            CaptionAnimationStyle.BLACK_FADE_PILL -> (opacity * 224).roundToInt()
            CaptionAnimationStyle.KARAOKE_POP -> (opacity * 234).roundToInt()
            CaptionAnimationStyle.CINEMA_OUTLINE -> (opacity * 175).roundToInt()
            CaptionAnimationStyle.SLIDE_UP_FADE -> (opacity * 218).roundToInt()
        }
        val cornerRadius = baseSize * 0.36f
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                bgRect.left, bgRect.top, bgRect.left, bgRect.bottom,
                intArrayOf(
                    Color.argb((bgAlpha * 0.86f).roundToInt(), 8, 10, 14),
                    Color.argb(bgAlpha, 2, 3, 6),
                    Color.argb((bgAlpha * 0.86f).roundToInt(), 8, 10, 14)
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(bgRect, cornerRadius, cornerRadius, bgPaint)

        val strokePaint = TextPaint(textPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(3.0f, baseSize * 0.14f)
            color = Color.argb((opacity * 250).roundToInt(), 0, 0, 0)
        }
        val strokeLayout = StaticLayout.Builder
            .obtain(displayWords, 0, displayWords.length, strokePaint, maxTextWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, 1.10f)
            .build()

        canvas.save()
        canvas.translate(centerX - maxTextWidth / 2f, bgRect.top + boxPadY)

        // Draw vibrant accent pill behind the currently spoken word (BiDi-safe horizontal coordinates)
        val activeRange = wordRanges.getOrNull(activeWordIndex)
        if (activeRange != null) {
            val lineIdx = layout.getLineForOffset(activeRange.first)
            val hStart = layout.getPrimaryHorizontal(activeRange.first)
            val hEnd = layout.getPrimaryHorizontal((activeRange.last + 1).coerceAtMost(displayWords.length))
            val pillLeft = min(hStart, hEnd) - baseSize * 0.14f
            val pillRight = max(hStart, hEnd) + baseSize * 0.14f
            if (pillRight - pillLeft > 4f) {
                val wordPillRect = RectF(
                    pillLeft,
                    layout.getLineTop(lineIdx).toFloat() + baseSize * 0.04f,
                    pillRight,
                    layout.getLineBottom(lineIdx).toFloat() - baseSize * 0.04f
                )
                val wordPillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = activeHighlightColor
                    alpha = (opacity * 62).roundToInt()
                }
                canvas.drawRoundRect(wordPillRect, baseSize * 0.22f, baseSize * 0.22f, wordPillPaint)
            }
        }

        strokeLayout.draw(canvas)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun extractCroppedFrame(
        retriever: MediaMetadataRetriever?,
        timestampSec: Double,
        cropRect: CropRect
    ): Bitmap? {
        if (retriever == null) return null
        val us = (timestampSec * 1_000_000.0).toLong().coerceAtLeast(0L)
        // Prefer OPTION_CLOSEST so exact distinct scene frames are captured instead of snapping to distant keyframes
        val raw = retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)
            ?: retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: return null
        return cropBitmap(raw, cropRect)
    }

    private fun cropBitmap(source: Bitmap, cropRect: CropRect): Bitmap {
        val x = (cropRect.left * source.width).roundToInt().coerceIn(0, source.width - 10)
        val y = (cropRect.top * source.height).roundToInt().coerceIn(0, source.height - 10)
        val w = (cropRect.widthFraction * source.width).roundToInt().coerceIn(10, source.width - x)
        val h = (cropRect.heightFraction * source.height).roundToInt().coerceIn(10, source.height - y)
        return if (x == 0 && y == 0 && w == source.width && h == source.height) {
            source
        } else {
            val cropped = Bitmap.createBitmap(source, x, y, w, h)
            if (cropped !== source) source.recycle()
            cropped
        }
    }

    private fun downloadThumbnailBitmap(url: String?): Bitmap? {
        if (url.isNullOrBlank()) return null
        return runCatching {
            URL(url).openStream().use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }

    private fun createFallbackSlateBitmap(): Bitmap {
        return Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(31, 37, 48))
        }
    }

    private fun loadCaptionTypeface(font: CaptionFontOption): Typeface {
        val resId = when (font) {
            CaptionFontOption.LILITA_ONE -> R.font.lilita_one
            CaptionFontOption.LUCKIEST_GUY -> R.font.luckiest_guy
        }
        return ResourcesCompat.getFont(context, resId) ?: Typeface.DEFAULT_BOLD
    }

    private fun decodeWavToMono44k(wavFile: File): ShortArray {
        val bytes = wavFile.readBytes()
        if (bytes.size <= 44) return ShortArray(TARGET_SAMPLE_RATE * 2)
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        var sampleRate = 24000
        var channels = 1
        var bitsPerSample = 16
        var dataStart = 44
        var dataLen = bytes.size - 44

        if (bytes.size >= 12 && bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte()) {
            var pos = 12
            while (pos + 8 <= bytes.size) {
                val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
                val chunkSize = bb.getInt(pos + 4).coerceAtLeast(0)
                if (chunkId == "fmt " && pos + 8 + 16 <= bytes.size) {
                    channels = bb.getShort(pos + 10).toInt().coerceAtLeast(1)
                    sampleRate = bb.getInt(pos + 12).coerceAtLeast(8000)
                    bitsPerSample = bb.getShort(pos + 22).toInt().coerceAtLeast(16)
                } else if (chunkId == "data") {
                    dataStart = pos + 8
                    dataLen = min(chunkSize, bytes.size - dataStart)
                    break
                }
                pos += 8 + chunkSize + (chunkSize and 1)
            }
        }

        val totalFrames = dataLen / (channels * (bitsPerSample / 8))
        if (totalFrames <= 0) return ShortArray(TARGET_SAMPLE_RATE)

        val monoSource = ShortArray(totalFrames)
        var byteOffset = dataStart
        for (i in 0 until totalFrames) {
            var sum = 0
            for (c in 0 until channels) {
                if (byteOffset + 1 < bytes.size) {
                    sum += bb.getShort(byteOffset).toInt()
                }
                byteOffset += 2
            }
            monoSource[i] = (sum / channels).toShort()
        }

        val resampled = if (sampleRate == TARGET_SAMPLE_RATE) {
            monoSource
        } else {
            val ratio = sampleRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
            val outLen = (monoSource.size / ratio).roundToInt().coerceAtLeast(1)
            ShortArray(outLen).also { out ->
                for (i in 0 until outLen) {
                    val srcPos = i * ratio
                    val idx0 = srcPos.toInt().coerceIn(0, monoSource.lastIndex)
                    val idx1 = (idx0 + 1).coerceIn(0, monoSource.lastIndex)
                    val frac = (srcPos - idx0).toFloat()
                    val v = monoSource[idx0] * (1f - frac) + monoSource[idx1] * frac
                    out[i] = v.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
            }
        }
        return trimLeadingTrailingSilence(resampled)
    }

    private fun trimLeadingTrailingSilence(samples: ShortArray): ShortArray {
        if (samples.isEmpty()) return samples
        val threshold = 180
        var firstSpeech = -1
        for (i in samples.indices) {
            if (abs(samples[i].toInt()) >= threshold) {
                firstSpeech = i
                break
            }
        }
        if (firstSpeech == -1) return samples
        var lastSpeech = firstSpeech
        for (i in samples.lastIndex downTo firstSpeech) {
            if (abs(samples[i].toInt()) >= threshold) {
                lastSpeech = i
                break
            }
        }
        val padSamples = (TARGET_SAMPLE_RATE * 0.08).toInt() // keep max 80ms breathing room
        val start = (firstSpeech - padSamples).coerceAtLeast(0)
        val end = (lastSpeech + padSamples).coerceAtMost(samples.lastIndex)
        return if (end - start > TARGET_SAMPLE_RATE / 4) {
            samples.copyOfRange(start, end + 1)
        } else {
            samples
        }
    }

    private fun mergeBeatPcm(beats: List<TimelineBeat>): ShortArray {
        val total = beats.sumOf { it.pcm44kMono.size }
        val out = ShortArray(total)
        var pos = 0
        for (beat in beats) {
            beat.pcm44kMono.copyInto(out, pos)
            pos += beat.pcm44kMono.size
        }
        return out
    }

    private fun saveMp4ToMediaStore(mp4File: File, title: String): String? {
        return runCatching {
            val safeName = title.replace(Regex("""[^a-zA-Z0-9_\- ]"""), "").take(40).ifBlank { "RecapCut" }
            val displayName = "${safeName}_${System.currentTimeMillis()}.mp4"
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/RecapCut")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(mp4File).use { input ->
                    input.copyTo(out)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri.toString()
        }.getOrNull()
    }

    companion object {
        private const val TARGET_SAMPLE_RATE = 44100
    }
}
