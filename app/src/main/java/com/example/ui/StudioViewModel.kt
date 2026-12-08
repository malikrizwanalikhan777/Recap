package com.example.ui

import android.app.Application
import android.media.MediaPlayer
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.EngineInitState
import com.example.RecapCutApp
import com.example.data.facebook.FacebookPageApiClient
import com.example.data.gemini.GeminiApiClient
import com.example.data.local.AutoPostCampaignEntity
import com.example.data.local.FacebookPageEntity
import com.example.data.local.FbAutoPilotConfig
import com.example.data.local.GeminiApiKeyEntity
import com.example.data.local.RenderedProjectEntity
import com.example.data.ytdlp.MediaEngineTelemetry
import com.example.data.ytdlp.YtDlpRepository
import com.example.domain.model.AspectFormat
import com.example.domain.model.CaptionAnimationStyle
import com.example.domain.model.CaptionColorTheme
import com.example.domain.model.CaptionFontOption
import com.example.domain.model.CaptionPosition
import com.example.domain.model.CaptionPresetPosition
import com.example.domain.model.ClipBackgroundMode
import com.example.domain.model.ClipBatchRequest
import com.example.domain.model.ClipMode
import com.example.domain.model.CropRect
import com.example.domain.model.FacecamPlacement
import com.example.domain.model.FetchedVideoPart
import com.example.domain.model.GeneratedRecapScript
import com.example.domain.model.MotionEffectMode
import com.example.domain.model.RecapLanguage
import com.example.domain.model.RecapPresetMode
import com.example.domain.model.RenderJobRequest
import com.example.domain.model.RenderProgressState
import com.example.domain.model.RenderQuality
import com.example.domain.model.TargetDurationMinutes
import com.example.domain.model.TransitionEffectMode
import com.example.domain.model.VideoPartInput
import com.example.domain.model.ViralMomentCandidate
import com.example.domain.model.VoiceGender
import com.example.service.FbAutoPilotScheduler
import com.example.service.RenderCoordinator
import com.example.service.RenderQueueSnapshot
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

data class PendingAutoPostVideo(
    val filePath: String,
    val title: String,
    val description: String,
    val isReels916: Boolean
)

data class StudioUiState(
    val partInputs: List<VideoPartInput> = listOf(
        VideoPartInput(id = UUID.randomUUID().toString(), partNumber = 1, url = "")
    ),
    val isFetchingParts: Boolean = false,
    val fetchProgressPercent: Int = 0,
    val fetchStatusMessage: String = "",
    val fetchError: String? = null,
    val fetchedParts: List<FetchedVideoPart> = emptyList(),
    val activePreviewPartIndex: Int = 0,

    // Editor configuration
    val aspectFormat: AspectFormat = AspectFormat.LANDSCAPE_16_9,
    val cropRect: CropRect = CropRect(),
    val captionFont: CaptionFontOption = CaptionFontOption.LILITA_ONE,
    val captionStyle: CaptionAnimationStyle = CaptionAnimationStyle.KARAOKE_POP,
    val captionPosition: CaptionPosition = CaptionPosition(),
    val captionSizeScale: Float = 1.0f,
    val captionColorTheme: CaptionColorTheme = CaptionColorTheme.RAINBOW_MIX,
    val motionEffect: MotionEffectMode = MotionEffectMode.AUTO_MIX,
    val transitionEffect: TransitionEffectMode = TransitionEffectMode.AUTO_MIX,
    val voiceGenderFilter: VoiceGender? = null,
    val selectedVoice: String = "Charon",
    val presetMode: RecapPresetMode = RecapPresetMode.JUDGE_JUDY_RECREATE,
    val creatorAttributionName: String = "",
    val language: RecapLanguage = RecapLanguage.ENGLISH,
    val targetDuration: TargetDurationMinutes = TargetDurationMinutes.THREE,
    val renderQuality: RenderQuality = RenderQuality.Q_720P,
    val backgroundRenderEnabled: Boolean = true,

    // Script preview state
    val isGeneratingScriptPreview: Boolean = false,
    val scriptPreviewProgressPercent: Int = 0,
    val previewScript: GeneratedRecapScript? = null,
    val scriptPreviewError: String? = null,

    // Voice test state
    val testingVoiceName: String? = null,
    val voiceTestMessage: String? = null,

    // Key vault popup & key saving
    val showApiKeyDialog: Boolean = false,
    val pendingGenerateAfterKeySave: Boolean = false,
    val isVerifyingKey: Boolean = false,
    val keyDialogError: String? = null,
    val keyDialogSuccess: String? = null,

    // Facebook Page auto-post setup & publishing state
    val showFbSetupDialog: Boolean = false,
    val isVerifyingFbPage: Boolean = false,
    val fbSetupError: String? = null,
    val fbSetupSuccess: String? = null,
    val isPostingToFb: Boolean = false,
    val fbPostBanner: String? = null,
    val pendingAutoPostVideo: PendingAutoPostVideo? = null,

    // Media engine update state
    val isUpdatingYtDlp: Boolean = false,
    val updateProgressPercent: Int = 0,
    val ytDlpUpdateBanner: String? = null
)

data class YtClipUiState(
    val sourceUrl: String = "",
    val isFetching: Boolean = false,
    val fetchProgressPercent: Int = 0,
    val fetchStageMessage: String = "",
    val fetchError: String? = null,
    val fetchedPart: FetchedVideoPart? = null,
    val clipMode: ClipMode = ClipMode.WITHOUT_FACECAM,
    // 3:2 clip default (WITHOUT_FACECAM) and 9:5 Facecam + 9:11 Gameplay default (WITH_FACECAM) on 16:9 stage
    val gameplayCropRect: CropRect = CropRect(left = 0.08f, top = 0.07f, right = 0.8056f, bottom = 0.93f),
    val facecamCropRect: CropRect = CropRect(left = 0.70f, top = 0.04f, right = 0.97f, bottom = 0.307f),
    val facecamPlacement: FacecamPlacement = FacecamPlacement.TOP,
    val backgroundMode: ClipBackgroundMode = ClipBackgroundMode.BLUR,
    val backgroundColorArgb: Int = 0xFF10141C.toInt(),
    val captionFont: CaptionFontOption = CaptionFontOption.LILITA_ONE,
    val captionStyle: CaptionAnimationStyle = CaptionAnimationStyle.KARAOKE_POP,
    val captionPosition: CaptionPosition = CaptionPosition(xFraction = 0.50f, yFraction = 0.78f, preset = CaptionPresetPosition.BOTTOM),
    val captionSizeScale: Float = 1.0f,
    val captionColorTheme: CaptionColorTheme = CaptionColorTheme.RAINBOW_MIX,
    val language: RecapLanguage = RecapLanguage.ENGLISH,
    val selectedVoice: String = "Charon",
    val autoBgMusic: Boolean = true,
    val renderQuality: RenderQuality = RenderQuality.Q_720P,
    val backgroundRenderEnabled: Boolean = true,
    val isDetectingAreas: Boolean = false,
    val detectProgressPercent: Int = 0,
    val areaDetectMessage: String? = null,
    val isAnalyzingMoments: Boolean = false,
    val analyzeProgressPercent: Int = 0,
    val analyzeStageMessage: String = "",
    val analyzeError: String? = null,
    val viralMoments: List<ViralMomentCandidate> = emptyList()
)

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as RecapCutApp
    private val dao = app.database.studioDao()
    private val preferences = app.preferences
    private val ytDlpRepository = YtDlpRepository(app, preferences)
    private val geminiApiClient = GeminiApiClient(app)
    private val facebookApiClient = FacebookPageApiClient()

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    private val _ytClipState = MutableStateFlow(YtClipUiState())
    val ytClipState: StateFlow<YtClipUiState> = _ytClipState.asStateFlow()

    val savedApiKeys: StateFlow<List<GeminiApiKeyEntity>> = dao.observeApiKeys()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savedFacebookPages: StateFlow<List<FacebookPageEntity>> = dao.observeFacebookPages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savedCampaigns: StateFlow<List<AutoPostCampaignEntity>> = dao.observeCampaigns()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val fbAutoPilotConfig: StateFlow<FbAutoPilotConfig> = preferences.fbAutoPilotConfig
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FbAutoPilotConfig())

    val renderedProjects: StateFlow<List<RenderedProjectEntity>> = dao.observeRenderedProjects()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val ytDlpVersion: StateFlow<String> = preferences.ytDlpVersion
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "Ready")

    val mediaEngineStatus: StateFlow<String> = MediaEngineTelemetry.status

    val engineState: StateFlow<EngineInitState> = app.engineState

    val renderState: StateFlow<RenderProgressState> = RenderCoordinator.stateFlow(app)
    val renderQueueState: StateFlow<RenderQueueSnapshot> = RenderCoordinator.queueFlow(app)

    private var voicePreviewPlayer: MediaPlayer? = null

    // ---- Multi-part URL Management ----

    fun updatePartUrl(id: String, newUrl: String) {
        _uiState.update { state ->
            state.copy(
                partInputs = state.partInputs.map {
                    if (it.id == id) it.copy(url = newUrl) else it
                },
                fetchError = null
            )
        }
    }

    fun addVideoPartSlot() {
        _uiState.update { state ->
            val nextNum = state.partInputs.size + 1
            if (nextNum > 8) return@update state
            state.copy(
                partInputs = state.partInputs + VideoPartInput(
                    id = UUID.randomUUID().toString(),
                    partNumber = nextNum,
                    url = ""
                )
            )
        }
    }

    fun removeVideoPartSlot(id: String) {
        _uiState.update { state ->
            if (state.partInputs.size <= 1) return@update state
            val remaining = state.partInputs
                .filterNot { it.id == id }
                .mapIndexed { idx, item -> item.copy(partNumber = idx + 1) }
            state.copy(partInputs = remaining)
        }
    }

    fun startFetchingVideoParts(onSuccessNavigateToEditor: () -> Unit) {
        val validInputs = _uiState.value.partInputs.filter { it.url.isNotBlank() }
        if (validInputs.isEmpty()) {
            _uiState.update { it.copy(fetchError = "Please paste at least one YouTube video link.") }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isFetchingParts = true,
                    fetchProgressPercent = 6,
                    fetchError = null,
                    fetchStatusMessage = "Connecting to media engine..."
                )
            }

            val tickerJob: Job = launch {
                while (true) {
                    delay(260L)
                    _uiState.update { s ->
                        if (!s.isFetchingParts || s.fetchProgressPercent >= 94) s
                        else s.copy(fetchProgressPercent = (s.fetchProgressPercent + 3).coerceAtMost(94))
                    }
                }
            }

            val fetchedList = mutableListOf<FetchedVideoPart>()
            try {
                for ((idx, input) in validInputs.withIndex()) {
                    val sliceStart = (idx * 95) / validInputs.size
                    val sliceSpan = 95 / validInputs.size
                    _uiState.update {
                        it.copy(
                            fetchProgressPercent = (sliceStart + 8).coerceIn(1, 95),
                            fetchStatusMessage = "Fetching Part ${idx + 1} of ${validInputs.size}..."
                        )
                    }
                    val result = ytDlpRepository.fetchVideoPart(
                        url = input.url,
                        partNumber = idx + 1,
                        prefer360pPreview = true,
                        onProgress = { innerPct, msg ->
                            val mapped = (sliceStart + (innerPct * sliceSpan) / 100).coerceIn(1, 98)
                            _uiState.update { s ->
                                s.copy(
                                    fetchProgressPercent = maxOf(s.fetchProgressPercent, mapped),
                                    fetchStatusMessage = "Part ${idx + 1}/${validInputs.size}: $msg"
                                )
                            }
                        }
                    )
                    if (result.isFailure) {
                        tickerJob.cancel()
                        val err = result.exceptionOrNull()?.message ?: "Failed to fetch Part ${idx + 1}."
                        _uiState.update {
                            it.copy(
                                isFetchingParts = false,
                                fetchProgressPercent = 0,
                                fetchError = err,
                                fetchStatusMessage = ""
                            )
                        }
                        return@launch
                    }
                    fetchedList.add(result.getOrThrow())
                }
            } finally {
                tickerJob.cancel()
            }

            _uiState.update { state ->
                val defaultAttr = if (state.presetMode == RecapPresetMode.DOCUMENTARY_ANALYSIS &&
                    state.creatorAttributionName.isBlank()
                ) {
                    fetchedList.firstOrNull()?.uploader.orEmpty()
                } else {
                    state.creatorAttributionName
                }
                state.copy(
                    isFetchingParts = false,
                    fetchProgressPercent = 100,
                    fetchStatusMessage = "",
                    fetchedParts = fetchedList,
                    activePreviewPartIndex = 0,
                    previewScript = null,
                    scriptPreviewError = null,
                    creatorAttributionName = defaultAttr
                )
            }
            onSuccessNavigateToEditor()
        }
    }

    fun retryRecapPreviewStream(partIndex: Int) {
        val parts = _uiState.value.fetchedParts
        val target = parts.getOrNull(partIndex) ?: return
        viewModelScope.launch {
            val refreshed = ytDlpRepository.fetchVideoPart(
                url = target.originalUrl,
                partNumber = target.partNumber,
                prefer360pPreview = true,
                bypassCache = true
            ).getOrNull() ?: return@launch
            _uiState.update { state ->
                state.copy(
                    fetchedParts = state.fetchedParts.mapIndexed { i, p ->
                        if (i == partIndex) refreshed else p
                    }
                )
            }
        }
    }

    // ---- Studio Editor Controls ----

    fun selectPreviewPart(index: Int) {
        _uiState.update { it.copy(activePreviewPartIndex = index.coerceAtLeast(0)) }
    }

    fun setAspectFormat(format: AspectFormat) {
        _uiState.update { it.copy(aspectFormat = format) }
    }

    fun updateCropRect(cropRect: CropRect) {
        _uiState.update { it.copy(cropRect = cropRect) }
    }

    fun resetCropRect() {
        _uiState.update { it.copy(cropRect = CropRect(0.08f, 0.08f, 0.92f, 0.92f)) }
    }

    fun setCaptionFont(font: CaptionFontOption) {
        _uiState.update { it.copy(captionFont = font) }
    }

    fun setCaptionStyle(style: CaptionAnimationStyle) {
        _uiState.update { it.copy(captionStyle = style) }
    }

    fun setCaptionSizeScale(scale: Float) {
        _uiState.update { it.copy(captionSizeScale = scale.coerceIn(0.75f, 1.45f)) }
    }

    fun setCaptionColorTheme(theme: CaptionColorTheme) {
        _uiState.update { it.copy(captionColorTheme = theme) }
    }

    fun setCaptionPresetPosition(preset: CaptionPresetPosition) {
        _uiState.update {
            it.copy(
                captionPosition = CaptionPosition(
                    xFraction = 0.50f,
                    yFraction = preset.defaultY,
                    preset = preset
                )
            )
        }
    }

    fun dragCaptionPosition(deltaXFraction: Float, deltaYFraction: Float) {
        _uiState.update { state ->
            val newX = (state.captionPosition.xFraction + deltaXFraction).coerceIn(0.15f, 0.85f)
            val newY = (state.captionPosition.yFraction + deltaYFraction).coerceIn(0.10f, 0.90f)
            state.copy(
                captionPosition = CaptionPosition(
                    xFraction = newX,
                    yFraction = newY,
                    preset = CaptionPresetPosition.CUSTOM
                )
            )
        }
    }

    fun setVoiceGenderFilter(gender: VoiceGender?) {
        _uiState.update { it.copy(voiceGenderFilter = gender) }
    }

    fun selectVoice(voiceName: String) {
        _uiState.update { it.copy(selectedVoice = voiceName, voiceTestMessage = null) }
    }

    fun setPresetMode(mode: RecapPresetMode) {
        _uiState.update { state ->
            val suggestedAttr = if (mode == RecapPresetMode.DOCUMENTARY_ANALYSIS &&
                state.creatorAttributionName.isBlank()
            ) {
                state.fetchedParts.firstOrNull()?.uploader.orEmpty()
            } else {
                state.creatorAttributionName
            }
            state.copy(
                presetMode = mode,
                creatorAttributionName = suggestedAttr,
                previewScript = null
            )
        }
    }

    fun setCreatorAttributionName(name: String) {
        _uiState.update { it.copy(creatorAttributionName = name, previewScript = null) }
    }

    fun setLanguage(language: RecapLanguage) {
        _uiState.update { it.copy(language = language, previewScript = null) }
    }

    fun setTargetDuration(duration: TargetDurationMinutes) {
        _uiState.update { it.copy(targetDuration = duration, previewScript = null) }
    }

    fun setRenderQuality(quality: RenderQuality) {
        _uiState.update { it.copy(renderQuality = quality) }
    }

    fun setBackgroundRenderEnabled(enabled: Boolean) {
        _uiState.update { it.copy(backgroundRenderEnabled = enabled) }
    }

    fun setMotionEffect(effect: MotionEffectMode) {
        _uiState.update { it.copy(motionEffect = effect) }
    }

    fun setTransitionEffect(effect: TransitionEffectMode) {
        _uiState.update { it.copy(transitionEffect = effect) }
    }

    // ---- AI Studio Key Vault ----

    fun openApiKeyDialog(pendingGenerate: Boolean = false) {
        _uiState.update {
            it.copy(
                showApiKeyDialog = true,
                pendingGenerateAfterKeySave = pendingGenerate,
                keyDialogError = null,
                keyDialogSuccess = null
            )
        }
    }

    fun dismissApiKeyDialog() {
        _uiState.update {
            it.copy(
                showApiKeyDialog = false,
                pendingGenerateAfterKeySave = false,
                keyDialogError = null,
                keyDialogSuccess = null
            )
        }
    }

    fun saveAndVerifyApiKey(name: String, rawKey: String, onTriggerPendingGenerate: () -> Unit) {
        val cleanName = name.trim().ifBlank { "Studio Key ${savedApiKeys.value.size + 1}" }
        val cleanKey = rawKey.trim()
        if (cleanKey.length < 15) {
            _uiState.update { it.copy(keyDialogError = "Please paste a valid AI Studio key.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isVerifyingKey = true, keyDialogError = null, keyDialogSuccess = null) }
            val discovery = geminiApiClient.discoverWorkingModels(cleanKey)
            if (discovery.isFailure) {
                _uiState.update {
                    it.copy(
                        isVerifyingKey = false,
                        keyDialogError = discovery.exceptionOrNull()?.message
                            ?: "Could not verify key. Check your internet connection or key."
                    )
                }
                return@launch
            }

            val models = discovery.getOrThrow()
            dao.clearAllActiveKeys()
            dao.insertApiKey(
                GeminiApiKeyEntity(
                    name = cleanName,
                    apiKey = cleanKey,
                    isActive = true,
                    discoveredTextModel = models.textModel,
                    discoveredTtsModel = models.ttsModel
                )
            )
            val shouldProceed = _uiState.value.pendingGenerateAfterKeySave
            _uiState.update {
                it.copy(
                    isVerifyingKey = false,
                    keyDialogSuccess = "Verified & Ready!",
                    showApiKeyDialog = !shouldProceed,
                    pendingGenerateAfterKeySave = false
                )
            }
            if (shouldProceed) {
                onTriggerPendingGenerate()
            }
        }
    }

    fun setActiveApiKey(id: Long) {
        viewModelScope.launch {
            dao.clearAllActiveKeys()
            dao.markKeyActive(id)
        }
    }

    fun deleteApiKey(id: Long) {
        viewModelScope.launch {
            dao.deleteApiKey(id)
            val remaining = dao.getAllApiKeysOnce()
            if (remaining.isNotEmpty() && remaining.none { it.isActive }) {
                dao.markKeyActive(remaining.first().id)
            }
        }
    }

    // ---- Optional Facebook Page Setup & Auto-Post ----

    fun openFbSetupDialog(pendingVideo: PendingAutoPostVideo? = null) {
        _uiState.update {
            it.copy(
                showFbSetupDialog = true,
                pendingAutoPostVideo = pendingVideo ?: it.pendingAutoPostVideo,
                fbSetupError = null,
                fbSetupSuccess = null
            )
        }
    }

    fun dismissFbSetupDialog() {
        _uiState.update {
            it.copy(
                showFbSetupDialog = false,
                pendingAutoPostVideo = null,
                fbSetupError = null,
                fbSetupSuccess = null
            )
        }
    }

    fun verifyAndSaveFacebookPage(label: String, pageId: String, token: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isVerifyingFbPage = true, fbSetupError = null, fbSetupSuccess = null) }
            val result = facebookApiClient.verifyPageCredentials(pageId, token)
            if (result.isFailure) {
                _uiState.update {
                    it.copy(
                        isVerifyingFbPage = false,
                        fbSetupError = result.exceptionOrNull()?.message ?: "Verification failed."
                    )
                }
                return@launch
            }
            val verifiedName = result.getOrThrow()
            val cleanLabel = label.trim().ifBlank { verifiedName }
            dao.clearDefaultFacebookPages()
            val newId = dao.insertFacebookPage(
                FacebookPageEntity(
                    label = cleanLabel,
                    pageId = pageId.trim(),
                    verifiedPageName = verifiedName,
                    accessToken = token.trim(),
                    isDefault = true
                )
            )
            val pending = _uiState.value.pendingAutoPostVideo
            _uiState.update {
                it.copy(
                    isVerifyingFbPage = false,
                    fbSetupSuccess = "Connected: $verifiedName"
                )
            }
            if (pending != null) {
                val savedPage = dao.getAllFacebookPagesOnce().firstOrNull { it.id == newId }
                    ?: dao.getAllFacebookPagesOnce().firstOrNull()
                if (savedPage != null) {
                    _uiState.update { it.copy(showFbSetupDialog = false, pendingAutoPostVideo = null) }
                    postToFacebookPage(savedPage, pending)
                }
            }
        }
    }

    fun setDefaultFacebookPage(id: Long) {
        viewModelScope.launch {
            dao.clearDefaultFacebookPages()
            dao.markFacebookPageDefault(id)
        }
    }

    fun deleteFacebookPage(id: Long) {
        viewModelScope.launch {
            dao.deleteFacebookPage(id)
            val remaining = dao.getAllFacebookPagesOnce()
            if (remaining.isNotEmpty() && remaining.none { it.isDefault }) {
                dao.markFacebookPageDefault(remaining.first().id)
            }
        }
    }

    fun requestAutoPostToFacebook(
        filePath: String,
        title: String,
        description: String,
        isReels916: Boolean
    ) {
        val pending = PendingAutoPostVideo(filePath, title, description, isReels916)
        val pages = savedFacebookPages.value
        when {
            pages.isEmpty() -> openFbSetupDialog(pending)
            pages.size == 1 -> postToFacebookPage(pages.first(), pending)
            else -> openFbSetupDialog(pending)
        }
    }

    fun postPendingVideoToPage(page: FacebookPageEntity) {
        val pending = _uiState.value.pendingAutoPostVideo ?: return
        _uiState.update { it.copy(showFbSetupDialog = false, pendingAutoPostVideo = null) }
        postToFacebookPage(page, pending)
    }

    private fun postToFacebookPage(page: FacebookPageEntity, video: PendingAutoPostVideo) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isPostingToFb = true,
                    fbPostBanner = "Uploading video to ${page.verifiedPageName.ifBlank { page.label }}..."
                )
            }
            val result = facebookApiClient.publishVideoToPage(
                page = page,
                mp4File = File(video.filePath),
                title = video.title,
                description = video.description,
                isReels916 = video.isReels916
            )
            _uiState.update {
                it.copy(
                    isPostingToFb = false,
                    fbPostBanner = result.fold(
                        onSuccess = { postId ->
                            "Auto-Posted to ${page.verifiedPageName.ifBlank { page.label }}! (ID: $postId)"
                        },
                        onFailure = { err ->
                            "FB Auto-Post failed: ${err.message}"
                        }
                    )
                )
            }
        }
    }

    fun dismissFbPostBanner() {
        _uiState.update { it.copy(fbPostBanner = null) }
    }

    fun saveFbAutoPilotConfig(config: FbAutoPilotConfig) {
        viewModelScope.launch {
            preferences.saveFbAutoPilotConfig(config)
            if (config.enabled) {
                FbAutoPilotScheduler.schedule(app, config.intervalHours)
                _uiState.update {
                    it.copy(
                        fbSetupSuccess = "Auto-Pilot enabled (${config.dailyLimit}/day, every ${config.intervalHours}h).",
                        fbPostBanner = "Background Auto-Pilot scheduled!"
                    )
                }
            } else {
                FbAutoPilotScheduler.cancel(app)
                _uiState.update {
                    it.copy(fbSetupSuccess = "Background Auto-Pilot paused.")
                }
            }
        }
    }

    fun runAutoPilotNow() {
        FbAutoPilotScheduler.runOnceNow(app)
        _uiState.update {
            it.copy(
                showFbSetupDialog = false,
                fbPostBanner = "Auto-Pilot started in background! New video will auto-post shortly."
            )
        }
    }

    // ---- Voice Preview & Script Preview ----

    fun testVoiceSample(voiceName: String) {
        val keys = savedApiKeys.value
        if (keys.isEmpty()) {
            openApiKeyDialog(pendingGenerate = false)
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(testingVoiceName = voiceName, voiceTestMessage = "Preparing voice sample...") }
            val sampleText = when (_uiState.value.presetMode) {
                RecapPresetMode.JUDGE_JUDY_RECREATE ->
                    "Here is the case! The plaintiff says she was never paid back, but wait until you hear the defendant's excuse."
                RecapPresetMode.DRAMA_TO_EXPLAIN ->
                    "In this episode you will see Ahmad go straight to Noreen's house and ask why she never showed up."
                RecapPresetMode.STORY_HORROR_RECREATE ->
                    "Ramesh walked down the dark village road when he suddenly noticed someone watching him from the shadows."
                else ->
                    "In a surprising turn of events, nobody expected what happened in the very next scene."
            }
            val tmpWav = File(app.cacheDir, "preview_${voiceName}.wav")
            val result = geminiApiClient.synthesizeVoiceSegment(
                keys = keys,
                text = sampleText,
                voiceName = voiceName,
                outputWavFile = tmpWav,
                language = _uiState.value.language
            )
            result.onSuccess { res ->
                playWavFile(res.wavFile)
                val engineLabel = if (res.usedGeminiTts) "Studio Voice" else "Device Voice"
                _uiState.update {
                    it.copy(
                        testingVoiceName = null,
                        voiceTestMessage = "Playing $voiceName ($engineLabel)"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        testingVoiceName = null,
                        voiceTestMessage = "Preview error: ${err.message}"
                    )
                }
            }
        }
    }

    private fun playWavFile(file: File) {
        runCatching {
            voicePreviewPlayer?.release()
            voicePreviewPlayer = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                start()
            }
        }
    }

    fun generateScriptPreview() {
        val keys = savedApiKeys.value
        if (keys.isEmpty()) {
            openApiKeyDialog(pendingGenerate = false)
            return
        }
        val parts = _uiState.value.fetchedParts
        if (parts.isEmpty()) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGeneratingScriptPreview = true,
                    scriptPreviewProgressPercent = 8,
                    scriptPreviewError = null
                )
            }
            val tickerJob: Job = launch {
                while (true) {
                    delay(260L)
                    _uiState.update { s ->
                        if (!s.isGeneratingScriptPreview || s.scriptPreviewProgressPercent >= 94) s
                        else s.copy(scriptPreviewProgressPercent = (s.scriptPreviewProgressPercent + 4).coerceAtMost(94))
                    }
                }
            }
            val state = _uiState.value
            val result = try {
                geminiApiClient.generateRecapScript(
                    keys = keys,
                    parts = parts,
                    mode = state.presetMode,
                    language = state.language,
                    targetDuration = state.targetDuration,
                    creatorAttributionName = state.creatorAttributionName
                )
            } finally {
                tickerJob.cancel()
            }
            result.onSuccess { script ->
                _uiState.update {
                    it.copy(
                        isGeneratingScriptPreview = false,
                        scriptPreviewProgressPercent = 100,
                        previewScript = script
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isGeneratingScriptPreview = false,
                        scriptPreviewProgressPercent = 0,
                        scriptPreviewError = err.message ?: "Failed to generate script preview."
                    )
                }
            }
        }
    }

    // ---- Start Video Render ----

    fun requestStartRender(onNavigateToRenderScreen: () -> Unit) {
        val keys = savedApiKeys.value
        if (keys.isEmpty()) {
            openApiKeyDialog(pendingGenerate = true)
            return
        }
        val state = _uiState.value
        if (state.fetchedParts.isEmpty()) return

        val jobRequest = RenderJobRequest(
            projectId = UUID.randomUUID().toString().take(8),
            parts = state.fetchedParts,
            aspectFormat = state.aspectFormat,
            cropRect = state.cropRect,
            captionFont = state.captionFont,
            captionStyle = state.captionStyle,
            captionPosition = state.captionPosition,
            captionSizeScale = state.captionSizeScale,
            captionColorTheme = state.captionColorTheme,
            motionEffect = state.motionEffect,
            transitionEffect = state.transitionEffect,
            selectedVoice = state.selectedVoice,
            presetMode = state.presetMode,
            creatorAttributionName = state.creatorAttributionName,
            language = state.language,
            targetDuration = state.targetDuration,
            renderQuality = state.renderQuality,
            runInBackground = state.backgroundRenderEnabled,
            customScript = state.previewScript
        )

        val wasBusy = RenderCoordinator.unifiedState.value is RenderProgressState.Running
        RenderCoordinator.startRender(app, jobRequest)
        if (wasBusy) {
            _uiState.update {
                it.copy(ytDlpUpdateBanner = "Added Recap video to background queue! Renders next automatically.")
            }
        }
        onNavigateToRenderScreen()
    }

    fun cancelRender() {
        RenderCoordinator.cancelRender(app)
    }

    fun removeQueuedRenderTask(taskId: String) {
        RenderCoordinator.removeQueuedTask(taskId)
    }

    fun clearRenderQueue() {
        RenderCoordinator.clearPendingQueue()
    }

    fun deleteRenderedProject(project: RenderedProjectEntity) {
        viewModelScope.launch {
            runCatching { File(project.outputFilePath).delete() }
            dao.deleteRenderedProject(project.id)
        }
    }

    fun updateYtDlpManually() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isUpdatingYtDlp = true,
                    updateProgressPercent = 8,
                    ytDlpUpdateBanner = null
                )
            }
            val tickerJob: Job = launch {
                while (true) {
                    delay(300L)
                    _uiState.update { s ->
                        if (!s.isUpdatingYtDlp || s.updateProgressPercent >= 92) s
                        else s.copy(updateProgressPercent = (s.updateProgressPercent + 5).coerceAtMost(92))
                    }
                }
            }
            val result = try {
                ytDlpRepository.updateYtDlpNow()
            } finally {
                tickerJob.cancel()
            }
            _uiState.update {
                it.copy(
                    isUpdatingYtDlp = false,
                    updateProgressPercent = 100,
                    ytDlpUpdateBanner = result.fold(
                        onSuccess = { ver -> "Media engine updated: $ver" },
                        onFailure = { e -> "Update check: ${e.message}" }
                    )
                )
            }
        }
    }

    fun dismissYtDlpBanner() {
        _uiState.update { it.copy(ytDlpUpdateBanner = null) }
    }

    // ---- YT Clipping Studio Actions ----

    fun updateClipSourceUrl(url: String) {
        _ytClipState.update { it.copy(sourceUrl = url, fetchError = null) }
    }

    fun fetchClipSourceVideo() {
        val raw = _ytClipState.value.sourceUrl.trim()
        if (raw.isBlank()) {
            _ytClipState.update { it.copy(fetchError = "Please paste a long YouTube video link first.") }
            return
        }
        viewModelScope.launch {
            _ytClipState.update {
                it.copy(
                    isFetching = true,
                    fetchProgressPercent = 6,
                    fetchStageMessage = "Connecting to media engine...",
                    fetchError = null,
                    areaDetectMessage = null,
                    viralMoments = emptyList(),
                    analyzeError = null
                )
            }
            val tickerJob: Job = launch {
                while (true) {
                    delay(250L)
                    _ytClipState.update { s ->
                        if (!s.isFetching || s.fetchProgressPercent >= 93) s
                        else s.copy(fetchProgressPercent = (s.fetchProgressPercent + 2).coerceAtMost(93))
                    }
                }
            }
            val res = try {
                ytDlpRepository.fetchVideoPart(
                    url = raw,
                    partNumber = 1,
                    prefer360pPreview = true,
                    onProgress = { pct, msg ->
                        _ytClipState.update { s ->
                            s.copy(
                                fetchProgressPercent = maxOf(s.fetchProgressPercent, pct.coerceIn(1, 99)),
                                fetchStageMessage = msg
                            )
                        }
                    }
                )
            } finally {
                tickerJob.cancel()
            }
            res.onSuccess { part ->
                _ytClipState.update {
                    it.copy(
                        isFetching = false,
                        fetchProgressPercent = 100,
                        fetchStageMessage = "Ready!",
                        fetchedPart = part,
                        fetchError = null
                    )
                }
                if (_ytClipState.value.clipMode == ClipMode.WITH_FACECAM && savedApiKeys.value.isNotEmpty()) {
                    autoDetectClipAreas(userTriggered = false)
                }
            }.onFailure { err ->
                _ytClipState.update {
                    it.copy(
                        isFetching = false,
                        fetchProgressPercent = 0,
                        fetchStageMessage = "",
                        fetchError = err.message ?: "Failed to fetch YouTube video."
                    )
                }
            }
        }
    }

    fun retryClipPreviewStream() {
        val part = _ytClipState.value.fetchedPart ?: return
        viewModelScope.launch {
            val refreshed = ytDlpRepository.fetchVideoPart(
                url = part.originalUrl,
                partNumber = 1,
                prefer360pPreview = true,
                bypassCache = true
            ).getOrNull() ?: return@launch
            _ytClipState.update { it.copy(fetchedPart = refreshed) }
        }
    }

    fun setClipMode(mode: ClipMode) {
        var hasLoadedPart = false
        _ytClipState.update { state ->
            hasLoadedPart = state.fetchedPart != null
            val defaultGp = if (mode == ClipMode.WITH_FACECAM) {
                // 9:11 vertical gameplay ratio on 16:9 stage
                CropRect(left = 0.27f, top = 0.045f, right = 0.69f, bottom = 0.955f)
            } else {
                // 3:2 center clip ratio on 16:9 stage
                CropRect(left = 0.08f, top = 0.07f, right = 0.8056f, bottom = 0.93f)
            }
            // 9:5 facecam ratio on 16:9 stage (top-right default)
            val defaultFc = CropRect(left = 0.70f, top = 0.04f, right = 0.97f, bottom = 0.307f)
            state.copy(
                clipMode = mode,
                gameplayCropRect = defaultGp,
                facecamCropRect = defaultFc,
                areaDetectMessage = null,
                viralMoments = emptyList(),
                analyzeError = null
            )
        }
        if (mode == ClipMode.WITH_FACECAM && hasLoadedPart && savedApiKeys.value.isNotEmpty()) {
            autoDetectClipAreas(userTriggered = false)
        }
    }

    fun resetClipCropBoxes() {
        _ytClipState.update { state ->
            val defaultGp = if (state.clipMode == ClipMode.WITH_FACECAM) {
                CropRect(left = 0.27f, top = 0.045f, right = 0.69f, bottom = 0.955f)
            } else {
                CropRect(left = 0.08f, top = 0.07f, right = 0.8056f, bottom = 0.93f)
            }
            val defaultFc = CropRect(left = 0.70f, top = 0.04f, right = 0.97f, bottom = 0.307f)
            state.copy(
                gameplayCropRect = defaultGp,
                facecamCropRect = defaultFc,
                areaDetectMessage = if (state.clipMode == ClipMode.WITH_FACECAM) {
                    "Reset to default 9:5 Facecam + 9:11 Gameplay"
                } else {
                    "Reset to default 3:2 Clip frame"
                }
            )
        }
    }

    fun autoDetectClipAreas(userTriggered: Boolean = false, sampleTimeSec: Double? = null) {
        val stateSnap = _ytClipState.value
        val part = stateSnap.fetchedPart ?: return
        val keys = savedApiKeys.value
        if (keys.isEmpty()) {
            if (userTriggered) {
                openApiKeyDialog(pendingGenerate = false)
            }
            return
        }
        val isWithFacecam = stateSnap.clipMode == ClipMode.WITH_FACECAM
        viewModelScope.launch {
            _ytClipState.update {
                it.copy(
                    isDetectingAreas = true,
                    detectProgressPercent = 8,
                    areaDetectMessage = "Scanning real video frames for facecam & gameplay..."
                )
            }
            val tickerJob: Job = launch {
                while (true) {
                    delay(220L)
                    _ytClipState.update { s ->
                        if (!s.isDetectingAreas || s.detectProgressPercent >= 93) s
                        else s.copy(detectProgressPercent = (s.detectProgressPercent + 6).coerceAtMost(93))
                    }
                }
            }
            val res = try {
                geminiApiClient.detectFacecamAndGameplay(
                    keys = keys,
                    part = part,
                    isWithFacecam = isWithFacecam,
                    sampleTimeSec = sampleTimeSec
                )
            } finally {
                tickerJob.cancel()
            }
            res.onSuccess { detected ->
                _ytClipState.update { state ->
                    state.copy(
                        isDetectingAreas = false,
                        detectProgressPercent = 100,
                        gameplayCropRect = detected.gameplayRect,
                        facecamCropRect = if (detected.hasFacecam) detected.facecamRect else state.facecamCropRect,
                        areaDetectMessage = detected.summary
                    )
                }
            }.onFailure { err ->
                _ytClipState.update {
                    it.copy(
                        isDetectingAreas = false,
                        detectProgressPercent = 0,
                        areaDetectMessage = if (userTriggered) "Auto-Detect failed: ${err.message}" else null
                    )
                }
            }
        }
    }

    fun updateClipGameplayCrop(rect: CropRect) {
        _ytClipState.update { it.copy(gameplayCropRect = rect) }
    }

    fun updateClipFacecamCrop(rect: CropRect) {
        _ytClipState.update { it.copy(facecamCropRect = rect) }
    }

    fun setClipFacecamPlacement(placement: FacecamPlacement) {
        _ytClipState.update { it.copy(facecamPlacement = placement) }
    }

    fun setClipBackgroundMode(mode: ClipBackgroundMode) {
        _ytClipState.update { it.copy(backgroundMode = mode) }
    }

    fun setClipBackgroundColor(argb: Int) {
        _ytClipState.update { it.copy(backgroundColorArgb = argb, backgroundMode = ClipBackgroundMode.SOLID_COLOR) }
    }

    fun setClipCaptionFont(font: CaptionFontOption) {
        _ytClipState.update { it.copy(captionFont = font) }
    }

    fun setClipCaptionStyle(style: CaptionAnimationStyle) {
        _ytClipState.update { it.copy(captionStyle = style) }
    }

    fun setClipCaptionSizeScale(scale: Float) {
        _ytClipState.update { it.copy(captionSizeScale = scale.coerceIn(0.75f, 1.45f)) }
    }

    fun setClipCaptionColorTheme(theme: CaptionColorTheme) {
        _ytClipState.update { it.copy(captionColorTheme = theme) }
    }

    fun setClipCaptionPresetPosition(preset: CaptionPresetPosition) {
        _ytClipState.update {
            it.copy(
                captionPosition = CaptionPosition(
                    xFraction = 0.50f,
                    yFraction = preset.defaultY,
                    preset = preset
                )
            )
        }
    }

    fun dragClipCaptionPosition(dxFraction: Float, dyFraction: Float) {
        _ytClipState.update { state ->
            val newX = (state.captionPosition.xFraction + dxFraction).coerceIn(0.14f, 0.86f)
            val newY = (state.captionPosition.yFraction + dyFraction).coerceIn(0.08f, 0.92f)
            state.copy(
                captionPosition = CaptionPosition(newX, newY, CaptionPresetPosition.CUSTOM)
            )
        }
    }

    fun setClipLanguage(language: RecapLanguage) {
        _ytClipState.update { it.copy(language = language) }
    }

    fun setClipVoice(voice: String) {
        _ytClipState.update { it.copy(selectedVoice = voice) }
    }

    fun setClipAutoBgMusic(enabled: Boolean) {
        _ytClipState.update { it.copy(autoBgMusic = enabled) }
    }

    fun setClipQuality(quality: RenderQuality) {
        _ytClipState.update { it.copy(renderQuality = quality) }
    }

    fun analyzeClipViralMoments() {
        val keys = savedApiKeys.value
        if (keys.isEmpty()) {
            openApiKeyDialog(pendingGenerate = false)
            return
        }
        val state = _ytClipState.value
        val part = state.fetchedPart ?: return
        viewModelScope.launch {
            _ytClipState.update {
                it.copy(
                    isAnalyzingMoments = true,
                    analyzeProgressPercent = 6,
                    analyzeStageMessage = "Sampling transcript & timeline peaks...",
                    analyzeError = null
                )
            }
            val tickerJob: Job = launch {
                while (true) {
                    delay(280L)
                    _ytClipState.update { s ->
                        if (!s.isAnalyzingMoments || s.analyzeProgressPercent >= 94) s
                        else {
                            val next = (s.analyzeProgressPercent + 3).coerceAtMost(94)
                            val msg = when {
                                next < 35 -> "Scanning spoken hooks across video..."
                                next < 70 -> "Scoring viral retention moments..."
                                else -> "Finalizing exact clip timestamps..."
                            }
                            s.copy(analyzeProgressPercent = next, analyzeStageMessage = msg)
                        }
                    }
                }
            }
            val res = try {
                geminiApiClient.analyzeViralMoments(
                    keys = keys,
                    part = part,
                    isWithFacecam = state.clipMode == ClipMode.WITH_FACECAM
                )
            } finally {
                tickerJob.cancel()
            }
            res.onSuccess { moments ->
                _ytClipState.update {
                    it.copy(
                        isAnalyzingMoments = false,
                        analyzeProgressPercent = 100,
                        analyzeStageMessage = "Found ${moments.size} viral moments!",
                        viralMoments = moments,
                        analyzeError = null
                    )
                }
            }.onFailure { err ->
                _ytClipState.update {
                    it.copy(
                        isAnalyzingMoments = false,
                        analyzeProgressPercent = 0,
                        analyzeStageMessage = "",
                        analyzeError = err.message ?: "Failed to analyze viral moments."
                    )
                }
            }
        }
    }

    fun toggleViralMomentSelected(id: String) {
        _ytClipState.update { state ->
            state.copy(
                viralMoments = state.viralMoments.map {
                    if (it.id == id) it.copy(isSelected = !it.isSelected) else it
                }
            )
        }
    }

    fun setAllViralMomentsSelected(selected: Boolean) {
        _ytClipState.update { state ->
            state.copy(viralMoments = state.viralMoments.map { it.copy(isSelected = selected) })
        }
    }

    fun startClipBatchGeneration(onNavigateToExports: () -> Unit) {
        val state = _ytClipState.value
        val part = state.fetchedPart ?: return
        if (state.clipMode == ClipMode.WITHOUT_FACECAM && savedApiKeys.value.isEmpty()) {
            openApiKeyDialog(pendingGenerate = false)
            return
        }
        val chosen = state.viralMoments.filter { it.isSelected }
        if (chosen.isEmpty()) {
            _ytClipState.update { it.copy(analyzeError = "Select at least 1 clip checkbox to generate.") }
            return
        }

        val batchReq = ClipBatchRequest(
            batchId = UUID.randomUUID().toString().take(8),
            part = part,
            clipMode = state.clipMode,
            clips = chosen,
            gameplayCropRect = state.gameplayCropRect,
            facecamCropRect = state.facecamCropRect,
            facecamPlacement = state.facecamPlacement,
            backgroundMode = state.backgroundMode,
            backgroundColorArgb = state.backgroundColorArgb,
            captionFont = state.captionFont,
            captionStyle = state.captionStyle,
            captionPosition = state.captionPosition,
            captionSizeScale = state.captionSizeScale,
            captionColorTheme = state.captionColorTheme,
            language = state.language,
            selectedVoice = state.selectedVoice,
            autoBgMusic = state.autoBgMusic,
            renderQuality = state.renderQuality,
            runInBackground = state.backgroundRenderEnabled
        )
        val wasBusy = RenderCoordinator.unifiedState.value is RenderProgressState.Running
        RenderCoordinator.startClipBatch(app, batchReq)
        if (wasBusy) {
            _uiState.update {
                it.copy(ytDlpUpdateBanner = "Added YT Clips (${chosen.size}) to background queue! Renders automatically.")
            }
        }
        onNavigateToExports()
    }

    // ---- Unlimited Multi-Campaign Automation Actions ----

    fun saveAutoPostCampaign(campaign: AutoPostCampaignEntity) {
        viewModelScope.launch {
            dao.upsertCampaign(campaign)
            val all = dao.getAllCampaignsOnce().filter { it.enabled }
            if (all.isNotEmpty()) {
                val minInterval = all.minOf { it.intervalHours }.coerceIn(1, 24)
                FbAutoPilotScheduler.schedule(app, minInterval)
            } else {
                FbAutoPilotScheduler.cancel(app)
            }
            _uiState.update { it.copy(fbPostBanner = "Campaign \"${campaign.name}\" saved!") }
        }
    }

    fun toggleAutoPostCampaign(id: Long, enabled: Boolean) {
        viewModelScope.launch {
            dao.setCampaignEnabled(id, enabled)
            val all = dao.getAllCampaignsOnce().filter { it.enabled }
            if (all.isNotEmpty()) {
                FbAutoPilotScheduler.schedule(app, all.minOf { it.intervalHours }.coerceIn(1, 24))
            } else {
                FbAutoPilotScheduler.cancel(app)
            }
        }
    }

    fun deleteAutoPostCampaign(id: Long) {
        viewModelScope.launch {
            dao.deleteCampaign(id)
        }
    }

    fun updateCampaignTargetPage(campaignId: Long, newPageId: String) {
        viewModelScope.launch {
            val target = dao.getAllCampaignsOnce().firstOrNull { it.id == campaignId } ?: return@launch
            dao.upsertCampaign(target.copy(facebookPageId = newPageId))
            val pageName = savedFacebookPages.value.firstOrNull { it.pageId == newPageId }?.verifiedPageName ?: "Auto"
            _uiState.update {
                it.copy(fbPostBanner = "Updated \"${target.name}\" target page -> $pageName")
            }
        }
    }

    fun testAutoPostCampaignNow(campaign: AutoPostCampaignEntity) {
        viewModelScope.launch {
            dao.updateCampaignStatus(
                id = campaign.id,
                runAtMs = System.currentTimeMillis(),
                statusMessage = "Test queued — fetching fresh video..."
            )
            FbAutoPilotScheduler.runTestCampaignNow(app, campaign.id)
            _uiState.update {
                it.copy(fbPostBanner = "Testing campaign \"${campaign.name}\" in background!")
            }
        }
    }

    override fun onCleared() {
        voicePreviewPlayer?.release()
        super.onCleared()
    }
}
