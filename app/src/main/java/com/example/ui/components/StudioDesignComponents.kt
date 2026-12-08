package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioDarkBannerEnd
import com.example.ui.theme.StudioDarkBannerStart
import com.example.ui.theme.StudioIndigo
import com.example.ui.theme.StudioMutedInk
import com.example.ui.theme.StudioTeal

/**
 * Pattern 1: Standard Choice Pill (Language, Duration, Voice, Ratio, Position, Size, Animation).
 * Anti-Crush Rule: single-line ellipsis text, min interactive height, 14.dp corners, Solid StudioCoral when selected.
 */
@Composable
fun SelectablePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sublabel: String? = null,
    leadingIcon: ImageVector? = null,
    leadingDotColor: Color? = null,
    selectedColor: Color = StudioCoral
) {
    val bgColor = if (selected) selectedColor else MaterialTheme.colorScheme.surface
    val borderColor = if (selected) selectedColor else MaterialTheme.colorScheme.outline
    val textColor = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
    val subColor = if (selected) Color.White.copy(alpha = 0.85f) else StudioMutedInk

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 9.dp)
    ) {
        if (leadingDotColor != null) {
            Box(
                modifier = Modifier
                    .size(11.dp)
                    .clip(CircleShape)
                    .background(leadingDotColor)
                    .border(
                        width = 1.dp,
                        color = if (selected) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.outline,
                        shape = CircleShape
                    )
            )
            Spacer(Modifier.width(7.dp))
        } else if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (selected) Color.White else StudioTeal,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(6.dp))
        }

        Column(horizontalAlignment = Alignment.Start) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = textColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            if (!sublabel.isNullOrBlank()) {
                Text(
                    text = sublabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = subColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Pattern 2: Tinted Container Option Card for multi-line options (Recap modes, Aspect formats, Clip modes, Voices).
 * Selected: primaryContainer (#FCE0D5) + 1.5.dp StudioCoral border, 16.dp shape.
 * Unselected: surfaceContainerLow (#F6F2E9) + 1.5.dp outline border.
 */
@Composable
fun TintedOptionCard(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
    val border = if (selected) StudioCoral else MaterialTheme.colorScheme.outline
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(bg)
            .border(1.5.dp, border, RoundedCornerShape(cornerRadius))
            .clickable(onClick = onClick)
            .padding(12.dp),
        content = content
    )
}

/**
 * Pattern 3a: Font Chip rendered in the target FontFamily.
 * Selected uses solid StudioIndigo (caption font) or StudioCoral (story font) + white text;
 * Unselected uses surfaceContainerLow (#F6F2E9) + 1.dp outline.
 */
@Composable
fun StudioFontChip(
    label: String,
    badge: String,
    sampleText: String,
    fontFamily: FontFamily,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedAccent: Color = StudioIndigo
) {
    val bg = if (selected) selectedAccent else MaterialTheme.colorScheme.surfaceContainerLow
    val border = if (selected) selectedAccent else MaterialTheme.colorScheme.outline
    val titleColor = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
    val subColor = if (selected) Color.White.copy(alpha = 0.85f) else StudioMutedInk

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp, horizontal = 10.dp)
    ) {
        Text(
            text = sampleText,
            fontFamily = fontFamily,
            fontSize = 17.sp,
            color = titleColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = "$label • $badge",
            style = MaterialTheme.typography.labelSmall,
            color = subColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Pattern 3b: Circular Color Swatch (34-36.dp CircleShape with 3.dp highlighted ring when selected).
 */
@Composable
fun StudioColorSwatch(
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 35.dp
) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(size)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) StudioCoral else MaterialTheme.colorScheme.outline,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
    )
}

/**
 * Live Animated Word-Highlight Captions with bouncy viral pop (1.12f spring scale) inside FlowRow(7.dp)
 * so neighboring words never overlap while scaling.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnimatedWordCaptionsOverlay(
    words: List<String>,
    activeWordIndex: Int,
    fontFamily: FontFamily,
    fontSize: TextUnit,
    highlightColorForIndex: (Int) -> Color,
    modifier: Modifier = Modifier
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
    ) {
        words.forEachIndexed { idx, word ->
            val isActive = idx == activeWordIndex
            val wordScale by animateFloatAsState(
                targetValue = if (isActive) 1.12f else 1.0f,
                animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
                label = "caption_word_pop_$idx"
            )
            Text(
                text = word,
                fontFamily = fontFamily,
                fontSize = fontSize,
                color = if (isActive) highlightColorForIndex(idx) else Color.White,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.graphicsLayer {
                    scaleX = wordScale
                    scaleY = wordScale
                }
            )
        }
    }
}

/**
 * Animated Startup Brand Splash Overlay:
 * - Rotating sweep arc gradient (StudioCoral -> #FFB347 -> StudioTeal)
 * - Pulsing dark slate (#1B2432 -> #283548) logo container
 * - 5-bar staggered audio equalizer (0, 150, 300, 450, 600ms)
 * - fadeOut(tween(450)) exit
 */
@Composable
fun StartupSplashOverlay(
    visible: Boolean
) {
    AnimatedVisibility(
        visible = visible,
        exit = fadeOut(animationSpec = tween(450))
    ) {
        val infiniteTransition = rememberInfiniteTransition(label = "startup_splash")
        val arcRotation by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(1800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "splash_sweep_arc"
        )
        val logoPulse by infiniteTransition.animateFloat(
            initialValue = 0.92f,
            targetValue = 1.08f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "splash_logo_pulse"
        )

        val eqDelays = listOf(0, 150, 300, 450, 600)
        val eqBars = eqDelays.map { delayMs ->
            infiniteTransition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(480, delayMillis = delayMs, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "eq_bar_$delayMs"
            )
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(118.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        rotate(arcRotation) {
                            drawArc(
                                brush = Brush.sweepGradient(
                                    listOf(
                                        StudioCoral,
                                        Color(0xFFFFB347),
                                        StudioTeal,
                                        StudioCoral
                                    )
                                ),
                                startAngle = 0f,
                                sweepAngle = 300f,
                                useCenter = false,
                                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(82.dp)
                            .graphicsLayer {
                                scaleX = logoPulse
                                scaleY = logoPulse
                            }
                            .clip(RoundedCornerShape(24.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(StudioDarkBannerStart, StudioDarkBannerEnd)
                                )
                            )
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_studio_logo_clean),
                            contentDescription = "RecapCut Studio",
                            modifier = Modifier.size(56.dp)
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "RecapCut",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "WARM STUDIO EDITION",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTeal,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.height(28.dp)
                ) {
                    eqBars.forEachIndexed { idx, state ->
                        val barColor = when (idx % 3) {
                            0 -> StudioCoral
                            1 -> Color(0xFFFFB347)
                            else -> StudioTeal
                        }
                        Box(
                            modifier = Modifier
                                .width(5.dp)
                                .height((26f * state.value).dp.coerceAtLeast(6.dp))
                                .clip(CircleShape)
                                .background(barColor)
                        )
                    }
                }
            }
        }
    }
}
