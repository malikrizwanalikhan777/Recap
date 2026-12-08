package com.example.data.ytdlp

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object MediaEngineTelemetry {
    private val _status = MutableStateFlow("Media Engine • Ready")
    val status: StateFlow<String> = _status.asStateFlow()

    fun reportPrimary(engineLabel: String = "Media Engine") {
        val clean = engineLabel
            .replace("yt-dlp", "Media Engine", ignoreCase = true)
            .replace("InnerTube", "Cloud Stream", ignoreCase = true)
            .trim()
            .ifBlank { "Media Engine" }
        _status.value = "$clean • Active"
    }

    fun reportFallback(reason: String, versionHint: String = "") {
        val ver = versionHint
            .replace("yt-dlp", "", ignoreCase = true)
            .replace("InnerTube", "", ignoreCase = true)
            .trim()
            .takeIf { it.isNotBlank() }
            ?.let { " $it" }
            .orEmpty()
        val shortReason = reason
            .replace("yt-dlp", "Engine", ignoreCase = true)
            .replace("InnerTube", "Cloud Stream", ignoreCase = true)
            .trim()
            .take(28)
            .ifBlank { "Active" }
        _status.value = "Media Engine$ver • $shortReason"
    }
}
