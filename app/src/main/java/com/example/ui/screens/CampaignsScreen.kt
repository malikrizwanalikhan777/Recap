package com.example.ui.screens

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.AutoPostCampaignEntity
import com.example.data.local.FacebookPageEntity
import com.example.domain.model.AspectFormat
import com.example.domain.model.CampaignPipelineType
import com.example.domain.model.ClipBackgroundMode
import com.example.domain.model.ClipMode
import com.example.domain.model.FacecamPlacement
import com.example.domain.model.GeminiVoiceCatalog
import com.example.domain.model.RecapLanguage
import com.example.domain.model.RecapPresetMode
import com.example.domain.model.RenderQuality
import com.example.domain.model.TargetDurationMinutes
import com.example.ui.components.SelectablePill
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioError
import com.example.ui.theme.StudioIndigo
import com.example.ui.theme.StudioIvoryCard
import com.example.ui.theme.StudioStoneBorder
import com.example.ui.theme.StudioSubtleSurface
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioTeal

@Composable
fun CampaignsScreen(
    campaigns: List<AutoPostCampaignEntity>,
    savedFbPages: List<FacebookPageEntity>,
    onSaveCampaign: (AutoPostCampaignEntity) -> Unit,
    onToggleCampaign: (Long, Boolean) -> Unit,
    onDeleteCampaign: (Long) -> Unit,
    onTestCampaign: (AutoPostCampaignEntity) -> Unit,
    onChangeCampaignPage: (Long, String) -> Unit,
    onOpenFbPageSetup: () -> Unit
) {
    var editingCampaign by remember { mutableStateOf<AutoPostCampaignEntity?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            item(key = "campaigns_header") {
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
                                imageVector = Icons.Default.RocketLaunch,
                                contentDescription = null,
                                tint = StudioCoral,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Multi-Page Automation Campaigns",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Create unlimited Recap or YT Clipping campaigns across different Facebook Pages • Auto-skips already posted videos",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = {
                                    editingCampaign = null
                                    showCreateDialog = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = StudioCoral),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1.3f)
                                    .height(48.dp)
                                    .testTag("new_campaign_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("New Campaign", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = onOpenFbPageSetup,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Default.Public, contentDescription = null, tint = StudioIndigo, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("FB Pages (${savedFbPages.size})", color = StudioIndigo, maxLines = 1)
                            }
                        }
                    }
                }
            }

            if (campaigns.isEmpty()) {
                item(key = "empty_campaigns") {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(StudioIvoryCard)
                            .border(1.dp, StudioStoneBorder, RoundedCornerShape(22.dp))
                            .padding(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = StudioTeal,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "No Automation Campaigns Yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Tap 'New Campaign' to assign a YouTube channel or keyword topic + a Facebook Page, then tap 'Test' anytime to verify live.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(campaigns, key = { it.id }) { campaign ->
                    val pageLabel = savedFbPages.firstOrNull { it.pageId == campaign.facebookPageId }
                        ?.let { it.verifiedPageName.ifBlank { it.label } }
                        ?: "Page ${campaign.facebookPageId}"

                    CampaignCard(
                        campaign = campaign,
                        pageLabel = pageLabel,
                        savedFbPages = savedFbPages,
                        onSelectPage = { pageId -> onChangeCampaignPage(campaign.id, pageId) },
                        onToggle = { enabled -> onToggleCampaign(campaign.id, enabled) },
                        onTest = { onTestCampaign(campaign) },
                        onEdit = {
                            editingCampaign = campaign
                            showCreateDialog = true
                        },
                        onDelete = { onDeleteCampaign(campaign.id) }
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        CampaignEditorDialog(
            initial = editingCampaign,
            savedFbPages = savedFbPages,
            onOpenFbSetup = onOpenFbPageSetup,
            onSave = { entity ->
                onSaveCampaign(entity)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false }
        )
    }
}

@Composable
private fun CampaignCard(
    campaign: AutoPostCampaignEntity,
    pageLabel: String,
    savedFbPages: List<FacebookPageEntity>,
    onSelectPage: (String) -> Unit,
    onToggle: (Boolean) -> Unit,
    onTest: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val isYtClip = campaign.pipelineType == CampaignPipelineType.YT_CLIPPING.name
    val pipelineBadge = if (isYtClip) {
        if (campaign.clipModeName == ClipMode.WITH_FACECAM.name) "YT Clip • With Facecam" else "YT Clip • Without Facecam"
    } else {
        "Recap • ${campaign.presetModeName.replace("_", " ").take(18)}"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = StudioIvoryCard),
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (campaign.enabled) StudioSuccess.copy(alpha = 0.5f) else StudioStoneBorder,
                shape = RoundedCornerShape(22.dp)
            )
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
                        text = campaign.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$pipelineBadge • Every ${campaign.intervalHours}h • Max ${campaign.dailyLimit}/day",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTeal
                    )
                }
                Switch(
                    checked = campaign.enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(checkedTrackColor = StudioSuccess)
                )
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(StudioSubtleSurface)
                    .border(1.dp, StudioStoneBorder.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                    .padding(10.dp)
            ) {
                Text(
                    text = "Source: ${campaign.targetSource}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Target FB Page: $pageLabel • Posted: ${campaign.totalPostedCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioIndigo,
                    fontWeight = FontWeight.SemiBold
                )
                if (savedFbPages.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = "Post to:",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        savedFbPages.forEach { pg ->
                            SelectablePill(
                                label = pg.verifiedPageName.ifBlank { pg.label },
                                selected = campaign.facebookPageId == pg.pageId,
                                onClick = { onSelectPage(pg.pageId) },
                                selectedColor = StudioIndigo
                            )
                        }
                    }
                }
                Text(
                    text = campaign.lastStatusMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioAmber
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onTest,
                    colors = ButtonDefaults.buttonColors(containerColor = StudioTeal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("test_campaign_${campaign.id}")
                ) {
                    Icon(Icons.Default.PlayCircleOutline, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Test Campaign", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
                IconButton(onClick = onEdit, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit campaign", tint = StudioCoral)
                }
                IconButton(onClick = onDelete, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete campaign", tint = StudioError)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CampaignEditorDialog(
    initial: AutoPostCampaignEntity?,
    savedFbPages: List<FacebookPageEntity>,
    onOpenFbSetup: () -> Unit,
    onSave: (AutoPostCampaignEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "Shorts Auto-Pilot #1") }
    var targetSource by remember { mutableStateOf(initial?.targetSource ?: "Judge Judy full episode") }
    var pipelineType by remember {
        mutableStateOf(
            runCatching { CampaignPipelineType.valueOf(initial?.pipelineType ?: CampaignPipelineType.YT_CLIPPING.name) }
                .getOrDefault(CampaignPipelineType.YT_CLIPPING)
        )
    }
    var clipMode by remember {
        mutableStateOf(
            runCatching { ClipMode.valueOf(initial?.clipModeName ?: ClipMode.WITH_FACECAM.name) }
                .getOrDefault(ClipMode.WITH_FACECAM)
        )
    }
    var selectedPageId by remember {
        mutableStateOf(
            initial?.facebookPageId?.takeIf { it.isNotBlank() }
                ?: savedFbPages.firstOrNull { it.isDefault }?.pageId
                ?: savedFbPages.firstOrNull()?.pageId.orEmpty()
        )
    }
    var dailyLimit by remember { mutableIntStateOf(initial?.dailyLimit ?: 3) }
    var intervalHours by remember { mutableIntStateOf(initial?.intervalHours ?: 4) }
    var presetMode by remember {
        mutableStateOf(
            runCatching { RecapPresetMode.valueOf(initial?.presetModeName ?: RecapPresetMode.JUDGE_JUDY_RECREATE.name) }
                .getOrDefault(RecapPresetMode.JUDGE_JUDY_RECREATE)
        )
    }
    var language by remember {
        mutableStateOf(
            runCatching { RecapLanguage.valueOf(initial?.languageName ?: RecapLanguage.ENGLISH.name) }
                .getOrDefault(RecapLanguage.ENGLISH)
        )
    }
    var duration by remember {
        mutableStateOf(
            runCatching { TargetDurationMinutes.valueOf(initial?.durationName ?: TargetDurationMinutes.ONE_MIN.name) }
                .getOrDefault(TargetDurationMinutes.ONE_MIN)
        )
    }
    var voice by remember { mutableStateOf(initial?.voiceName ?: "Charon") }
    var quality by remember {
        mutableStateOf(
            runCatching { RenderQuality.valueOf(initial?.qualityName ?: RenderQuality.Q_720P.name) }
                .getOrDefault(RenderQuality.Q_720P)
        )
    }
    var facecamPlacement by remember {
        mutableStateOf(
            runCatching { FacecamPlacement.valueOf(initial?.facecamPlacementName ?: FacecamPlacement.TOP.name) }
                .getOrDefault(FacecamPlacement.TOP)
        )
    }
    var bgMode by remember {
        mutableStateOf(
            runCatching { ClipBackgroundMode.valueOf(initial?.clipBgModeName ?: ClipBackgroundMode.BLUR.name) }
                .getOrDefault(ClipBackgroundMode.BLUR)
        )
    }
    var autoBgMusic by remember { mutableStateOf(initial?.autoBgMusic ?: true) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = StudioIvoryCard,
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
                Text(
                    text = if (initial == null) "Create Auto-Post Campaign" else "Edit Campaign",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Campaign Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = targetSource,
                    onValueChange = { targetSource = it },
                    label = { Text("YouTube Channel URL OR Search Keywords") },
                    placeholder = { Text("https://youtube.com/@Channel or keywords") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Post To Facebook Page",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "+ Add Page",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioIndigo,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenFbSetup)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                if (savedFbPages.isEmpty()) {
                    OutlinedButton(onClick = onOpenFbSetup, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Text("Connect a Facebook Page First", color = StudioIndigo)
                    }
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        savedFbPages.forEach { pg ->
                            SelectablePill(
                                label = pg.verifiedPageName.ifBlank { pg.label },
                                selected = selectedPageId == pg.pageId,
                                onClick = { selectedPageId = pg.pageId },
                                selectedColor = StudioIndigo
                            )
                        }
                    }
                }

                Text("Pipeline Type", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    CampaignPipelineType.entries.forEach { pType ->
                        SelectablePill(
                            label = pType.displayName,
                            selected = pipelineType == pType,
                            onClick = { pipelineType = pType },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (pipelineType == CampaignPipelineType.YT_CLIPPING) {
                    Text("Clip Style", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        ClipMode.entries.forEach { cm ->
                            SelectablePill(
                                label = cm.displayName,
                                selected = clipMode == cm,
                                onClick = { clipMode = cm },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (clipMode == ClipMode.WITH_FACECAM) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FacecamPlacement.entries.forEach { fp ->
                                SelectablePill(
                                    label = fp.displayName,
                                    selected = facecamPlacement == fp,
                                    onClick = { facecamPlacement = fp }
                                )
                            }
                        }
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ClipBackgroundMode.entries.forEach { bm ->
                                SelectablePill(
                                    label = bm.displayName,
                                    selected = bgMode == bm,
                                    onClick = { bgMode = bm }
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(StudioSubtleSurface)
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Auto BG Music + 1.2x Voiceover", style = MaterialTheme.typography.bodySmall)
                            Switch(
                                checked = autoBgMusic,
                                onCheckedChange = { autoBgMusic = it },
                                colors = SwitchDefaults.colors(checkedTrackColor = StudioTeal)
                            )
                        }
                    }
                } else {
                    Text("Recap Mode & Duration", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        RecapPresetMode.entries.forEach { m ->
                            SelectablePill(label = m.displayName, selected = presetMode == m, onClick = { presetMode = m })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        TargetDurationMinutes.entries.forEach { d ->
                            SelectablePill(label = d.label, selected = duration == d, onClick = { duration = d })
                        }
                    }
                }

                Text("Language, Voice & Quality", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    RecapLanguage.entries.forEach { l ->
                        SelectablePill(label = l.displayName, selected = language == l, onClick = { language = l })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    GeminiVoiceCatalog.allVoices.forEach { v ->
                        SelectablePill(label = v.displayName, selected = voice == v.apiName, onClick = { voice = v.apiName })
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RenderQuality.entries.forEach { q ->
                        SelectablePill(label = q.label, selected = quality == q, onClick = { quality = q })
                    }
                }

                Text("Daily Limit & Check Schedule", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf(1, 2, 3, 5, 8).forEach { lim ->
                        SelectablePill(label = "$lim/day", selected = dailyLimit == lim, onClick = { dailyLimit = lim })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf(1, 2, 4, 6, 12).forEach { hrs ->
                        SelectablePill(label = "Every ${hrs}h", selected = intervalHours == hrs, onClick = { intervalHours = hrs })
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            onSave(
                                AutoPostCampaignEntity(
                                    id = initial?.id ?: 0L,
                                    name = name.trim().ifBlank { "Auto Campaign" },
                                    enabled = initial?.enabled ?: true,
                                    pipelineType = pipelineType.name,
                                    clipModeName = clipMode.name,
                                    targetSource = targetSource.trim().ifBlank { "Judge Judy full episode" },
                                    facebookPageId = selectedPageId,
                                    dailyLimit = dailyLimit,
                                    intervalHours = intervalHours,
                                    aspectFormatName = AspectFormat.SHORTS_9_16.name,
                                    presetModeName = presetMode.name,
                                    languageName = language.name,
                                    durationName = duration.name,
                                    voiceName = voice,
                                    qualityName = quality.name,
                                    facecamPlacementName = facecamPlacement.name,
                                    clipBgModeName = bgMode.name,
                                    autoBgMusic = autoBgMusic,
                                    lastRunAtMs = initial?.lastRunAtMs ?: 0L,
                                    lastStatusMessage = initial?.lastStatusMessage ?: "Ready — Tap Test Campaign to run 1 cycle",
                                    totalPostedCount = initial?.totalPostedCount ?: 0,
                                    createdAt = initial?.createdAt ?: System.currentTimeMillis()
                                )
                            )
                        },
                        enabled = targetSource.isNotBlank() && selectedPageId.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = StudioCoral),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.3f)
                    ) {
                        Text("Save Campaign", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
