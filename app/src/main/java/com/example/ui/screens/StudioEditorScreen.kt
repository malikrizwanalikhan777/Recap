package com.example.ui.screens

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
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
import com.example.domain.model.AspectFormat
import com.example.domain.model.CaptionAnimationStyle
import com.example.domain.model.CaptionColorTheme
import com.example.domain.model.CaptionFontOption
import com.example.domain.model.CaptionPresetPosition
import com.example.domain.model.CropRect
import com.example.domain.model.GeminiVoiceCatalog
import com.example.domain.model.MotionEffectMode
import com.example.domain.model.RecapLanguage
import com.example.domain.model.RecapPresetMode
import com.example.domain.model.RenderQuality
import com.example.domain.model.TargetDurationMinutes
import com.example.domain.model.TransitionEffectMode
import com.example.domain.model.VoiceGender
import com.example.ui.StudioUiState
import com.example.ui.components.AnimatedProcessingBar
import com.example.ui.components.AnimatedWordCaptionsOverlay
import com.example.ui.components.SelectablePill
import com.example.ui.components.StudioFontChip
import com.example.ui.components.TintedOptionCard
import com.example.ui.theme.LilitaOneFontFamily
import com.example.ui.theme.LuckiestGuyFontFamily
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioCoralContainer
import com.example.ui.theme.StudioDarkBannerEnd
import com.example.ui.theme.StudioDarkBannerStart
import com.example.ui.theme.StudioIndigo
import com.example.ui.theme.StudioIvoryCard
import com.example.ui.theme.StudioStoneBorder
import com.example.ui.theme.StudioSubtleSurface
import com.example.ui.theme.StudioTeal
import com.example.ui.theme.StudioTealContainer
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun StudioEditorScreen(
    uiState: StudioUiState,
    onSelectPreviewPart: (Int) -> Unit,
    onSetAspectFormat: (AspectFormat) -> Unit,
    onUpdateCropRect: (CropRect) -> Unit,
    onResetCrop: () -> Unit,
    onSetCaptionFont: (CaptionFontOption) -> Unit,
    onSetCaptionStyle: (CaptionAnimationStyle) -> Unit,
    onSetCaptionSizeScale: (Float) -> Unit,
    onSetCaptionColorTheme: (CaptionColorTheme) -> Unit,
    onSetCaptionPresetPosition: (CaptionPresetPosition) -> Unit,
    onDragCaptionPosition: (Float, Float) -> Unit,
    onSetMotionEffect: (MotionEffectMode) -> Unit,
    onSetTransitionEffect: (TransitionEffectMode) -> Unit,
    onSetVoiceGenderFilter: (VoiceGender?) -> Unit,
    onSelectVoice: (String) -> Unit,
    onTestVoice: (String) -> Unit,
    onSetPresetMode: (RecapPresetMode) -> Unit,
    onSetCreatorAttributionName: (String) -> Unit,
    onSetLanguage: (RecapLanguage) -> Unit,
    onSetDuration: (TargetDurationMinutes) -> Unit,
    onSetQuality: (RenderQuality) -> Unit,
    onSetBackgroundRender: (Boolean) -> Unit,
    onPreviewScript: () -> Unit,
    onGenerateAndRender: () -> Unit,
    onRetryPreview: (Int) -> Unit = {}
) {
    val context = LocalContext.current
    val activePart = uiState.fetchedParts.getOrNull(uiState.activePreviewPartIndex)
        ?: uiState.fetchedParts.firstOrNull()

    if (activePart == null) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Text("No video loaded yet. Paste a YouTube link first.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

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

    LaunchedEffect(activePart.preview720pUrl) {
        previewPlaybackError = null
        StreamPlaybackHelper.setPreviewMediaUrl(exoPlayer, activePart.preview720pUrl)
    }

    var isPlaying by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(1L) }

    LaunchedEffect(exoPlayer) {
        while (true) {
            isPlaying = exoPlayer.isPlaying
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.takeIf { it > 0 } ?: (activePart.durationSeconds * 1000).toLong().coerceAtLeast(1L)
            delay(250L)
        }
    }

    DisposableEffect(Unit) {
        onDispose { exoPlayer.release() }
    }

    val kenBurnsTransition = rememberInfiniteTransition(label = "editor_ken_burns")
    val kenBurnsProgress by kenBurnsTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4200), RepeatMode.Reverse),
        label = "editor_kb_zoom"
    )

    var showScriptSheet by remember { mutableStateOf(false) }

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (uiState.fetchedParts.size > 1) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    uiState.fetchedParts.forEachIndexed { idx, part ->
                        SelectablePill(
                            label = "Part ${part.partNumber}: ${part.title.take(18)}",
                            selected = idx == uiState.activePreviewPartIndex,
                            onClick = { onSelectPreviewPart(idx) }
                        )
                    }
                }
            }

            // Aspect Format Toggle Bar (Pattern 2: TintedOptionCard)
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                AspectFormat.entries.forEach { format ->
                    val selected = uiState.aspectFormat == format
                    TintedOptionCard(
                        selected = selected,
                        onClick = { onSetAspectFormat(format) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("aspect_toggle_${format.name}")
                    ) {
                        Text(
                            text = format.label,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (selected) StudioCoral else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = format.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // TOP VIDEO STAGE + DRAGGABLE CROP CONTAINER + DRAGGABLE ANIMATED CAPTION OVERLAY
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioDarkBannerStart),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, StudioStoneBorder, RoundedCornerShape(22.dp))
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    if (uiState.aspectFormat == AspectFormat.LANDSCAPE_16_9) {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.Black)
                        ) {
                            val stageW = constraints.maxWidth.toFloat()
                            val stageH = constraints.maxHeight.toFloat()

                            ExoPlayerSurface(
                                exoPlayer = exoPlayer,
                                modifier = Modifier.fillMaxSize()
                            )

                            if (isPreviewBuffering) {
                                CircularProgressIndicator(
                                    color = StudioTeal,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(32.dp)
                                )
                            } else if (previewPlaybackError != null) {
                                OutlinedButton(
                                    onClick = {
                                        previewPlaybackError = null
                                        StreamPlaybackHelper.setPreviewMediaUrl(exoPlayer, activePart.preview720pUrl)
                                        onRetryPreview(uiState.activePreviewPartIndex)
                                    },
                                    modifier = Modifier.align(Alignment.Center)
                                ) {
                                    Text("Tap to Retry Preview", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                }
                            }

                            DraggableCropOverlay(
                                cropRect = uiState.cropRect,
                                stageWidth = stageW,
                                stageHeight = stageH,
                                onUpdateCrop = onUpdateCropRect
                            )

                            DraggableCaptionPreview(
                                captionPosition = uiState.captionPosition,
                                captionFont = uiState.captionFont,
                                captionStyle = uiState.captionStyle,
                                captionSizeScale = uiState.captionSizeScale,
                                captionColorTheme = uiState.captionColorTheme,
                                stageWidth = stageW,
                                stageHeight = stageH,
                                onDragDelta = onDragCaptionPosition
                            )
                        }
                    } else {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            BoxWithConstraints(
                                modifier = Modifier
                                    .widthIn(max = 260.dp)
                                    .fillMaxWidth()
                                    .aspectRatio(9f / 16f)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color(0xFF101319))
                                    .border(1.5.dp, StudioCoral.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
                            ) {
                                val stageW = constraints.maxWidth.toFloat()
                                val stageH = constraints.maxHeight.toFloat()

                                Column(modifier = Modifier.fillMaxSize()) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                                    ) {
                                        AsyncImage(
                                            model = activePart.thumbnailUrl,
                                            contentDescription = "Top Shorts thumbnail frame",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    val s = 1.0f + 0.08f * kenBurnsProgress
                                                    scaleX = s
                                                    scaleY = s
                                                }
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(StudioDarkBannerStart.copy(alpha = 0.55f))
                                        )
                                        Text(
                                            text = "AUTO THUMBNAIL",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.78f),
                                            modifier = Modifier
                                                .align(Alignment.TopCenter)
                                                .padding(top = 8.dp)
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(3f / 2f)
                                            .border(1.dp, StudioCoral)
                                            .background(Color.Black)
                                    ) {
                                        ExoPlayerSurface(
                                            exoPlayer = exoPlayer,
                                            modifier = Modifier.fillMaxSize()
                                        )

                                        if (isPreviewBuffering) {
                                            CircularProgressIndicator(
                                                color = StudioTeal,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier
                                                    .align(Alignment.Center)
                                                    .size(24.dp)
                                            )
                                        } else if (previewPlaybackError != null) {
                                            OutlinedButton(
                                                onClick = {
                                                    previewPlaybackError = null
                                                    StreamPlaybackHelper.setPreviewMediaUrl(exoPlayer, activePart.preview720pUrl)
                                                    onRetryPreview(uiState.activePreviewPartIndex)
                                                },
                                                modifier = Modifier.align(Alignment.Center)
                                            ) {
                                                Text("Retry", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp))
                                    ) {
                                        AsyncImage(
                                            model = activePart.thumbnailUrl,
                                            contentDescription = "Bottom Shorts thumbnail frame",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    val s = 1.0f + 0.08f * kenBurnsProgress
                                                    scaleX = s
                                                    scaleY = s
                                                }
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(StudioDarkBannerStart.copy(alpha = 0.55f))
                                        )
                                    }
                                }

                                DraggableCaptionPreview(
                                    captionPosition = uiState.captionPosition,
                                    captionFont = uiState.captionFont,
                                    captionStyle = uiState.captionStyle,
                                    captionSizeScale = uiState.captionSizeScale,
                                    captionColorTheme = uiState.captionColorTheme,
                                    stageWidth = stageW,
                                    stageHeight = stageH,
                                    onDragDelta = onDragCaptionPosition
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconButton(
                            onClick = {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pause preview" else "Play preview",
                                tint = StudioCoral
                            )
                        }

                        Slider(
                            value = (positionMs.toFloat() / durationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f),
                            onValueChange = { frac ->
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
                            text = "${formatMillis(positionMs)} / ${formatMillis(durationMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )

                        if (uiState.aspectFormat == AspectFormat.LANDSCAPE_16_9) {
                            IconButton(
                                onClick = onResetCrop,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CropFree,
                                    contentDescription = "Reset crop frame",
                                    tint = StudioTeal
                                )
                            }
                        }
                    }

                    Text(
                        text = if (uiState.aspectFormat == AspectFormat.LANDSCAPE_16_9) {
                            "720p Live Preview • Drag the teal box to crop video area • Drag caption text to position"
                        } else {
                            "9:16 Shorts Preview • Auto Top/Bottom Thumbnail + 3:2 Center Video • Drag caption text to position"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTealContainer
                    )
                }
            }

            // CAPTIONS STYLE, FONTS (Lilita One / Luckiest Guy) & POSITION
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
                        text = "Captions Font & Black Fade Animation",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    // Font Chips (Pattern 3: StudioIndigo when selected)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CaptionFontOption.entries.forEach { fontOpt ->
                            val selected = uiState.captionFont == fontOpt
                            val fontFamily = if (fontOpt == CaptionFontOption.LILITA_ONE) {
                                LilitaOneFontFamily
                            } else {
                                LuckiestGuyFontFamily
                            }
                            StudioFontChip(
                                label = fontOpt.displayName,
                                badge = fontOpt.badge,
                                sampleText = "CASE HOOK",
                                fontFamily = fontFamily,
                                selected = selected,
                                onClick = { onSetCaptionFont(fontOpt) },
                                selectedAccent = StudioIndigo,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("font_chip_${fontOpt.name}")
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        CaptionAnimationStyle.entries.forEach { styleOpt ->
                            val selected = uiState.captionStyle == styleOpt
                            LiveCaptionStyleCard(
                                style = styleOpt,
                                font = uiState.captionFont,
                                selected = selected,
                                onClick = { onSetCaptionStyle(styleOpt) }
                            )
                        }
                    }

                    Text(
                        text = "Caption Position (or drag directly on video above)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(
                            CaptionPresetPosition.TOP,
                            CaptionPresetPosition.CENTER,
                            CaptionPresetPosition.BOTTOM
                        ).forEach { pos ->
                            SelectablePill(
                                label = pos.displayName,
                                selected = uiState.captionPosition.preset == pos,
                                onClick = { onSetCaptionPresetPosition(pos) },
                                modifier = Modifier.weight(1f)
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
                        Text(
                            text = "Reset",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioTeal,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onSetCaptionSizeScale(1.0f) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Slider(
                        value = uiState.captionSizeScale,
                        onValueChange = onSetCaptionSizeScale,
                        valueRange = 0.75f..1.45f,
                        colors = SliderDefaults.colors(
                            thumbColor = StudioCoral,
                            activeTrackColor = StudioCoral
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("caption_size_slider")
                    )

                    Text(
                        text = "Word Highlight Color",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                }
            }

            // STUDIO VOICES (Male / Female)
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
                        text = "AI Studio Voiceover",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(null to "All", VoiceGender.MALE to "Male", VoiceGender.FEMALE to "Female").forEach { (g, lbl) ->
                            SelectablePill(
                                label = lbl,
                                selected = uiState.voiceGenderFilter == g,
                                onClick = { onSetVoiceGenderFilter(g) }
                            )
                        }
                    }

                    val filteredVoices = GeminiVoiceCatalog.allVoices.filter {
                        uiState.voiceGenderFilter == null || it.gender == uiState.voiceGenderFilter
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        filteredVoices.forEach { voice ->
                            val selected = uiState.selectedVoice == voice.apiName
                            val isTesting = uiState.testingVoiceName == voice.apiName
                            TintedOptionCard(
                                selected = selected,
                                onClick = { onSelectVoice(voice.apiName) },
                                modifier = Modifier
                                    .width(176.dp)
                                    .testTag("voice_card_${voice.apiName}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = voice.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = voice.gender.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (voice.gender == VoiceGender.MALE) StudioTeal else StudioAmber
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = voice.tone,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioCoral
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = voice.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(8.dp))
                                OutlinedButton(
                                    onClick = { onTestVoice(voice.apiName) },
                                    enabled = !isTesting,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(36.dp)
                                ) {
                                    if (isTesting) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = StudioTeal
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                            contentDescription = "Test ${voice.displayName} voice",
                                            modifier = Modifier.size(15.dp),
                                            tint = StudioTeal
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "Test",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = StudioTeal
                                        )
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = uiState.voiceTestMessage != null) {
                        Text(
                            text = uiState.voiceTestMessage.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioTeal
                        )
                    }
                }
            }

            // NARRATION OPTIONS, QUALITY (360/720/1080) & BACKGROUND RENDER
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
                        text = "Export Quality & Story Settings",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        RenderQuality.entries.forEach { q ->
                            SelectablePill(
                                label = q.label,
                                selected = uiState.renderQuality == q,
                                onClick = { onSetQuality(q) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RecapPresetMode.entries.forEach { mode ->
                            SelectablePill(
                                label = mode.displayName,
                                selected = uiState.presetMode == mode,
                                onClick = { onSetPresetMode(mode) }
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = uiState.presetMode == RecapPresetMode.DOCUMENTARY_ANALYSIS,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        OutlinedTextField(
                            value = uiState.creatorAttributionName,
                            onValueChange = onSetCreatorAttributionName,
                            label = { Text("Creator Attribution Name (e.g., Dhruv Rathee)") },
                            placeholder = { Text("Leave blank or enter creator/channel name") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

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
                        text = "Screenshot Motion Effects (Pan / Zoom)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        MotionEffectMode.entries.forEach { motion ->
                            SelectablePill(
                                label = motion.displayName,
                                selected = uiState.motionEffect == motion,
                                onClick = { onSetMotionEffect(motion) },
                                modifier = Modifier.testTag("motion_chip_${motion.name}")
                            )
                        }
                    }

                    Text(
                        text = "Scene Transition Effects",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TransitionEffectMode.entries.forEach { trans ->
                            SelectablePill(
                                label = trans.displayName,
                                selected = uiState.transitionEffect == trans,
                                onClick = { onSetTransitionEffect(trans) },
                                modifier = Modifier.testTag("transition_chip_${trans.name}")
                            )
                        }
                    }

                    Text(
                        text = "Target Duration",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TargetDurationMinutes.entries.forEach { dur ->
                            SelectablePill(
                                label = dur.label,
                                selected = uiState.targetDuration == dur,
                                onClick = { onSetDuration(dur) }
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(StudioSubtleSurface)
                            .border(1.dp, StudioStoneBorder, RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Background Rendering",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Keep exporting MP4 in foreground service if you switch apps",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.backgroundRenderEnabled,
                            onCheckedChange = onSetBackgroundRender,
                            colors = SwitchDefaults.colors(checkedTrackColor = StudioTeal)
                        )
                    }
                }
            }

            AnimatedVisibility(visible = uiState.isGeneratingScriptPreview) {
                AnimatedProcessingBar(
                    message = "Analyzing story & crafting AI script preview...",
                    progressPercent = uiState.scriptPreviewProgressPercent
                )
            }

            AnimatedVisibility(visible = uiState.scriptPreviewError != null) {
                Text(
                    text = uiState.scriptPreviewError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            // Bottom Action Buttons: Preview Script + Generate & Render
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = {
                        if (uiState.previewScript != null) {
                            showScriptSheet = true
                        } else {
                            onPreviewScript()
                            showScriptSheet = true
                        }
                    },
                    enabled = !uiState.isGeneratingScriptPreview,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(0.9f)
                        .height(54.dp)
                        .testTag("preview_script_button")
                ) {
                    if (uiState.isGeneratingScriptPreview) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("${uiState.scriptPreviewProgressPercent.coerceIn(1, 100)}%")
                    } else {
                        Icon(
                            imageVector = Icons.Default.Description,
                            contentDescription = null,
                            tint = StudioIndigo,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Preview Script", color = StudioIndigo)
                    }
                }

                Button(
                    onClick = onGenerateAndRender,
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCoral),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1.2f)
                        .height(54.dp)
                        .testTag("generate_render_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.MovieCreation,
                        contentDescription = null,
                        tint = Color.White
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Generate Video",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
        }
    }

    if (showScriptSheet) {
        ModalBottomSheet(
            onDismissRequest = { showScriptSheet = false },
            containerColor = StudioIvoryCard
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "AI Script & Visual Sync Preview",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(onClick = onPreviewScript) {
                        Icon(Icons.Default.Refresh, contentDescription = "Regenerate script", tint = StudioTeal)
                    }
                }

                if (uiState.isGeneratingScriptPreview) {
                    AnimatedProcessingBar(
                        message = "Analyzing storyline & generating narration script...",
                        progressPercent = uiState.scriptPreviewProgressPercent,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    val script = uiState.previewScript
                    if (script == null) {
                        Text(
                            text = uiState.scriptPreviewError ?: "Tap refresh to generate your script & visual sync preview.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            text = script.seoTitle.ifBlank { script.title },
                            style = MaterialTheme.typography.titleMedium,
                            color = StudioCoral
                        )
                        if (script.seoDescription.isNotBlank()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(StudioTealContainer.copy(alpha = 0.5f))
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = "SEO DESCRIPTION & TAGS",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioTeal,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = script.seoDescription,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (script.seoTags.isNotEmpty()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = script.seoTags.joinToString(" "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StudioTeal
                                    )
                                }
                            }
                        }
                        if (script.plaintiffName.isNotBlank() || script.defendantName.isNotBlank()) {
                            Text(
                                text = "Plaintiff: ${script.plaintiffName}  •  Defendant: ${script.defendantName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = StudioTeal
                            )
                        }
                        if (script.hook.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(StudioCoralContainer)
                                    .padding(10.dp)
                            ) {
                                Text(
                                    "HOOK: ${script.hook}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        script.segments.forEach { seg ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(StudioSubtleSurface)
                                    .border(1.dp, StudioStoneBorder, RoundedCornerShape(14.dp))
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = "${seg.speakerRole} • Part ${seg.sourcePartNumber} @ ${seg.sourceTimestampSec.toInt()}s",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioAmber
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = seg.narrationText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun ExoPlayerSurface(
    exoPlayer: ExoPlayer,
    modifier: Modifier = Modifier
) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setKeepContentOnPlayerReset(true)
                player = exoPlayer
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
        modifier = modifier
    )
}

@Composable
private fun DraggableCropOverlay(
    cropRect: CropRect,
    stageWidth: Float,
    stageHeight: Float,
    onUpdateCrop: (CropRect) -> Unit
) {
    val boxLeftPx = cropRect.left * stageWidth
    val boxTopPx = cropRect.top * stageHeight
    val boxWidthPx = cropRect.widthFraction * stageWidth
    val boxHeightPx = cropRect.heightFraction * stageHeight

    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                color = StudioTeal,
                topLeft = Offset(boxLeftPx, boxTopPx),
                size = Size(boxWidthPx, boxHeightPx),
                style = Stroke(width = 3.dp.toPx())
            )
        }

        Box(
            modifier = Modifier
                .offset { IntOffset(boxLeftPx.roundToInt(), boxTopPx.roundToInt()) }
                .size(
                    with(LocalDensity.current) { boxWidthPx.toDp() },
                    with(LocalDensity.current) { boxHeightPx.toDp() }
                )
                .pointerInput(stageWidth, stageHeight) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val dx = dragAmount.x / stageWidth.coerceAtLeast(1f)
                        val dy = dragAmount.y / stageHeight.coerceAtLeast(1f)
                        val w = cropRect.widthFraction
                        val h = cropRect.heightFraction
                        val newLeft = (cropRect.left + dx).coerceIn(0f, 1f - w)
                        val newTop = (cropRect.top + dy).coerceIn(0f, 1f - h)
                        onUpdateCrop(
                            CropRect(
                                left = newLeft,
                                top = newTop,
                                right = newLeft + w,
                                bottom = newTop + h
                            )
                        )
                    }
                }
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(StudioTeal)
                    .border(2.dp, Color.White, CircleShape)
                    .pointerInput(stageWidth, stageHeight) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val dx = dragAmount.x / stageWidth.coerceAtLeast(1f)
                            val dy = dragAmount.y / stageHeight.coerceAtLeast(1f)
                            val newRight = (cropRect.right + dx).coerceIn(cropRect.left + 0.25f, 1f)
                            val newBottom = (cropRect.bottom + dy).coerceIn(cropRect.top + 0.25f, 1f)
                            onUpdateCrop(cropRect.copy(right = newRight, bottom = newBottom))
                        }
                    }
            )
        }
    }
}

@Composable
private fun DraggableCaptionPreview(
    captionPosition: com.example.domain.model.CaptionPosition,
    captionFont: CaptionFontOption,
    captionStyle: CaptionAnimationStyle,
    captionSizeScale: Float,
    captionColorTheme: CaptionColorTheme,
    stageWidth: Float,
    stageHeight: Float,
    onDragDelta: (Float, Float) -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "caption_preview_loop")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "caption_alpha"
    )
    val slideY by infiniteTransition.animateFloat(
        initialValue = 6f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(1000), RepeatMode.Reverse),
        label = "caption_slide"
    )
    val wordCycle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(tween(1800), RepeatMode.Restart),
        label = "word_cycle"
    )

    val fontFamily = if (captionFont == CaptionFontOption.LILITA_ONE) {
        LilitaOneFontFamily
    } else {
        LuckiestGuyFontFamily
    }

    val sampleWords = remember(captionStyle) {
        if (captionStyle == CaptionAnimationStyle.KARAOKE_POP) {
            listOf("HERE", "IS", "THE", "CASE!")
        } else {
            listOf("Here", "is", "the", "case!")
        }
    }
    val activeIdx = wordCycle.toInt().coerceIn(0, sampleWords.lastIndex)
    val rainbowColors = remember {
        listOf(Color(0xFFFFE042), Color(0xFF2CEAA3), Color(0xFF38BDF8), Color(0xFFFF7657))
    }

    var captionSize by remember { mutableStateOf(IntSize(320, 90)) }
    val centerX = (captionPosition.xFraction * stageWidth).roundToInt()
    val centerY = (captionPosition.yFraction * stageHeight).roundToInt()
    val halfW = captionSize.width / 2
    val halfH = captionSize.height / 2

    Box(
        modifier = Modifier
            .onSizeChanged { captionSize = it }
            .offset {
                IntOffset(
                    x = (centerX - halfW).coerceIn(8, (stageWidth - captionSize.width - 8).roundToInt().coerceAtLeast(8)),
                    y = (centerY - halfH).coerceIn(8, (stageHeight - captionSize.height - 8).roundToInt().coerceAtLeast(8))
                )
            }
            .widthIn(min = 140.dp, max = 250.dp)
            .alpha(pulseAlpha)
            .offset(y = if (captionStyle == CaptionAnimationStyle.SLIDE_UP_FADE) slideY.dp else 0.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xCC06080B),
                        Color(0xE8000000),
                        Color(0xCC06080B)
                    )
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
            .pointerInput(stageWidth, stageHeight) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDragDelta(
                        dragAmount.x / stageWidth.coerceAtLeast(1f),
                        dragAmount.y / stageHeight.coerceAtLeast(1f)
                    )
                }
            }
            .padding(horizontal = 12.dp, vertical = 7.dp)
            .testTag("draggable_caption_preview")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Default.DragIndicator,
                contentDescription = "Drag caption",
                tint = Color.White.copy(alpha = 0.65f),
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(4.dp))
            AnimatedWordCaptionsOverlay(
                words = sampleWords,
                activeWordIndex = activeIdx,
                fontFamily = fontFamily,
                fontSize = (14.5f * captionSizeScale.coerceIn(0.75f, 1.45f)).sp,
                highlightColorForIndex = { idx ->
                    if (captionColorTheme == CaptionColorTheme.RAINBOW_MIX) {
                        rainbowColors[idx % rainbowColors.size]
                    } else {
                        Color(captionColorTheme.highlightArgb)
                    }
                }
            )
        }
    }
}

@Composable
private fun LiveCaptionStyleCard(
    style: CaptionAnimationStyle,
    font: CaptionFontOption,
    selected: Boolean,
    onClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "card_${style.name}")
    val animAlpha by infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(950), RepeatMode.Reverse),
        label = "style_alpha"
    )
    val fontFamily = if (font == CaptionFontOption.LILITA_ONE) LilitaOneFontFamily else LuckiestGuyFontFamily

    TintedOptionCard(
        selected = selected,
        onClick = onClick,
        modifier = Modifier
            .width(176.dp)
            .testTag("caption_style_${style.name}")
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    Brush.linearGradient(
                        listOf(StudioDarkBannerStart, StudioDarkBannerEnd)
                    )
                )
        ) {
            Box(
                modifier = Modifier
                    .alpha(animAlpha)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xDD000000))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (style == CaptionAnimationStyle.KARAOKE_POP) "SHOCKING TWIST" else "Wait for it...",
                    fontFamily = fontFamily,
                    fontSize = 14.sp,
                    color = if (style == CaptionAnimationStyle.KARAOKE_POP) StudioAmber else Color.White
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = style.displayName,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = style.description,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2
        )
    }
}

private fun formatMillis(ms: Long): String {
    val sec = (ms / 1000L).coerceAtLeast(0L)
    return "%02d:%02d".format(sec / 60, sec % 60)
}
