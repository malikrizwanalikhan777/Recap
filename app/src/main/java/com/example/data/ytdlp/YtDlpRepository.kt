package com.example.data.ytdlp

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import com.example.data.local.StudioPreferences
import com.example.domain.model.FetchedVideoPart
import com.example.domain.model.RenderQuality
import com.example.domain.model.TranscriptCue
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class YtDlpRepository(
    private val context: Context,
    private val preferences: StudioPreferences
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val updateMutex = Mutex()
    private val httpClient = OkHttpClient.Builder()
        .cookieJar(YouTubeSessionCookieJar())
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val innerTubeHelper = FastInnerTubeHelper(httpClient)

    private data class CachedVideoEntry(
        val part: FetchedVideoPart,
        val rawJson: JsonObject?,
        val directStreams: FastDirectStreams? = null,
        val timestampMs: Long
    )

    private val sessionCache = ConcurrentHashMap<String, CachedVideoEntry>()

    @Volatile
    private var ytDlpInitialized = false

    suspend fun ensureInitialized() = withContext(Dispatchers.IO) {
        if (!ytDlpInitialized) {
            YoutubeDL.getInstance().init(context)
            FFmpeg.getInstance().init(context)
            ytDlpInitialized = true
        }
    }

    suspend fun updateYtDlpNow(): Result<String> = withContext(Dispatchers.IO) {
        updateMutex.withLock {
            runCatching {
                if (!ytDlpInitialized) {
                    YoutubeDL.getInstance().init(context)
                    FFmpeg.getInstance().init(context)
                    ytDlpInitialized = true
                }
                val status = runCatching {
                    YoutubeDL.getInstance().updateYoutubeDL(
                        context,
                        YoutubeDL.UpdateChannel.NIGHTLY
                    )
                }.getOrElse {
                    YoutubeDL.getInstance().updateYoutubeDL(
                        context,
                        YoutubeDL.UpdateChannel.STABLE
                    )
                }
                val version = YoutubeDL.getInstance().version(context)
                    ?.takeIf { it.isNotBlank() }
                    ?: "Ready"
                val cleanVer = if (version == "Ready") "Ready" else "v$version"
                preferences.saveYtDlpVersion(cleanVer)
                MediaEngineTelemetry.reportPrimary("Media Engine • $cleanVer")
                "Media Engine $cleanVer (${status?.name ?: "OK"})"
            }
        }
    }

    data class ClipSliceFile(
        val file: File,
        val sliceStartSec: Double
    )

    suspend fun fetchVideoPart(
        url: String,
        partNumber: Int,
        prefer360pPreview: Boolean = false,
        bypassCache: Boolean = false,
        onProgress: (Int, String) -> Unit = { _, _ -> }
    ): Result<FetchedVideoPart> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = url.trim()
            require(cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) {
                "Please enter a valid YouTube link for Part $partNumber."
            }

            val videoIdHint = FastInnerTubeHelper.extractVideoIdFromUrl(cleanUrl)
            val cacheKey = "${videoIdHint}_${if (prefer360pPreview) 360 else 720}"
            if (!bypassCache) {
                val cached = sessionCache[cacheKey]
                if (cached != null && (System.currentTimeMillis() - cached.timestampMs) < CACHE_TTL_MS) {
                    val stillValid = innerTubeHelper.isStreamUrlAccessible(
                        cached.part.preview720pUrl,
                        StreamPlaybackHelper.headersForUrl(cached.part.preview720pUrl),
                        isManifest = cached.part.preview720pUrl.contains(".m3u8", ignoreCase = true)
                    )
                    if (stillValid) {
                        onProgress(100, "Loaded from fast cache!")
                        return@runCatching cached.part.copy(partNumber = partNumber)
                    } else {
                        sessionCache.remove(cacheKey)
                    }
                }
            } else {
                sessionCache.remove(cacheKey)
            }

            // Tier 1 (Fast ~1s): Direct cloud stream lookup — avoids slow Python startup on normal videos
            onProgress(12, "Connecting to fast stream...")
            val fastAttempt = runCatching {
                innerTubeHelper.fetchVideoPartFastPrimary(
                    originalUrl = cleanUrl,
                    partNumber = partNumber,
                    prefer360pPreview = prefer360pPreview,
                    onProgress = onProgress
                )
            }
            if (fastAttempt.isSuccess) {
                val bundle = fastAttempt.getOrThrow()
                sessionCache[cacheKey] = CachedVideoEntry(
                    part = bundle.part,
                    rawJson = null,
                    directStreams = bundle.directStreams,
                    timestampMs = System.currentTimeMillis()
                )
                onProgress(100, "Video & captions ready!")
                return@runCatching bundle.part
            }

            // Tier 2 (Backup): Full local extractor for restricted / signature-protected videos
            onProgress(35, "Preparing backup media engine...")
            ensureInitialized()

            onProgress(48, "Fetching Part $partNumber video info...")
            val obj = fetchMetadataJsonWithClientFallback(cleanUrl, prefer360p = prefer360pPreview)
            val verLabel = runCatching { YoutubeDL.getInstance().version(context) }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let { "v$it" }
                ?: "Ready"
            MediaEngineTelemetry.reportFallback("Backup Engine", verLabel)

            val videoId = obj["id"]?.jsonPrimitive?.contentOrNull ?: videoIdHint.ifBlank { UUID.randomUUID().toString() }
            val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: "YouTube Video Part $partNumber"
            val uploader = obj["uploader"]?.jsonPrimitive?.contentOrNull
                ?: obj["channel"]?.jsonPrimitive?.contentOrNull
                ?: "Creator"
            val durationSec = obj["duration"]?.jsonPrimitive?.doubleOrNull ?: 60.0
            val thumbnailUrl = obj["thumbnail"]?.jsonPrimitive?.contentOrNull
                ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
            val maxPreviewHeight = if (prefer360pPreview) 360 else 480

            onProgress(68, "Verifying playable preview stream...")
            val previewStreamUrl = extractPlayablePreviewUrl(obj, maxPreviewHeight)
                ?: throw IllegalStateException("No playable preview stream found for Part $partNumber.")

            onProgress(82, "Downloading timestamped captions...")
            var cues = extractSubtitlesFromJson(obj)
            val hasDeclaredSubs = (obj["subtitles"] as? JsonObject)?.isNotEmpty() == true ||
                (obj["automatic_captions"] as? JsonObject)?.isNotEmpty() == true

            // Only run subtitle extraction if JSON actually declared subtitle tracks
            if (cues.isEmpty() && hasDeclaredSubs) {
                onProgress(90, "Fetching fallback auto-captions...")
                val subDir = File(context.cacheDir, "subs_${videoId}_${System.currentTimeMillis()}").apply {
                    mkdirs()
                }
                cues = try {
                    val subRequest = YoutubeDLRequest(cleanUrl).apply {
                        addOption("--skip-download")
                        addOption("--no-playlist")
                        addOption("--no-warnings")
                        addOption("--no-update")
                        addOption("--socket-timeout", "10")
                        addOption("--extractor-args", "youtube:player_client=android,ios")
                        addOption("--write-sub")
                        addOption("--write-auto-sub")
                        addOption("--sub-langs", "en.*,en,hi.*,ur.*,es.*,ar.*,fr.*,auto")
                        addOption("--sub-format", "vtt/srt/best")
                        addOption("-o", "${subDir.absolutePath}/sub.%(ext)s")
                    }
                    runCatching { YoutubeDL.getInstance().execute(subRequest, null, null) }
                    val subFile = subDir.listFiles()
                        ?.sortedByDescending { it.length() }
                        ?.firstOrNull { it.extension.lowercase() in setOf("vtt", "srt") }
                    if (subFile != null) {
                        FastInnerTubeHelper.parseVttOrSrtText(subFile.readText())
                    } else {
                        emptyList()
                    }
                } finally {
                    subDir.deleteRecursively()
                }
            }

            val summaryText = if (cues.isNotEmpty()) {
                cues.joinToString("\n") { cue ->
                    "[${formatSec(cue.startSec)}] ${cue.text}"
                }
            } else {
                ""
            }

            val resultPart = FetchedVideoPart(
                partNumber = partNumber,
                originalUrl = cleanUrl,
                videoId = videoId,
                title = title,
                uploader = uploader,
                durationSeconds = durationSec,
                thumbnailUrl = thumbnailUrl,
                preview720pUrl = previewStreamUrl,
                transcriptCues = cues,
                transcriptSummaryText = summaryText,
                hasSubtitles = cues.isNotEmpty()
            )
            sessionCache[cacheKey] = CachedVideoEntry(
                part = resultPart,
                rawJson = obj,
                directStreams = null,
                timestampMs = System.currentTimeMillis()
            )
            onProgress(100, "Video & captions ready!")
            resultPart
        }
    }

    suspend fun searchYouTubeUrls(
        query: String,
        maxResults: Int = 8
    ): Result<List<Pair<String, String>>> = extractChannelOrSearchVideos(query, maxResults)

    suspend fun extractChannelOrSearchVideos(
        channelOrQuery: String,
        maxResults: Int = 12
    ): Result<List<Pair<String, String>>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanInput = channelOrQuery.trim()
            require(cleanInput.isNotBlank()) { "Target channel URL or search keyword cannot be empty." }
            val count = maxResults.coerceIn(1, 20)

            ensureInitialized()
            val isUrl = cleanInput.startsWith("http://") || cleanInput.startsWith("https://")
            val targetArg = if (isUrl) {
                if ((cleanInput.contains("youtube.com/@") || cleanInput.contains("youtube.com/channel/") || cleanInput.contains("youtube.com/c/")) &&
                    !cleanInput.contains("/videos") && !cleanInput.contains("/shorts") && !cleanInput.contains("/streams") && !cleanInput.contains("list=")
                ) {
                    cleanInput.trimEnd('/') + "/videos"
                } else {
                    cleanInput
                }
            } else {
                "ytsearch$count:$cleanInput"
            }

            val req = YoutubeDLRequest(targetArg).apply {
                addOption("--flat-playlist")
                addOption("--playlist-end", count.toString())
                addOption("--dump-single-json")
                addOption("--no-warnings")
                addOption("--no-update")
                addOption("--socket-timeout", "12")
            }
            val resp = YoutubeDL.getInstance().execute(req, null, null)
            val jsonLine = resp.out.trim().lines().lastOrNull { it.trim().startsWith("{") }
                ?: throw IllegalStateException("No videos found for \"$cleanInput\".")
            val root = json.parseToJsonElement(jsonLine).jsonObject
            val entries = root["entries"]?.jsonArray
            if (entries != null && entries.isNotEmpty()) {
                entries.mapNotNull { el ->
                    val obj = el.jsonObject
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val rawUrl = obj["webpage_url"]?.jsonPrimitive?.contentOrNull
                        ?: obj["url"]?.jsonPrimitive?.contentOrNull
                    val resolvedUrl = when {
                        rawUrl != null && rawUrl.startsWith("http") -> rawUrl
                        id.isNotBlank() && !id.startsWith("UC") -> "https://www.youtube.com/watch?v=$id"
                        else -> null
                    }
                    if (id.isNotBlank() && resolvedUrl != null) id to resolvedUrl else null
                }.distinctBy { it.first }
            } else {
                val singleId = root["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val singleUrl = root["webpage_url"]?.jsonPrimitive?.contentOrNull ?: cleanInput
                if (singleId.isNotBlank()) listOf(singleId to singleUrl) else emptyList()
            }
        }
    }

    private suspend fun fetchMetadataJsonWithClientFallback(
        url: String,
        prefer360p: Boolean = false
    ): JsonObject {
        val clients = listOf(
            "youtube:player_client=android,ios",
            "youtube:player_client=tv,mweb",
            "youtube:player_client=android_vr,web_embedded"
        )
        val formatSelector = if (prefer360p) {
            "18/best[height<=360][ext=mp4][acodec!=none][vcodec!=none]/best[height<=480][ext=mp4][acodec!=none]/best[ext=mp4]/best"
        } else {
            "18/best[height<=480][ext=mp4][acodec!=none][vcodec!=none]/best[height<=720][ext=mp4][acodec!=none][vcodec!=none]/best[ext=mp4]/best"
        }
        var lastErr: Throwable? = null
        for ((idx, clientArg) in clients.withIndex()) {
            try {
                val infoRequest = YoutubeDLRequest(url).apply {
                    addOption("--dump-single-json")
                    addOption("--no-playlist")
                    addOption("--no-warnings")
                    addOption("--no-update")
                    addOption("--socket-timeout", "10")
                    addOption("--extractor-args", clientArg)
                    if (idx > 0) addOption("--rm-cache-dir")
                    addOption("-f", formatSelector)
                }
                val infoResponse = YoutubeDL.getInstance().execute(infoRequest, null, null)
                val rawJson = infoResponse.out.trim()
                val jsonLine = rawJson.lines().lastOrNull { it.trim().startsWith("{") }
                    ?: throw IllegalStateException("Could not parse video metadata.")
                return json.parseToJsonElement(jsonLine).jsonObject
            } catch (e: Throwable) {
                lastErr = e
            }
        }
        throw lastErr ?: IllegalStateException("Failed to fetch video metadata.")
    }

    /**
     * Fast clip-range downloader:
     * - Videos <= 4 min: full fast download via yt-dlp Turbo (`--concurrent-fragments 4`)
     * - Long videos (> 4 min):
     *   1) Try HTTP-range slice via Android MediaExtractor + MediaMuxer on cached/resolved direct H.264/AAC URLs (~2-4s)
     *   2) Primary fallback: yt-dlp `--download-sections --concurrent-fragments 4`
     */
    suspend fun downloadVideoClipSlice(
        part: FetchedVideoPart,
        clipIndex: Int,
        startSec: Double,
        endSec: Double,
        outputDir: File,
        quality: RenderQuality,
        onProgress: (Float) -> Unit
    ): Result<ClipSliceFile> = withContext(Dispatchers.IO) {
        runCatching {
            ensureInitialized()
            outputDir.mkdirs()

            if (part.durationSeconds <= 240.0) {
                val fullFile = downloadVideoForProcessing(part, outputDir, quality, onProgress).getOrThrow()
                return@runCatching ClipSliceFile(file = fullFile, sliceStartSec = 0.0)
            }

            val maxHeight = when (quality) {
                RenderQuality.Q_360P -> 480
                RenderQuality.Q_720P -> 720
                RenderQuality.Q_1080P -> 1080
            }
            val safeStartSec = (startSec - 1.5).coerceAtLeast(0.0)
            val safeEndSec = (endSec + 1.5).coerceAtMost(part.durationSeconds.coerceAtLeast(startSec + 10.0))
            val sectionTarget = File(outputDir, "slice_${clipIndex}_${part.videoId}.mp4")
            if (sectionTarget.exists() && sectionTarget.length() > 40_000L) {
                return@runCatching ClipSliceFile(file = sectionTarget, sliceStartSec = safeStartSec)
            }

            // Tier 1: Fast HTTP-range slice via MediaExtractor + MediaMuxer using cached yt-dlp URLs or InnerTube direct streams
            val cachedStreams = extractDirectStreamsFromCache(part, maxHeight)
                ?: runCatching { innerTubeHelper.resolveDirectStreams(part.originalUrl, maxHeight) }.getOrNull()
            if (cachedStreams != null) {
                val fastSlice = runCatching {
                    sliceRemoteStreamsWithMediaMuxer(
                        streams = cachedStreams,
                        startSec = safeStartSec,
                        endSec = safeEndSec,
                        outputFile = sectionTarget,
                        onProgress = onProgress
                    )
                }
                if (fastSlice.isSuccess) {
                    return@runCatching ClipSliceFile(file = fastSlice.getOrThrow(), sliceStartSec = safeStartSec)
                }
                Log.w(TAG, "Fast HTTP range slice skipped (${fastSlice.exceptionOrNull()?.message}); using yt-dlp --download-sections")
            }

            // Tier 2: yt-dlp --download-sections with concurrent fragments
            val rangeSpec = "*${formatSectionTime(safeStartSec)}-${formatSectionTime(safeEndSec)}"
            val attempts = listOf(
                "youtube:player_client=android,ios" to "best[height<=${maxHeight}][ext=mp4][acodec!=none][vcodec!=none]/bestvideo[height<=${maxHeight}][ext=mp4]+bestaudio[ext=m4a]/best[height<=${maxHeight}][ext=mp4]/18/best",
                "youtube:player_client=tv,mweb" to "best[height<=${maxHeight}][ext=mp4]/18/best"
            )
            for ((idx, pair) in attempts.withIndex()) {
                val (clientArg, fmtSpec) = pair
                runCatching { sectionTarget.delete() }
                val res = runCatching {
                    val req = YoutubeDLRequest(part.originalUrl).apply {
                        addOption("--no-playlist")
                        addOption("--no-warnings")
                        addOption("--no-update")
                        addOption("--socket-timeout", "15")
                        addOption("--concurrent-fragments", "4")
                        addOption("--extractor-args", clientArg)
                        addOption("--download-sections", rangeSpec)
                        addOption("--force-keyframes-at-cuts")
                        addOption("-f", fmtSpec)
                        addOption("--merge-output-format", "mp4")
                        addOption("-o", sectionTarget.absolutePath)
                    }
                    YoutubeDL.getInstance().execute(req, "slice_${part.videoId}_${clipIndex}_$idx") { p, _, _ ->
                        onProgress(p.coerceIn(0f, 100f))
                    }
                    val actual = if (sectionTarget.exists() && sectionTarget.length() > 40_000L) {
                        sectionTarget
                    } else {
                        outputDir.listFiles()?.firstOrNull {
                            it.name.startsWith("slice_${clipIndex}_") && it.length() > 40_000L
                        }
                    }
                    actual ?: throw IllegalStateException("Empty slice")
                }
                if (res.isSuccess) {
                    return@runCatching ClipSliceFile(file = res.getOrThrow(), sliceStartSec = safeStartSec)
                }
            }

            // Tier 3: Download full file once (reused for remaining clips)
            val fullFile = downloadVideoForProcessing(part, outputDir, quality, onProgress).getOrThrow()
            ClipSliceFile(file = fullFile, sliceStartSec = 0.0)
        }
    }

    private fun extractDirectStreamsFromCache(part: FetchedVideoPart, maxHeight: Int): FastDirectStreams? {
        val entry = sessionCache.values.firstOrNull { it.part.videoId == part.videoId }
        if (entry?.directStreams != null) {
            return entry.directStreams
        }
        val rawObj = entry?.rawJson ?: return null
        val formats = rawObj["formats"]?.jsonArray?.mapNotNull { it as? JsonObject }.orEmpty()
        val topHeaders = extractHeadersMap(rawObj["http_headers"] as? JsonObject)

        val progressiveFmt = formats.filter { fmt ->
            val vc = fmt["vcodec"]?.jsonPrimitive?.contentOrNull ?: "none"
            val ac = fmt["acodec"]?.jsonPrimitive?.contentOrNull ?: "none"
            val u = fmt["url"]?.jsonPrimitive?.contentOrNull
            vc != "none" && ac != "none" && !u.isNullOrBlank() && u.startsWith("http")
        }.filter { (it["height"]?.jsonPrimitive?.intOrNull ?: 0) in 144..maxHeight }
            .maxByOrNull { it["height"]?.jsonPrimitive?.intOrNull ?: 0 }

        val adapVideoFmt = formats.filter { fmt ->
            val vc = fmt["vcodec"]?.jsonPrimitive?.contentOrNull ?: "none"
            val ac = fmt["acodec"]?.jsonPrimitive?.contentOrNull ?: "none"
            val ext = fmt["ext"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val u = fmt["url"]?.jsonPrimitive?.contentOrNull
            vc != "none" && ac == "none" && ext == "mp4" && !u.isNullOrBlank() && u.startsWith("http")
        }.filter { (it["height"]?.jsonPrimitive?.intOrNull ?: 0) in 240..maxHeight }
            .maxByOrNull { it["height"]?.jsonPrimitive?.intOrNull ?: 0 }

        val adapAudioFmt = formats.filter { fmt ->
            val vc = fmt["vcodec"]?.jsonPrimitive?.contentOrNull ?: "none"
            val ac = fmt["acodec"]?.jsonPrimitive?.contentOrNull ?: "none"
            val ext = fmt["ext"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val u = fmt["url"]?.jsonPrimitive?.contentOrNull
            vc == "none" && ac != "none" && ext == "m4a" && !u.isNullOrBlank() && u.startsWith("http")
        }.minByOrNull { it["abr"]?.jsonPrimitive?.doubleOrNull ?: Double.MAX_VALUE }

        val progUrl = progressiveFmt?.get("url")?.jsonPrimitive?.contentOrNull ?: part.preview720pUrl.takeIf { it.startsWith("http") }
        val adapUrl = adapVideoFmt?.get("url")?.jsonPrimitive?.contentOrNull
        val audUrl = adapAudioFmt?.get("url")?.jsonPrimitive?.contentOrNull
        if (progUrl == null && adapUrl == null) return null

        progressiveFmt?.let { registerFormatHeaders(progUrl, it, topHeaders) }
        adapVideoFmt?.let { registerFormatHeaders(adapUrl, it, topHeaders) }
        adapAudioFmt?.let { registerFormatHeaders(audUrl, it, topHeaders) }

        return FastDirectStreams(
            engineName = "Turbo Stream",
            progressiveVideoUrl = progUrl,
            adaptiveMp4VideoUrl = adapUrl,
            compactM4aAudioUrl = audUrl ?: progUrl
        )
    }

    /**
     * Zero-Python HTTP Range Clip Slicer: opens direct H.264/AAC MP4 stream(s)
     * in Android MediaExtractor with exact registered headers, seeks directly to [startSec],
     * and copies [startSec..endSec] compressed samples into a local MP4 via MediaMuxer (~2-4s).
     */
    private fun sliceRemoteStreamsWithMediaMuxer(
        streams: FastDirectStreams,
        startSec: Double,
        endSec: Double,
        outputFile: File,
        onProgress: (Float) -> Unit
    ): File {
        val startUs = (startSec * 1_000_000.0).toLong().coerceAtLeast(0L)
        val endUs = (endSec * 1_000_000.0).toLong().coerceAtLeast(startUs + 5_000_000L)

        val videoUrl = streams.adaptiveMp4VideoUrl ?: streams.progressiveVideoUrl
            ?: throw IllegalStateException("No MP4 video stream URL")
        val videoHeaders = StreamPlaybackHelper.headersForUrl(videoUrl)
        val useSplitAudio = streams.adaptiveMp4VideoUrl != null && !streams.compactM4aAudioUrl.isNullOrBlank()

        val videoExt = MediaExtractor()
        var audioExt: MediaExtractor? = null
        var muxer: MediaMuxer? = null
        try {
            videoExt.setDataSource(videoUrl, videoHeaders)
            var srcVideoTrack = -1
            var srcAudioTrackInVideo = -1
            for (i in 0 until videoExt.trackCount) {
                val fmt = videoExt.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/") && srcVideoTrack == -1) srcVideoTrack = i
                if (!useSplitAudio && mime.startsWith("audio/") && srcAudioTrackInVideo == -1) srcAudioTrackInVideo = i
            }
            if (srcVideoTrack == -1) throw IllegalStateException("No video track in remote stream")

            var audioFormat: MediaFormat? = null
            var srcAudioTrack = -1
            if (useSplitAudio) {
                val aUrl = streams.compactM4aAudioUrl!!
                val aHeaders = StreamPlaybackHelper.headersForUrl(aUrl)
                val aExt = MediaExtractor()
                aExt.setDataSource(aUrl, aHeaders)
                for (i in 0 until aExt.trackCount) {
                    val fmt = aExt.getTrackFormat(i)
                    if (fmt.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")) {
                        srcAudioTrack = i
                        audioFormat = fmt
                        break
                    }
                }
                if (srcAudioTrack != -1) {
                    audioExt = aExt
                } else {
                    aExt.release()
                }
            } else if (srcAudioTrackInVideo != -1) {
                audioFormat = videoExt.getTrackFormat(srcAudioTrackInVideo)
            }

            runCatching { outputFile.delete() }
            val m = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = m
            val dstVideoTrack = m.addTrack(videoExt.getTrackFormat(srcVideoTrack))
            val dstAudioTrack = if (audioFormat != null) m.addTrack(audioFormat) else -1
            m.start()

            val buffer = java.nio.ByteBuffer.allocateDirect(1024 * 1024)
            val info = MediaCodec.BufferInfo()
            val spanUs = (endUs - startUs).coerceAtLeast(1L)

            videoExt.selectTrack(srcVideoTrack)
            if (!useSplitAudio && srcAudioTrackInVideo != -1) {
                videoExt.selectTrack(srcAudioTrackInVideo)
            }
            videoExt.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            var basePtsUs = -1L

            while (true) {
                val trackIdx = videoExt.sampleTrackIndex
                if (trackIdx < 0) break
                val pts = videoExt.sampleTime
                if (pts > endUs) break
                val size = videoExt.readSampleData(buffer, 0)
                if (size < 0) break
                if (basePtsUs < 0L) basePtsUs = pts
                info.offset = 0
                info.size = size
                info.presentationTimeUs = (pts - basePtsUs).coerceAtLeast(0L)
                info.flags = videoExt.sampleFlags
                val outTrack = if (trackIdx == srcVideoTrack) dstVideoTrack else dstAudioTrack
                if (outTrack >= 0) {
                    m.writeSampleData(outTrack, buffer, info)
                }
                val pct = (((pts - startUs).toFloat() / spanUs.toFloat()) * (if (audioExt != null) 70f else 100f))
                    .coerceIn(0f, 100f)
                onProgress(pct)
                videoExt.advance()
            }

            if (audioExt != null && dstAudioTrack >= 0 && srcAudioTrack >= 0) {
                audioExt.selectTrack(srcAudioTrack)
                audioExt.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                val audioBaseUs = if (basePtsUs >= 0L) basePtsUs else startUs
                while (true) {
                    val pts = audioExt.sampleTime
                    if (pts < 0L || pts > endUs) break
                    val size = audioExt.readSampleData(buffer, 0)
                    if (size < 0) break
                    info.offset = 0
                    info.size = size
                    info.presentationTimeUs = (pts - audioBaseUs).coerceAtLeast(0L)
                    info.flags = audioExt.sampleFlags
                    m.writeSampleData(dstAudioTrack, buffer, info)
                    val pct = 70f + (((pts - startUs).toFloat() / spanUs.toFloat()) * 30f).coerceIn(0f, 30f)
                    onProgress(pct.coerceIn(0f, 100f))
                    audioExt.advance()
                }
            }

            onProgress(100f)
            require(outputFile.exists() && outputFile.length() > 40_000L) {
                "MediaMuxer clip slice empty"
            }
            return outputFile
        } finally {
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { videoExt.release() }
            runCatching { audioExt?.release() }
        }
    }

    private fun formatSectionTime(sec: Double): String {
        val total = sec.coerceAtLeast(0.0)
        val hrs = (total / 3600).toInt()
        val mins = ((total % 3600) / 60).toInt()
        val rem = total % 60.0
        return "%02d:%02d:%05.2f".format(java.util.Locale.US, hrs, mins, rem)
    }

    suspend fun resolveVisualStreamCandidates(
        part: FetchedVideoPart,
        quality: RenderQuality
    ): List<String> = withContext(Dispatchers.IO) {
        val maxHeight = when (quality) {
            RenderQuality.Q_360P -> 480
            RenderQuality.Q_720P -> 720
            RenderQuality.Q_1080P -> 1080
        }
        val cached = extractDirectStreamsFromCache(part, maxHeight)
            ?: runCatching { innerTubeHelper.resolveDirectStreams(part.originalUrl, maxHeight) }.getOrNull()

        listOfNotNull(
            cached?.adaptiveMp4VideoUrl,
            cached?.progressiveVideoUrl,
            part.preview720pUrl
        )
            .map { it.trim() }
            .filter { it.startsWith("http") && !it.contains(".m3u8", ignoreCase = true) }
            .distinct()
    }

    suspend fun downloadVideoForProcessing(
        part: FetchedVideoPart,
        outputDir: File,
        quality: RenderQuality,
        onProgress: (Float) -> Unit,
        allowAdaptiveVideoOnly: Boolean = false
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            outputDir.mkdirs()
            val maxHeight = when (quality) {
                RenderQuality.Q_360P -> 480
                RenderQuality.Q_720P -> 720
                RenderQuality.Q_1080P -> 1080
            }
            val targetPath = File(outputDir, "part_${part.partNumber}_${part.videoId}.mp4")
            if (targetPath.exists() && targetPath.length() > 50_000L) {
                return@runCatching targetPath
            }

            // Fast path: direct OkHttp download for <=720p progressive MP4 or video-only adaptive MP4 (for screenshots)
            val cachedStreams = extractDirectStreamsFromCache(part, maxHeight)
            val directCandidate = when {
                allowAdaptiveVideoOnly -> cachedStreams?.adaptiveMp4VideoUrl
                    ?: cachedStreams?.progressiveVideoUrl
                    ?: part.preview720pUrl.takeIf { it.startsWith("http") && !it.contains(".m3u8", ignoreCase = true) }
                quality != RenderQuality.Q_1080P -> cachedStreams?.progressiveVideoUrl
                    ?: part.preview720pUrl.takeIf { it.startsWith("http") && !it.contains(".m3u8", ignoreCase = true) }
                else -> null
            }

            if (!directCandidate.isNullOrBlank() && !directCandidate.contains(".m3u8", ignoreCase = true)) {
                val directPre = downloadStreamDirect(directCandidate, targetPath, onProgress)
                if (directPre.isSuccess) {
                    return@runCatching directPre.getOrThrow()
                }
                runCatching { targetPath.delete() }
            }

            // Secondary fast path: Fresh direct stream via OkHttp (avoids Python startup delay)
            val freshDirect = runCatching {
                innerTubeHelper.resolveDirectStreams(part.originalUrl, maxHeight)
            }.getOrNull()
            val freshCandidate = when {
                allowAdaptiveVideoOnly -> freshDirect?.adaptiveMp4VideoUrl ?: freshDirect?.progressiveVideoUrl
                quality != RenderQuality.Q_1080P -> freshDirect?.progressiveVideoUrl
                else -> null
            }
            if (!freshCandidate.isNullOrBlank() && !freshCandidate.contains(".m3u8", ignoreCase = true)) {
                val fastDl = downloadStreamDirect(freshCandidate, targetPath, onProgress)
                if (fastDl.isSuccess) {
                    MediaEngineTelemetry.reportPrimary("Turbo Stream")
                    return@runCatching fastDl.getOrThrow()
                }
                runCatching { targetPath.delete() }
            }

            // Full extractor fallback (supports 1080p DASH merge or protected streams)
            ensureInitialized()
            val attempts = listOf(
                "youtube:player_client=android,ios" to "best[height<=${maxHeight}][ext=mp4][acodec!=none][vcodec!=none]/bestvideo[height<=${maxHeight}][ext=mp4]+bestaudio[ext=m4a]/best[height<=${maxHeight}][ext=mp4]/18/best",
                "youtube:player_client=tv,mweb" to "best[height<=720][ext=mp4]/18/best",
                "youtube:player_client=android_vr,web_embedded" to "best[height<=720]/18/best"
            )

            for ((idx, pair) in attempts.withIndex()) {
                val (clientArg, formatSpec) = pair
                runCatching { targetPath.delete() }
                val res = runCatching {
                    val request = YoutubeDLRequest(part.originalUrl).apply {
                        addOption("--no-playlist")
                        addOption("--no-warnings")
                        addOption("--no-update")
                        addOption("--socket-timeout", "12")
                        addOption("--concurrent-fragments", "4")
                        addOption("--extractor-args", clientArg)
                        if (idx > 0) addOption("--rm-cache-dir")
                        addOption("-f", formatSpec)
                        addOption("--merge-output-format", "mp4")
                        addOption("-o", targetPath.absolutePath)
                    }
                    YoutubeDL.getInstance().execute(request, "dl_${part.videoId}_$idx") { progress, _, _ ->
                        onProgress(progress.coerceIn(0f, 100f))
                    }
                    val actualFile = if (targetPath.exists() && targetPath.length() > 50_000L) {
                        targetPath
                    } else {
                        outputDir.listFiles()?.firstOrNull {
                            it.name.startsWith("part_${part.partNumber}_") && it.length() > 50_000L
                        }
                    }
                    actualFile ?: throw IllegalStateException("Empty output file")
                }
                if (res.isSuccess) {
                    return@runCatching res.getOrThrow()
                }
            }

            throw IllegalStateException("Unable to fetch video stream right now. Please check your internet connection and retry.")
        }
    }

    private fun downloadStreamDirect(
        streamUrl: String,
        targetFile: File,
        onProgress: (Float) -> Unit,
        minValidBytes: Long = 50_000L
    ): Result<File> = runCatching {
        val headers = StreamPlaybackHelper.headersForUrl(streamUrl)
        val reqBuilder = Request.Builder().url(streamUrl)
        for ((k, v) in headers) {
            if (k.isNotBlank() && v.isNotBlank()) {
                reqBuilder.header(k, v)
            }
        }
        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Direct stream HTTP ${resp.code}")
            }
            val body = resp.body ?: throw IllegalStateException("Empty stream body")
            val totalBytes = body.contentLength().coerceAtLeast(1L)
            var downloaded = 0L
            body.byteStream().use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (totalBytes > 1L) {
                            onProgress(((downloaded * 100f) / totalBytes).coerceIn(0f, 100f))
                        }
                    }
                }
            }
            require(targetFile.exists() && targetFile.length() > minValidBytes) {
                "Direct downloaded stream file too small."
            }
            targetFile
        }
    }

    suspend fun downloadCompactAudio(
        part: FetchedVideoPart,
        outputDir: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            outputDir.mkdirs()

            // Fast path: Direct M4A audio stream via OkHttp (~1-2s, no Python startup)
            val cachedAudioUrl = extractDirectStreamsFromCache(part, 480)?.compactM4aAudioUrl
            val fastAudioUrl = cachedAudioUrl ?: runCatching {
                innerTubeHelper.resolveDirectStreams(part.originalUrl, 480)?.compactM4aAudioUrl
            }.getOrNull()
            if (!fastAudioUrl.isNullOrBlank()) {
                val fastFile = File(outputDir, "audio_${part.partNumber}_${part.videoId}.m4a")
                val dl = downloadStreamDirect(fastAudioUrl, fastFile, onProgress = {}, minValidBytes = 4_000L)
                if (dl.isSuccess) {
                    return@runCatching dl.getOrThrow()
                }
                runCatching { fastFile.delete() }
            }

            // Backup audio extractor
            ensureInitialized()
            val outTemplate = File(outputDir, "audio_${part.partNumber}_${part.videoId}.%(ext)s")
            val clients = listOf(
                "youtube:player_client=android,ios",
                "youtube:player_client=tv,mweb"
            )
            var lastError: Throwable? = null
            for (clientArg in clients) {
                val attempt = runCatching {
                    val request = YoutubeDLRequest(part.originalUrl).apply {
                        addOption("--no-playlist")
                        addOption("--no-warnings")
                        addOption("--no-update")
                        addOption("--socket-timeout", "10")
                        addOption("--extractor-args", clientArg)
                        addOption("-f", "worstaudio[ext=m4a]/worstaudio/18")
                        addOption("-o", outTemplate.absolutePath)
                    }
                    YoutubeDL.getInstance().execute(request, null, null)
                    outputDir.listFiles()
                        ?.firstOrNull { it.name.startsWith("audio_${part.partNumber}_${part.videoId}") && it.length() > 0 }
                        ?: throw IllegalStateException("Audio download failed for transcription.")
                }
                if (attempt.isSuccess) return@runCatching attempt.getOrThrow()
                lastError = attempt.exceptionOrNull()
            }

            throw lastError ?: IllegalStateException("Audio download failed.")
        }
    }

    private fun extractPlayablePreviewUrl(obj: JsonObject, maxHeight: Int = 720): String? {
        val topHeaders = extractHeadersMap(obj["http_headers"] as? JsonObject)
        val formats = obj["formats"]?.jsonArray?.mapNotNull { it as? JsonObject }.orEmpty()

        val progressive = formats.filter { fmt ->
            val vcodec = fmt["vcodec"]?.jsonPrimitive?.contentOrNull ?: "none"
            val acodec = fmt["acodec"]?.jsonPrimitive?.contentOrNull ?: "none"
            val url = fmt["url"]?.jsonPrimitive?.contentOrNull
            vcodec != "none" && acodec != "none" && !url.isNullOrBlank() && url.startsWith("http")
        }.sortedWith(
            compareBy<JsonObject>(
                { if ((it["ext"]?.jsonPrimitive?.contentOrNull ?: "").equals("mp4", ignoreCase = true)) 0 else 1 },
                {
                    val h = it["height"]?.jsonPrimitive?.intOrNull ?: 0
                    if (h in 144..maxHeight) -h else 100_000 + h
                }
            )
        )

        for (fmt in progressive) {
            val u = fmt["url"]?.jsonPrimitive?.contentOrNull ?: continue
            registerFormatHeaders(u, fmt, topHeaders)
            val isManifest = u.contains(".m3u8", ignoreCase = true)
            if (innerTubeHelper.isStreamUrlAccessible(u, StreamPlaybackHelper.headersForUrl(u), isManifest = isManifest)) {
                return u
            }
        }

        val topUrl = obj["url"]?.jsonPrimitive?.contentOrNull
        if (!topUrl.isNullOrBlank() && topUrl.startsWith("http")) {
            if (topHeaders.isNotEmpty()) {
                StreamPlaybackHelper.registerStreamHeaders(topUrl, topHeaders)
            }
            if (innerTubeHelper.isStreamUrlAccessible(topUrl, StreamPlaybackHelper.headersForUrl(topUrl), isManifest = topUrl.contains(".m3u8", ignoreCase = true))) {
                return topUrl
            }
        }

        // Last resort before InnerTube backup: return highest progressive candidate even if HEAD/Range probe was blocked
        val fallbackProg = progressive.firstOrNull()?.get("url")?.jsonPrimitive?.contentOrNull
        if (!fallbackProg.isNullOrBlank()) {
            return fallbackProg
        }
        return topUrl
    }

    private fun registerFormatHeaders(
        url: String?,
        fmt: JsonObject,
        topHeaders: Map<String, String>
    ) {
        if (url.isNullOrBlank()) return
        val fmtHeaders = extractHeadersMap(fmt["http_headers"] as? JsonObject)
        val merged = LinkedHashMap<String, String>(topHeaders.size + fmtHeaders.size)
        merged.putAll(topHeaders)
        merged.putAll(fmtHeaders)
        if (merged.isNotEmpty()) {
            StreamPlaybackHelper.registerStreamHeaders(url, merged)
        }
    }

    private fun extractHeadersMap(obj: JsonObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for ((k, v) in obj) {
            val valStr = runCatching { v.jsonPrimitive.contentOrNull }.getOrNull()
            if (!valStr.isNullOrBlank()) {
                out[k] = valStr
            }
        }
        return out
    }

    /**
     * Single-call optimization: parses subtitle/auto-caption track URLs directly from
     * yt-dlp `--dump-single-json` output and downloads them via OkHttp (~0.2s),
     * avoiding extra Python process startups completely!
     */
    private fun extractSubtitlesFromJson(obj: JsonObject): List<TranscriptCue> {
        val preferredLangs = listOf("en", "hi", "ur", "es", "ar", "fr")
        val preferredFormats = listOf("vtt", "srv1", "ttml", "json3")

        val maps = listOfNotNull(
            obj["subtitles"] as? JsonObject,
            obj["automatic_captions"] as? JsonObject
        )

        for (capMap in maps) {
            if (capMap.isEmpty()) continue
            val candidateKeys = buildList {
                for (lang in preferredLangs) {
                    capMap.keys.filter { k ->
                        k.equals(lang, ignoreCase = true) || k.startsWith("$lang-", ignoreCase = true) || k.startsWith("${lang}_", ignoreCase = true)
                    }.forEach { add(it) }
                }
                capMap.keys.forEach { if (it !in this) add(it) }
            }

            for (langKey in candidateKeys.take(3)) {
                val trackArray = capMap[langKey]?.jsonArray?.mapNotNull { it as? JsonObject }.orEmpty()
                if (trackArray.isEmpty()) continue
                val orderedTracks = trackArray.sortedBy { tr ->
                    val ext = tr["ext"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
                    val idx = preferredFormats.indexOf(ext)
                    if (idx >= 0) idx else 99
                }
                for (tr in orderedTracks.take(2)) {
                    val subUrl = tr["url"]?.jsonPrimitive?.contentOrNull ?: continue
                    if (!subUrl.startsWith("http")) continue
                    val cues = innerTubeHelper.downloadAndParseSubtitleUrl(subUrl)
                    if (cues.isNotEmpty()) return cues
                }
            }
        }
        return emptyList()
    }

    private fun formatSec(sec: Double): String {
        val total = sec.toInt().coerceAtLeast(0)
        return "%02d:%02d".format(total / 60, total % 60)
    }

    companion object {
        private const val TAG = "YtDlpRepository"
        private const val CACHE_TTL_MS = 20L * 60_000L
    }
}
