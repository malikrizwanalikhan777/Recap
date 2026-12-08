package com.example.data.ytdlp

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import java.util.concurrent.ConcurrentHashMap

/**
 * Shared HTTP header registry & Media3 ExoPlayer factory so googlevideo.com stream URLs from
 * yt-dlp (with exact extracted http_headers) and InnerTube fallback always send matching
 * User-Agent, Cookie, and Referer headers in ExoPlayer, MediaMetadataRetriever, and OkHttp.
 */
object StreamPlaybackHelper {

    private const val UA_ANDROID_VR =
        "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
    private const val UA_IOS =
        "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X)"
    private const val UA_ANDROID_TESTSUITE =
        "com.google.android.youtube/1.9 (Linux; U; Android 13; en_US) gzip"
    private const val UA_ANDROID_CREATOR =
        "com.google.android.apps.youtube.creator/24.47.101 (Linux; U; Android 13; en_US) gzip"
    private const val UA_ANDROID =
        "com.google.android.youtube/20.10.38 (Linux; U; Android 14; en_US) gzip"
    private const val UA_CHROME =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36"

    private const val DEFAULT_YOUTUBE_COOKIE =
        "SOCS=CAI; CONSENT=YES+cb.20210328-17-p0.en+FX+299"

    private val streamHeadersRegistry = ConcurrentHashMap<String, Map<String, String>>()

    fun registerStreamHeaders(url: String, headers: Map<String, String>) {
        if (url.isBlank() || headers.isEmpty()) return
        if (streamHeadersRegistry.size > 48) {
            streamHeadersRegistry.clear()
        }
        streamHeadersRegistry[url] = headers
    }

    fun userAgentForUrl(url: String): String {
        val registered = streamHeadersRegistry[url]
            ?.entries
            ?.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }
        if (registered != null) return registered

        val clientParam = runCatching { Uri.parse(url).getQueryParameter("c") }
            .getOrNull()
            .orEmpty()
            .uppercase()
        return when {
            clientParam == "ANDROID_VR" || url.contains("c=ANDROID_VR", ignoreCase = true) -> UA_ANDROID_VR
            clientParam == "IOS" || url.contains("c=IOS", ignoreCase = true) -> UA_IOS
            clientParam == "ANDROID_TESTSUITE" || url.contains("c=ANDROID_TESTSUITE", ignoreCase = true) -> UA_ANDROID_TESTSUITE
            clientParam == "ANDROID_CREATOR" || url.contains("c=ANDROID_CREATOR", ignoreCase = true) -> UA_ANDROID_CREATOR
            clientParam == "ANDROID" || url.contains("c=ANDROID&", ignoreCase = true) -> UA_ANDROID
            else -> UA_CHROME
        }
    }

    fun headersForUrl(url: String): Map<String, String> {
        val registered = streamHeadersRegistry[url]
        val ua = userAgentForUrl(url)
        return buildMap {
            if (registered != null) {
                for ((k, v) in registered) {
                    if (k.isNotBlank() && v.isNotBlank()) put(k, v)
                }
            }
            put("User-Agent", ua)
            putIfAbsent("Accept", "*/*")
            putIfAbsent("Cookie", DEFAULT_YOUTUBE_COOKIE)
            if (ua == UA_CHROME) {
                putIfAbsent("Referer", "https://www.youtube.com/")
                putIfAbsent("Origin", "https://www.youtube.com")
            }
        }
    }

    @OptIn(UnstableApi::class)
    fun buildPreviewExoPlayer(context: Context): ExoPlayer {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(UA_CHROME)
            .setDefaultRequestProperties(mapOf("Cookie" to DEFAULT_YOUTUBE_COOKIE))
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(30_000)

        return ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .build()
    }

    @OptIn(UnstableApi::class)
    fun setPreviewMediaUrl(exoPlayer: ExoPlayer, url: String) {
        if (url.isBlank()) return
        val headers = headersForUrl(url)
        val ua = headers["User-Agent"] ?: UA_CHROME
        val extraProps = headers.filterKeys { !it.equals("User-Agent", ignoreCase = true) }
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(ua)
            .setDefaultRequestProperties(extraProps)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(30_000)

        val mediaSource = DefaultMediaSourceFactory(httpFactory)
            .createMediaSource(MediaItem.fromUri(url))
        exoPlayer.setMediaSource(mediaSource)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }
}
