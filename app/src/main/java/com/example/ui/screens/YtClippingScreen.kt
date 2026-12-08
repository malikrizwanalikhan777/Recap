package com.example.ui.screens

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.ytdlp.StreamPlaybackHelper
import com.example.domain.model.CaptionAnimationStyle
import com.example.domain.model.CaptionColorTheme
import com.example.domain.model.CaptionFontOption
import com.example.domain.model.CaptionPosition
import com.example.domain.model.CaptionPresetPosition
import com.example.domain.model.ClipBackgroundMode
import com.example.domain.model.ClipMode
import com.example.domain.model.CropRect
import com.example.domain.model.FacecamPlacement
import com.example.domain.model.GeminiVoiceCatalog
import com.example.domain.model.RecapLanguage
import com.example.domain.model.RenderQuality
import com.example.ui.YtClipUiState
import com.example.ui.components.AnimatedProcessingBar
import com.example.ui.components.AnimatedWordCaptionsOverlay
import com.example.ui.components.SelectablePill
import com.example.ui.components.StudioColorSwatch
import com.example.ui.components.StudioFontChip
import com.example.ui.components.TintedOptionCard
import com.example.ui.theme.LilitaOneFontFamily
import com.example.ui.theme.LuckiestGuyFontFamily
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioCoralContainer
import com.example.ui.theme.StudioDarkBannerStart
import com.example.ui.theme.StudioError
import com.example.ui.theme.StudioIndigo
import com.example.ui.theme.StudioIvoryCard
import com.example.ui.theme.StudioStoneBorder
import com.example.ui.theme.StudioSubtleSurface
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioTeal
import com.example.ui.theme.StudioTealContainer
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.roundToInt

private val CLIP_COLOR_SWATCHES = listOf(
    0xFF10141C.toInt(),
    0xFF1F1638.toInt(),
    0xFF0E2A2F.toInt(),
    0xFF33141B.toInt(),
    0xFF1C2331.toInt(),
    0xFF000000.toInt()
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun YtClippingScreen(
    uiState: YtClipUiState,
    onUpdateUrl: (String) -> Unit,
    onFetchVideo: () -> Unit,
    onSetClipMode: (ClipMode) -> Unit,
    onUpdateGameplayCrop: (CropRect) -> Unit,
    onUpdateFacecamCrop: (CropRect) -> Unit,
    onSetFacecamPlacement: (FacecamPlacement) -> Unit,
    onSetBackgroundMode: (ClipBackgroundMode) -> Unit,
    onSetBackgroundColor: (Int) -> Unit,
    onSetCaptionFont: (CaptionFontOption) -> Unit,
    onSetCaptionStyle: (CaptionAnimationStyle) -> Unit,
    onSetCaptionSizeScale: (Float) -> Unit,
    onSetCaptionColorTheme: (CaptionColorTheme) -> Unit,
    onSetCaptionPresetPosition: (CaptionPresetPosition) -> Unit,
    onDragCaptionPosition: (Float, Float) -> Unit,
    onSetLanguage: (RecapLanguage) -> Unit,
    onSelectVoice: (String) -> Unit,
    onSetAutoBgMusic: (Boolean) -> Unit,
    onSetQuality: (RenderQuality) -> Unit,
    onAutoDetectAreas: (Double?) -> Unit,
    onAnalyzeViralMoments: () -> Unit,
    onToggleMomentSelection: (String) -> Unit,
    onSelectAllMoments: (Boolean) -> Unit,
    onGenerateClips: () -> Unit,
    onResetCropBoxes: () -> Unit = {},
    onRetryPreview: () -> Unit = {}
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val fetchedPart = uiState.fetchedPart
    var previewPlaybackError by remember { mutableStateOf<String?>(null) }
    var isPreviewBuffering by remember { mutableStateOf(false) }

    val exoPlayer = remember(context) {
        StreamPlaybackHelper.buildPreviewExoPlayer(context).apply {
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = true
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isPreviewBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    previewPlaybackError = null
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isPreviewBuffering = false
                previewPlaybackError = error.errorCodeName
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    LaunchedEffect(fetchedPart?.preview720pUrl) {
        val url = fetchedPart?.preview720pUrl ?: return@LaunchedEffect
        previewPlaybackError = null
        StreamPlaybackHelper.setPreviewMediaUrl(exoPlayer, url)
    }

    var isPlaying by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(1L) }
    var activePreviewMomentId by remember { mutableStateOf<String?>(null) }
    var activeClipWindowMs by remember { mutableStateOf<Pair<Long, Long>?>(null) }

    LaunchedEffect(fetchedPart?.videoId) {
        activePreviewMomentId = null
        activeClipWindowMs = null
    }

    LaunchedEffect(exoPlayer, fetchedPart, activeClipWindowMs) {
        while (true) {
            isPlaying = exoPlayer.isPlaying
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            positionMs = pos
            durationMs = exoPlayer.duration.takeIf { it > 0 }
                ?: ((fetchedPart?.durationSeconds ?: 60.0) * 1000.0).toLong().coerceAtLeast(1L)
            val win = activeClipWindowMs
            if (win != null && exoPlayer.isPlaying && pos >= win.second) {
                exoPlayer.seekTo(win.first)
            }
            delay(180L)
        }
    }

    DisposableEffect(Unit) {
        onDispose { exoPlayer.release() }
    }

    val kenBurnsTransition = rememberInfiniteTransition(label = "clip_ken_burns")
    val kenBurnsProgress by kenBurnsTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4200), RepeatMode.Reverse),
        label = "clip_kb_zoom"
    )

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            // 1. Link Paste & Fetch Card
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioIvoryCard),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, StudioStoneBorder, RoundedCornerShape(22.dp))
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.ContentCut,
                            contentDescription = null,
                            tint = StudioCoral,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "YT Clipping • Long Video to Shorts",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Turn podcasts, gaming & long videos into viral 9:16 Shorts clips",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedTextField(
                        value = uiState.sourceUrl,
                        onValueChange = onUpdateUrl,
                        label = { Text("Paste Long YouTube Video URL") },
                        placeholder = { Text("https://youtube.com/watch?v=...") },
                        leadingIcon = { Icon(Icons.Default.Link, contentDescription = null, tint = StudioTeal) },
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    clipboard.getText()?.text?.let(onUpdateUrl)
                                },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Default.ContentPaste, contentDescription = "Paste link", tint = StudioCoral)
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("yt_clip_url_input")
                    )

                    AnimatedVisibility(visible = uiState.fetchError != null) {
                        Text(
                            text = uiState.fetchError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioError
                        )
                    }

                    AnimatedVisibility(visible = uiState.isFetching) {
                        AnimatedProcessingBar(
                            message = uiState.fetchStageMessage.ifBlank { "Fetching video & captions..." },
                            progressPercent = uiState.fetchProgressPercent
                        )
                    }

                    Button(
                        onClick = onFetchVideo,
                        enabled = !uiState.isFetching && uiState.sourceUrl.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = StudioCoral),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("yt_clip_fetch_button")
                    ) {
                        if (uiState.isFetching) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Fetching (${uiState.fetchProgressPercent.coerceIn(1, 100)}%)...", color = Color.White)
                        } else {
                            Text(
                                text = if (fetchedPart == null) "Fetch Video" else "Fetch New Video",
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            if (fetchedPart != null) {
                // 2. Clip Mode Selector (Pattern 2: TintedOptionCard)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ClipMode.entries.forEach { mode ->
                        val selected = uiState.clipMode == mode
                        TintedOptionCard(
                            selected = selected,
                            onClick = { onSetClipMode(mode) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("clip_mode_${mode.name}")
                        ) {
                            Text(
                                text = mode.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (selected) StudioCoral else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = mode.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // 3. Top Live Source Video + Interactive Selector Boxes
                Card(
                    colors = CardDefaults.cardColors(containerColor = StudioDarkBannerStart),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, StudioStoneBorder, RoundedCornerShape(22.dp))
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (uiState.clipMode == ClipMode.WITH_FACECAM) {
                                    "Drag & 4-Corner Resize: Gameplay + Facecam"
                                } else {
                                    "Drag & 4-Corner Resize: Clip Selector"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = StudioTealContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(6.dp))
                            IconButton(
                                onClick = onResetCropBoxes,
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("reset_crop_boxes_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Reset boxes",
                                    tint = StudioTealContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            OutlinedButton(
                                onClick = {
                                    val posSec = (exoPlayer.currentPosition / 1000.0).takeIf { it > 1.0 }
                                    onAutoDetectAreas(posSec)
                                },
                                enabled = !uiState.isDetectingAreas,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                    horizontal = 10.dp,
                                    vertical = 4.dp
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("auto_detect_facecam_button")
                            ) {
                                if (uiState.isDetectingAreas) {
                                    CircularProgressIndicator(
                                        color = StudioAmber,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Detecting...", style = MaterialTheme.typography.labelSmall, color = StudioAmber)
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.AutoAwesome,
                                        contentDescription = "Auto-detect facecam and gameplay",
                                        tint = StudioAmber,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text("Auto-Detect", style = MaterialTheme.typography.labelSmall, color = StudioAmber, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        AnimatedVisibility(visible = uiState.isDetectingAreas) {
                            AnimatedProcessingBar(
                                message = uiState.areaDetectMessage ?: "Scanning facecam & gameplay...",
                                progressPercent = uiState.detectProgressPercent,
                                accentColor = StudioAmber
                            )
                        }

                        AnimatedVisibility(visible = uiState.areaDetectMessage != null && !uiState.isDetectingAreas) {
                            Text(
                                text = uiState.areaDetectMessage.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (uiState.areaDetectMessage?.startsWith("Auto-Detect failed") == true) StudioError else Color(0xFF4ADE80)
                            )
                        }

                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.Black)
                        ) {
                            val stageW = constraints.maxWidth.toFloat()
                            val stageH = constraints.maxHeight.toFloat()

                            AndroidView(
                                factory = { ctx ->
                                    PlayerView(ctx).apply {
                                        this.player = exoPlayer
                                        useController = false
                                        setKeepContentOnPlayerReset(true)
                                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                        layoutParams = FrameLayout.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT
                                        )
                                    }
                                },
                                update = { view ->
                                    if (view.player !== exoPlayer) {
                                        view.player = exoPlayer
                                    }
                                },
                                onRelease = { view ->
                                    if (view.player === exoPlayer) {
                                        view.player = null
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )

                            if (isPreviewBuffering) {
                                CircularProgressIndicator(
                                    color = StudioTeal,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(30.dp)
                                )
                            } else if (previewPlaybackError != null) {
                                OutlinedButton(
                                    onClick = {
                                        previewPlaybackError = null
                                        StreamPlaybackHelper.setPreviewMediaUrl(exoPlayer, fetchedPart.preview720pUrl)
                                        onRetryPreview()
                                    },
                                    modifier = Modifier.align(Alignment.Center)
                                ) {
                                    Text("Tap to Retry Preview", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                }
                            }

                            val gpRatioLabel = formatCropAspectLabel(uiState.gameplayCropRect, stageW, stageH)
                            val fcRatioLabel = formatCropAspectLabel(uiState.facecamCropRect, stageW, stageH)

                            InteractiveSelectorBox(
                                label = if (uiState.clipMode == ClipMode.WITH_FACECAM) "GAMEPLAY $gpRatioLabel" else "CLIP $gpRatioLabel",
                                rect = uiState.gameplayCropRect,
                                borderColor = StudioTeal,
                                stageWidth = stageW,
                                stageHeight = stageH,
                                onUpdate = onUpdateGameplayCrop
                            )

                            if (uiState.clipMode == ClipMode.WITH_FACECAM) {
                                InteractiveSelectorBox(
                                    label = "FACECAM $fcRatioLabel",
                                    rect = uiState.facecamCropRect,
                                    borderColor = StudioAmber,
                                    stageWidth = stageW,
                                    stageHeight = stageH,
                                    onUpdate = onUpdateFacecamCrop
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            IconButton(
                                onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause" else "Play",
                                    tint = StudioCoral
                                )
                            }
                            Slider(
                                value = (positionMs.toFloat() / durationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f),
                                onValueChange = { frac ->
                                    activeClipWindowMs = null
                                    activePreviewMomentId = null
                                    exoPlayer.seekTo((frac * durationMs).toLong())
                                },
                                colors = SliderDefaults.colors(
                                    thumbColor = StudioCoral,
                                    activeTrackColor = StudioCoral,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${formatSeconds((positionMs / 1000.0))} / ${formatSeconds(fetchedPart.durationSeconds)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                        }

                        Text(
                            text = "9:16 Shorts Output Preview • Hold & drag caption anywhere inside frame",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFFBBF24)
                        )

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            BoxWithConstraints(
                                modifier = Modifier
                                    .widthIn(max = 230.dp)
                                    .fillMaxWidth()
                                    .aspectRatio(9f / 16f)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(
                                        when (uiState.backgroundMode) {
                                            ClipBackgroundMode.SOLID_COLOR -> Color(uiState.backgroundColorArgb)
                                            else -> Color(0xFF12161F)
                                        }
                                    )
                                    .border(1.5.dp, StudioCoral.copy(alpha = 0.75f), RoundedCornerShape(18.dp))
                            ) {
                                val outW = constraints.maxWidth.toFloat()
                                val outH = constraints.maxHeight.toFloat()

                                if (uiState.backgroundMode == ClipBackgroundMode.SCREENSHOT_THUMBNAIL ||
                                    uiState.backgroundMode == ClipBackgroundMode.BLUR
                                ) {
                                    AsyncImage(
                                        model = fetchedPart.thumbnailUrl,
                                        contentDescription = "Shorts backdrop preview",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                val s = 1.0f + 0.08f * kenBurnsProgress
                                                scaleX = s
                                                scaleY = s
                                            }
                                            .alpha(if (uiState.backgroundMode == ClipBackgroundMode.BLUR) 0.35f else 0.72f)
                                    )
                                }

                                val density = LocalDensity.current
                                val gpPixelRatio = ((uiState.gameplayCropRect.widthFraction * 16f) /
                                    (uiState.gameplayCropRect.heightFraction * 9f).coerceAtLeast(0.08f)).coerceIn(0.45f, 3.0f)

                                if (uiState.clipMode == ClipMode.WITHOUT_FACECAM) {
                                    val centerH = (outW / gpPixelRatio).coerceIn(outH * 0.25f, outH * 0.94f)
                                    val centerW = (centerH * gpPixelRatio).coerceAtMost(outW)
                                    val gpW = with(density) { centerW.toDp() }
                                    val gpH = with(density) { centerH.toDp() }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .size(width = gpW, height = gpH)
                                            .background(Color(0xFF0E141E))
                                            .border(1.5.dp, StudioTeal)
                                    ) {
                                        AsyncImage(
                                            model = fetchedPart.thumbnailUrl,
                                            contentDescription = "Center clip frame",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Text(
                                            text = "CLIP ${formatCropAspectLabel(uiState.gameplayCropRect, 16f, 9f)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color(0xAA000000))
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                } else {
                                    val fcPixelRatio = ((uiState.facecamCropRect.widthFraction * 16f) /
                                        (uiState.facecamCropRect.heightFraction * 9f).coerceAtLeast(0.08f))
                                        .coerceIn(0.45f, 3.6f)
                                    val rawFcH = outW / fcPixelRatio
                                    val rawGpH = outW / gpPixelRatio
                                    val rawSum = (rawFcH + rawGpH).coerceAtLeast(1f)
                                    val gapPx = if (rawSum >= outH * 0.96f) 0f else with(density) { 1.5.dp.toPx() }
                                    val scale = ((outH - gapPx) / rawSum).coerceAtMost(1f)
                                    val fcHPx = rawFcH * scale
                                    val gpHPx = rawGpH * scale
                                    val fcWPx = (fcHPx * fcPixelRatio).coerceAtMost(outW)
                                    val gpWPx = (gpHPx * gpPixelRatio).coerceAtMost(outW)
                                    val fcW = with(density) { fcWPx.toDp() }
                                    val fcH = with(density) { fcHPx.toDp() }
                                    val gpW = with(density) { gpWPx.toDp() }
                                    val gpH = with(density) { gpHPx.toDp() }
                                    val gapDp = with(density) { gapPx.toDp() }

                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(gapDp, Alignment.CenterVertically),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        if (uiState.facecamPlacement == FacecamPlacement.TOP) {
                                            PreviewBandBox(
                                                label = "FACECAM ${formatCropAspectLabel(uiState.facecamCropRect, 16f, 9f)}",
                                                thumbUrl = fetchedPart.thumbnailUrl,
                                                borderColor = StudioAmber,
                                                modifier = Modifier.size(width = fcW, height = fcH)
                                            )
                                            PreviewBandBox(
                                                label = "GAMEPLAY ${formatCropAspectLabel(uiState.gameplayCropRect, 16f, 9f)}",
                                                thumbUrl = fetchedPart.thumbnailUrl,
                                                borderColor = StudioTeal,
                                                modifier = Modifier.size(width = gpW, height = gpH)
                                            )
                                        } else {
                                            PreviewBandBox(
                                                label = "GAMEPLAY ${formatCropAspectLabel(uiState.gameplayCropRect, 16f, 9f)}",
                                                thumbUrl = fetchedPart.thumbnailUrl,
                                                borderColor = StudioTeal,
                                                modifier = Modifier.size(width = gpW, height = gpH)
                                            )
                                            PreviewBandBox(
                                                label = "FACECAM ${formatCropAspectLabel(uiState.facecamCropRect, 16f, 9f)}",
                                                thumbUrl = fetchedPart.thumbnailUrl,
                                                borderColor = StudioAmber,
                                                modifier = Modifier.size(width = fcW, height = fcH)
                                            )
                                        }
                                    }
                                }

                                ClipDraggableCaptionPreview(
                                    captionPosition = uiState.captionPosition,
                                    captionFont = uiState.captionFont,
                                    captionStyle = uiState.captionStyle,
                                    captionSizeScale = uiState.captionSizeScale,
                                    captionColorTheme = uiState.captionColorTheme,
                                    stageWidth = outW,
                                    stageHeight = outH,
                                    onDragDelta = onDragCaptionPosition
                                )
                            }
                        }
                    }
                }

                // 4. Mode-Specific Settings Card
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
                        Text(
                            text = "Top & Bottom Shorts Background",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ClipBackgroundMode.entries.forEach { bgMode ->
                                SelectablePill(
                                    label = bgMode.displayName,
                                    selected = uiState.backgroundMode == bgMode,
                                    onClick = { onSetBackgroundMode(bgMode) }
                                )
                            }
                        }

                        AnimatedVisibility(visible = uiState.backgroundMode == ClipBackgroundMode.SOLID_COLOR) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                CLIP_COLOR_SWATCHES.forEach { argb ->
                                    StudioColorSwatch(
                                        color = Color(argb),
                                        selected = uiState.backgroundColorArgb == argb,
                                        onClick = { onSetBackgroundColor(argb) }
                                    )
                                }
                            }
                        }

                        if (uiState.clipMode == ClipMode.WITH_FACECAM) {
                            Text(
                                text = "Facecam Position",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                FacecamPlacement.entries.forEach { place ->
                                    SelectablePill(
                                        label = place.displayName,
                                        selected = uiState.facecamPlacement == place,
                                        onClick = { onSetFacecamPlacement(place) },
                                        leadingIcon = Icons.Default.Face,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("facecam_place_${place.name}")
                                    )
                                }
                            }

                            Text(
                                text = "Captions Language (Facecam Clips)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Adapts on-screen captions to selected language (audio stays original)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                RecapLanguage.entries.forEach { lang ->
                                    SelectablePill(
                                        label = lang.displayName,
                                        selected = uiState.language == lang,
                                        onClick = { onSetLanguage(lang) },
                                        modifier = Modifier.testTag("facecam_caption_lang_${lang.name}")
                                    )
                                }
                            }
                        } else {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(StudioTealContainer.copy(alpha = 0.65f))
                                    .border(1.dp, StudioTeal.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                    .padding(10.dp)
                            ) {
                                Icon(Icons.Default.VolumeOff, contentDescription = null, tint = StudioTeal, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "Original video audio muted • Voiceover clarity locked at 1.2x",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioTeal,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(StudioSubtleSurface)
                                    .border(1.dp, StudioStoneBorder, RoundedCornerShape(16.dp))
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = StudioCoral, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text("Auto Background Music", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                                        Text("Adds subtle ambient beat under narration", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Switch(
                                    checked = uiState.autoBgMusic,
                                    onCheckedChange = onSetAutoBgMusic,
                                    colors = SwitchDefaults.colors(checkedTrackColor = StudioCoral)
                                )
                            }

                            Text(
                                text = "Narration & Captions Language",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                RecapLanguage.entries.forEach { lang ->
                                    SelectablePill(
                                        label = lang.displayName,
                                        selected = uiState.language == lang,
                                        onClick = { onSetLanguage(lang) }
                                    )
                                }
                            }

                            Text(
                                text = "Voice Model (Fixed 1.2x Clarity)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                GeminiVoiceCatalog.allVoices.forEach { v ->
                                    SelectablePill(
                                        label = "${v.displayName} (${v.gender.label})",
                                        selected = uiState.selectedVoice == v.apiName,
                                        onClick = { onSelectVoice(v.apiName) },
                                        leadingIcon = Icons.Default.GraphicEq
                                    )
                                }
                            }
                        }
                    }
                }

                // 5. Captions Styling + Size + Quality Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = StudioIvoryCard),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, StudioStoneBorder, RoundedCornerShape(22.dp))
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text(
                            text = "Captions Style, Size & Export Quality",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            CaptionFontOption.entries.forEach { fontOpt ->
                                val fontFamily = if (fontOpt == CaptionFontOption.LILITA_ONE) LilitaOneFontFamily else LuckiestGuyFontFamily
                                StudioFontChip(
                                    label = fontOpt.displayName,
                                    badge = fontOpt.badge,
                                    sampleText = "VIRAL CLIP",
                                    fontFamily = fontFamily,
                                    selected = uiState.captionFont == fontOpt,
                                    onClick = { onSetCaptionFont(fontOpt) },
                                    selectedAccent = StudioIndigo,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            CaptionAnimationStyle.entries.forEach { style ->
                                SelectablePill(
                                    label = style.displayName,
                                    selected = uiState.captionStyle == style,
                                    onClick = { onSetCaptionStyle(style) }
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Caption Size (${(uiState.captionSizeScale * 100).roundToInt()}%)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(
                                    CaptionPresetPosition.TOP,
                                    CaptionPresetPosition.CENTER,
                                    CaptionPresetPosition.BOTTOM
                                ).forEach { pos ->
                                    SelectablePill(
                                        label = pos.displayName,
                                        selected = uiState.captionPosition.preset == pos,
                                        onClick = { onSetCaptionPresetPosition(pos) }
                                    )
                                }
                            }
                        }
                        Slider(
                            value = uiState.captionSizeScale,
                            onValueChange = onSetCaptionSizeScale,
                            valueRange = 0.75f..1.45f,
                            colors = SliderDefaults.colors(thumbColor = StudioCoral, activeTrackColor = StudioCoral)
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CaptionColorTheme.entries.forEach { theme ->
                                SelectablePill(
                                    label = theme.displayName,
                                    selected = uiState.captionColorTheme == theme,
                                    onClick = { onSetCaptionColorTheme(theme) },
                                    leadingDotColor = Color(theme.highlightArgb)
                                )
                            }
                        }

                        Text(
                            text = "Export Quality",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            RenderQuality.entries.forEach { q ->
                                SelectablePill(
                                    label = q.label,
                                    selected = uiState.renderQuality == q,
                                    onClick = { onSetQuality(q) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // 6. Viral Moments AI Detector + Batch Checkbox List
                Card(
                    colors = CardDefaults.cardColors(containerColor = StudioIvoryCard),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, StudioStoneBorder, RoundedCornerShape(22.dp))
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        val expectedQuota = if (uiState.clipMode == ClipMode.WITH_FACECAM) {
                            max(5, ((fetchedPart.durationSeconds / 3600.0) * 5.0).roundToInt()).coerceIn(5, 25)
                        } else {
                            5
                        }
                        Text(
                            text = "Viral Moments Finder",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (uiState.clipMode == ClipMode.WITH_FACECAM) {
                                "Scans full video & finds at least $expectedQuota viral clips (5+ per 60 min • 45–60s max each)"
                            } else {
                                "Finds up to 5 top viral moments & writes synchronized ${uiState.language.displayName} narration"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        AnimatedVisibility(visible = uiState.isAnalyzingMoments) {
                            AnimatedProcessingBar(
                                message = uiState.analyzeStageMessage.ifBlank { "Scanning Viral Highlights..." },
                                progressPercent = uiState.analyzeProgressPercent
                            )
                        }

                        Button(
                            onClick = onAnalyzeViralMoments,
                            enabled = !uiState.isAnalyzingMoments,
                            colors = ButtonDefaults.buttonColors(containerColor = StudioTeal),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("analyze_viral_moments_button")
                        ) {
                            if (uiState.isAnalyzingMoments) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Scanning (${uiState.analyzeProgressPercent.coerceIn(1, 100)}%)...", color = Color.White)
                            } else {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Analyze Viral Moments", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }

                        AnimatedVisibility(visible = uiState.analyzeError != null) {
                            Text(
                                text = uiState.analyzeError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioError
                            )
                        }

                        if (uiState.viralMoments.isNotEmpty()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                val selectedCount = uiState.viralMoments.count { it.isSelected }
                                Text(
                                    text = "$selectedCount / ${uiState.viralMoments.size} Clips Selected",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = StudioTeal
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { onSelectAllMoments(true) }, shape = RoundedCornerShape(12.dp)) {
                                        Text("All")
                                    }
                                    OutlinedButton(onClick = { onSelectAllMoments(false) }, shape = RoundedCornerShape(12.dp)) {
                                        Text("Clear")
                                    }
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                uiState.viralMoments.forEach { moment ->
                                    val isThisClipPlaying = activePreviewMomentId == moment.id && isPlaying
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(
                                                when {
                                                    activePreviewMomentId == moment.id -> StudioTealContainer.copy(alpha = 0.55f)
                                                    moment.isSelected -> StudioCoralContainer.copy(alpha = 0.55f)
                                                    else -> StudioSubtleSurface
                                                }
                                            )
                                            .border(
                                                width = if (activePreviewMomentId == moment.id || moment.isSelected) 1.5.dp else 1.dp,
                                                color = when {
                                                    activePreviewMomentId == moment.id -> StudioTeal
                                                    moment.isSelected -> StudioCoral
                                                    else -> StudioStoneBorder
                                                },
                                                shape = RoundedCornerShape(16.dp)
                                            )
                                            .clickable { onToggleMomentSelection(moment.id) }
                                            .padding(10.dp)
                                    ) {
                                        Checkbox(
                                            checked = moment.isSelected,
                                            onCheckedChange = { onToggleMomentSelection(moment.id) },
                                            colors = CheckboxDefaults.colors(checkedColor = StudioCoral)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(StudioTealContainer)
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        text = "${formatSeconds(moment.startSec)} - ${formatSeconds(moment.endSec)}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = StudioTeal
                                                    )
                                                }
                                                Text(
                                                    text = "Score ${moment.hookScore}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = StudioAmber,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            Spacer(Modifier.height(3.dp))
                                            Text(
                                                text = moment.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (moment.viralReason.isNotBlank()) {
                                                Text(
                                                    text = moment.viralReason,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(4.dp))
                                        IconButton(
                                            onClick = {
                                                if (isThisClipPlaying) {
                                                    exoPlayer.pause()
                                                } else {
                                                    val sMs = (moment.startSec * 1000.0).toLong().coerceAtLeast(0L)
                                                    val eMs = (moment.endSec * 1000.0).toLong().coerceAtLeast(sMs + 5_000L)
                                                    activePreviewMomentId = moment.id
                                                    activeClipWindowMs = sMs to eMs
                                                    exoPlayer.seekTo(sMs)
                                                    exoPlayer.playWhenReady = true
                                                    exoPlayer.play()
                                                }
                                            },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(CircleShape)
                                                .background(if (isThisClipPlaying) StudioTeal else StudioCoralContainer)
                                                .testTag("play_moment_${moment.id}")
                                        ) {
                                            Icon(
                                                imageVector = if (isThisClipPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                contentDescription = if (isThisClipPlaying) "Pause clip preview" else "Play clip preview",
                                                tint = if (isThisClipPlaying) Color.White else StudioCoral
                                            )
                                        }
                                    }
                                }
                            }

                            val chosenCount = uiState.viralMoments.count { it.isSelected }
                            Button(
                                onClick = onGenerateClips,
                                enabled = chosenCount > 0,
                                colors = ButtonDefaults.buttonColors(containerColor = StudioCoral),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("generate_clips_button")
                            ) {
                                Icon(Icons.Default.ContentCut, contentDescription = null, tint = Color.White)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Generate $chosenCount Shorts Clip(s) & Save",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewBandBox(
    label: String,
    thumbUrl: String,
    borderColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .border(1.5.dp, borderColor)
            .background(Color(0xFF101319))
    ) {
        AsyncImage(
            model = thumbUrl,
            contentDescription = label,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xAA000000))
                .padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

private enum class SelectorDragHandle {
    MOVE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT
}

private fun formatCropAspectLabel(
    rect: CropRect,
    stageWidth: Float,
    stageHeight: Float
): String {
    val pxW = (rect.widthFraction * stageWidth).coerceAtLeast(1f)
    val pxH = (rect.heightFraction * stageHeight).coerceAtLeast(1f)
    val ratio = pxW / pxH
    val presets = listOf(
        "9:16" to (9f / 16f),
        "2:3" to (2f / 3f),
        "9:11" to (9f / 11f),
        "3:4" to (3f / 4f),
        "4:5" to (4f / 5f),
        "1:1" to 1f,
        "5:4" to (5f / 4f),
        "4:3" to (4f / 3f),
        "3:2" to (3f / 2f),
        "16:9" to (16f / 9f),
        "9:5" to (9f / 5f),
        "2:1" to 2f
    )
    val closest = presets.minByOrNull { kotlin.math.abs(it.second - ratio) / it.second }
    if (closest != null && kotlin.math.abs(closest.second - ratio) / closest.second <= 0.045f) {
        return closest.first
    }
    return if (ratio >= 1f) {
        val wVal = (ratio * 5f).roundToInt().coerceIn(5, 16)
        "$wVal:5"
    } else {
        val hVal = (9f / ratio).roundToInt().coerceIn(9, 20)
        "9:$hVal"
    }
}

@Composable
private fun InteractiveSelectorBox(
    label: String,
    rect: CropRect,
    borderColor: Color,
    stageWidth: Float,
    stageHeight: Float,
    onUpdate: (CropRect) -> Unit
) {
    if (stageWidth <= 0f || stageHeight <= 0f) return
    val density = LocalDensity.current
    val currentRect by rememberUpdatedState(rect)
    val currentOnUpdate by rememberUpdatedState(onUpdate)

    Canvas(modifier = Modifier.fillMaxSize()) {
        val leftPx = rect.left * size.width
        val topPx = rect.top * size.height
        val wPx = rect.widthFraction * size.width
        val hPx = rect.heightFraction * size.height
        val rightPx = leftPx + wPx
        val bottomPx = topPx + hPx

        drawRect(
            color = borderColor.copy(alpha = 0.09f),
            topLeft = Offset(leftPx, topPx),
            size = Size(wPx, hPx)
        )
        drawRect(
            color = borderColor,
            topLeft = Offset(leftPx, topPx),
            size = Size(wPx, hPx),
            style = Stroke(width = 2.5.dp.toPx())
        )

        val handleR = 6.5.dp.toPx()
        val ringStroke = Stroke(width = 1.8.dp.toPx())
        listOf(
            Offset(leftPx, topPx),
            Offset(rightPx, topPx),
            Offset(leftPx, bottomPx),
            Offset(rightPx, bottomPx)
        ).forEach { corner ->
            drawCircle(color = borderColor, radius = handleR, center = corner)
            drawCircle(color = Color.White, radius = handleR, center = corner, style = ringStroke)
        }
    }

    val padPx = with(density) { 14.dp.toPx() }
    val touchCornerRadiusPx = with(density) { 26.dp.toPx() }
    val boxLeftPx = rect.left * stageWidth
    val boxTopPx = rect.top * stageHeight
    val boxWPx = rect.widthFraction * stageWidth
    val boxHPx = rect.heightFraction * stageHeight

    val hitLeftPx = (boxLeftPx - padPx).coerceAtLeast(0f)
    val hitTopPx = (boxTopPx - padPx).coerceAtLeast(0f)
    val hitRightPx = (boxLeftPx + boxWPx + padPx).coerceAtMost(stageWidth)
    val hitBottomPx = (boxTopPx + boxHPx + padPx).coerceAtMost(stageHeight)
    val hitW = (hitRightPx - hitLeftPx).coerceAtLeast(1f)
    val hitH = (hitBottomPx - hitTopPx).coerceAtLeast(1f)

    val hitLeftDp = with(density) { hitLeftPx.toDp() }
    val hitTopDp = with(density) { hitTopPx.toDp() }
    val hitWDp = with(density) { hitW.toDp() }
    val hitHDp = with(density) { hitH.toDp() }

    val labelOffsetX = with(density) { (boxLeftPx - hitLeftPx + 6f).coerceAtLeast(0f).toDp() }
    val labelOffsetY = with(density) { (boxTopPx - hitTopPx + 6f).coerceAtLeast(0f).toDp() }

    Box(
        modifier = Modifier
            .offset(x = hitLeftDp, y = hitTopDp)
            .size(width = hitWDp, height = hitHDp)
            .pointerInput(stageWidth, stageHeight) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()

                    val r0 = currentRect
                    val curLeft = r0.left * stageWidth - hitLeftPx
                    val curTop = r0.top * stageHeight - hitTopPx
                    val curRight = r0.right * stageWidth - hitLeftPx
                    val curBottom = r0.bottom * stageHeight - hitTopPx
                    val curW = (curRight - curLeft).coerceAtLeast(1f)
                    val curH = (curBottom - curTop).coerceAtLeast(1f)
                    val effectiveRadius = minOf(touchCornerRadiusPx, minOf(curW, curH) * 0.42f + padPx * 0.65f)

                    val corners = listOf(
                        SelectorDragHandle.TOP_LEFT to Offset(curLeft, curTop),
                        SelectorDragHandle.TOP_RIGHT to Offset(curRight, curTop),
                        SelectorDragHandle.BOTTOM_LEFT to Offset(curLeft, curBottom),
                        SelectorDragHandle.BOTTOM_RIGHT to Offset(curRight, curBottom)
                    )
                    val nearestCorner = corners.minByOrNull { (_, pt) ->
                        (down.position - pt).getDistance()
                    }
                    val activeMode = if (nearestCorner != null &&
                        (down.position - nearestCorner.second).getDistance() <= effectiveRadius
                    ) {
                        nearestCorner.first
                    } else {
                        SelectorDragHandle.MOVE
                    }

                    drag(down.id) { change ->
                        val delta = change.positionChange()
                        change.consume()
                        val r = currentRect
                        val dx = delta.x / stageWidth
                        val dy = delta.y / stageHeight
                        val minSize = 0.08f
                        val updated = when (activeMode) {
                            SelectorDragHandle.MOVE -> {
                                val w = r.widthFraction
                                val h = r.heightFraction
                                val newLeft = (r.left + dx).coerceIn(0f, (1f - w).coerceAtLeast(0f))
                                val newTop = (r.top + dy).coerceIn(0f, (1f - h).coerceAtLeast(0f))
                                CropRect(newLeft, newTop, newLeft + w, newTop + h)
                            }
                            SelectorDragHandle.TOP_LEFT -> {
                                val newLeft = (r.left + dx).coerceIn(0f, (r.right - minSize).coerceAtLeast(0f))
                                val newTop = (r.top + dy).coerceIn(0f, (r.bottom - minSize).coerceAtLeast(0f))
                                r.copy(left = newLeft, top = newTop)
                            }
                            SelectorDragHandle.TOP_RIGHT -> {
                                val newRight = (r.right + dx).coerceIn((r.left + minSize).coerceAtMost(1f), 1f)
                                val newTop = (r.top + dy).coerceIn(0f, (r.bottom - minSize).coerceAtLeast(0f))
                                r.copy(right = newRight, top = newTop)
                            }
                            SelectorDragHandle.BOTTOM_LEFT -> {
                                val newLeft = (r.left + dx).coerceIn(0f, (r.right - minSize).coerceAtLeast(0f))
                                val newBottom = (r.bottom + dy).coerceIn((r.top + minSize).coerceAtMost(1f), 1f)
                                r.copy(left = newLeft, bottom = newBottom)
                            }
                            SelectorDragHandle.BOTTOM_RIGHT -> {
                                val newRight = (r.right + dx).coerceIn((r.left + minSize).coerceAtMost(1f), 1f)
                                val newBottom = (r.bottom + dy).coerceIn((r.top + minSize).coerceAtMost(1f), 1f)
                                r.copy(right = newRight, bottom = newBottom)
                            }
                        }
                        currentOnUpdate(updated)
                    }
                }
            }
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.Black,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            modifier = Modifier
                .offset(x = labelOffsetX, y = labelOffsetY)
                .clip(RoundedCornerShape(6.dp))
                .background(borderColor.copy(alpha = 0.94f))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun ClipDraggableCaptionPreview(
    captionPosition: CaptionPosition,
    captionFont: CaptionFontOption,
    captionStyle: CaptionAnimationStyle,
    captionSizeScale: Float,
    captionColorTheme: CaptionColorTheme,
    stageWidth: Float,
    stageHeight: Float,
    onDragDelta: (Float, Float) -> Unit
) {
    if (stageWidth <= 0f || stageHeight <= 0f) return
    val infiniteTransition = rememberInfiniteTransition(label = "clip_caption_loop")
    val wordCycle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(tween(1500), RepeatMode.Restart),
        label = "clip_word_cycle"
    )
    var pillSize by remember { mutableStateOf(IntSize(140, 44)) }
    val fontFamily = if (captionFont == CaptionFontOption.LILITA_ONE) {
        LilitaOneFontFamily
    } else {
        LuckiestGuyFontFamily
    }
    val words = remember(captionStyle) {
        if (captionStyle == CaptionAnimationStyle.KARAOKE_POP) {
            listOf("INSANE", "CLUTCH", "MOMENT!")
        } else {
            listOf("Insane", "clutch", "moment!")
        }
    }
    val activeIdx = wordCycle.toInt().coerceIn(0, words.lastIndex)

    val offsetX = (captionPosition.xFraction * stageWidth - pillSize.width / 2f)
        .roundToInt().coerceIn(4, (stageWidth.toInt() - pillSize.width - 4).coerceAtLeast(4))
    val offsetY = (captionPosition.yFraction * stageHeight - pillSize.height / 2f)
        .roundToInt().coerceIn(4, (stageHeight.toInt() - pillSize.height - 4).coerceAtLeast(4))

    Box(
        modifier = Modifier
            .offset { IntOffset(offsetX, offsetY) }
            .onSizeChanged { pillSize = it }
            .widthIn(max = 205.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xCC06080C), Color(0xEE020306))
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
            .pointerInput(stageWidth, stageHeight) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDragDelta(dragAmount.x / stageWidth, dragAmount.y / stageHeight)
                }
            }
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("clip_draggable_caption")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.DragIndicator, contentDescription = "Move caption", tint = StudioAmber, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(4.dp))
            AnimatedWordCaptionsOverlay(
                words = words,
                activeWordIndex = activeIdx,
                fontFamily = fontFamily,
                fontSize = (13f * captionSizeScale).sp,
                highlightColorForIndex = { Color(captionColorTheme.highlightArgb) }
            )
        }
    }
}

private fun formatSeconds(sec: Double): String {
    val total = sec.toInt().coerceAtLeast(0)
    val hrs = total / 3600
    val mins = (total % 3600) / 60
    val secs = total % 60
    return if (hrs > 0) "%d:%02d:%02d".format(hrs, mins, secs) else "%02d:%02d".format(mins, secs)
}
