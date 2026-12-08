package com.example.service

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PersistableBundle
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.RecapCutApp
import com.example.data.facebook.FacebookPageApiClient
import com.example.data.gemini.GeminiApiClient
import com.example.data.local.AutoPostCampaignEntity
import com.example.data.local.FacebookPageEntity
import com.example.data.local.PostedSourceVideoEntity
import com.example.data.ytdlp.YtDlpRepository
import com.example.domain.model.AspectFormat
import com.example.domain.model.CampaignPipelineType
import com.example.domain.model.CaptionAnimationStyle
import com.example.domain.model.CaptionColorTheme
import com.example.domain.model.CaptionFontOption
import com.example.domain.model.CaptionPosition
import com.example.domain.model.ClipBackgroundMode
import com.example.domain.model.ClipBatchRequest
import com.example.domain.model.ClipMode
import com.example.domain.model.CropRect
import com.example.domain.model.FacecamPlacement
import com.example.domain.model.MotionEffectMode
import com.example.domain.model.RecapLanguage
import com.example.domain.model.RecapPresetMode
import com.example.domain.model.RenderJobRequest
import com.example.domain.model.RenderProgressState
import com.example.domain.model.RenderQuality
import com.example.domain.model.TargetDurationMinutes
import com.example.domain.model.TransitionEffectMode
import com.example.engine.ClipRenderPipeline
import com.example.engine.VideoRenderPipeline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

object FbAutoPilotScheduler {
    private const val PERIODIC_JOB_ID = 8821
    private const val IMMEDIATE_JOB_ID = 8822
    const val EXTRA_CAMPAIGN_ID = "campaign_id"

    fun schedule(context: Context, intervalHours: Int) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        val intervalMs = (intervalHours.coerceIn(1, 24) * 3_600_000L).coerceAtLeast(15L * 60_000L)
        val component = ComponentName(context, FbAutoPilotJobService::class.java)
        val jobInfo = JobInfo.Builder(PERIODIC_JOB_ID, component)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(intervalMs)
            .setPersisted(false)
            .build()
        scheduler.schedule(jobInfo)
    }

    fun runOnceNow(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        val component = ComponentName(context, FbAutoPilotJobService::class.java)
        val jobInfo = JobInfo.Builder(IMMEDIATE_JOB_ID, component)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setMinimumLatency(500L)
            .setOverrideDeadline(15_000L)
            .setPersisted(false)
            .build()
        scheduler.schedule(jobInfo)
    }

    fun runTestCampaignNow(context: Context, campaignId: Long) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        val component = ComponentName(context, FbAutoPilotJobService::class.java)
        val extras = PersistableBundle().apply {
            putLong(EXTRA_CAMPAIGN_ID, campaignId)
        }
        val jobId = 9000 + (campaignId.toInt() % 500)
        val jobInfo = JobInfo.Builder(jobId, component)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setExtras(extras)
            .setMinimumLatency(300L)
            .setOverrideDeadline(10_000L)
            .setPersisted(false)
            .build()
        scheduler.schedule(jobInfo)
    }

    fun cancel(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        scheduler.cancel(PERIODIC_JOB_ID)
        scheduler.cancel(IMMEDIATE_JOB_ID)
    }
}

class FbAutoPilotJobService : JobService() {

    private var serviceScope: CoroutineScope? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        serviceScope?.cancel()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        serviceScope = scope
        val specificCampaignId = params?.extras?.getLong(FbAutoPilotScheduler.EXTRA_CAMPAIGN_ID, -1L) ?: -1L
        scope.launch {
            try {
                if (specificCampaignId > 0L) {
                    runSingleCampaignById(applicationContext, specificCampaignId, ignoreScheduleGate = true)
                } else {
                    runAllEnabledCampaigns(applicationContext)
                }
            } catch (e: Throwable) {
                Log.e(TAG, "Auto-Pilot cycle failed", e)
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        serviceScope?.cancel()
        serviceScope = null
        return true
    }

    private suspend fun runAllEnabledCampaigns(context: Context) {
        val app = context.applicationContext as RecapCutApp
        val dao = app.database.studioDao()
        val campaigns = dao.getAllCampaignsOnce().filter { it.enabled }

        if (campaigns.isNotEmpty()) {
            val now = System.currentTimeMillis()
            for (campaign in campaigns) {
                val intervalMs = campaign.intervalHours.coerceIn(1, 24) * 3_600_000L
                val isDue = campaign.lastRunAtMs == 0L || (now - campaign.lastRunAtMs >= intervalMs - 180_000L)
                if (isDue) {
                    executeCampaign(app, campaign, ignoreDailyLimit = false)
                }
            }
            return
        }

        // Legacy single Auto-Pilot config fallback when no multi-campaigns exist
        runLegacyAutoPilot(app)
    }

    private suspend fun runSingleCampaignById(
        context: Context,
        campaignId: Long,
        ignoreScheduleGate: Boolean
    ) {
        val app = context.applicationContext as RecapCutApp
        val dao = app.database.studioDao()
        val campaign = dao.getCampaignById(campaignId) ?: return
        executeCampaign(app, campaign, ignoreDailyLimit = ignoreScheduleGate)
    }

    private suspend fun executeCampaign(
        app: RecapCutApp,
        campaign: AutoPostCampaignEntity,
        ignoreDailyLimit: Boolean
    ) {
        val dao = app.database.studioDao()
        val now = System.currentTimeMillis()
        val keys = dao.getAllApiKeysOnce()
        val pages = dao.getAllFacebookPagesOnce()
        val targetPage: FacebookPageEntity? = pages.firstOrNull { it.pageId == campaign.facebookPageId }
            ?: pages.firstOrNull { it.isDefault }
            ?: pages.firstOrNull()

        if (keys.isEmpty()) {
            dao.updateCampaignStatus(campaign.id, now, "Skipped: Add an AI Studio key first.")
            return
        }
        if (targetPage == null) {
            dao.updateCampaignStatus(campaign.id, now, "Skipped: Connect a Facebook Page first.")
            return
        }

        if (!ignoreDailyLimit) {
            val postsToday = dao.countPagePostsSince(targetPage.pageId, now - 86_400_000L)
            val limit = campaign.dailyLimit.coerceIn(1, 15)
            if (postsToday >= limit) {
                dao.updateCampaignStatus(campaign.id, now, "Daily limit reached ($postsToday/$limit today)")
                return
            }
        }

        dao.updateCampaignStatus(campaign.id, now, "Searching fresh video on ${campaign.targetSource.take(28)}...")
        val ytDlp = YtDlpRepository(app, app.preferences)
        val gemini = GeminiApiClient(app)
        val fbClient = FacebookPageApiClient()

        val candidates = ytDlp.extractChannelOrSearchVideos(campaign.targetSource, maxResults = 14).getOrElse { err ->
            dao.updateCampaignStatus(campaign.id, System.currentTimeMillis(), "Fetch error: ${err.message}")
            return
        }

        // Strict deduplication: pick first videoId NOT already posted to this FB Page
        val nextCandidate = candidates.firstOrNull { (videoId, _) ->
            dao.countPostedMatch(videoId, targetPage.pageId) == 0
        }
        if (nextCandidate == null) {
            dao.updateCampaignStatus(
                campaign.id,
                System.currentTimeMillis(),
                "All recent videos already posted to ${targetPage.verifiedPageName.ifBlank { targetPage.label }}."
            )
            return
        }

        val (videoId, watchUrl) = nextCandidate
        dao.updateCampaignStatus(campaign.id, System.currentTimeMillis(), "Fetching video & captions ($videoId)...")
        val part = ytDlp.fetchVideoPart(watchUrl, partNumber = 1).getOrElse { err ->
            dao.updateCampaignStatus(campaign.id, System.currentTimeMillis(), "Video load failed: ${err.message}")
            return
        }

        val pipelineType = enumValueOrDefault(campaign.pipelineType, CampaignPipelineType.YT_CLIPPING)
        val language = enumValueOrDefault(campaign.languageName, RecapLanguage.ENGLISH)
        val quality = enumValueOrDefault(campaign.qualityName, RenderQuality.Q_720P)
        val voice = campaign.voiceName.ifBlank { "Charon" }

        var finalMp4Path: String? = null
        var finalTitle = part.title
        var finalDesc = part.title
        var isReels916 = true

        if (pipelineType == CampaignPipelineType.YT_CLIPPING) {
            val clipMode = enumValueOrDefault(campaign.clipModeName, ClipMode.WITH_FACECAM)
            val isWithFacecam = clipMode == ClipMode.WITH_FACECAM
            dao.updateCampaignStatus(campaign.id, System.currentTimeMillis(), "AI finding viral moment in ${part.title.take(28)}...")

            val moments = gemini.analyzeViralMoments(keys, part, isWithFacecam).getOrElse { err ->
                dao.updateCampaignStatus(campaign.id, System.currentTimeMillis(), "Moment scan failed: ${err.message}")
                return
            }
            val topMoment = moments.maxByOrNull { it.hookScore } ?: moments.first()
            val singleClipList = listOf(topMoment.copy(isSelected = true))
            val detectedAreas = gemini.detectFacecamAndGameplay(
                keys = keys,
                part = part,
                isWithFacecam = isWithFacecam
            ).getOrNull()
            val fallbackGameplayCrop = if (isWithFacecam) {
                CropRect(0.27f, 0.045f, 0.69f, 0.955f)
            } else {
                CropRect(0.08f, 0.07f, 0.8056f, 0.93f)
            }

            val clipReq = ClipBatchRequest(
                batchId = "cmp_${campaign.id}_${UUID.randomUUID().toString().take(5)}",
                part = part,
                clipMode = clipMode,
                clips = singleClipList,
                gameplayCropRect = detectedAreas?.gameplayRect ?: fallbackGameplayCrop,
                facecamCropRect = detectedAreas?.facecamRect ?: CropRect(0.70f, 0.04f, 0.97f, 0.307f),
                facecamPlacement = enumValueOrDefault(campaign.facecamPlacementName, FacecamPlacement.TOP),
                backgroundMode = enumValueOrDefault(campaign.clipBgModeName, ClipBackgroundMode.BLUR),
                captionFont = CaptionFontOption.LILITA_ONE,
                captionStyle = CaptionAnimationStyle.KARAOKE_POP,
                captionPosition = CaptionPosition(),
                captionSizeScale = 1.0f,
                captionColorTheme = CaptionColorTheme.RAINBOW_MIX,
                language = language,
                selectedVoice = voice,
                autoBgMusic = campaign.autoBgMusic,
                renderQuality = quality,
                runInBackground = true
            )

            dao.updateCampaignStatus(campaign.id, System.currentTimeMillis(), "Rendering viral clip: ${topMoment.title.take(30)}...")
            val clipPipeline = ClipRenderPipeline(app, ytDlp, gemini, dao)
            val entities = clipPipeline.executeClipBatch(clipReq)
            val firstEntity = entities.firstOrNull()
            if (firstEntity != null) {
                finalMp4Path = firstEntity.outputFilePath
                finalTitle = firstEntity.seoTitle.ifBlank { firstEntity.title }
                finalDesc = firstEntity.seoDescription
                isReels916 = true
            }
        } else {
            val aspectFormat = enumValueOrDefault(campaign.aspectFormatName, AspectFormat.SHORTS_9_16)
            val presetMode = enumValueOrDefault(campaign.presetModeName, RecapPresetMode.JUDGE_JUDY_RECREATE)
            val targetDuration = enumValueOrDefault(campaign.durationName, TargetDurationMinutes.ONE_MIN)

            val request = RenderJobRequest(
                projectId = "cmp_${campaign.id}_${UUID.randomUUID().toString().take(5)}",
                parts = listOf(part),
                aspectFormat = aspectFormat,
                cropRect = CropRect(),
                captionFont = CaptionFontOption.LILITA_ONE,
                captionStyle = CaptionAnimationStyle.KARAOKE_POP,
                captionPosition = CaptionPosition(),
                captionSizeScale = 1.0f,
                captionColorTheme = CaptionColorTheme.RAINBOW_MIX,
                motionEffect = MotionEffectMode.AUTO_MIX,
                transitionEffect = TransitionEffectMode.AUTO_MIX,
                selectedVoice = voice,
                presetMode = presetMode,
                creatorAttributionName = if (presetMode == RecapPresetMode.DOCUMENTARY_ANALYSIS) part.uploader else "",
                language = language,
                targetDuration = targetDuration,
                renderQuality = quality,
                runInBackground = true
            )

            dao.updateCampaignStatus(campaign.id, System.currentTimeMillis(), "Rendering Recap: ${part.title.take(30)}...")
            val recapPipeline = VideoRenderPipeline(app, ytDlp, gemini, dao)
            recapPipeline.executeRender(request)
            val completed = recapPipeline.state.value as? RenderProgressState.Completed
            if (completed != null) {
                finalMp4Path = completed.outputFilePath
                finalTitle = completed.seoTitle.ifBlank { completed.title }
                finalDesc = completed.seoDescription
                isReels916 = aspectFormat == AspectFormat.SHORTS_9_16
            }
        }

        val mp4Path = finalMp4Path
        if (mp4Path.isNullOrBlank() || !File(mp4Path).exists()) {
            dao.updateCampaignStatus(campaign.id, System.currentTimeMillis(), "Render did not produce MP4 output.")
            return
        }

        dao.updateCampaignStatus(campaign.id, System.currentTimeMillis(), "Publishing to ${targetPage.verifiedPageName.ifBlank { targetPage.label }}...")
        val publishRes = fbClient.publishVideoToPage(
            page = targetPage,
            mp4File = File(mp4Path),
            title = finalTitle,
            description = finalDesc,
            isReels916 = isReels916
        )

        if (publishRes.isSuccess) {
            val postId = publishRes.getOrNull().orEmpty()
            dao.insertPostedRecord(PostedSourceVideoEntity(videoId = videoId, pageId = targetPage.pageId))
            dao.markCampaignPostSuccess(
                id = campaign.id,
                runAtMs = System.currentTimeMillis(),
                statusMessage = "Posted \"${finalTitle.take(28)}\" to ${targetPage.verifiedPageName.ifBlank { targetPage.label }} ($postId)"
            )
            postCompletionNotification(
                context = app,
                pageName = targetPage.verifiedPageName.ifBlank { targetPage.label },
                videoTitle = finalTitle
            )
        } else {
            val errMsg = publishRes.exceptionOrNull()?.message ?: "Upload failed"
            dao.updateCampaignStatus(campaign.id, System.currentTimeMillis(), "FB Publish failed: $errMsg")
        }
    }

    private suspend fun runLegacyAutoPilot(app: RecapCutApp) {
        val dao = app.database.studioDao()
        val config = app.preferences.fbAutoPilotConfig.first()
        if (!config.enabled) return

        val keys = dao.getAllApiKeysOnce()
        val pages = dao.getAllFacebookPagesOnce()
        val targetPage = pages.firstOrNull { it.pageId == config.targetPageId }
            ?: pages.firstOrNull { it.isDefault }
            ?: pages.firstOrNull()
        if (keys.isEmpty() || targetPage == null) return

        val postsLast24h = dao.countPostsSince(System.currentTimeMillis() - 86_400_000L)
        if (postsLast24h >= config.dailyLimit.coerceIn(1, 10)) return

        val ytDlp = YtDlpRepository(app, app.preferences)
        val gemini = GeminiApiClient(app)
        val fbClient = FacebookPageApiClient()

        val searchResults = ytDlp.extractChannelOrSearchVideos(config.searchQuery, maxResults = 10).getOrNull() ?: return
        val nextCandidate = searchResults.firstOrNull { (videoId, _) ->
            dao.countPostedMatch(videoId, targetPage.pageId) == 0
        } ?: return

        val (videoId, watchUrl) = nextCandidate
        val part = ytDlp.fetchVideoPart(watchUrl, partNumber = 1).getOrNull() ?: return

        val aspectFormat = enumValueOrDefault(config.aspectFormatName, AspectFormat.SHORTS_9_16)
        val presetMode = enumValueOrDefault(config.presetModeName, RecapPresetMode.JUDGE_JUDY_RECREATE)
        val language = enumValueOrDefault(config.languageName, RecapLanguage.ENGLISH)
        val targetDuration = enumValueOrDefault(config.durationName, TargetDurationMinutes.ONE_MIN)
        val renderQuality = enumValueOrDefault(config.qualityName, RenderQuality.Q_720P)

        val request = RenderJobRequest(
            projectId = "ap_${UUID.randomUUID().toString().take(6)}",
            parts = listOf(part),
            aspectFormat = aspectFormat,
            cropRect = CropRect(),
            captionFont = CaptionFontOption.LILITA_ONE,
            captionStyle = CaptionAnimationStyle.KARAOKE_POP,
            captionPosition = CaptionPosition(),
            captionSizeScale = 1.0f,
            captionColorTheme = CaptionColorTheme.RAINBOW_MIX,
            motionEffect = MotionEffectMode.AUTO_MIX,
            transitionEffect = TransitionEffectMode.AUTO_MIX,
            selectedVoice = config.voiceName.ifBlank { "Charon" },
            presetMode = presetMode,
            creatorAttributionName = if (presetMode == RecapPresetMode.DOCUMENTARY_ANALYSIS) part.uploader else "",
            language = language,
            targetDuration = targetDuration,
            renderQuality = renderQuality,
            runInBackground = true
        )

        val dedicatedPipeline = VideoRenderPipeline(app, ytDlp, gemini, dao)
        dedicatedPipeline.executeRender(request)

        val completed = dedicatedPipeline.state.value as? RenderProgressState.Completed ?: return
        val publishRes = fbClient.publishVideoToPage(
            page = targetPage,
            mp4File = File(completed.outputFilePath),
            title = completed.seoTitle.ifBlank { completed.title },
            description = completed.seoDescription,
            isReels916 = aspectFormat == AspectFormat.SHORTS_9_16
        )

        if (publishRes.isSuccess) {
            dao.insertPostedRecord(PostedSourceVideoEntity(videoId = videoId, pageId = targetPage.pageId))
            postCompletionNotification(
                context = app,
                pageName = targetPage.verifiedPageName.ifBlank { targetPage.label },
                videoTitle = completed.seoTitle.ifBlank { completed.title }
            )
        }
    }

    private fun postCompletionNotification(
        context: Context,
        pageName: String,
        videoTitle: String
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val openIntent = PendingIntent.getActivity(
            context,
            8821,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, RecapCutApp.RENDER_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_recapcut)
            .setContentTitle("Auto-Posted to $pageName")
            .setContentText(videoTitle)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        val nm = context.getSystemService(NotificationManager::class.java)
        nm?.notify(AUTO_PILOT_NOTIF_ID, notif)
    }

    private inline fun <reified T : Enum<T>> enumValueOrDefault(name: String, fallback: T): T {
        return runCatching { enumValueOf<T>(name) }.getOrDefault(fallback)
    }

    companion object {
        private const val TAG = "FbAutoPilotJobService"
        private const val AUTO_PILOT_NOTIF_ID = 7049
    }
}
