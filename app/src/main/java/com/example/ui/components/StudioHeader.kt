package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.GeminiApiKeyEntity
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioCoralContainer
import com.example.ui.theme.StudioCoralDark
import com.example.ui.theme.StudioDarkBannerEnd
import com.example.ui.theme.StudioDarkBannerStart
import com.example.ui.theme.StudioIndigo
import com.example.ui.theme.StudioIvoryCard
import com.example.ui.theme.StudioMutedInk
import com.example.ui.theme.StudioStoneBorder
import com.example.ui.theme.StudioSubtleSurface
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioTeal
import com.example.ui.theme.StudioTealContainer

@Composable
fun StudioHeader(
    title: String,
    subtitle: String,
    activeKey: GeminiApiKeyEntity?,
    connectedFbPageCount: Int,
    ytDlpVersion: String,
    engineStatus: String = "Media Engine • Ready",
    isUpdatingYtDlp: Boolean,
    updateProgressPercent: Int = 0,
    showBackButton: Boolean,
    onBackClick: () -> Unit,
    onOpenKeyVault: () -> Unit,
    onOpenFbSetup: () -> Unit,
    onUpdateYtDlp: () -> Unit,
    onOpenProjects: () -> Unit
) {
    Surface(
        color = StudioIvoryCard,
        tonalElevation = 0.dp,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(StudioIvoryCard)
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (showBackButton) {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("header_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Navigate back",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(StudioDarkBannerStart, StudioDarkBannerEnd)
                                )
                            )
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_studio_logo_clean),
                            contentDescription = "RecapCut Logo",
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(Modifier.width(9.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTeal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Facebook Pages & Auto-Pilot Setup shortcut
                Box {
                    IconButton(
                        onClick = onOpenFbSetup,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("header_fb_setup_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Public,
                            contentDescription = "Facebook Page Auto-Post Setup",
                            tint = if (connectedFbPageCount > 0) StudioIndigo else StudioMutedInk,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    if (connectedFbPageCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 5.dp, end = 5.dp)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(StudioSuccess)
                        )
                    }
                }

                // Projects / Exports shortcut
                IconButton(
                    onClick = onOpenProjects,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("header_projects_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VideoLibrary,
                        contentDescription = "Rendered Videos",
                        tint = StudioMutedInk,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(Modifier.width(4.dp))

                // AI Key Vault Pill
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            if (activeKey != null) StudioTealContainer else StudioCoralContainer
                        )
                        .border(
                            width = 1.dp,
                            color = if (activeKey != null) StudioTeal.copy(alpha = 0.55f) else StudioCoral,
                            shape = RoundedCornerShape(20.dp)
                        )
                        .clickable(onClick = onOpenKeyVault)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("header_key_vault_pill")
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (activeKey != null) StudioSuccess else StudioCoral)
                    )
                    Spacer(Modifier.width(5.dp))
                    Icon(
                        imageVector = Icons.Default.Key,
                        contentDescription = "API Keys",
                        tint = if (activeKey != null) StudioTeal else StudioCoralDark,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = activeKey?.name?.take(8) ?: "Add Key",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (activeKey != null) MaterialTheme.colorScheme.onSurface else StudioCoralDark,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            AnimatedVisibility(visible = !showBackButton) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 5.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(StudioSubtleSurface)
                        .border(1.dp, StudioStoneBorder.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                        .clickable(enabled = !isUpdatingYtDlp, onClick = onUpdateYtDlp)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .testTag("ytdlp_update_bar")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        val isFallback = engineStatus.contains("Backup", ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (isFallback) StudioAmber else StudioSuccess)
                        )
                        Spacer(Modifier.width(6.dp))
                        val cleanVer = ytDlpVersion
                            .replace("yt-dlp", "", ignoreCase = true)
                            .trim()
                        Text(
                            text = if (isUpdatingYtDlp) {
                                "Updating Media Engine • ${updateProgressPercent.coerceIn(1, 100)}%"
                            } else if (cleanVer.isNotBlank() && cleanVer != "Ready") {
                                "$engineStatus • $cleanVer"
                            } else {
                                engineStatus
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioMutedInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    if (isUpdatingYtDlp) {
                        AnimatedShimmerTrack(
                            fraction = (updateProgressPercent.coerceIn(1, 100) / 100f),
                            accentColor = StudioAmber,
                            trackColor = StudioIvoryCard,
                            barHeight = 5.dp,
                            modifier = Modifier.width(68.dp)
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.SystemUpdateAlt,
                                contentDescription = "Refresh media engine",
                                tint = StudioCoral,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Check Update",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioCoral,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
    HorizontalDivider(color = StudioStoneBorder.copy(alpha = 0.75f), thickness = 1.dp)
}
