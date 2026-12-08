package com.example.service

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.RecapCutApp
import com.example.data.gemini.GeminiApiClient
import com.example.data.ytdlp.YtDlpRepository
import com.example.domain.model.ClipBatchRequest
import com.example.domain.model.RenderJobRequest
import com.example.domain.model.RenderProgressState
import com.example.engine.ClipRenderPipeline
import com.example.engine.VideoRenderPipeline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface QueuedRenderTask {
    val id: String
    val displayTitle: String
    val isClipBatch: Boolean

    data class RecapTask(
        override val id: String,
        override val displayTitle: String,
        val request: RenderJobRequest
    ) : QueuedRenderTask {
        override val isClipBatch: Boolean = false
    }

    data class ClipBatchTask(
        override val id: String,
        override val displayTitle: String,
        val request: ClipBatchRequest
    ) : QueuedRenderTask {
        override val isClipBatch: Boolean = true
    }
}

data class RenderQueueSnapshot(
    val activeTaskTitle: String? = null,
    val activeIsClipBatch: Boolean = false,
    val queuedTasks: List<QueuedRenderTask> = emptyList()
)

object RenderCoordinator {
    @Volatile
    private var videoPipeline: VideoRenderPipeline? = null

    @Volatile
    private var clipPipeline: ClipRenderPipeline? = null

    private val _unifiedState = MutableStateFlow<RenderProgressState>(RenderProgressState.Idle)
    val unifiedState: StateFlow<RenderProgressState> = _unifiedState.asStateFlow()

    private val _queueSnapshot = MutableStateFlow(RenderQueueSnapshot())
    val queueSnapshot: StateFlow<RenderQueueSnapshot> = _queueSnapshot.asStateFlow()

    private val queueLock = Any()
    private val taskQueue = ArrayDeque<QueuedRenderTask>()

    @Volatile
    private var currentTask: QueuedRenderTask? = null

    fun getVideoPipeline(context: Context): VideoRenderPipeline {
        return videoPipeline ?: synchronized(this) {
            videoPipeline ?: run {
                val app = context.applicationContext as RecapCutApp
                val ytDlp = YtDlpRepository(app, app.preferences)
                val gemini = GeminiApiClient(app)
                VideoRenderPipeline(app, ytDlp, gemini, app.database.studioDao()).also { p ->
                    videoPipeline = p
                }
            }
        }
    }

    fun getClipPipeline(context: Context): ClipRenderPipeline {
        return clipPipeline ?: synchronized(this) {
            clipPipeline ?: run {
                val app = context.applicationContext as RecapCutApp
                val ytDlp = YtDlpRepository(app, app.preferences)
                val gemini = GeminiApiClient(app)
                ClipRenderPipeline(app, ytDlp, gemini, app.database.studioDao()).also { p ->
                    clipPipeline = p
                }
            }
        }
    }

    fun stateFlow(@Suppress("UNUSED_PARAMETER") context: Context): StateFlow<RenderProgressState> = unifiedState

    fun queueFlow(@Suppress("UNUSED_PARAMETER") context: Context): StateFlow<RenderQueueSnapshot> = queueSnapshot

    fun publishUnifiedState(state: RenderProgressState) {
        _unifiedState.value = state
    }

    fun startRender(context: Context, request: RenderJobRequest) {
        val rawTitle = request.customScript?.title?.takeIf { it.isNotBlank() }
            ?: request.parts.firstOrNull()?.title?.takeIf { it.isNotBlank() }
            ?: "Recap Video"
        val task = QueuedRenderTask.RecapTask(
            id = request.projectId,
            displayTitle = rawTitle,
            request = request
        )
        enqueueTask(context, task, request.runInBackground)
    }

    fun startClipBatch(context: Context, request: ClipBatchRequest) {
        val title = "YT Clips (${request.clips.size}): ${request.part.title}"
        val task = QueuedRenderTask.ClipBatchTask(
            id = request.batchId,
            displayTitle = title,
            request = request
        )
        enqueueTask(context, task, request.runInBackground)
    }

    private fun enqueueTask(context: Context, task: QueuedRenderTask, runInBackground: Boolean) {
        synchronized(queueLock) {
            taskQueue.addLast(task)
            refreshQueueSnapshotLocked()
        }
        val intent = Intent(context, RenderForegroundService::class.java).apply {
            action = RenderForegroundService.ACTION_PROCESS_QUEUE
        }
        if (runInBackground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    internal fun pollNextTask(): QueuedRenderTask? = synchronized(queueLock) {
        val next = taskQueue.removeFirstOrNull()
        currentTask = next
        refreshQueueSnapshotLocked()
        next
    }

    internal fun onQueueWorkerFinished() {
        synchronized(queueLock) {
            currentTask = null
            refreshQueueSnapshotLocked()
        }
    }

    fun removeQueuedTask(taskId: String) {
        synchronized(queueLock) {
            taskQueue.removeAll { it.id == taskId }
            refreshQueueSnapshotLocked()
        }
    }

    fun clearPendingQueue() {
        synchronized(queueLock) {
            taskQueue.clear()
            refreshQueueSnapshotLocked()
        }
    }

    fun cancelRender(context: Context) {
        val hasMoreQueued: Boolean
        val activeIsClip: Boolean
        synchronized(queueLock) {
            hasMoreQueued = taskQueue.isNotEmpty()
            activeIsClip = currentTask?.isClipBatch == true
        }
        if (activeIsClip) {
            getClipPipeline(context).cancelCurrentRender()
        } else {
            getVideoPipeline(context).cancelCurrentRender()
        }
        if (!hasMoreQueued) {
            _unifiedState.value = RenderProgressState.Cancelled
            val intent = Intent(context, RenderForegroundService::class.java).apply {
                action = RenderForegroundService.ACTION_CANCEL
            }
            context.startService(intent)
        }
    }

    fun cancelAllRenders(context: Context) {
        synchronized(queueLock) {
            taskQueue.clear()
            refreshQueueSnapshotLocked()
        }
        getClipPipeline(context).cancelCurrentRender()
        getVideoPipeline(context).cancelCurrentRender()
        _unifiedState.value = RenderProgressState.Cancelled
        val intent = Intent(context, RenderForegroundService::class.java).apply {
            action = RenderForegroundService.ACTION_CANCEL
        }
        context.startService(intent)
    }

    private fun refreshQueueSnapshotLocked() {
        _queueSnapshot.value = RenderQueueSnapshot(
            activeTaskTitle = currentTask?.displayTitle,
            activeIsClipBatch = currentTask?.isClipBatch == true,
            queuedTasks = taskQueue.toList()
        )
    }
}

class RenderForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var queueWorkerJob: Job? = null

    @Volatile
    private var lastNotificationTitle: String = "Preparing RecapCut queue..."

    @Volatile
    private var lastNotificationProgress: Int = 5

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                RenderCoordinator.clearPendingQueue()
                RenderCoordinator.getVideoPipeline(this).cancelCurrentRender()
                RenderCoordinator.getClipPipeline(this).cancelCurrentRender()
                RenderCoordinator.onQueueWorkerFinished()
                RenderCoordinator.publishUnifiedState(RenderProgressState.Cancelled)
                queueWorkerJob?.cancel()
                queueWorkerJob = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_PROCESS_QUEUE, ACTION_START_CLIPS, ACTION_START_RECAP, null -> {
                val queuedCount = RenderCoordinator.queueSnapshot.value.queuedTasks.size
                val initialTitle = if (queueWorkerJob?.isActive == true) {
                    val base = lastNotificationTitle.substringAfter("] ").ifBlank { "Rendering video..." }
                    if (queuedCount > 0) "[$queuedCount queued] $base" else base
                } else {
                    "Preparing background studio queue..."
                }
                startForegroundWithNotification(initialTitle, lastNotificationProgress)

                if (queueWorkerJob?.isActive == true) {
                    return START_NOT_STICKY
                }

                queueWorkerJob = serviceScope.launch {
                    try {
                        while (isActive) {
                            val task = RenderCoordinator.pollNextTask() ?: break
                            when (task) {
                                is QueuedRenderTask.ClipBatchTask -> {
                                    val pipeline = RenderCoordinator.getClipPipeline(this@RenderForegroundService)
                                    pipeline.resetState()
                                    val collectorJob = launch {
                                        pipeline.state.collect { st ->
                                            if (st !is RenderProgressState.Idle) {
                                                RenderCoordinator.publishUnifiedState(st)
                                            }
                                        }
                                    }
                                    val taskJob = launch {
                                        pipeline.executeClipBatch(
                                            request = task.request,
                                            onNotificationUpdate = { title, pct ->
                                                val remaining = RenderCoordinator.queueSnapshot.value.queuedTasks.size
                                                val text = if (remaining > 0) "[$remaining queued] $title" else title
                                                updateNotification(text, pct)
                                            }
                                        )
                                    }
                                    pipeline.attachJob(taskJob)
                                    runCatching { taskJob.join() }
                                    collectorJob.cancel()
                                }

                                is QueuedRenderTask.RecapTask -> {
                                    val pipeline = RenderCoordinator.getVideoPipeline(this@RenderForegroundService)
                                    pipeline.resetState()
                                    val collectorJob = launch {
                                        pipeline.state.collect { st ->
                                            if (st !is RenderProgressState.Idle) {
                                                RenderCoordinator.publishUnifiedState(st)
                                            }
                                        }
                                    }
                                    val taskJob = launch {
                                        pipeline.executeRender(task.request) { title, pct ->
                                            val remaining = RenderCoordinator.queueSnapshot.value.queuedTasks.size
                                            val text = if (remaining > 0) "[$remaining queued] $title" else title
                                            updateNotification(text, pct)
                                        }
                                    }
                                    pipeline.attachJob(taskJob)
                                    runCatching { taskJob.join() }
                                    collectorJob.cancel()
                                }
                            }
                        }
                    } finally {
                        RenderCoordinator.onQueueWorkerFinished()
                        lastNotificationProgress = 5
                        stopForeground(STOP_FOREGROUND_DETACH)
                        stopSelf()
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundWithNotification(title: String, progress: Int) {
        lastNotificationTitle = title
        lastNotificationProgress = progress
        val notification = buildNotification(title, progress)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(title: String, progress: Int) {
        lastNotificationTitle = title
        lastNotificationProgress = progress
        val nm = getSystemService(android.app.NotificationManager::class.java)
        nm?.notify(NOTIFICATION_ID, buildNotification(title, progress))
    }

    private fun buildNotification(title: String, progress: Int) = run {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE
        )
        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, RenderForegroundService::class.java).apply { action = ACTION_CANCEL },
            PendingIntent.FLAG_IMMUTABLE
        )
        NotificationCompat.Builder(this, RecapCutApp.RENDER_CHANNEL_ID)
            .setContentTitle("RecapCut Studio")
            .setContentText(title)
            .setSmallIcon(R.drawable.ic_stat_recapcut)
            .setProgress(100, progress.coerceIn(0, 100), progress <= 5)
            .setOngoing(progress < 100)
            .setContentIntent(openIntent)
            .addAction(0, "Cancel All", cancelIntent)
            .build()
    }

    override fun onDestroy() {
        queueWorkerJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_PROCESS_QUEUE = "com.example.action.RENDER_QUEUE_PROCESS"
        const val ACTION_START_RECAP = "com.example.action.RENDER_START"
        const val ACTION_START_CLIPS = "com.example.action.CLIP_BATCH_START"
        const val ACTION_CANCEL = "com.example.action.RENDER_CANCEL"
        private const val NOTIFICATION_ID = 7041
    }
}
