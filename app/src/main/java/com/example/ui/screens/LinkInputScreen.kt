package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Theaters
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.RecapLanguage
import com.example.domain.model.RecapPresetMode
import com.example.domain.model.TargetDurationMinutes
import com.example.ui.StudioUiState
import com.example.ui.components.AnimatedProcessingBar
import com.example.ui.components.SelectablePill
import com.example.ui.components.TintedOptionCard
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioDarkBannerEnd
import com.example.ui.theme.StudioDarkBannerStart
import com.example.ui.theme.StudioError
import com.example.ui.theme.StudioIvoryCard
import com.example.ui.theme.StudioStoneBorder
import com.example.ui.theme.StudioSubtleSurface
import com.example.ui.theme.StudioTeal

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LinkInputScreen(
    uiState: StudioUiState,
    onUpdatePartUrl: (id: String, url: String) -> Unit,
    onAddPartSlot: () -> Unit,
    onRemovePartSlot: (id: String) -> Unit,
    onSelectMode: (RecapPresetMode) -> Unit,
    onSetCreatorAttributionName: (String) -> Unit,
    onSelectLanguage: (RecapLanguage) -> Unit,
    onSelectDuration: (TargetDurationMinutes) -> Unit,
    onStartProcess: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val scrollState = rememberScrollState()

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            // Hero Studio Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(158.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .border(1.dp, StudioStoneBorder, RoundedCornerShape(24.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_studio_hero),
                    contentDescription = "RecapCut Video Studio Banner",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    StudioDarkBannerStart.copy(alpha = 0.92f),
                                    StudioDarkBannerEnd.copy(alpha = 0.72f),
                                    StudioDarkBannerStart.copy(alpha = 0.35f)
                                )
                            )
                        )
                )
                Column(
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(30.dp))
                            .background(StudioCoral.copy(alpha = 0.24f))
                            .border(1.dp, StudioCoral.copy(alpha = 0.65f), RoundedCornerShape(30.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = StudioCoral,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "AI CASE & RECAP GENERATOR",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFFFDDD0),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Turn Any YouTube Video Into a Viral Recap",
                        style = MaterialTheme.typography.headlineSmall,
                        color = StudioIvoryCard
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Paste 1 or multiple parts • Instant live preview • Auto scenes, studio voices & colorful word captions",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFDCE1EC),
                        maxLines = 2
                    )
                }
            }

            // YouTube Links Container (Single + Multi-Part)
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "YouTube Video Link(s)",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Got Part 1, Part 2, etc.? Add all parts to combine the full story automatically.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    uiState.partInputs.forEach { part ->
                        Column(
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
                                    text = if (uiState.partInputs.size == 1) "Video Link" else "Part ${part.partNumber} Link",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = StudioTeal
                                )
                                if (uiState.partInputs.size > 1) {
                                    IconButton(
                                        onClick = { onRemovePartSlot(part.id) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "Remove Part ${part.partNumber}",
                                            tint = StudioError,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = part.url,
                                onValueChange = { onUpdatePartUrl(part.id, it) },
                                placeholder = { Text("https://youtube.com/watch?v=... or youtu.be/...") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Link,
                                        contentDescription = null,
                                        tint = StudioCoral
                                    )
                                },
                                trailingIcon = {
                                    Row {
                                        if (part.url.isNotEmpty()) {
                                            IconButton(onClick = { onUpdatePartUrl(part.id, "") }) {
                                                Icon(
                                                    imageVector = Icons.Default.Clear,
                                                    contentDescription = "Clear URL"
                                                )
                                            }
                                        } else {
                                            IconButton(onClick = {
                                                clipboard.getText()?.text?.let {
                                                    onUpdatePartUrl(part.id, it.trim())
                                                }
                                            }) {
                                                Icon(
                                                    imageVector = Icons.Default.ContentPaste,
                                                    contentDescription = "Paste link",
                                                    tint = StudioTeal
                                                )
                                            }
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("youtube_url_input_${part.partNumber}")
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onAddPartSlot,
                        enabled = uiState.partInputs.size < 8 && !uiState.isFetchingParts,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("add_video_part_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            tint = StudioTeal,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Add Another Part (Part ${uiState.partInputs.size + 1})",
                            color = StudioTeal,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            // Recap Style Mode Cards (Pattern 2: Tinted Container Option Card)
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
                        text = "Narration Style",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        RecapPresetMode.entries.forEach { mode ->
                            val selected = uiState.presetMode == mode
                            val icon = when (mode) {
                                RecapPresetMode.JUDGE_JUDY_RECREATE -> Icons.Default.Balance
                                RecapPresetMode.DRAMA_TO_EXPLAIN -> Icons.Default.Theaters
                                RecapPresetMode.STORY_HORROR_RECREATE -> Icons.Default.AutoStories
                                RecapPresetMode.MOVIE_RECAP -> Icons.Default.Movie
                                RecapPresetMode.DOCUMENTARY_ANALYSIS -> Icons.Default.Search
                                RecapPresetMode.VIRAL_EXPLAINER -> Icons.Default.Bolt
                            }
                            TintedOptionCard(
                                selected = selected,
                                onClick = { onSelectMode(mode) },
                                modifier = Modifier
                                    .width(200.dp)
                                    .testTag("mode_card_${mode.name}")
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = if (selected) StudioCoral else StudioTeal,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = mode.shortBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) StudioCoral else StudioAmber,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = mode.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = uiState.presetMode == RecapPresetMode.DOCUMENTARY_ANALYSIS) {
                        OutlinedTextField(
                            value = uiState.creatorAttributionName,
                            onValueChange = onSetCreatorAttributionName,
                            label = { Text("Creator Name (Optional, e.g., Dhruv Rathee)") },
                            placeholder = { Text("Narrates: \"In this video, [Creator] explained...\"") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                        )
                    }
                }
            }

            // Language & Target Duration (Pattern 1: SelectablePill inside FlowRow)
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
                        text = "Narration Language",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RecapLanguage.entries.forEach { lang ->
                            SelectablePill(
                                label = lang.displayName,
                                selected = uiState.language == lang,
                                onClick = { onSelectLanguage(lang) }
                            )
                        }
                    }

                    Text(
                        text = "Target Video Duration (Max 7 Min)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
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
                                onClick = { onSelectDuration(dur) },
                                modifier = Modifier.testTag("duration_chip_${dur.name}")
                            )
                        }
                    }
                }
            }

            // Error / Fetching Progress
            AnimatedVisibility(
                visible = uiState.fetchError != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .border(1.dp, StudioError.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = uiState.fetchError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }

            AnimatedVisibility(
                visible = uiState.isFetchingParts,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                AnimatedProcessingBar(
                    message = uiState.fetchStatusMessage.ifBlank { "Fetching video & captions..." },
                    progressPercent = uiState.fetchProgressPercent
                )
            }

            // Start Process Primary CTA
            Button(
                onClick = onStartProcess,
                enabled = !uiState.isFetchingParts,
                colors = ButtonDefaults.buttonColors(containerColor = StudioCoral),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("start_process_button")
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = Color.White
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (uiState.isFetchingParts) {
                        "Fetching (${uiState.fetchProgressPercent.coerceIn(1, 100)}%)..."
                    } else {
                        "Start Process & Open Studio"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}
