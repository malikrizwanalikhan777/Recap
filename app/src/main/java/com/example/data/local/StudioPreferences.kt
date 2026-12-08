package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AspectFormat
import com.example.domain.model.RecapLanguage
import com.example.domain.model.RecapPresetMode
import com.example.domain.model.RenderQuality
import com.example.domain.model.TargetDurationMinutes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.studioDataStore: DataStore<Preferences> by preferencesDataStore(name = "recapcut_prefs")

data class FbAutoPilotConfig(
    val enabled: Boolean = false,
    val searchQuery: String = "Judge Judy full episode",
    val dailyLimit: Int = 2,
    val intervalHours: Int = 6,
    val aspectFormatName: String = AspectFormat.SHORTS_9_16.name,
    val presetModeName: String = RecapPresetMode.JUDGE_JUDY_RECREATE.name,
    val languageName: String = RecapLanguage.ENGLISH.name,
    val durationName: String = TargetDurationMinutes.ONE_MIN.name,
    val voiceName: String = "Charon",
    val qualityName: String = RenderQuality.Q_720P.name,
    val targetPageId: String = ""
)

class StudioPreferences(private val context: Context) {

    private object Keys {
        val YT_DLP_VERSION = stringPreferencesKey("yt_dlp_version")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        val AUTO_UPDATE_YTDLP = booleanPreferencesKey("auto_update_ytdlp")
        val BACKGROUND_RENDER_DEFAULT = booleanPreferencesKey("bg_render_default")

        val FB_AUTO_ENABLED = booleanPreferencesKey("fb_auto_enabled")
        val FB_AUTO_QUERY = stringPreferencesKey("fb_auto_query")
        val FB_DAILY_LIMIT = intPreferencesKey("fb_daily_limit")
        val FB_INTERVAL_HOURS = intPreferencesKey("fb_interval_hours")
        val FB_ASPECT_FORMAT = stringPreferencesKey("fb_aspect_format")
        val FB_PRESET_MODE = stringPreferencesKey("fb_preset_mode")
        val FB_LANGUAGE = stringPreferencesKey("fb_language")
        val FB_DURATION = stringPreferencesKey("fb_duration")
        val FB_VOICE = stringPreferencesKey("fb_voice")
        val FB_QUALITY = stringPreferencesKey("fb_quality")
        val FB_AUTO_TARGET_PAGE_ID = stringPreferencesKey("fb_auto_target_page_id")
    }

    val ytDlpVersion: Flow<String> = context.studioDataStore.data.map { prefs ->
        prefs[Keys.YT_DLP_VERSION] ?: "Ready"
    }

    val autoUpdateYtDlp: Flow<Boolean> = context.studioDataStore.data.map { prefs ->
        prefs[Keys.AUTO_UPDATE_YTDLP] ?: true
    }

    val lastUpdateCheckMs: Flow<Long> = context.studioDataStore.data.map { prefs ->
        prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L
    }

    val backgroundRenderDefault: Flow<Boolean> = context.studioDataStore.data.map { prefs ->
        prefs[Keys.BACKGROUND_RENDER_DEFAULT] ?: true
    }

    val fbAutoPilotConfig: Flow<FbAutoPilotConfig> = context.studioDataStore.data.map { prefs ->
        FbAutoPilotConfig(
            enabled = prefs[Keys.FB_AUTO_ENABLED] ?: false,
            searchQuery = prefs[Keys.FB_AUTO_QUERY] ?: "Judge Judy full episode",
            dailyLimit = prefs[Keys.FB_DAILY_LIMIT] ?: 2,
            intervalHours = prefs[Keys.FB_INTERVAL_HOURS] ?: 6,
            aspectFormatName = prefs[Keys.FB_ASPECT_FORMAT] ?: AspectFormat.SHORTS_9_16.name,
            presetModeName = prefs[Keys.FB_PRESET_MODE] ?: RecapPresetMode.JUDGE_JUDY_RECREATE.name,
            languageName = prefs[Keys.FB_LANGUAGE] ?: RecapLanguage.ENGLISH.name,
            durationName = prefs[Keys.FB_DURATION] ?: TargetDurationMinutes.ONE_MIN.name,
            voiceName = prefs[Keys.FB_VOICE] ?: "Charon",
            qualityName = prefs[Keys.FB_QUALITY] ?: RenderQuality.Q_720P.name,
            targetPageId = prefs[Keys.FB_AUTO_TARGET_PAGE_ID] ?: ""
        )
    }

    suspend fun saveYtDlpVersion(version: String) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.YT_DLP_VERSION] = version
            prefs[Keys.LAST_UPDATE_CHECK_MS] = System.currentTimeMillis()
        }
    }

    suspend fun setAutoUpdateYtDlp(enabled: Boolean) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.AUTO_UPDATE_YTDLP] = enabled
        }
    }

    suspend fun setBackgroundRenderDefault(enabled: Boolean) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.BACKGROUND_RENDER_DEFAULT] = enabled
        }
    }

    suspend fun saveFbAutoPilotConfig(config: FbAutoPilotConfig) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.FB_AUTO_ENABLED] = config.enabled
            prefs[Keys.FB_AUTO_QUERY] = config.searchQuery
            prefs[Keys.FB_DAILY_LIMIT] = config.dailyLimit
            prefs[Keys.FB_INTERVAL_HOURS] = config.intervalHours
            prefs[Keys.FB_ASPECT_FORMAT] = config.aspectFormatName
            prefs[Keys.FB_PRESET_MODE] = config.presetModeName
            prefs[Keys.FB_LANGUAGE] = config.languageName
            prefs[Keys.FB_DURATION] = config.durationName
            prefs[Keys.FB_VOICE] = config.voiceName
            prefs[Keys.FB_QUALITY] = config.qualityName
            prefs[Keys.FB_AUTO_TARGET_PAGE_ID] = config.targetPageId
        }
    }
}
