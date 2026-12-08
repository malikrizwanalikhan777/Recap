package com.example.data.ytdlp

import android.util.Log
import com.example.domain.model.FetchedVideoPart
import com.example.domain.model.TranscriptCue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class YouTubeSessionCookieJar : CookieJar {
    private val store = ConcurrentHashMap<String, MutableList<Cookie>>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val key = rootDomain(url.host)
        val list = store.getOrPut(key) { mutableListOf() }
        synchronized(list) {
            for (c in cookies) {
                list.removeAll { it.name == c.name && it.domain == c.domain }
                list.add(c)
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val key = rootDomain(url.host)
        val saved = store[key]?.let { list ->
            synchronized(list) { list.toList() }
        }.orEmpty()
        if (key == "youtube.com") {
            val names = saved.map { it.name }.toSet()
            val defaults = buildList {
                if ("SOCS" !in names) {
                    add(
                        Cookie.Builder()
                            .domain("youtube.com")
                            .path("/")
                            .name("SOCS")
                            .value("CAI")
                            .build()
                    )
                }
                if ("CONSENT" !in names) {
                    add(
                        Cookie.Builder()
                            .domain("youtube.com")
                            .path("/")
                            .name("CONSENT")
                            .value("YES+cb.20210328-17-p0.en+FX+299")
                            .build()
                    )
                }
            }
            return saved + defaults
        }
        return saved
    }

    private fun rootDomain(host: String): String {
        val parts = host.lowercase().split(".")
        return if (parts.size >= 2) "${parts[parts.size - 2]}.${parts[parts.size - 1]}" else host
    }
}

data class FastDirectStreams(
    val engineName: String,
    val progressiveVideoUrl: String?,
    val adaptiveMp4VideoUrl: String?,
    val compactM4aAudioUrl: String?
)

/**
 * Lightweight, zero-dependency InnerTube backup client & subtitle parser.
 * Used as fast secondary fallback when yt-dlp encounters a transient failure,
 * and for instant OkHttp subtitle parsing without spawning extra Python processes.
 */
class FastInnerTubeHelper(
    baseClient: OkHttpClient
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    val httpClient: OkHttpClient = baseClient.newBuilder()
        .cookieJar(YouTubeSessionCookieJar())
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val probeClient: OkHttpClient = httpClient.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    data class FastFetchBundle(
        val part: FetchedVideoPart,
        val directStreams: FastDirectStreams
    )

    fun fetchVideoPartFastPrimary(
        originalUrl: String,
        partNumber: Int,
        prefer360pPreview: Boolean = true,
        onProgress: (Int, String) -> Unit = { _, _ -> }
    ): FastFetchBundle {
        val videoId = extractVideoIdFromUrl(originalUrl)
        require(videoId.length == 11) { "Invalid YouTube video ID" }

        var lastError: Throwable? = null
        for ((idx, profile) in INNERTUBE_CLIENTS.withIndex()) {
            try {
                onProgress(22 + idx * 10, "Connecting to fast stream...")
                val root = callInnerTubePlayer(videoId, profile)
                val status = root["playabilityStatus"]?.jsonObject
                    ?.get("status")?.jsonPrimitive?.contentOrNull.orEmpty()
                if (!status.equals("OK", ignoreCase = true)) {
                    val reason = root["playabilityStatus"]?.jsonObject
                        ?.get("reason")?.jsonPrimitive?.contentOrNull
                        ?: status.ifBlank { "UNPLAYABLE" }
                    throw IllegalStateException("${profile.label}: $reason")
                }

                val details = root["videoDetails"]?.jsonObject
                val title = details?.get("title")?.jsonPrimitive?.contentOrNull
                    ?: "YouTube Video Part $partNumber"
                val uploader = details?.get("author")?.jsonPrimitive?.contentOrNull ?: "Creator"
                val durationSec = details?.get("lengthSeconds")?.jsonPrimitive?.doubleOrNull
                    ?.coerceAtLeast(1.0) ?: 60.0
                val thumbUrl = details?.get("thumbnail")?.jsonObject
                    ?.get("thumbnails")?.jsonArray
                    ?.lastOrNull()?.jsonObject
                    ?.get("url")?.jsonPrimitive?.contentOrNull
                    ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

                onProgress(52, "Verifying playable preview stream...")
                val streaming = root["streamingData"]?.jsonObject
                val maxPreviewHeight = if (prefer360pPreview) 360 else 480
                val previewUrl = pickInnerTubePreviewUrl(streaming, maxPreviewHeight, profile.userAgent)
                    ?: throw IllegalStateException("${profile.label}: no playable progressive URL")

                val hdrs = mapOf("User-Agent" to profile.userAgent, "Accept" to "*/*")
                StreamPlaybackHelper.registerStreamHeaders(previewUrl, hdrs)

                val formats = streaming?.get("formats")?.jsonArray?.mapNotNull { it as? JsonObject }.orEmpty()
                val adaptive = streaming?.get("adaptiveFormats")?.jsonArray?.mapNotNull { it as? JsonObject }.orEmpty()
                val bestProg = formats
                    .filter { !(it["url"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()) }
                    .filter { (it["height"]?.jsonPrimitive?.intOrNull ?: 0) in 144..720 }
                    .maxByOrNull { it["height"]?.jsonPrimitive?.intOrNull ?: 0 }
                    ?.get("url")?.jsonPrimitive?.contentOrNull
                val mp4VideoAdaptivePrimary = adaptive.filter {
                    val mime = it["mimeType"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val u = it["url"]?.jsonPrimitive?.contentOrNull
                    mime.startsWith("video/mp4") && !u.isNullOrBlank() && u.startsWith("http")
                }
                val avc1Primary = mp4VideoAdaptivePrimary.filter {
                    (it["mimeType"]?.jsonPrimitive?.contentOrNull.orEmpty()).contains("avc1", ignoreCase = true)
                }.ifEmpty { mp4VideoAdaptivePrimary }
                val bestAdapVideo = avc1Primary
                    .filter { (it["height"]?.jsonPrimitive?.intOrNull ?: 0) in 240..1080 }
                    .maxByOrNull { it["height"]?.jsonPrimitive?.intOrNull ?: 0 }
                    ?.get("url")?.jsonPrimitive?.contentOrNull
                val compactAudio = adaptive
                    .filter {
                        val mime = it["mimeType"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val u = it["url"]?.jsonPrimitive?.contentOrNull
                        mime.startsWith("audio/mp4") && !u.isNullOrBlank() && u.startsWith("http")
                    }
                    .minByOrNull { it["bitrate"]?.jsonPrimitive?.intOrNull ?: Int.MAX_VALUE }
                    ?.get("url")?.jsonPrimitive?.contentOrNull

                bestProg?.let { StreamPlaybackHelper.registerStreamHeaders(it, hdrs) }
                bestAdapVideo?.let { StreamPlaybackHelper.registerStreamHeaders(it, hdrs) }
                compactAudio?.let { StreamPlaybackHelper.registerStreamHeaders(it, hdrs) }

                onProgress(78, "Downloading timestamped captions...")
                val cues = fetchInnerTubeSubtitles(root)
                val summaryText = formatTranscriptSummary(cues)

                MediaEngineTelemetry.reportPrimary("Turbo Stream")
                val part = FetchedVideoPart(
                    partNumber = partNumber,
                    originalUrl = originalUrl,
                    videoId = videoId,
                    title = title,
                    uploader = uploader,
                    durationSeconds = durationSec,
                    thumbnailUrl = thumbUrl,
                    preview720pUrl = previewUrl,
                    transcriptCues = cues,
                    transcriptSummaryText = summaryText,
                    hasSubtitles = cues.isNotEmpty()
                )
                val streams = FastDirectStreams(
                    engineName = "Turbo Stream",
                    progressiveVideoUrl = bestProg ?: previewUrl,
                    adaptiveMp4VideoUrl = bestAdapVideo,
                    compactM4aAudioUrl = compactAudio ?: bestProg ?: previewUrl
                )
                return FastFetchBundle(part = part, directStreams = streams)
            } catch (e: Throwable) {
                lastError = e
                Log.w(TAG, "${profile.label} failed: ${e.message}")
            }
        }
        throw lastError ?: IllegalStateException("Fast stream lookup failed")
    }

    fun fetchVideoPartBackup(
        originalUrl: String,
        partNumber: Int,
        prefer360pPreview: Boolean = false
    ): FetchedVideoPart {
        return fetchVideoPartFastPrimary(
            originalUrl = originalUrl,
            partNumber = partNumber,
            prefer360pPreview = prefer360pPreview
        ).part
    }

    fun resolveDirectStreams(url: String, maxHeight: Int): FastDirectStreams? {
        val videoId = extractVideoIdFromUrl(url)
        if (videoId.length != 11) return null
        for (profile in INNERTUBE_CLIENTS) {
            val res = runCatching {
                val root = callInnerTubePlayer(videoId, profile)
                val status = root["playabilityStatus"]?.jsonObject
                    ?.get("status")?.jsonPrimitive?.contentOrNull.orEmpty()
                if (!status.equals("OK", ignoreCase = true)) return@runCatching null

                val streaming = root["streamingData"]?.jsonObject ?: return@runCatching null
                val formats = streaming["formats"]?.jsonArray?.mapNotNull { it as? JsonObject }.orEmpty()
                val adaptive = streaming["adaptiveFormats"]?.jsonArray?.mapNotNull { it as? JsonObject }.orEmpty()

                val progressive = formats.filter { fmt ->
                    val u = fmt["url"]?.jsonPrimitive?.contentOrNull
                    !u.isNullOrBlank() && u.startsWith("http")
                }
                val progMatch = progressive
                    .filter { (it["height"]?.jsonPrimitive?.intOrNull ?: 0) in 144..maxHeight }
                    .maxByOrNull { it["height"]?.jsonPrimitive?.intOrNull ?: 0 }
                    ?: progressive.minByOrNull { it["height"]?.jsonPrimitive?.intOrNull ?: Int.MAX_VALUE }

                val mp4VideoAdaptive = adaptive.filter { fmt ->
                    val mime = fmt["mimeType"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val u = fmt["url"]?.jsonPrimitive?.contentOrNull
                    mime.startsWith("video/mp4") && !u.isNullOrBlank() && u.startsWith("http")
                }
                val avc1Adaptive = mp4VideoAdaptive.filter {
                    (it["mimeType"]?.jsonPrimitive?.contentOrNull.orEmpty()).contains("avc1", ignoreCase = true)
                }.ifEmpty { mp4VideoAdaptive }
                val adaptiveMatch = avc1Adaptive
                    .filter { (it["height"]?.jsonPrimitive?.intOrNull ?: 0) in 240..maxHeight }
                    .maxByOrNull { it["height"]?.jsonPrimitive?.intOrNull ?: 0 }

                val audioAdaptive = adaptive.filter { fmt ->
                    val mime = fmt["mimeType"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val u = fmt["url"]?.jsonPrimitive?.contentOrNull
                    mime.startsWith("audio/mp4") && !u.isNullOrBlank() && u.startsWith("http")
                }
                val audioMatch = audioAdaptive
                    .minByOrNull { it["bitrate"]?.jsonPrimitive?.intOrNull ?: Int.MAX_VALUE }

                val progUrl = progMatch?.get("url")?.jsonPrimitive?.contentOrNull
                val adapUrl = adaptiveMatch?.get("url")?.jsonPrimitive?.contentOrNull
                val audUrl = audioMatch?.get("url")?.jsonPrimitive?.contentOrNull
                if (progUrl == null && adapUrl == null && audUrl == null) {
                    null
                } else {
                    val hdrs = mapOf("User-Agent" to profile.userAgent, "Accept" to "*/*")
                    progUrl?.let { StreamPlaybackHelper.registerStreamHeaders(it, hdrs) }
                    adapUrl?.let { StreamPlaybackHelper.registerStreamHeaders(it, hdrs) }
                    audUrl?.let { StreamPlaybackHelper.registerStreamHeaders(it, hdrs) }
                    FastDirectStreams(
                        engineName = profile.label,
                        progressiveVideoUrl = progUrl,
                        adaptiveMp4VideoUrl = adapUrl,
                        compactM4aAudioUrl = audUrl ?: progUrl
                    )
                }
            }.getOrNull()
            if (res != null) return res
        }
        return null
    }

    fun isStreamUrlAccessible(
        url: String,
        headers: Map<String, String> = StreamPlaybackHelper.headersForUrl(url),
        isManifest: Boolean = false
    ): Boolean = runCatching {
        val builder = Request.Builder().url(url)
        for ((k, v) in headers) {
            if (k.isNotBlank() && v.isNotBlank()) builder.header(k, v)
        }
        if (!headers.keys.any { it.equals("Accept", ignoreCase = true) }) {
            builder.header("Accept", "*/*")
        }
        if (!isManifest) {
            builder.header("Range", "bytes=0-511")
        }
        probeClient.newCall(builder.get().build()).execute().use { resp ->
            resp.isSuccessful
        }
    }.getOrDefault(false)

    fun downloadAndParseSubtitleUrl(baseUrl: String): List<TranscriptCue> {
        return runCatching {
            val targetUrl = if (baseUrl.contains("timedtext") && !baseUrl.contains("fmt=")) {
                "$baseUrl&fmt=vtt"
            } else {
                baseUrl
            }
            val req = Request.Builder()
                .url(targetUrl)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/133.0.0.0 Safari/537.36"
                )
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@runCatching emptyList()
                when {
                    body.contains("-->") -> parseVttOrSrtText(body)
                    body.trimStart().startsWith("{") -> parseJson3Subtitles(body)
                    else -> parseXmlOrTtmlSubtitles(body)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun callInnerTubePlayer(videoId: String, profile: InnerTubeClientProfile): JsonObject {
        val bodyJson = buildJsonObject {
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
            put("context", buildJsonObject {
                put("client", buildJsonObject {
                    put("clientName", profile.clientName)
                    put("clientVersion", profile.clientVersion)
                    if (profile.deviceMake != null) put("deviceMake", profile.deviceMake)
                    if (profile.deviceModel != null) put("deviceModel", profile.deviceModel)
                    if (profile.osName != null) put("osName", profile.osName)
                    if (profile.osVersion != null) put("osVersion", profile.osVersion)
                    put("hl", "en")
                    put("gl", "US")
                    put("androidSdkVersion", profile.androidSdkVersion ?: 32)
                })
            })
        }

        val req = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
            .header("User-Agent", profile.userAgent)
            .header("Content-Type", "application/json")
            .header("X-YouTube-Client-Name", profile.clientIdHeader)
            .header("X-YouTube-Client-Version", profile.clientVersion)
            .header("Origin", "https://www.youtube.com")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("${profile.label} HTTP ${resp.code}")
            }
            val raw = resp.body?.string().orEmpty()
            return json.parseToJsonElement(raw).jsonObject
        }
    }

    private fun pickInnerTubePreviewUrl(
        streaming: JsonObject?,
        maxHeight: Int,
        userAgent: String
    ): String? {
        if (streaming == null) return null
        val hdrs = mapOf("User-Agent" to userAgent, "Accept" to "*/*")
        val formats = streaming["formats"]?.jsonArray?.mapNotNull { it as? JsonObject }.orEmpty()
        val progressive = formats.filter { fmt ->
            val u = fmt["url"]?.jsonPrimitive?.contentOrNull
            !u.isNullOrBlank() && u.startsWith("http")
        }.sortedByDescending { fmt ->
            val h = fmt["height"]?.jsonPrimitive?.intOrNull ?: 0
            if (h in 144..maxHeight) h else -h
        }
        for (fmt in progressive) {
            val u = fmt["url"]?.jsonPrimitive?.contentOrNull ?: continue
            if (isStreamUrlAccessible(u, hdrs)) return u
        }

        val hls = streaming["hlsManifestUrl"]?.jsonPrimitive?.contentOrNull
        if (!hls.isNullOrBlank() && hls.startsWith("http") &&
            isStreamUrlAccessible(hls, hdrs, isManifest = true)
        ) {
            return hls
        }
        return null
    }

    private fun fetchInnerTubeSubtitles(root: JsonObject): List<TranscriptCue> {
        val tracks = root["captions"]?.jsonObject
            ?.get("playerCaptionsTracklistRenderer")?.jsonObject
            ?.get("captionTracks")?.jsonArray
            ?.mapNotNull { it as? JsonObject }
            .orEmpty()
        if (tracks.isEmpty()) return emptyList()

        val preferredLangs = listOf("en", "hi", "ur", "es", "ar", "fr")
        val sortedTracks = tracks.sortedWith(
            compareBy<JsonObject>(
                { (it["kind"]?.jsonPrimitive?.contentOrNull ?: "") == "asr" },
                { tr ->
                    val code = tr["languageCode"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()
                    val idx = preferredLangs.indexOfFirst { code == it || code.startsWith("$it-") }
                    if (idx >= 0) idx else 99
                }
            )
        )

        for (track in sortedTracks.take(3)) {
            val baseUrl = track["baseUrl"]?.jsonPrimitive?.contentOrNull ?: continue
            val cues = downloadAndParseSubtitleUrl(baseUrl)
            if (cues.isNotEmpty()) return cues
        }
        return emptyList()
    }

    private fun parseJson3Subtitles(raw: String): List<TranscriptCue> {
        return runCatching {
            val root = json.parseToJsonElement(raw).jsonObject
            val events = root["events"]?.jsonArray ?: return emptyList()
            val out = mutableListOf<TranscriptCue>()
            var lastText = ""
            for (evEl in events) {
                val ev = evEl.jsonObject
                val startMs = ev["tStartMs"]?.jsonPrimitive?.doubleOrNull ?: continue
                val durMs = ev["dDurationMs"]?.jsonPrimitive?.doubleOrNull ?: 2500.0
                val segs = ev["segs"]?.jsonArray ?: continue
                val text = segs.mapNotNull { it.jsonObject["utf8"]?.jsonPrimitive?.contentOrNull }
                    .joinToString("")
                    .replace("\n", " ")
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                if (text.isNotEmpty() && text != lastText) {
                    val sSec = startMs / 1000.0
                    val eSec = ((startMs + durMs) / 1000.0).coerceAtLeast(sSec + 0.8)
                    out.add(TranscriptCue(sSec, eSec, text))
                    lastText = text
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun formatTranscriptSummary(cues: List<TranscriptCue>): String {
        return if (cues.isNotEmpty()) {
            cues.joinToString("\n") { cue ->
                "[${formatSec(cue.startSec)}] ${cue.text}"
            }
        } else {
            ""
        }
    }

    private fun formatSec(sec: Double): String {
        val total = sec.toInt().coerceAtLeast(0)
        return "%02d:%02d".format(total / 60, total % 60)
    }

    private data class InnerTubeClientProfile(
        val label: String,
        val clientName: String,
        val clientVersion: String,
        val clientIdHeader: String,
        val userAgent: String,
        val deviceMake: String? = null,
        val deviceModel: String? = null,
        val osName: String? = null,
        val osVersion: String? = null,
        val androidSdkVersion: Int? = null
    )

    companion object {
        private const val TAG = "FastInnerTubeHelper"

        private val INNERTUBE_CLIENTS = listOf(
            InnerTubeClientProfile(
                label = "Stream VR",
                clientName = "ANDROID_VR",
                clientVersion = "1.60.19",
                clientIdHeader = "28",
                userAgent = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
                deviceMake = "Oculus",
                deviceModel = "Quest 3",
                osName = "Android",
                osVersion = "12L",
                androidSdkVersion = 32
            ),
            InnerTubeClientProfile(
                label = "Stream iOS",
                clientName = "IOS",
                clientVersion = "20.10.4",
                clientIdHeader = "5",
                userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X)",
                deviceMake = "Apple",
                deviceModel = "iPhone16,2",
                osName = "iPhone",
                osVersion = "18.3.2.22D82",
                androidSdkVersion = null
            ),
            InnerTubeClientProfile(
                label = "Stream Mobile",
                clientName = "ANDROID_TESTSUITE",
                clientVersion = "1.9",
                clientIdHeader = "30",
                userAgent = "com.google.android.youtube/1.9 (Linux; U; Android 13; en_US) gzip",
                osName = "Android",
                osVersion = "13",
                androidSdkVersion = 33
            )
        )

        fun extractVideoIdFromUrl(url: String): String {
            Regex("""(?:v=|youtu\.be/|/shorts/|/embed/|/live/)([A-Za-z0-9_-]{11})""")
                .find(url)
                ?.groupValues
                ?.getOrNull(1)
                ?.let { return it }
            return url.substringAfterLast("/").substringBefore("?").take(16)
        }

        fun parseVttOrSrtText(raw: String): List<TranscriptCue> {
            val lines = raw.lines()
            val result = mutableListOf<TranscriptCue>()
            val timeRegex = Regex("""(\d{1,2}:)?\d{2}:\d{2}[.,]\d{3}\s*-->\s*(\d{1,2}:)?\d{2}:\d{2}[.,]\d{3}""")
            val tagRegex = Regex("""<[^>]+>""")

            var i = 0
            var lastCleanText = ""
            while (i < lines.size) {
                val line = lines[i].trim()
                if (timeRegex.containsMatchIn(line)) {
                    val parts = line.split("-->")
                    val start = parseTimestampToSec(parts.getOrNull(0)?.trim().orEmpty())
                    val end = parseTimestampToSec(parts.getOrNull(1)?.trim()?.split(" ")?.firstOrNull().orEmpty())
                    i++
                    val textBuilder = StringBuilder()
                    while (i < lines.size && lines[i].isNotBlank()) {
                        val cleaned = decodeHtmlEntities(lines[i].replace(tagRegex, "")).trim()
                        if (cleaned.isNotEmpty()) {
                            if (textBuilder.isNotEmpty()) textBuilder.append(" ")
                            textBuilder.append(cleaned)
                        }
                        i++
                    }
                    val finalText = textBuilder.toString().replace(Regex("""\s+"""), " ").trim()
                    if (finalText.isNotEmpty() && finalText != lastCleanText) {
                        result.add(TranscriptCue(startSec = start, endSec = end.coerceAtLeast(start + 1.0), text = finalText))
                        lastCleanText = finalText
                    }
                } else {
                    i++
                }
            }
            return result
        }

        fun parseXmlOrTtmlSubtitles(xml: String): List<TranscriptCue> {
            val result = mutableListOf<TranscriptCue>()
            val textTagRegex = Regex("""<text[^>]*start="([0-9.]+)"[^>]*(?:dur="([0-9.]+)")?[^>]*>(.*?)</text>""", setOf(RegexOption.DOT_MATCHES_ALL))
            for (m in textTagRegex.findAll(xml)) {
                val start = m.groupValues[1].toDoubleOrNull() ?: continue
                val dur = m.groupValues[2].toDoubleOrNull() ?: 2.5
                val clean = decodeHtmlEntities(m.groupValues[3].replace(Regex("""<[^>]+>"""), ""))
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                if (clean.isNotEmpty()) {
                    result.add(TranscriptCue(start, (start + dur).coerceAtLeast(start + 0.8), clean))
                }
            }
            if (result.isNotEmpty()) return result

            val pTagRegex = Regex("""<p[^>]*begin="([^"]+)"[^>]*end="([^"]+)"[^>]*>(.*?)</p>""", setOf(RegexOption.DOT_MATCHES_ALL))
            for (m in pTagRegex.findAll(xml)) {
                val start = parseFlexibleTtmlTime(m.groupValues[1])
                val end = parseFlexibleTtmlTime(m.groupValues[2]).coerceAtLeast(start + 0.8)
                val clean = decodeHtmlEntities(m.groupValues[3].replace(Regex("""<[^>]+>"""), ""))
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                if (clean.isNotEmpty()) {
                    result.add(TranscriptCue(start, end, clean))
                }
            }
            return result
        }

        private fun parseFlexibleTtmlTime(raw: String): Double {
            val s = raw.trim()
            if (s.endsWith("s") && !s.contains(":")) {
                return s.removeSuffix("s").toDoubleOrNull() ?: 0.0
            }
            return parseTimestampToSec(s)
        }

        private fun decodeHtmlEntities(text: String): String =
            text.replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&#10;", " ")

        fun parseTimestampToSec(ts: String): Double {
            val clean = ts.replace(',', '.').split(" ").firstOrNull().orEmpty()
            val segments = clean.split(":")
            return when (segments.size) {
                3 -> {
                    val h = segments[0].toDoubleOrNull() ?: 0.0
                    val m = segments[1].toDoubleOrNull() ?: 0.0
                    val s = segments[2].toDoubleOrNull() ?: 0.0
                    h * 3600 + m * 60 + s
                }
                2 -> {
                    val m = segments[0].toDoubleOrNull() ?: 0.0
                    val s = segments[1].toDoubleOrNull() ?: 0.0
                    m * 60 + s
                }
                else -> 0.0
            }
        }
    }
}
