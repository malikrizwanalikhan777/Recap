package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Publish
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.local.RenderedProjectEntity
import com.example.domain.model.RenderProgressState
import com.example.service.QueuedRenderTask
import com.example.service.RenderQueueSnapshot
import com.example.ui.components.AnimatedShimmerTrack
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioDarkBannerStart
import com.example.ui.theme.StudioError
import com.example.ui.theme.StudioIndigo
import com.example.ui.theme.StudioIndigoContainer
import com.example.ui.theme.StudioIvoryCard
import com.example.ui.theme.StudioSandContainer
import com.example.ui.theme.StudioStoneBorder
import com.example.ui.theme.StudioSubtleSurface
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioTeal
import com.example.ui.theme.StudioTealContainer
import java.io.File

@Composable
fun ExportsAndRenderScreen(
    renderState: RenderProgressState,
    renderQueueState: RenderQueueSnapshot = RenderQueueSnapshot(),
    projects: List<RenderedProjectEntity>,
    connectedFbPageCount: Int,
    isPostingToFb: Boolean,
    onCancelRender: () -> Unit,
    onRemoveQueuedTask: (String) -> Unit = {},
    onClearQueue: () -> Unit = {},
    onDeleteProject: (RenderedProjectEntity) -> Unit,
    onCreateNewProject: () -> Unit,
    onOpenFbSetup: () -> Unit,
    onAutoPostFacebook: (filePath: String, title: String, desc: String, isReels916: Boolean) -> Unit
) {
    val context = LocalContext.current
    var playingFilePath by remember { mutableStateOf<String?>(null) }

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            if (renderState !is RenderProgressState.Idle) {
                item(key = "active_render_card") {
                    ActiveRenderStatusCard(
                        renderState = renderState,
                        connectedFbPageCount = connectedFbPageCount,
                        isPostingToFb = isPostingToFb,
                        onCancelRender = onCancelRender,
                        onPlayOutput = { path -> playingFilePath = path },
                        onPublishYouTube = { path, title, desc ->
                            publishToPlatform(
                                context = context,
                                filePath = path,
                                seoTitle = title,
                                seoDescription = desc,
                                targetPackage = YOUTUBE_PACKAGE,
                                platformLabel = "YouTube"
                            )
                        },
                        onPublishFacebook = { path, title, desc ->
                            publishToPlatform(
                                context = context,
                                filePath = path,
                                seoTitle = title,
                                seoDescription = desc,
                                targetPackage = FACEBOOK_PACKAGE,
                                platformLabel = "Facebook"
                            )
                        },
                        onAutoPostFacebook = onAutoPostFacebook,
                        onShareOutput = { path, title, desc ->
                            publishToPlatform(
                                context = context,
                                filePath = path,
                                seoTitle = title,
                                seoDescription = desc,
                                targetPackage = null,
                                platformLabel = "Share"
                            )
                        }
                    )
                }
            }

            if (renderQueueState.queuedTasks.isNotEmpty()) {
                item(key = "background_queue_card") {
                    BackgroundQueueCard(
                        queuedTasks = renderQueueState.queuedTasks,
                        onRemoveTask = onRemoveQueuedTask,
                        onClearQueue = onClearQueue
                    )
                }
            }

            item(key = "library_header") {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Rendered Videos (${projects.size})",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = onOpenFbSetup,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Public,
                                contentDescription = null,
                                tint = StudioIndigo,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (connectedFbPageCount > 0) "FB Pages ($connectedFbPageCount)" else "FB Auto-Post",
                                color = StudioIndigo,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = onCreateNewProject,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("New Recap", maxLines = 1)
                        }
                    }
                }
            }

            if (projects.isEmpty() && renderState is RenderProgressState.Idle) {
                item(key = "empty_projects") {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(StudioIvoryCard)
                            .border(1.dp, StudioStoneBorder, RoundedCornerShape(22.dp))
                            .padding(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.VideoLibrary,
                            contentDescription = null,
                            tint = StudioTeal,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "No Rendered Videos Yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Paste a YouTube video link, customize captions & studio voice, and export in 360p/720p/1080p.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(projects, key = { it.id }) { project ->
                    val isReels = project.aspectFormatName.contains("9:16", ignoreCase = true) ||
                        project.aspectFormatName.contains("Shorts", ignoreCase = true)
                    val seoTitle = project.seoTitle.ifBlank { project.title }
                    val seoDesc = project.seoDescription.ifBlank { project.hookSummary }
                    ProjectLibraryCard(
                        project = project,
                        connectedFbPageCount = connectedFbPageCount,
                        isPostingToFb = isPostingToFb,
                        onPlay = { playingFilePath = project.outputFilePath },
                        onPublishYouTube = {
                            publishToPlatform(
                                context = context,
                                filePath = project.outputFilePath,
                                seoTitle = seoTitle,
                                seoDescription = seoDesc,
                                targetPackage = YOUTUBE_PACKAGE,
                                platformLabel = "YouTube"
                            )
                        },
                        onPublishFacebook = {
                            publishToPlatform(
                                context = context,
                                filePath = project.outputFilePath,
                                seoTitle = seoTitle,
                                seoDescription = seoDesc,
                                targetPackage = FACEBOOK_PACKAGE,
                                platformLabel = "Facebook"
                            )
                        },
                        onAutoPostFacebook = {
                            onAutoPostFacebook(project.outputFilePath, seoTitle, seoDesc, isReels)
                        },
                        onShare = {
                            publishToPlatform(
                                context = context,
                                filePath = project.outputFilePath,
                                seoTitle = seoTitle,
                                seoDescription = seoDesc,
                                targetPackage = null,
                                platformLabel = "Share"
                            )
                        },
                        onDelete = { onDeleteProject(project) }
                    )
                }
            }
        }
    }

    playingFilePath?.let { path ->
        FullMp4PlayerDialog(
            filePath = path,
            onDismiss = { playingFilePath = null }
        )
    }
}

@Composable
private fun ActiveRenderStatusCard(
    renderState: RenderProgressState,
    connectedFbPageCount: Int,
    isPostingToFb: Boolean,
    onCancelRender: () -> Unit,
    onPlayOutput: (String) -> Unit,
    onPublishYouTube: (String, String, String) -> Unit,
    onPublishFacebook: (String, String, String) -> Unit,
    onAutoPostFacebook: (String, String, String, Boolean) -> Unit,
    onShareOutput: (String, String, String) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = StudioIvoryCard),
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, StudioStoneBorder, RoundedCornerShape(22.dp))
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            when (renderState) {
                is RenderProgressState.Running -> {
                    val animatedProgress by animateFloatAsState(
                        targetValue = (renderState.progressPercent / 100f).coerceIn(0f, 1f),
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        ),
                        label = "render_progress_bar"
                    )
                    val animatedPercent by animateIntAsState(
                        targetValue = renderState.progressPercent.coerceIn(0, 100),
                        animationSpec = tween(durationMillis = 420),
                        label = "render_progress_pct"
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            CircularProgressIndicator(
                                color = StudioCoral,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = renderState.stepTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Step ${renderState.stepIndex} of ${renderState.totalSteps} • $animatedPercent%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = StudioTeal,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        IconButton(
                            onClick = onCancelRender,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("cancel_render_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Cancel,
                                contentDescription = "Cancel render",
                                tint = StudioError
                            )
                        }
                    }

                    AnimatedShimmerTrack(
                        fraction = animatedProgress,
                        accentColor = StudioTeal,
                        trackColor = StudioSandContainer,
                        barHeight = 11.dp
                    )

                    Text(
                        text = renderState.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    val steps = remember {
                        listOf(
                            1 to "Fetching Video & Story Context",
                            2 to "Generating Title, Hook & Narration",
                            3 to "Preparing Visuals & Scenes",
                            4 to "Generating Voiceover & Word Sync",
                            5 to "Rendering Transitions & Effects",
                            6 to "Saving Final Video"
                        )
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(StudioSubtleSurface)
                            .border(1.dp, StudioStoneBorder.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                            .padding(12.dp)
                    ) {
                        steps.forEach { (stepNum, label) ->
                            val isDone = renderState.stepIndex > stepNum
                            val isCurrent = renderState.stepIndex == stepNum
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                when {
                                    isDone -> Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = StudioSuccess,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    isCurrent -> CircularProgressIndicator(
                                        color = StudioCoral,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    else -> Box(
                                        modifier = Modifier
                                            .size(15.dp)
                                            .padding(4.dp)
                                            .clip(CircleShape)
                                            .background(StudioStoneBorder)
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = when {
                                        isDone -> StudioSuccess
                                        isCurrent -> StudioCoral
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = renderState.generatedScript != null) {
                        val script = renderState.generatedScript
                        if (script != null) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(StudioSubtleSurface)
                                    .border(1.dp, StudioStoneBorder.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = "Title: ${script.seoTitle.ifBlank { script.title }}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = StudioAmber
                                )
                                if (script.plaintiffName.isNotBlank() || script.defendantName.isNotBlank()) {
                                    Text(
                                        text = "Plaintiff: ${script.plaintiffName} | Defendant: ${script.defendantName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StudioTeal
                                    )
                                }
                                Text(
                                    text = script.hook,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                is RenderProgressState.Completed -> {
                    val context = LocalContext.current
                    val displaySeoTitle = renderState.seoTitle.ifBlank { renderState.title }
                    val displaySeoDesc = renderState.seoDescription.ifBlank { renderState.script.hook }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = StudioSuccess,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Video Ready & Saved to Gallery!",
                                style = MaterialTheme.typography.titleMedium,
                                color = StudioSuccess
                            )
                            Text(
                                text = "${renderState.title} • ${renderState.durationSec.toInt()}s • Movies/RecapCut",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    SeoMetadataBox(
                        seoTitle = displaySeoTitle,
                        seoDescription = displaySeoDesc,
                        onCopyTitle = { copyToClipboard(context, "SEO Title", displaySeoTitle) },
                        onCopyDescription = { copyToClipboard(context, "SEO Description", displaySeoDesc) }
                    )

                    Button(
                        onClick = { onPlayOutput(renderState.outputFilePath) },
                        colors = ButtonDefaults.buttonColors(containerColor = StudioCoral),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("play_completed_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White)
                        Spacer(Modifier.width(6.dp))
                        Text("Watch Rendered Video", color = Color.White, fontWeight = FontWeight.Bold)
                    }

                    Button(
                        onClick = {
                            onAutoPostFacebook(renderState.outputFilePath, displaySeoTitle, displaySeoDesc, true)
                        },
                        enabled = !isPostingToFb,
                        colors = ButtonDefaults.buttonColors(containerColor = StudioIndigo),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("autopost_fb_completed_button")
                    ) {
                        if (isPostingToFb) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Posting to Facebook Page...", color = Color.White)
                        } else {
                            Icon(Icons.Default.Public, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (connectedFbPageCount > 0) "Auto-Post to Your FB Page" else "Auto-Post to Your FB Page (1-Time Setup)",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = { onPublishYouTube(renderState.outputFilePath, displaySeoTitle, displaySeoDesc) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD92D20)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1.2f)
                                .height(48.dp)
                                .testTag("publish_youtube_completed_button")
                        ) {
                            Icon(Icons.Default.Publish, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Publish YT", color = Color.White, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { onPublishFacebook(renderState.outputFilePath, displaySeoTitle, displaySeoDesc) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text("FB App", color = StudioTeal, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { onShareOutput(renderState.outputFilePath, displaySeoTitle, displaySeoDesc) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Share", tint = StudioIndigo, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                is RenderProgressState.Failed -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = StudioError,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Render Failed",
                                style = MaterialTheme.typography.titleSmall,
                                color = StudioError
                            )
                            Text(
                                text = renderState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                RenderProgressState.Cancelled -> {
                    Text(
                        text = "Render was cancelled.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                RenderProgressState.Idle -> Unit
            }
        }
    }
}

@Composable
private fun BackgroundQueueCard(
    queuedTasks: List<QueuedRenderTask>,
    onRemoveTask: (String) -> Unit,
    onClearQueue: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = StudioIvoryCard),
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, StudioTeal.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Background Queue (${queuedTasks.size} waiting)",
                        style = MaterialTheme.typography.titleSmall,
                        color = StudioTeal,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Runs automatically one after another in background",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onClearQueue,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("clear_render_queue_button")
                ) {
                    Text("Clear", color = StudioError, style = MaterialTheme.typography.labelMedium)
                }
            }

            queuedTasks.forEachIndexed { index, task ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioSubtleSurface)
                        .border(1.dp, StudioStoneBorder.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (task.isClipBatch) StudioTealContainer else StudioAmber.copy(alpha = 0.16f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = if (task.isClipBatch) "YT Clip #${index + 1}" else "Recap #${index + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (task.isClipBatch) StudioTeal else StudioAmber
                        )
                    }
                    Text(
                        text = task.displayTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { onRemoveTask(task.id) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("remove_queued_task_${task.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Cancel,
                            contentDescription = "Remove queued project",
                            tint = StudioError,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProjectLibraryCard(
    project: RenderedProjectEntity,
    connectedFbPageCount: Int,
    isPostingToFb: Boolean,
    onPlay: () -> Unit,
    onPublishYouTube: () -> Unit,
    onPublishFacebook: () -> Unit,
    onAutoPostFacebook: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var showSeoDrawer by remember { mutableStateOf(false) }
    val displaySeoTitle = project.seoTitle.ifBlank { project.title }
    val displaySeoDesc = project.seoDescription.ifBlank { project.hookSummary }

    val kenBurnsTransition = rememberInfiniteTransition(label = "lib_thumb_${project.id}")
    val kenBurnsProgress by kenBurnsTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4500), RepeatMode.Reverse),
        label = "lib_kb_zoom"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(StudioIvoryCard)
            .border(1.dp, StudioStoneBorder, RoundedCornerShape(22.dp))
            .padding(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onPlay)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(width = 92.dp, height = 62.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(StudioSubtleSurface)
            ) {
                if (project.thumbnailUrl.isNotBlank()) {
                    AsyncImage(
                        model = project.thumbnailUrl,
                        contentDescription = project.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val s = 1.0f + 0.08f * kenBurnsProgress
                                scaleX = s
                                scaleY = s
                            }
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(StudioDarkBannerStart.copy(alpha = 0.85f))
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Play ${project.title}",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displaySeoTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(StudioIndigoContainer)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = project.qualityLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioIndigo
                        )
                    }
                    Text(
                        text = "${project.aspectFormatName} • ${project.durationSec.toInt()}s",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            IconButton(
                onClick = { showSeoDrawer = !showSeoDrawer },
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = if (showSeoDrawer) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = "SEO & Publish options",
                    tint = StudioCoral
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete video", tint = StudioError)
            }
        }

        AnimatedVisibility(visible = showSeoDrawer) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = 10.dp)
            ) {
                SeoMetadataBox(
                    seoTitle = displaySeoTitle,
                    seoDescription = displaySeoDesc,
                    onCopyTitle = { copyToClipboard(context, "SEO Title", displaySeoTitle) },
                    onCopyDescription = { copyToClipboard(context, "SEO Description", displaySeoDesc) }
                )

                Button(
                    onClick = onAutoPostFacebook,
                    enabled = !isPostingToFb,
                    colors = ButtonDefaults.buttonColors(containerColor = StudioIndigo),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    Icon(Icons.Default.Public, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (connectedFbPageCount > 0) "Auto-Post to Your FB Page" else "Auto-Post to FB Page (Setup)",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = onPublishYouTube,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD92D20)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1.2f)
                            .height(44.dp)
                    ) {
                        Icon(Icons.Default.Publish, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Publish YT", color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = onPublishFacebook,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                    ) {
                        Text("FB App", color = StudioTeal, style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = onShare,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.height(44.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Share", tint = StudioIndigo, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SeoMetadataBox(
    seoTitle: String,
    seoDescription: String,
    onCopyTitle: () -> Unit,
    onCopyDescription: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StudioSubtleSurface)
            .border(1.dp, StudioStoneBorder, RoundedCornerShape(16.dp))
            .padding(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "AUTO SEO TITLE",
                style = MaterialTheme.typography.labelSmall,
                color = StudioTeal,
                fontWeight = FontWeight.Bold
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onCopyTitle)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Copy SEO Title", tint = StudioCoral, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(4.dp))
                Text("Copy Title", style = MaterialTheme.typography.labelSmall, color = StudioCoral)
            }
        }
        Text(
            text = seoTitle,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )

        if (seoDescription.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            ) {
                Text(
                    text = "SEO DESCRIPTION & TAGS",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioTeal,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onCopyDescription)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy Description", tint = StudioCoral, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copy Desc", style = MaterialTheme.typography.labelSmall, color = StudioCoral)
                }
            }
            Text(
                text = seoDescription,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FullMp4PlayerDialog(
    filePath: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val player = remember(filePath) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(File(filePath).toURI().toString()))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(Unit) {
        onDispose { player.release() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = StudioDarkBannerStart,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .border(1.dp, StudioStoneBorder, RoundedCornerShape(24.dp))
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            this.player = player
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 10f)
                        .clip(RoundedCornerShape(16.dp))
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCoral),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Close Player", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private const val YOUTUBE_PACKAGE = "com.google.android.youtube"
private const val FACEBOOK_PACKAGE = "com.facebook.katana"

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label copied!", Toast.LENGTH_SHORT).show()
}

private fun publishToPlatform(
    context: Context,
    filePath: String,
    seoTitle: String,
    seoDescription: String,
    targetPackage: String?,
    platformLabel: String
) {
    val file = File(filePath)
    if (!file.exists()) {
        Toast.makeText(context, "Rendered video file not found.", Toast.LENGTH_SHORT).show()
        return
    }
    val combinedCopy = buildString {
        if (seoTitle.isNotBlank()) appendLine(seoTitle)
        if (seoDescription.isNotBlank()) {
            appendLine()
            append(seoDescription)
        }
    }.trim()
    if (combinedCopy.isNotBlank()) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("SEO Title & Description", combinedCopy))
        Toast.makeText(
            context,
            "SEO Title & Description copied — ready for $platformLabel!",
            Toast.LENGTH_SHORT
        ).show()
    }

    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val baseIntent = Intent(Intent.ACTION_SEND).apply {
        type = "video/mp4"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TITLE, seoTitle)
        putExtra(Intent.EXTRA_SUBJECT, seoTitle)
        putExtra(Intent.EXTRA_TEXT, combinedCopy)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    if (targetPackage != null) {
        val targeted = Intent(baseIntent).setPackage(targetPackage)
        val launched = runCatching {
            if (targeted.resolveActivity(context.packageManager) != null) {
                context.startActivity(targeted)
                true
            } else {
                false
            }
        }.getOrDefault(false)
        if (launched) return
    }

    context.startActivity(Intent.createChooser(baseIntent, "Publish RecapCut Video"))
}
