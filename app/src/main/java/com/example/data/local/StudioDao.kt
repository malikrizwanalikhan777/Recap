package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface StudioDao {
    @Query("SELECT * FROM gemini_api_keys ORDER BY isActive DESC, createdAt DESC")
    fun observeApiKeys(): Flow<List<GeminiApiKeyEntity>>

    @Query("SELECT * FROM gemini_api_keys ORDER BY isActive DESC, createdAt DESC")
    suspend fun getAllApiKeysOnce(): List<GeminiApiKeyEntity>

    @Query("SELECT * FROM gemini_api_keys WHERE isActive = 1 LIMIT 1")
    suspend fun getActiveApiKey(): GeminiApiKeyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertApiKey(entity: GeminiApiKeyEntity): Long

    @Query("UPDATE gemini_api_keys SET isActive = 0")
    suspend fun clearAllActiveKeys()

    @Query("UPDATE gemini_api_keys SET isActive = 1 WHERE id = :id")
    suspend fun markKeyActive(id: Long)

    @Query("UPDATE gemini_api_keys SET discoveredTextModel = :textModel, discoveredTtsModel = :ttsModel WHERE id = :id")
    suspend fun updateDiscoveredModels(id: Long, textModel: String, ttsModel: String)

    @Query("DELETE FROM gemini_api_keys WHERE id = :id")
    suspend fun deleteApiKey(id: Long)

    @Query("SELECT * FROM rendered_projects ORDER BY createdAt DESC")
    fun observeRenderedProjects(): Flow<List<RenderedProjectEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRenderedProject(project: RenderedProjectEntity)

    @Query("DELETE FROM rendered_projects WHERE id = :id")
    suspend fun deleteRenderedProject(id: String)

    @Query("SELECT * FROM facebook_pages ORDER BY isDefault DESC, createdAt DESC")
    fun observeFacebookPages(): Flow<List<FacebookPageEntity>>

    @Query("SELECT * FROM facebook_pages ORDER BY isDefault DESC, createdAt DESC")
    suspend fun getAllFacebookPagesOnce(): List<FacebookPageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFacebookPage(page: FacebookPageEntity): Long

    @Query("UPDATE facebook_pages SET isDefault = 0")
    suspend fun clearDefaultFacebookPages()

    @Query("UPDATE facebook_pages SET isDefault = 1 WHERE id = :id")
    suspend fun markFacebookPageDefault(id: Long)

    @Query("DELETE FROM facebook_pages WHERE id = :id")
    suspend fun deleteFacebookPage(id: Long)

    @Query("SELECT COUNT(*) FROM posted_source_videos WHERE videoId = :videoId AND pageId = :pageId")
    suspend fun countPostedMatch(videoId: String, pageId: String): Int

    @Query("SELECT COUNT(*) FROM posted_source_videos WHERE postedAt >= :sinceMs")
    suspend fun countPostsSince(sinceMs: Long): Int

    @Query("SELECT COUNT(*) FROM posted_source_videos WHERE pageId = :pageId AND postedAt >= :sinceMs")
    suspend fun countPagePostsSince(pageId: String, sinceMs: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPostedRecord(record: PostedSourceVideoEntity)

    @Query("SELECT * FROM autopost_campaigns ORDER BY createdAt DESC")
    fun observeCampaigns(): Flow<List<AutoPostCampaignEntity>>

    @Query("SELECT * FROM autopost_campaigns ORDER BY createdAt DESC")
    suspend fun getAllCampaignsOnce(): List<AutoPostCampaignEntity>

    @Query("SELECT * FROM autopost_campaigns WHERE id = :id LIMIT 1")
    suspend fun getCampaignById(id: Long): AutoPostCampaignEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCampaign(campaign: AutoPostCampaignEntity): Long

    @Query("UPDATE autopost_campaigns SET enabled = :enabled WHERE id = :id")
    suspend fun setCampaignEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE autopost_campaigns SET lastRunAtMs = :runAtMs, lastStatusMessage = :statusMessage WHERE id = :id")
    suspend fun updateCampaignStatus(id: Long, runAtMs: Long, statusMessage: String)

    @Query("UPDATE autopost_campaigns SET lastRunAtMs = :runAtMs, lastStatusMessage = :statusMessage, totalPostedCount = totalPostedCount + 1 WHERE id = :id")
    suspend fun markCampaignPostSuccess(id: Long, runAtMs: Long, statusMessage: String)

    @Query("DELETE FROM autopost_campaigns WHERE id = :id")
    suspend fun deleteCampaign(id: Long)
}

