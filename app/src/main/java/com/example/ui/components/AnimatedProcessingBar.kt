package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioDarkBannerEnd
import com.example.ui.theme.StudioDarkBannerStart
import com.example.ui.theme.StudioIvoryCard
import com.example.ui.theme.StudioTeal

@Composable
fun AnimatedProcessingBar(
    message: String,
    progressPercent: Int,
    modifier: Modifier = Modifier,
    accentColor: Color = StudioCoral,
    containerColor: Color = StudioDarkBannerStart,
    trackColor: Color = Color.White.copy(alpha = 0.14f),
    barHeight: Dp = 9.dp,
    showSpinner: Boolean = true
) {
    val safeTarget = progressPercent.coerceIn(1, 100)
    val animatedFraction by animateFloatAsState(
        targetValue = safeTarget / 100f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "proc_bar_fraction"
    )
    val animatedPct by animateIntAsState(
        targetValue = safeTarget,
        animationSpec = tween(durationMillis = 320),
        label = "proc_bar_pct"
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(9.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    listOf(containerColor, StudioDarkBannerEnd)
                )
            )
            .border(1.dp, accentColor.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                if (showSpinner) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(17.dp),
                        strokeWidth = 2.2.dp,
                        color = accentColor
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    text = message.ifBlank { "Processing..." },
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.94f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(accentColor.copy(alpha = 0.22f))
                    .border(1.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "$animatedPct%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
            }
        }

        AnimatedShimmerTrack(
            fraction = animatedFraction,
            accentColor = StudioTeal,
            trackColor = trackColor,
            barHeight = barHeight
        )
    }
}

@Composable
fun AnimatedShimmerTrack(
    fraction: Float,
    accentColor: Color = StudioTeal,
    trackColor: Color = StudioIvoryCard,
    barHeight: Dp = 10.dp,
    modifier: Modifier = Modifier
) {
    val animatedWidthFraction by animateFloatAsState(
        targetValue = fraction.coerceIn(0.02f, 1f),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "shimmer_spring_fraction"
    )
    val infiniteTransition = rememberInfiniteTransition(label = "shimmer_track")
    val shimmerShift by infiniteTransition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_offset"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
            .clip(RoundedCornerShape(barHeight))
    ) {
        val corner = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(
            color = trackColor,
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = corner
        )

        val fillW = (size.width * animatedWidthFraction).coerceAtLeast(size.height)
        val fillSize = Size(fillW, size.height)
        val baseBrush = Brush.horizontalGradient(
            colors = listOf(StudioCoral, accentColor, StudioAmber),
            startX = 0f,
            endX = fillW.coerceAtLeast(1f)
        )
        drawRoundRect(
            brush = baseBrush,
            topLeft = Offset.Zero,
            size = fillSize,
            cornerRadius = corner
        )

        val sweepCenter = shimmerShift * fillW
        val sweepSpan = (fillW * 0.42f).coerceAtLeast(36f)
        val highlightBrush = Brush.horizontalGradient(
            colors = listOf(
                Color.Transparent,
                Color.White.copy(alpha = 0.52f),
                Color.Transparent
            ),
            startX = sweepCenter - sweepSpan,
            endX = sweepCenter + sweepSpan
        )
        drawRoundRect(
            brush = highlightBrush,
            topLeft = Offset.Zero,
            size = fillSize,
            cornerRadius = corner
        )
    }
}
