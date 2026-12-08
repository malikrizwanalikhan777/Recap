package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.util.Log
import com.example.data.local.RecapDatabase
import com.example.data.local.StudioPreferences
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed interface EngineInitState {
    data object Initializing : EngineInitState
    data class Ready(val version: String) : EngineInitState
    data class Error(val message: String) : EngineInitState
}

class RecapCutApp : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var database: RecapDatabase
        private set

    lateinit var preferences: StudioPreferences
        private set

    private val _engineState = MutableStateFlow<EngineInitState>(EngineInitState.Initializing)
    val engineState: StateFlow<EngineInitState> = _engineState.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        database = RecapDatabase.getInstance(this)
        preferences = StudioPreferences(this)
        createNotificationChannel()
        initializeEnginesInBackground()
    }

    private fun initializeEnginesInBackground() {
        appScope.launch {
            try {
                YoutubeDL.getInstance().init(this@RecapCutApp)
                FFmpeg.getInstance().init(this@RecapCutApp)
                val ver = runCatching { YoutubeDL.getInstance().version(this@RecapCutApp) }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: "Ready"
                preferences.saveYtDlpVersion(if (ver == "Ready") "Ready" else "v$ver")
                _engineState.value = EngineInitState.Ready(ver)

                // Quietly check for engine updates only if enabled and >24h since last check
                val autoUpdate = preferences.autoUpdateYtDlp.first()
                val lastCheck = preferences.lastUpdateCheckMs.first()
                val twentyFourHoursMs = 24L * 60L * 60L * 1000L
                if (autoUpdate && lastCheck > 0L && System.currentTimeMillis() - lastCheck > twentyFourHoursMs) {
                    runCatching {
                        val status = runCatching {
                            YoutubeDL.getInstance().updateYoutubeDL(
                                this@RecapCutApp,
                                YoutubeDL.UpdateChannel.NIGHTLY
                            )
                        }.getOrElse {
                            YoutubeDL.getInstance().updateYoutubeDL(
                                this@RecapCutApp,
                                YoutubeDL.UpdateChannel.STABLE
                            )
                        }
                        val updatedVer = YoutubeDL.getInstance().version(this@RecapCutApp) ?: ver
                        preferences.saveYtDlpVersion(if (updatedVer == "Ready") "Ready" else "v$updatedVer")
                        _engineState.value = EngineInitState.Ready(updatedVer)
                        Log.d(TAG, "Quiet background engine update status: $status, version: $updatedVer")
                    }
                }
            } catch (e: Throwable) {
                Log.e(TAG, "Failed to initialize media engine", e)
                _engineState.value = EngineInitState.Error(e.message ?: "Media engine init failed")
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                RENDER_CHANNEL_ID,
                "Video Rendering",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows progress while RecapCut renders your video in the background"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val TAG = "RecapCutApp"
        const val RENDER_CHANNEL_ID = "recapcut_render_channel"
    }
}
