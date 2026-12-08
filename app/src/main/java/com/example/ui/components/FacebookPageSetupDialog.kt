package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.FacebookPageEntity
import com.example.data.local.FbAutoPilotConfig
import com.example.domain.model.AspectFormat
import com.example.domain.model.RecapLanguage
import com.example.domain.model.RecapPresetMode
import com.example.domain.model.TargetDurationMinutes
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioError
import com.example.ui.theme.StudioIndigo
import com.example.ui.theme.StudioIndigoContainer
import com.example.ui.theme.StudioIvoryCard
import com.example.ui.theme.StudioStoneBorder
import com.example.ui.theme.StudioSubtleSurface
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioTeal
import com.example.ui.theme.StudioTealContainer

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FacebookPageSetupDialog(
    savedPages: List<FacebookPageEntity>,
    autoPilotConfig: FbAutoPilotConfig,
    isVerifying: Boolean,
    errorMessage: String?,
    successMessage: String?,
    pendingVideoTitle: String?,
    onVerifyAndSavePage: (label: String, pageId: String, token: String) -> Unit,
    onSelectDefaultPage: (Long) -> Unit,
    onDeletePage: (Long) -> Unit,
    onPostPendingToPage: (FacebookPageEntity) -> Unit,
    onSaveAutoPilotConfig: (FbAutoPilotConfig) -> Unit,
    onRunAutoPilotNow: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var pageLabel by remember { mutableStateOf("") }
    var pageIdInput by remember { mutableStateOf("") }
    var pageTokenInput by remember { mutableStateOf("") }
    var showTokenText by remember { mutableStateOf(false) }

    var showStepsGuide by remember { mutableStateOf(savedPages.isEmpty()) }
    var showAutoPilotSection by remember { mutableStateOf(false) }

    var apEnabled by remember(autoPilotConfig) { mutableStateOf(autoPilotConfig.enabled) }
    var apQuery by remember(autoPilotConfig) { mutableStateOf(autoPilotConfig.searchQuery) }
    var apDailyLimit by remember(autoPilotConfig) { mutableIntStateOf(autoPilotConfig.dailyLimit) }
    var apIntervalHours by remember(autoPilotConfig) { mutableIntStateOf(autoPilotConfig.intervalHours) }
    var apAspect by remember(autoPilotConfig) { mutableStateOf(autoPilotConfig.aspectFormatName) }
    var apMode by remember(autoPilotConfig) { mutableStateOf(autoPilotConfig.presetModeName) }
    var apLanguage by remember(autoPilotConfig) { mutableStateOf(autoPilotConfig.languageName) }
    var apDuration by remember(autoPilotConfig) { mutableStateOf(autoPilotConfig.durationName) }
    var apTargetPageId by remember(autoPilotConfig, savedPages) {
        mutableStateOf(
            autoPilotConfig.targetPageId.ifBlank {
                savedPages.firstOrNull { it.isDefault }?.pageId
                    ?: savedPages.firstOrNull()?.pageId.orEmpty()
            }
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = StudioIvoryCard,
            tonalElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 680.dp)
                .border(1.dp, StudioStoneBorder, RoundedCornerShape(24.dp))
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(StudioIndigoContainer)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Public,
                            contentDescription = null,
                            tint = StudioIndigo
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Facebook Page Auto-Post",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Optional 1-time setup • Connect unlimited FB Pages",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close dialog")
                    }
                }

                if (pendingVideoTitle != null && savedPages.isNotEmpty()) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(StudioTealContainer.copy(alpha = 0.7f))
                            .border(1.dp, StudioTeal.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = "Ready to Auto-Post: ${pendingVideoTitle.take(56)}",
                            style = MaterialTheme.typography.titleSmall,
                            color = StudioTeal
                        )
                        Text(
                            text = "Tap any connected Facebook Page below to upload with SEO title & description:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        savedPages.forEach { page ->
                            Button(
                                onClick = { onPostPendingToPage(page) },
                                colors = ButtonDefaults.buttonColors(containerColor = StudioIndigo),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                            ) {
                                Text(
                                    text = "Post to ${page.verifiedPageName.ifBlank { page.label }}",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(StudioSubtleSurface)
                        .border(1.dp, StudioStoneBorder, RoundedCornerShape(16.dp))
                        .padding(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showStepsGuide = !showStepsGuide }
                    ) {
                        Text(
                            text = "How to Connect Your Page (Step-by-Step)",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Icon(
                            imageVector = if (showStepsGuide) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = "Toggle guide",
                            tint = StudioTeal
                        )
                    }

                    AnimatedVisibility(visible = showStepsGuide) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 10.dp)
                        ) {
                            Text(
                                text = "1. Open Meta Developers and create a Business App (add Facebook Login).\n" +
                                    "2. Open Graph API Explorer, pick your App, click 'Get Page Access Token', and check: pages_show_list, pages_read_engagement, pages_manage_posts.\n" +
                                    "3. Copy your Page ID (from Page About -> Page Transparency) and Page Access Token into the boxes below.\n" +
                                    "4. Your token stays privately on your device only. You can add multiple pages anytime.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse("https://developers.facebook.com/apps/"))
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        tint = StudioTeal,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Meta Apps", color = StudioTeal, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse("https://developers.facebook.com/tools/explorer/"))
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        tint = StudioCoral,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Graph Explorer", color = StudioCoral, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = pageLabel,
                    onValueChange = { pageLabel = it },
                    label = { Text("Page Label / Nickname (e.g. Drama Recaps)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("fb_page_label_input")
                )

                OutlinedTextField(
                    value = pageIdInput,
                    onValueChange = { pageIdInput = it },
                    label = { Text("Facebook Page ID (e.g. 123456789012345)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("fb_page_id_input")
                )

                OutlinedTextField(
                    value = pageTokenInput,
                    onValueChange = { pageTokenInput = it },
                    label = { Text("Paste Page Access Token (EAA...)") },
                    singleLine = true,
                    visualTransformation = if (showTokenText) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showTokenText = !showTokenText }) {
                            Icon(
                                imageVector = if (showTokenText) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = "Toggle token visibility"
                            )
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("fb_page_token_input")
                )

                AnimatedVisibility(visible = errorMessage != null) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioError
                    )
                }

                AnimatedVisibility(visible = successMessage != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = StudioSuccess,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = successMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioSuccess
                        )
                    }
                }

                Button(
                    onClick = {
                        onVerifyAndSavePage(pageLabel, pageIdInput, pageTokenInput)
                        pageLabel = ""
                        pageIdInput = ""
                        pageTokenInput = ""
                    },
                    enabled = !isVerifying && pageIdInput.isNotBlank() && pageTokenInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCoral),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("save_fb_page_button")
                ) {
                    if (isVerifying) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Verifying Facebook Page...", color = Color.White)
                    } else {
                        Text(
                            text = "Verify & Save Facebook Page",
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (savedPages.isNotEmpty()) {
                    Text(
                        text = "Connected Facebook Pages (${savedPages.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        savedPages.forEach { page ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(StudioSubtleSurface)
                                    .border(
                                        width = 1.dp,
                                        color = if (page.isDefault) StudioSuccess.copy(alpha = 0.65f) else StudioStoneBorder,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable { onSelectDefaultPage(page.id) }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                RadioButton(
                                    selected = page.isDefault,
                                    onClick = { onSelectDefaultPage(page.id) },
                                    colors = RadioButtonDefaults.colors(selectedColor = StudioSuccess)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = page.verifiedPageName.ifBlank { page.label },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "ID: ${page.pageId} • ${if (page.isDefault) "Default Page" else page.label}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onDeletePage(page.id) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Remove page",
                                        tint = StudioError
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = StudioStoneBorder.copy(alpha = 0.7f))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(StudioSubtleSurface)
                        .border(1.dp, StudioStoneBorder, RoundedCornerShape(16.dp))
                        .padding(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showAutoPilotSection = !showAutoPilotSection }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Default.RocketLaunch,
                                contentDescription = null,
                                tint = StudioCoral,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Background Auto-Pilot (Optional)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (apEnabled) "Active • Posts up to $apDailyLimit/day every ${apIntervalHours}h"
                                    else "Auto-fetch, recreate & post on schedule",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (apEnabled) StudioSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Icon(
                            imageVector = if (showAutoPilotSection) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = "Toggle auto-pilot",
                            tint = StudioTeal
                        )
                    }

                    AnimatedVisibility(visible = showAutoPilotSection) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(top = 12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Enable Scheduled Auto-Posting",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Switch(
                                    checked = apEnabled,
                                    onCheckedChange = { apEnabled = it },
                                    colors = SwitchDefaults.colors(checkedTrackColor = StudioTeal)
                                )
                            }

                            OutlinedTextField(
                                value = apQuery,
                                onValueChange = { apQuery = it },
                                label = { Text("YouTube Search Topic / Channel Keyword") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            Text(
                                text = "Auto-Post Target Facebook Page",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (savedPages.isEmpty()) {
                                Text(
                                    text = "Connect at least 1 Facebook Page above to choose an auto-post target.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioError
                                )
                            } else {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    savedPages.forEach { page ->
                                        SelectablePill(
                                            label = page.verifiedPageName.ifBlank { page.label },
                                            selected = apTargetPageId == page.pageId,
                                            onClick = { apTargetPageId = page.pageId },
                                            selectedColor = StudioIndigo
                                        )
                                    }
                                }
                            }

                            Text(
                                text = "Daily Post Limit",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(1, 2, 3, 5).forEach { lim ->
                                    SelectablePill(
                                        label = "$lim / day",
                                        selected = apDailyLimit == lim,
                                        onClick = { apDailyLimit = lim }
                                    )
                                }
                            }

                            Text(
                                text = "Check Interval",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(2, 4, 6, 12).forEach { hrs ->
                                    SelectablePill(
                                        label = "Every ${hrs}h",
                                        selected = apIntervalHours == hrs,
                                        onClick = { apIntervalHours = hrs }
                                    )
                                }
                            }

                            Text(
                                text = "Auto Format & Style",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                AspectFormat.entries.forEach { fmt ->
                                    SelectablePill(
                                        label = fmt.label,
                                        selected = apAspect == fmt.name,
                                        onClick = { apAspect = fmt.name }
                                    )
                                }
                                TargetDurationMinutes.entries.forEach { dur ->
                                    SelectablePill(
                                        label = dur.label,
                                        selected = apDuration == dur.name,
                                        onClick = { apDuration = dur.name }
                                    )
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                RecapPresetMode.entries.forEach { mode ->
                                    SelectablePill(
                                        label = mode.displayName,
                                        selected = apMode == mode.name,
                                        onClick = { apMode = mode.name }
                                    )
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                RecapLanguage.entries.forEach { lang ->
                                    SelectablePill(
                                        label = lang.displayName,
                                        selected = apLanguage == lang.name,
                                        onClick = { apLanguage = lang.name }
                                    )
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Button(
                                    onClick = {
                                        onSaveAutoPilotConfig(
                                            autoPilotConfig.copy(
                                                enabled = apEnabled,
                                                searchQuery = apQuery.trim().ifBlank { "Judge Judy full episode" },
                                                dailyLimit = apDailyLimit,
                                                intervalHours = apIntervalHours,
                                                aspectFormatName = apAspect,
                                                presetModeName = apMode,
                                                languageName = apLanguage,
                                                durationName = apDuration,
                                                targetPageId = apTargetPageId
                                            )
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = StudioTeal),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Save Schedule", color = Color.White, fontWeight = FontWeight.SemiBold)
                                }
                                if (savedPages.isNotEmpty()) {
                                    OutlinedButton(
                                        onClick = onRunAutoPilotNow,
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AutoAwesome,
                                            contentDescription = null,
                                            tint = StudioCoral,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("Run Now", color = StudioCoral)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
