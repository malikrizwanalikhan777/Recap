package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageFormat
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import com.example.data.gemini.GeminiApiClient
import com.example.data.local.RenderedProjectEntity
import com.example.data.local.StudioDao
import com.example.data.ytdlp.YtDlpRepository
import com.example.domain.model.ClipBackgroundMode
import com.example.domain.model.ClipBatchRequest
import com.example.domain.model.ClipMode
import com.example.domain.model.FacecamPlacement
import com.example.domain.model.GeneratedRecapScript
import com.example.domain.model.NarrationSegment
import com.example.domain.model.RecapLanguage
import com.example.domain.model.RenderProgressState
import com.example.domain.model.TranscriptCue
import com.example.domain.model.ViralMomentCandidate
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
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private data class PendingClipSample(
    val isVideo: Boolean,
    val data: ByteBuffer,
    val info: MediaCodec.BufferInfo
)

private data class ClipCaptionBeat(
    val phrases: List<SharedCaptionPhrase>,
    val startMs: Long,
    val endMs: Long
)

/**
 * Decodes moving source frames sequentially across [startUs..endUs] using hardware MediaCodec
 * with automatic MediaMetadataRetriever fallback if YUV image access is unavailable.
 */
private class ClipFrameStream(
    private val sourceFile: File,
    private val clipStartUs: Long,
    private val clipEndUs: Long
) {
    private var extractor: MediaExtractor? = null
    private var decoder: MediaCodec? = null
    private var retriever: MediaMetadataRetriever? = null
    private var useRetrieverFallback = false

    private var videoTrackIndex = -1
    private var inputDone = false
    private var outputDone = false
    private val bufferInfo = MediaCodec.BufferInfo()
    private var lastBitmap: Bitmap? = null
    private var reusableArgb: IntArray? = null
    private var lastPtsUs: Long = -1L

    init {
        val codecReady = runCatching {
            val ext = MediaExtractor().apply { setDataSource(sourceFile.absolutePath) }
            var foundIdx = -1
            var foundFmt: MediaFormat? = null
            for (i in 0 until ext.trackCount) {
                val fmt = ext.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) {
                    foundIdx = i
                    foundFmt = fmt
                    break
                }
            }
            if (foundIdx == -1 || foundFmt == null) {
                ext.release()
                return@runCatching false
            }
            ext.selectTrack(foundIdx)
            ext.seekTo(clipStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            foundFmt.setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
            )
            val codec = MediaCodec.createDecoderByType(foundFmt.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(foundFmt, null, null, 0)
            codec.start()
            extractor = ext
            decoder = codec
            videoTrackIndex = foundIdx
            true
        }.getOrDefault(false)

        if (!codecReady) {
            switchToRetrieverFallback()
        }
    }

    private fun switchToRetrieverFallback() {
        runCatching { decoder?.stop() }
        runCatching { decoder?.release() }
        runCatching { extractor?.release() }
        decoder = null
        extractor = null
        useRetrieverFallback = true
        retriever = runCatching {
            MediaMetadataRetriever().apply { setDataSource(sourceFile.absolutePath) }
        }.getOrNull()
    }

    fun getFrameForRelativeTimeUs(relUs: Long): Bitmap? {
        val clipSpan = max(1_000_000L, clipEndUs - clipStartUs)
        val wrappedRel = relUs % clipSpan
        val targetUs = clipStartUs + wrappedRel

        if (useRetrieverFallback) {
            val stepUs = (targetUs / 66_000L) * 66_000L // ~15fps quantized seek in fallback
            if (lastBitmap != null && lastPtsUs == stepUs) return lastBitmap
            val bmp = retriever?.getFrameAtTime(stepUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: lastBitmap
            if (bmp != null && bmp !== lastBitmap) {
                lastBitmap?.let { if (!it.isRecycled) it.recycle() }
                lastBitmap = bmp
                lastPtsUs = stepUs
            }
            return lastBitmap
        }

        // Loop back cleanly if voiceover is longer than raw clip window
        if (targetUs + 500_000L < lastPtsUs || outputDone) {
            runCatching {
                extractor?.seekTo(clipStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                decoder?.flush()
                inputDone = false
                outputDone = false
                lastPtsUs = -1L
            }
        }

        val codec = decoder ?: return lastBitmap
        val ext = extractor ?: return lastBitmap

        var safetyLoops = 0
        while (lastPtsUs < targetUs && !outputDone && safetyLoops < 160) {
            safetyLoops++
            if (!inputDone) {
                val inIdx = codec.dequeueInputBuffer(3_000)
                if (inIdx >= 0) {
                    val inBuf = codec.getInputBuffer(inIdx)!!
                    val size = ext.readSampleData(inBuf, 0)
                    val sampleTime = ext.sampleTime
                    if (size < 0 || sampleTime > clipEndUs + 1_000_000L) {
                        codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(inIdx, 0, size, sampleTime, 0)
                        ext.advance()
                    }
                }
            }

            val outIdx = codec.dequeueOutputBuffer(bufferInfo, 5_000)
            if (outIdx >= 0) {
                val pts = bufferInfo.presentationTimeUs
                val isNeededFrame = pts >= clipStartUs - 40_000L && (pts >= targetUs - 35_000L || lastBitmap == null)
                if (isNeededFrame && bufferInfo.size > 0) {
                    val img = runCatching { codec.getOutputImage(outIdx) }.getOrNull()
                    if (img != null) {
                        val bmp = yuvImageToBitmap(img)
                        img.close()
                        if (bmp != null) {
                            lastBitmap?.let { if (!it.isRecycled) it.recycle() }
                            lastBitmap = bmp
                        }
                    } else if (lastBitmap == null) {
                        // Device doesn't expose ByteBuffer Image via MediaCodec; switch to retriever cleanly
                        codec.releaseOutputBuffer(outIdx, false)
                        switchToRetrieverFallback()
                        return getFrameForRelativeTimeUs(relUs)
                    }
                }
                lastPtsUs = pts
                codec.releaseOutputBuffer(outIdx, false)
                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    outputDone = true
                }
                if (lastPtsUs >= targetUs && lastBitmap != null) {
                    break
                }
            } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone) {
                break
            }
        }
        return lastBitmap
    }

    private fun yuvImageToBitmap(image: Image): Bitmap? {
        if (image.format != ImageFormat.YUV_420_888 || image.planes.size < 3) return null
        val crop = image.cropRect
        val srcW = crop.width().coerceAtLeast(2)
        val srcH = crop.height().coerceAtLeast(2)
        val step = if (srcW > 960) 2 else 1
        val outW = (srcW / step).coerceAtLeast(2)
        val outH = (srcH / step).coerceAtLeast(2)

        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixStride = vPlane.pixelStride

        val pixelCount = outW * outH
        val argb = reusableArgb?.takeIf { it.size == pixelCount } ?: IntArray(pixelCount).also {
            reusableArgb = it
        }
        var outIdx = 0
        for (oy in 0 until outH) {
            val sy = crop.top + oy * step
            val yRowOffset = sy * yRowStride
            val uvRow = sy shr 1
            val uRowOffset = uvRow * uRowStride
            val vRowOffset = uvRow * vRowStride
            for (ox in 0 until outW) {
                val sx = crop.left + ox * step
                val yIdx = yRowOffset + sx * yPixStride
                val uvCol = sx shr 1
                val uIdx = uRowOffset + uvCol * uPixStride
                val vIdx = vRowOffset + uvCol * vPixStride

                val y = (yBuf.get(yIdx).toInt() and 0xFF)
                val u = (uBuf.get(uIdx).toInt() and 0xFF) - 128
                val v = (vBuf.get(vIdx).toInt() and 0xFF) - 128

                val c = y - 16
                val r = ((298 * c + 409 * v + 128) shr 8).coerceIn(0, 255)
                val g = ((298 * c - 100 * u - 208 * v + 128) shr 8).coerceIn(0, 255)
                val b = ((298 * c + 516 * u + 128) shr 8).coerceIn(0, 255)
                argb[outIdx++] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(argb, outW, outH, Bitmap.Config.ARGB_8888)
    }

    fun release() {
        runCatching { decoder?.stop() }
        runCatching { decoder?.release() }
        runCatching { extractor?.release() }
        runCatching { retriever?.release() }
        lastBitmap?.let { if (!it.isRecycled) it.recycle() }
        lastBitmap = null
        reusableArgb = null
    }
}

class ClipRenderPipeline(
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

    suspend fun executeClipBatch(
        request: ClipBatchRequest,
        onNotificationUpdate: (title: String, progress: Int) -> Unit = { _, _ -> },
        onClipSaved: (RenderedProjectEntity, GeneratedRecapScript) -> Unit = { _, _ -> }
    ): List<RenderedProjectEntity> = withContext(Dispatchers.IO) {
        val workDir = File(context.cacheDir, "clip_batch_${request.batchId}").apply {
            deleteRecursively()
            mkdirs()
        }
        val savedProjects = mutableListOf<RenderedProjectEntity>()
        try {
            val keys = studioDao.getAllApiKeysOnce()
            if (request.clipMode == ClipMode.WITHOUT_FACECAM && keys.isEmpty()) {
                _state.value = RenderProgressState.Failed(
                    message = "Please add a free AI Studio key for Without-Facecam voiceover generation.",
                    needsApiKey = true
                )
                return@withContext emptyList()
            }

            val selectedClips = request.clips.filter { it.isSelected }
            if (selectedClips.isEmpty()) {
                _state.value = RenderProgressState.Failed("Please select at least 1 viral moment clip.")
                return@withContext emptyList()
            }

            val thumbnailBitmap = SharedRenderUtils.downloadThumbnailBitmap(request.part.thumbnailUrl)
            val typeface = SharedRenderUtils.loadCaptionTypeface(context, request.captionFont)

            var lastCompletedScript: GeneratedRecapScript? = null
            var lastOutputFile: File? = null
            var lastMediaUri: String? = null
            var lastDurationSec = 0.0

            val totalClips = selectedClips.size
            for ((clipIdx, clip) in selectedClips.withIndex()) {
                currentCoroutineContext().ensureActive()
                val basePct = 10 + ((clipIdx * 85) / max(1, totalClips))

                // STEP 1 (Fast Section Download): Download ONLY this clip's time range
                updateProgress(
                    stepTitle = "Downloading Clip ${clipIdx + 1}/$totalClips",
                    detail = "Fetching ${clip.title.take(36)} (${request.renderQuality.label})...",
                    percent = basePct,
                    stepIndex = 1,
                    onNotificationUpdate = onNotificationUpdate
                )
                val sliceFile = ytDlpRepository.downloadVideoClipSlice(
                    part = request.part,
                    clipIndex = clipIdx,
                    startSec = clip.startSec,
                    endSec = clip.endSec,
                    outputDir = workDir,
                    quality = request.renderQuality
                ) { dlPct ->
                    val pct = basePct + (dlPct * 0.14f).toInt()
                    onNotificationUpdate("Downloading Clip ${clipIdx + 1}/$totalClips", pct.coerceIn(10, 92))
                }.getOrThrow()

                val clipRenderRes = renderSingleClip(
                    clipIdx = clipIdx,
                    totalClips = totalClips,
                    basePct = basePct + 14,
                    clip = clip,
                    sliceFile = sliceFile,
                    thumbnailBitmap = thumbnailBitmap,
                    typeface = typeface,
                    keys = keys,
                    request = request,
                    workDir = workDir,
                    onNotificationUpdate = onNotificationUpdate
                )

                savedProjects.add(clipRenderRes.entity)
                lastCompletedScript = clipRenderRes.script
                lastOutputFile = clipRenderRes.permanentFile
                lastMediaUri = clipRenderRes.entity.mediaStoreUri
                lastDurationSec = clipRenderRes.entity.durationSec
                onClipSaved(clipRenderRes.entity, clipRenderRes.script)
            }

            thumbnailBitmap?.let { if (!it.isRecycled) it.recycle() }

            val finalEntity = savedProjects.last()
            val finalScript = lastCompletedScript ?: GeneratedRecapScript(
                title = finalEntity.title,
                hook = finalEntity.hookSummary
            )
            onNotificationUpdate("All $totalClips Shorts Clips Ready!", 100)
            _state.value = RenderProgressState.Completed(
                projectId = finalEntity.id,
                title = if (totalClips > 1) "$totalClips Viral Clips Exported" else finalEntity.title,
                outputFilePath = lastOutputFile?.absolutePath ?: finalEntity.outputFilePath,
                mediaStoreUri = lastMediaUri,
                durationSec = lastDurationSec,
                seoTitle = finalEntity.seoTitle,
                seoDescription = finalEntity.seoDescription,
                seoTags = finalEntity.seoTags,
                script = finalScript
            )
            savedProjects
        } catch (ce: CancellationException) {
            _state.value = RenderProgressState.Cancelled
            throw ce
        } catch (e: Throwable) {
            _state.value = RenderProgressState.Failed(
                message = e.message ?: "Clip generation failed."
            )
            savedProjects
        } finally {
            workDir.deleteRecursively()
        }
    }

    private data class SingleClipResult(
        val entity: RenderedProjectEntity,
        val script: GeneratedRecapScript,
        val permanentFile: File
    )

    private fun resolveLocalClipRangeMs(
        sliceFile: YtDlpRepository.ClipSliceFile,
        clip: ViralMomentCandidate
    ): Pair<Long, Long> {
        val desiredDurMs = ((clip.endSec - clip.startSec) * 1000.0).toLong().coerceAtLeast(10_000L)
        if (sliceFile.sliceStartSec <= 0.0) {
            val s = (clip.startSec * 1000.0).toLong().coerceAtLeast(0L)
            return s to (s + desiredDurMs)
        }
        val fileDurMs = runCatching {
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(sliceFile.file.absolutePath)
                mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            } finally {
                runCatching { mmr.release() }
            }
        }.getOrNull() ?: (desiredDurMs + 3000L)

        // If yt-dlp --download-sections reset container PTS to 0, fileDurMs ~= clipDur + ~3s pad
        return if (fileDurMs <= desiredDurMs + 12_000L) {
            val offsetMs = ((clip.startSec - sliceFile.sliceStartSec) * 1000.0).toLong().coerceIn(0L, 2500L)
            val endMs = (offsetMs + desiredDurMs).coerceAtMost((fileDurMs - 150L).coerceAtLeast(offsetMs + 4000L))
            offsetMs to endMs
        } else {
            val s = (clip.startSec * 1000.0).toLong().coerceAtLeast(0L)
            s to (s + desiredDurMs).coerceAtMost(fileDurMs - 150L)
        }
    }

    private fun extractClipKeyframesJpeg(
        videoFile: File,
        localStartMs: Long,
        localEndMs: Long,
        originalStartSec: Double,
        count: Int = 7
    ): List<Pair<Double, ByteArray>> {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(videoFile.absolutePath)
            val spanMs = max(3000L, localEndMs - localStartMs)
            (0 until count).mapNotNull { idx ->
                val frac = (idx + 0.35) / count.toDouble()
                val timeMs = localStartMs + (spanMs * frac).toLong()
                val rawBmp = mmr.getFrameAtTime(timeMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: return@mapNotNull null
                val targetW = 480
                val targetH = ((rawBmp.height * targetW) / rawBmp.width.coerceAtLeast(1)).coerceAtLeast(180)
                val scaled = if (rawBmp.width > targetW) {
                    Bitmap.createScaledBitmap(rawBmp, targetW, targetH, true).also {
                        if (it !== rawBmp && !rawBmp.isRecycled) rawBmp.recycle()
                    }
                } else {
                    rawBmp
                }
                val baos = java.io.ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 72, baos)
                if (!scaled.isRecycled) scaled.recycle()
                val absSec = originalStartSec + ((timeMs - localStartMs) / 1000.0)
                absSec to baos.toByteArray()
            }
        } catch (_: Throwable) {
            emptyList()
        } finally {
            runCatching { mmr.release() }
        }
    }

    private fun findNaturalSplitSample(
        pcm: ShortArray,
        approxSample: Int,
        minSample: Int,
        maxSample: Int
    ): Int {
        if (maxSample <= minSample || maxSample - minSample < 4000) {
            return approxSample.coerceIn(min(minSample, maxSample), max(minSample, maxSample))
        }
        val radius = ((maxSample - minSample) / 5).coerceIn(800, SharedRenderUtils.TARGET_SAMPLE_RATE / 2)
        val loBound = (minSample + 800).coerceAtMost(maxSample)
        val hiBound = (maxSample - 800).coerceAtLeast(loBound)
        val scanStart = (approxSample - radius).coerceIn(loBound, hiBound)
        val scanEnd = (approxSample + radius).coerceIn(scanStart, hiBound)
        val window = (SharedRenderUtils.TARGET_SAMPLE_RATE * 0.04).toInt().coerceAtLeast(400)
        var bestPos = approxSample.coerceIn(scanStart, scanEnd)
        var lowestEnergy = Long.MAX_VALUE
        var pos = scanStart
        while (pos <= scanEnd) {
            var energy = 0L
            val endW = min(pcm.size, pos + window)
            for (k in pos until endW step 4) {
                energy += kotlin.math.abs(pcm[k].toInt()).toLong()
            }
            if (energy < lowestEnergy) {
                lowestEnergy = energy
                bestPos = pos + window / 2
            }
            pos += window / 2
        }
        return bestPos.coerceIn(minSample, maxSample)
    }

    private suspend fun renderSingleClip(
        clipIdx: Int,
        totalClips: Int,
        basePct: Int,
        clip: ViralMomentCandidate,
        sliceFile: YtDlpRepository.ClipSliceFile,
        thumbnailBitmap: Bitmap?,
        typeface: Typeface,
        keys: List<com.example.data.local.GeminiApiKeyEntity>,
        request: ClipBatchRequest,
        workDir: File,
        onNotificationUpdate: (String, Int) -> Unit
    ): SingleClipResult {
        val clipLabel = "Clip ${clipIdx + 1}/$totalClips"
        val sourceMp4 = sliceFile.file
        val (startMs, endMs) = resolveLocalClipRangeMs(sliceFile, clip)

        val pcm44kMono: ShortArray
        val captionBeats: List<ClipCaptionBeat>
        val clipScript: GeneratedRecapScript

        if (request.clipMode == ClipMode.WITHOUT_FACECAM) {
            // Inspect actual clip video frames + spoken context so narration matches visuals 100%
            updateProgress(
                stepTitle = "Analyzing Clip Visuals & Writing Narration",
                detail = "$clipLabel: Matching ${request.language.displayName} narration to gameplay scenes...",
                percent = basePct + 4,
                stepIndex = 2,
                onNotificationUpdate = onNotificationUpdate
            )
            val keyframes = extractClipKeyframesJpeg(
                videoFile = sourceMp4,
                localStartMs = startMs,
                localEndMs = endMs,
                originalStartSec = clip.startSec
            )
            clipScript = geminiApiClient.rewriteClipNarration(
                keys = keys,
                part = request.part,
                clip = clip,
                language = request.language,
                clipKeyframesJpeg = keyframes
            ).getOrElse {
                GeneratedRecapScript(
                    title = clip.title,
                    seoTitle = clip.title,
                    seoDescription = clip.viralReason,
                    seoTags = listOf("#Shorts", "#Viral", "#Gaming"),
                    hook = clip.title,
                    segments = listOf(
                        NarrationSegment(
                            index = 0,
                            narrationText = clip.transcriptExcerpt.ifBlank { clip.title },
                            captionText = clip.title,
                            sourceTimestampSec = clip.startSec
                        )
                    )
                )
            }

            updateProgress(
                stepTitle = "Generating Voiceover (1.2x)",
                detail = "$clipLabel: Synthesizing ${request.selectedVoice} voice & Auto BG...",
                percent = basePct + 12,
                stepIndex = 4,
                script = clipScript,
                onNotificationUpdate = onNotificationUpdate
            )

            // Smaller groups (~150 chars max) + Semaphore(3) for fast parallel TTS AND exact segment boundary alignment
            val segmentGroups = mutableListOf<List<NarrationSegment>>()
            var grp = mutableListOf<NarrationSegment>()
            var chars = 0
            for (seg in clipScript.segments) {
                val len = seg.narrationText.length + 1
                if (grp.isNotEmpty() && chars + len > 150) {
                    segmentGroups.add(grp)
                    grp = mutableListOf()
                    chars = 0
                }
                grp.add(seg)
                chars += len
            }
            if (grp.isNotEmpty()) segmentGroups.add(grp)

            val sem = Semaphore(3)
            val wavs = coroutineScope {
                segmentGroups.mapIndexed { gIdx, group ->
                    async {
                        sem.withPermit {
                            currentCoroutineContext().ensureActive()
                            val combined = group.joinToString(" ") { it.narrationText.trim() }
                            val wav = File(workDir, "clip_${clipIdx}_v_$gIdx.wav")
                            geminiApiClient.synthesizeVoiceSegment(
                                keys = keys,
                                text = combined,
                                voiceName = request.selectedVoice,
                                outputWavFile = wav,
                                language = request.language
                            ).getOrThrow()
                        }
                    }
                }.awaitAll()
            }

            val allVoiceParts = mutableListOf<ShortArray>()
            val builtBeats = mutableListOf<ClipCaptionBeat>()
            var cursorMs = 0L

            segmentGroups.forEachIndexed { gIdx, group ->
                val chunkPcm = SharedRenderUtils.decodeWavToMono44k(wavs[gIdx].wavFile)
                allVoiceParts.add(chunkPcm)
                val totalChars = group.sumOf { it.narrationText.length.coerceAtLeast(1) }.coerceAtLeast(1)
                var sampleCursor = 0
                group.forEachIndexed { pos, seg ->
                    val take = if (pos == group.lastIndex) {
                        (chunkPcm.size - sampleCursor).coerceAtLeast(0)
                    } else {
                        val approxEnd = sampleCursor +
                            ((seg.narrationText.length.toDouble() / totalChars.toDouble()) * chunkPcm.size).roundToInt()
                        val snappedEnd = findNaturalSplitSample(
                            pcm = chunkPcm,
                            approxSample = approxEnd,
                            minSample = sampleCursor + 400,
                            maxSample = chunkPcm.size - 400
                        )
                        (snappedEnd - sampleCursor).coerceIn(0, chunkPcm.size - sampleCursor)
                    }
                    sampleCursor += take
                    val exactSegDurMs = max(120L, (take * 1000L) / SharedRenderUtils.TARGET_SAMPLE_RATE)
                    builtBeats.add(
                        ClipCaptionBeat(
                            phrases = SharedRenderUtils.buildNarrationPhrases(seg.narrationText),
                            startMs = cursorMs,
                            endMs = cursorMs + exactSegDurMs
                        )
                    )
                    cursorMs += exactSegDurMs
                }
            }

            val totalSamples = allVoiceParts.sumOf { it.size }.coerceAtLeast(SharedRenderUtils.TARGET_SAMPLE_RATE)
            val rawMerged = ShortArray(totalSamples)
            var p = 0
            for (arr in allVoiceParts) {
                arr.copyInto(rawMerged, p)
                p += arr.size
            }
            // Original audio MUTED + voice fixed at 1.2x clarity + optional Auto BG music
            pcm44kMono = SharedRenderUtils.mixVoiceAndBgAudio(
                voicePcm = rawMerged,
                voiceGain = 1.2f,
                includeAutoBg = request.autoBgMusic
            )
            captionBeats = builtBeats
        } else {
            // WITH_FACECAM: Keep Original Clip Audio + Timestamped Spoken Word Captions
            updateProgress(
                stepTitle = "Extracting Clip Audio & Captions",
                detail = "$clipLabel: Extracting original audio & syncing captions...",
                percent = basePct + 10,
                stepIndex = 4,
                onNotificationUpdate = onNotificationUpdate
            )
            pcm44kMono = SharedRenderUtils.extractOriginalAudioPcm44k(sourceMp4, startMs, endMs)

            val rawSliceCues = request.part.transcriptCues.filter {
                it.endSec >= clip.startSec && it.startSec <= clip.endSec
            }
            val shouldAdaptLanguage = keys.isNotEmpty() && rawSliceCues.isNotEmpty() && (
                request.language != RecapLanguage.ENGLISH ||
                    rawSliceCues.any { cue -> cue.text.any { ch -> ch.code > 127 } }
                )
            val sliceCues = if (shouldAdaptLanguage) {
                updateProgress(
                    stepTitle = "Adapting ${request.language.displayName} Captions",
                    detail = "$clipLabel: Syncing ${request.language.displayName} captions to audio...",
                    percent = basePct + 14,
                    stepIndex = 4,
                    onNotificationUpdate = onNotificationUpdate
                )
                geminiApiClient.translateClipCaptions(
                    keys = keys,
                    cues = rawSliceCues,
                    clipTitle = clip.title,
                    targetLanguage = request.language
                ).getOrDefault(rawSliceCues)
            } else {
                rawSliceCues
            }
            val clipDurMs = max(5_000L, endMs - startMs)
            val rawClipStartMs = (clip.startSec * 1000.0).toLong()
            captionBeats = if (sliceCues.isNotEmpty()) {
                val maxRelStart = (clipDurMs - 500L).coerceAtLeast(0L)
                sliceCues.mapNotNull { cue ->
                    val rawRelStart = (cue.startSec * 1000.0).toLong() - rawClipStartMs
                    val rawRelEnd = (cue.endSec * 1000.0).toLong() - rawClipStartMs
                    if (rawRelEnd <= 0L || rawRelStart >= clipDurMs - 150L) return@mapNotNull null
                    val relStart = rawRelStart.coerceIn(0L, maxRelStart)
                    val minRelEnd = (relStart + 300L).coerceAtMost(clipDurMs)
                    val relEnd = rawRelEnd.coerceIn(minRelEnd, clipDurMs)
                    val phrases = SharedRenderUtils.buildNarrationPhrases(cue.text)
                    if (phrases.isEmpty()) null else ClipCaptionBeat(phrases, relStart, relEnd)
                }
            } else if (clip.transcriptExcerpt.isNotBlank()) {
                val fallbackCue = if (keys.isNotEmpty() && request.language != RecapLanguage.ENGLISH) {
                    geminiApiClient.translateClipCaptions(
                        keys = keys,
                        cues = listOf(TranscriptCue(clip.startSec, clip.endSec, clip.transcriptExcerpt)),
                        clipTitle = clip.title,
                        targetLanguage = request.language
                    ).getOrNull()?.firstOrNull()?.text ?: clip.transcriptExcerpt
                } else {
                    clip.transcriptExcerpt
                }
                listOf(
                    ClipCaptionBeat(
                        phrases = SharedRenderUtils.buildNarrationPhrases(fallbackCue),
                        startMs = 0L,
                        endMs = clipDurMs
                    )
                )
            } else {
                listOf(
                    ClipCaptionBeat(
                        phrases = SharedRenderUtils.buildNarrationPhrases(clip.title),
                        startMs = 0L,
                        endMs = 4000L
                    )
                )
            }

            clipScript = GeneratedRecapScript(
                title = clip.title,
                hook = clip.viralReason,
                seoTitle = "${clip.title} #Shorts",
                seoDescription = "${clip.viralReason}\n\nClip from: ${request.part.title}\n\n#Shorts #ViralClips #Highlights",
                seoTags = listOf("#Shorts", "#ViralClips", "#Gameplay", "#Highlights"),
                segments = emptyList()
            )
        }

        // STEP 5: Encode 9:16 Vertical Moving Clip MP4
        updateProgress(
            stepTitle = "Rendering Moving Shorts Clip",
            detail = "$clipLabel: Compositing ${request.clipMode.displayName} (${request.renderQuality.label})...",
            percent = basePct + 18,
            stepIndex = 5,
            script = clipScript,
            onNotificationUpdate = onNotificationUpdate
        )

        val clipId = UUID.randomUUID().toString().take(8)
        val tmpMp4 = File(workDir, "clip_${clipIdx}_$clipId.mp4")
        encodeClipToMp4(
            sourceMp4 = sourceMp4,
            clipStartUs = startMs * 1000L,
            clipEndUs = endMs * 1000L,
            pcm44kMono = pcm44kMono,
            captionBeats = captionBeats,
            thumbnailBitmap = thumbnailBitmap,
            typeface = typeface,
            request = request,
            outputFile = tmpMp4
        ) { encPct ->
            val overall = (basePct + 18 + (encPct * 0.25f)).toInt().coerceIn(30, 96)
            onNotificationUpdate("$clipLabel Encoding ($encPct%)", overall)
        }

        // STEP 6: Save permanently + Gallery (Movies/RecapCut) + Room DB
        val permanentDir = File(context.filesDir, "rendered_projects").apply { mkdirs() }
        val permanentMp4 = File(permanentDir, "clip_$clipId.mp4")
        tmpMp4.copyTo(permanentMp4, overwrite = true)

        val mediaStoreUri = SharedRenderUtils.saveMp4ToMediaStore(context, permanentMp4, clip.title)
        val totalSec = pcm44kMono.size.toDouble() / SharedRenderUtils.TARGET_SAMPLE_RATE.toDouble()
        val seoTagsStr = clipScript.seoTags.joinToString(" ")
        val finalSeoTitle = clipScript.seoTitle.ifBlank { clip.title }
        val finalSeoDesc = buildString {
            append(clipScript.seoDescription.ifBlank { clip.viralReason })
            if (seoTagsStr.isNotBlank() && !clipScript.seoDescription.contains("#")) {
                append("\n\n")
                append(seoTagsStr)
            }
        }.trim()

        val entity = RenderedProjectEntity(
            id = clipId,
            title = clip.title,
            modeName = "YT Clip (${request.clipMode.displayName})",
            aspectFormatName = "9:16 Shorts",
            qualityLabel = request.renderQuality.label,
            durationSec = totalSec,
            outputFilePath = permanentMp4.absolutePath,
            mediaStoreUri = mediaStoreUri,
            thumbnailUrl = request.part.thumbnailUrl,
            hookSummary = clip.viralReason,
            seoTitle = finalSeoTitle,
            seoDescription = finalSeoDesc,
            seoTags = seoTagsStr
        )
        studioDao.insertRenderedProject(entity)

        return SingleClipResult(entity, clipScript, permanentMp4)
    }

    private suspend fun encodeClipToMp4(
        sourceMp4: File,
        clipStartUs: Long,
        clipEndUs: Long,
        pcm44kMono: ShortArray,
        captionBeats: List<ClipCaptionBeat>,
        thumbnailBitmap: Bitmap?,
        typeface: Typeface,
        request: ClipBatchRequest,
        outputFile: File,
        onEncodePercent: (Int) -> Unit
    ) {
        val width = request.renderQuality.shortSide
        val height = request.renderQuality.longSide
        val fps = 24
        val totalDurationMs = max(2000L, (pcm44kMono.size * 1000L) / SharedRenderUtils.TARGET_SAMPLE_RATE)
        val totalFrames = ((totalDurationMs * fps) / 1000L).toInt().coerceAtLeast(1)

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

        val audioFormat = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            SharedRenderUtils.TARGET_SAMPLE_RATE,
            1
        ).apply {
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
        val pendingSamples = mutableListOf<PendingClipSample>()
        val videoBufferInfo = MediaCodec.BufferInfo()
        val audioBufferInfo = MediaCodec.BufferInfo()

        val frameStream = ClipFrameStream(sourceMp4, clipStartUs, clipEndUs)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        var pcmOffset = 0
        var audioDone = false
        var audioEosSent = false
        var videoDone = false
        var frameIndex = 0
        var beatCursor = 0

        try {
            while (!videoDone || !audioDone) {
                currentCoroutineContext().ensureActive()

                if (frameIndex < totalFrames) {
                    val ptsUs = (frameIndex.toLong() * 1_000_000L) / fps
                    val ptsMs = ptsUs / 1000L
                    val sourceFrame = frameStream.getFrameForRelativeTimeUs(ptsUs)

                    drawClipCompositeFrame(
                        canvas = frameCanvas,
                        width = width,
                        height = height,
                        ptsMs = ptsMs,
                        sourceFrame = sourceFrame,
                        thumbnailBitmap = thumbnailBitmap,
                        captionBeats = captionBeats,
                        beatCursorHint = beatCursor,
                        request = request,
                        typeface = typeface,
                        paint = paint
                    ).also { beatCursor = it }

                    eglRenderer.renderBitmapFrame(frameBitmap, ptsUs)
                    frameIndex++
                    if (frameIndex % 12 == 0 || frameIndex == totalFrames) {
                        onEncodePercent(((frameIndex * 100) / totalFrames).coerceIn(0, 100))
                    }
                    if (frameIndex >= totalFrames) {
                        videoEncoder.signalEndOfInputStream()
                    }
                }

                if (!audioEosSent) {
                    val inIdx = audioEncoder.dequeueInputBuffer(2_000)
                    if (inIdx >= 0) {
                        val inputBuf = audioEncoder.getInputBuffer(inIdx)!!
                        inputBuf.clear()
                        if (pcmOffset >= pcm44kMono.size) {
                            val ptsUs = (pcmOffset.toLong() * 1_000_000L) / SharedRenderUtils.TARGET_SAMPLE_RATE
                            audioEncoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            audioEosSent = true
                        } else {
                            val maxSamples = inputBuf.remaining() / 2
                            val count = min(maxSamples, pcm44kMono.size - pcmOffset)
                            val bb = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
                            for (k in 0 until count) {
                                bb.putShort(pcm44kMono[pcmOffset + k])
                            }
                            inputBuf.put(bb.array())
                            val ptsUs = (pcmOffset.toLong() * 1_000_000L) / SharedRenderUtils.TARGET_SAMPLE_RATE
                            audioEncoder.queueInputBuffer(inIdx, 0, count * 2, ptsUs, 0)
                            pcmOffset += count
                        }
                    }
                }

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
                                    flushPending(muxer, pendingSamples, videoTrackIndex, audioTrackIndex)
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
                                    pendingSamples.add(PendingClipSample(true, copyBuf, copyInfo))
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
                                    flushPending(muxer, pendingSamples, videoTrackIndex, audioTrackIndex)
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
                                    pendingSamples.add(PendingClipSample(false, copyBuf, copyInfo))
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
            frameStream.release()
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

    private fun drawClipCompositeFrame(
        canvas: Canvas,
        width: Int,
        height: Int,
        ptsMs: Long,
        sourceFrame: Bitmap?,
        thumbnailBitmap: Bitmap?,
        captionBeats: List<ClipCaptionBeat>,
        beatCursorHint: Int,
        request: ClipBatchRequest,
        typeface: Typeface,
        paint: Paint
    ): Int {
        val w = width.toFloat()
        val h = height.toFloat()

        // Draw Background Bands according to user selection
        when (request.backgroundMode) {
            ClipBackgroundMode.SOLID_COLOR -> canvas.drawColor(request.backgroundColorArgb)
            ClipBackgroundMode.SCREENSHOT_THUMBNAIL -> {
                canvas.drawColor(Color.rgb(14, 17, 24))
                val bgBmp = thumbnailBitmap ?: sourceFrame
                if (bgBmp != null && !bgBmp.isRecycled) {
                    SharedRenderUtils.drawBitmapCenterCrop(canvas, bgBmp, RectF(0f, 0f, w, h), 1.04f, paint = paint)
                    val scrim = Paint().apply { color = Color.argb(115, 10, 14, 20) }
                    canvas.drawRect(0f, 0f, w, h, scrim)
                }
            }
            ClipBackgroundMode.BLUR -> {
                canvas.drawColor(Color.rgb(14, 17, 24))
                val bgBmp = sourceFrame ?: thumbnailBitmap
                if (bgBmp != null && !bgBmp.isRecycled) {
                    SharedRenderUtils.drawBlurredFrame(canvas, bgBmp, RectF(0f, 0f, w, h), paint)
                }
            }
        }

        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(220, 224, 82, 54)
            strokeWidth = max(3f, w * 0.005f)
        }

        if (sourceFrame != null && !sourceFrame.isRecycled) {
            if (request.clipMode == ClipMode.WITHOUT_FACECAM) {
                // Proportional centered viewport matching user's Clip Box ratio (3:2 default)
                val gpRatio = ((request.gameplayCropRect.widthFraction * 16f) /
                    (request.gameplayCropRect.heightFraction * 9f).coerceAtLeast(0.08f)).coerceIn(0.55f, 3.0f)
                val centerH = (w / gpRatio).coerceIn(h * 0.25f, h * 0.94f)
                val centerW = (centerH * gpRatio).coerceAtMost(w)
                val centerLeft = (w - centerW) / 2f
                val centerTop = (h - centerH) / 2f
                val centerBottom = centerTop + centerH
                val destRect = RectF(centerLeft, centerTop, centerLeft + centerW, centerBottom)

                val croppedGp = SharedRenderUtils.cropBitmapRegion(sourceFrame, request.gameplayCropRect, recycleSource = false)
                SharedRenderUtils.drawBitmapCenterCrop(canvas, croppedGp, destRect, 1.0f, paint = paint)
                if (croppedGp !== sourceFrame && !croppedGp.isRecycled) croppedGp.recycle()

                canvas.drawLine(destRect.left, centerTop, destRect.right, centerTop, dividerPaint)
                canvas.drawLine(destRect.left, centerBottom, destRect.right, centerBottom, dividerPaint)
            } else {
                // WITH_FACECAM: Proportional Dual-Container Layout (defaults 9:5 Facecam + 9:11 Gameplay = exact 9:16)
                val fcPixelRatio = ((request.facecamCropRect.widthFraction * 16f) /
                    (request.facecamCropRect.heightFraction * 9f).coerceAtLeast(0.08f)).coerceIn(0.45f, 3.6f)
                val gpPixelRatio = ((request.gameplayCropRect.widthFraction * 16f) /
                    (request.gameplayCropRect.heightFraction * 9f).coerceAtLeast(0.08f)).coerceIn(0.45f, 3.0f)
                val rawFcH = w / fcPixelRatio
                val rawGpH = w / gpPixelRatio
                val rawSum = (rawFcH + rawGpH).coerceAtLeast(1f)
                val gap = if (rawSum >= h * 0.96f) 0f else max(2f, h * 0.0025f)
                val availH = (h - gap).coerceAtLeast(100f)
                val scale = (availH / rawSum).coerceAtMost(1f)

                val fcH = rawFcH * scale
                val gpH = rawGpH * scale
                val fcW = (fcH * fcPixelRatio).coerceAtMost(w)
                val gpW = (gpH * gpPixelRatio).coerceAtMost(w)
                val totalStackH = gpH + fcH + gap
                val stackTop = ((h - totalStackH) / 2f).coerceAtLeast(0f)

                val fcLeft = (w - fcW) / 2f
                val gpLeft = (w - gpW) / 2f
                val (facecamRect, gameplayRect) = if (request.facecamPlacement == FacecamPlacement.TOP) {
                    val fc = RectF(fcLeft, stackTop, fcLeft + fcW, stackTop + fcH)
                    val gp = RectF(gpLeft, fc.bottom + gap, gpLeft + gpW, fc.bottom + gap + gpH)
                    fc to gp
                } else {
                    val gp = RectF(gpLeft, stackTop, gpLeft + gpW, stackTop + gpH)
                    val fc = RectF(fcLeft, gp.bottom + gap, fcLeft + fcW, gp.bottom + gap + fcH)
                    fc to gp
                }

                val croppedFc = SharedRenderUtils.cropBitmapRegion(sourceFrame, request.facecamCropRect, recycleSource = false)
                SharedRenderUtils.drawBitmapCenterCrop(canvas, croppedFc, facecamRect, 1.0f, paint = paint)
                if (croppedFc !== sourceFrame && !croppedFc.isRecycled) croppedFc.recycle()

                val croppedGp = SharedRenderUtils.cropBitmapRegion(sourceFrame, request.gameplayCropRect, recycleSource = false)
                SharedRenderUtils.drawBitmapCenterCrop(canvas, croppedGp, gameplayRect, 1.0f, paint = paint)
                if (croppedGp !== sourceFrame && !croppedGp.isRecycled) croppedGp.recycle()

                if (facecamRect.top > 2f) {
                    canvas.drawLine(facecamRect.left, facecamRect.top, facecamRect.right, facecamRect.top, dividerPaint)
                }
                canvas.drawLine(facecamRect.left, facecamRect.bottom, facecamRect.right, facecamRect.bottom, dividerPaint)
                canvas.drawLine(gameplayRect.left, gameplayRect.top, gameplayRect.right, gameplayRect.top, dividerPaint)
                if (gameplayRect.bottom < h - 2f) {
                    canvas.drawLine(gameplayRect.left, gameplayRect.bottom, gameplayRect.right, gameplayRect.bottom, dividerPaint)
                }
            }
        }

        // Synchronized Colorful Word Captions
        var cursor = beatCursorHint.coerceIn(0, max(0, captionBeats.lastIndex))
        while (cursor < captionBeats.lastIndex && ptsMs > captionBeats[cursor].endMs) {
            cursor++
        }
        val activeBeat = captionBeats.getOrNull(cursor)
        if (activeBeat != null && ptsMs in (activeBeat.startMs - 150)..(activeBeat.endMs + 250)) {
            val beatDur = max(1L, activeBeat.endMs - activeBeat.startMs)
            val beatProg = ((ptsMs - activeBeat.startMs).toFloat() / beatDur.toFloat()).coerceIn(0f, 1f)
            val activePhrase = activeBeat.phrases.firstOrNull {
                beatProg >= it.startFraction && beatProg <= it.endFraction
            } ?: activeBeat.phrases.lastOrNull()
            if (activePhrase != null) {
                val phraseSpan = max(0.01f, activePhrase.endFraction - activePhrase.startFraction)
                val phraseProg = ((beatProg - activePhrase.startFraction) / phraseSpan).coerceIn(0f, 1f)
                SharedRenderUtils.drawAnimatedCaption(
                    canvas = canvas,
                    width = width,
                    height = height,
                    captionText = activePhrase.text,
                    localProgress = phraseProg,
                    captionStyle = request.captionStyle,
                    captionColorTheme = request.captionColorTheme,
                    captionPosition = request.captionPosition,
                    captionSizeScale = request.captionSizeScale,
                    typeface = typeface
                )
            }
        }
        return cursor
    }

    private fun flushPending(
        muxer: MediaMuxer,
        pending: MutableList<PendingClipSample>,
        videoTrack: Int,
        audioTrack: Int
    ) {
        for (sample in pending) {
            val track = if (sample.isVideo) videoTrack else audioTrack
            if (track >= 0) muxer.writeSampleData(track, sample.data, sample.info)
        }
        pending.clear()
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
}
