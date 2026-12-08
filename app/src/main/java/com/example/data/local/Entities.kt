package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "gemini_api_keys")
data class GeminiApiKeyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val apiKey: String,
    val isActive: Boolean = false,
    val discoveredTextModel: String = "",
    val discoveredTtsModel: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "rendered_projects")
data class RenderedProjectEntity(
    @PrimaryKey val id: String,
    val title: String,
    val modeName: String,
    val aspectFormatName: String,
    val qualityLabel: String,
    val durationSec: Double,
    val outputFilePath: String,
    val mediaStoreUri: String? = null,
    val thumbnailUrl: String = "",
    val hookSummary: String = "",
    val seoTitle: String = "",
    val seoDescription: String = "",
    val seoTags: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "facebook_pages")
data class FacebookPageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val pageId: String,
    val verifiedPageName: String = "",
    val accessToken: String,
    val isDefault: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "posted_source_videos")
data class PostedSourceVideoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val videoId: String,
    val pageId: String,
    val postedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "autopost_campaigns")
data class AutoPostCampaignEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val enabled: Boolean = true,
    val pipelineType: String = "YT_CLIPPING", // YT_CLIPPING | RECAP_STUDIO
    val clipModeName: String = "WITH_FACECAM", // WITH_FACECAM | WITHOUT_FACECAM
    val targetSource: String, // YouTube channel link or search keywords
    val facebookPageId: String,
    val dailyLimit: Int = 3,
    val intervalHours: Int = 6,
    val aspectFormatName: String = "SHORTS_9_16",
    val presetModeName: String = "JUDGE_JUDY_RECREATE",
    val languageName: String = "ENGLISH",
    val durationName: String = "ONE_MIN",
    val voiceName: String = "Charon",
    val qualityName: String = "Q_720P",
    val facecamPlacementName: String = "TOP",
    val clipBgModeName: String = "BLUR",
    val autoBgMusic: Boolean = true,
    val lastRunAtMs: Long = 0L,
    val lastStatusMessage: String = "Ready — Tap Test to run 1 cycle now",
    val totalPostedCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

