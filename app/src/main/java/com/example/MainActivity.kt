package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.MovieCreation
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.StudioViewModel
import com.example.ui.components.ApiKeyVaultDialog
import com.example.ui.components.FacebookPageSetupDialog
import com.example.ui.components.StartupSplashOverlay
import com.example.ui.components.StudioHeader
import com.example.ui.screens.CampaignsScreen
import com.example.ui.screens.ExportsAndRenderScreen
import com.example.ui.screens.LinkInputScreen
import com.example.ui.screens.StudioEditorScreen
import com.example.ui.screens.YtClippingScreen
import com.example.ui.theme.RecapCutTheme
import com.example.ui.theme.StudioAlabaster
import com.example.ui.theme.StudioCoral
import com.example.ui.theme.StudioCoralContainer
import com.example.ui.theme.StudioIvoryCard
import com.example.ui.theme.StudioMutedInk
import com.example.ui.theme.StudioStoneBorder
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable

@Serializable
object RouteHome

@Serializable
object RouteEditor

@Serializable
object RouteYtClip

@Serializable
object RouteCampaigns

@Serializable
object RouteExports

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RecapCutTheme {
                RecapCutStudioRoot()
            }
        }
    }
}

@Composable
fun RecapCutStudioRoot(
    viewModel: StudioViewModel = viewModel()
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val ytClipState by viewModel.ytClipState.collectAsStateWithLifecycle()
    val savedKeys by viewModel.savedApiKeys.collectAsStateWithLifecycle()
    val savedFbPages by viewModel.savedFacebookPages.collectAsStateWithLifecycle()
    val savedCampaigns by viewModel.savedCampaigns.collectAsStateWithLifecycle()
    val fbAutoPilotConfig by viewModel.fbAutoPilotConfig.collectAsStateWithLifecycle()
    val renderedProjects by viewModel.renderedProjects.collectAsStateWithLifecycle()
    val ytDlpVersion by viewModel.ytDlpVersion.collectAsStateWithLifecycle()
    val mediaEngineStatus by viewModel.mediaEngineStatus.collectAsStateWithLifecycle()
    val renderState by viewModel.renderState.collectAsStateWithLifecycle()
    val renderQueueState by viewModel.renderQueueState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var pendingClipStart by remember { mutableStateOf(false) }
    var showStartupSplash by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        delay(1250L)
        showStartupSplash = false
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        if (pendingClipStart) {
            pendingClipStart = false
            viewModel.startClipBatchGeneration {
                navController.navigate(RouteExports) { launchSingleTop = true }
            }
        } else {
            viewModel.requestStartRender {
                navController.navigate(RouteExports) { launchSingleTop = true }
            }
        }
    }

    LaunchedEffect(uiState.ytDlpUpdateBanner) {
        val msg = uiState.ytDlpUpdateBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissYtDlpBanner()
    }

    LaunchedEffect(uiState.fbPostBanner) {
        val msg = uiState.fbPostBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissFbPostBanner()
    }

    val activeKey = remember(savedKeys) {
        savedKeys.firstOrNull { it.isActive } ?: savedKeys.firstOrNull()
    }

    val isEditor = currentRoute?.contains("RouteEditor") == true
    val isExports = currentRoute?.contains("RouteExports") == true
    val isYtClip = currentRoute?.contains("RouteYtClip") == true
    val isCampaigns = currentRoute?.contains("RouteCampaigns") == true
    val isHome = !isEditor && !isExports && !isYtClip && !isCampaigns
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val showBottomBar = !isEditor && !isImeVisible

    val headerTitle = when {
        isEditor -> "Studio Editor"
        isYtClip -> "YT Clipping"
        isCampaigns -> "Campaigns"
        isExports -> "Exports"
        else -> "RecapCut"
    }
    val headerSubtitle = when {
        isEditor -> "${uiState.fetchedParts.size} Part(s) • Live Preview"
        isYtClip -> "Long Video to Viral 9:16 Shorts"
        isCampaigns -> "${savedCampaigns.count { it.enabled }} Active Auto-Post Campaigns"
        isExports -> "Smart Video Pipeline"
        else -> "SMART VIDEO RECAP STUDIO"
    }

    val triggerRenderWithPermissionCheck: () -> Unit = {
        pendingClipStart = false
        if (uiState.backgroundRenderEnabled &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            if (savedKeys.isEmpty()) {
                viewModel.openApiKeyDialog(pendingGenerate = true)
            } else {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            viewModel.requestStartRender {
                navController.navigate(RouteExports) { launchSingleTop = true }
            }
        }
    }

    val triggerClipBatchWithPermissionCheck: () -> Unit = {
        pendingClipStart = true
        if (ytClipState.backgroundRenderEnabled &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            pendingClipStart = false
            viewModel.startClipBatchGeneration {
                navController.navigate(RouteExports) { launchSingleTop = true }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = StudioAlabaster,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                StudioHeader(
                    title = headerTitle,
                    subtitle = headerSubtitle,
                    activeKey = activeKey,
                    connectedFbPageCount = savedFbPages.size,
                    ytDlpVersion = ytDlpVersion,
                    engineStatus = mediaEngineStatus,
                    isUpdatingYtDlp = uiState.isUpdatingYtDlp,
                    updateProgressPercent = uiState.updateProgressPercent,
                    showBackButton = isEditor,
                    onBackClick = { navController.popBackStack() },
                    onOpenKeyVault = { viewModel.openApiKeyDialog(pendingGenerate = false) },
                    onOpenFbSetup = { viewModel.openFbSetupDialog(null) },
                    onUpdateYtDlp = { viewModel.updateYtDlpManually() },
                    onOpenProjects = {
                        navController.navigate(RouteExports) { launchSingleTop = true }
                    }
                )
            },
            bottomBar = {
                AnimatedVisibility(
                    visible = showBottomBar,
                    enter = fadeIn(tween(180)) + expandVertically(),
                    exit = fadeOut(tween(150)) + shrinkVertically()
                ) {
                    Column {
                        HorizontalDivider(color = StudioStoneBorder.copy(alpha = 0.75f), thickness = 1.dp)
                        NavigationBar(
                            containerColor = StudioIvoryCard,
                            tonalElevation = 0.dp
                        ) {
                            val itemColors = NavigationBarItemDefaults.colors(
                                selectedIconColor = StudioCoral,
                                selectedTextColor = StudioCoral,
                                unselectedIconColor = StudioMutedInk,
                                unselectedTextColor = StudioMutedInk,
                                indicatorColor = StudioCoralContainer
                            )
                            NavigationBarItem(
                                selected = isHome,
                                onClick = {
                                    navController.navigate(RouteHome) {
                                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (isHome) Icons.Filled.MovieCreation else Icons.Outlined.MovieCreation,
                                        contentDescription = "Recap Studio"
                                    )
                                },
                                label = { Text("Recap") },
                                colors = itemColors,
                                modifier = Modifier.testTag("nav_tab_recap")
                            )
                            NavigationBarItem(
                                selected = isYtClip,
                                onClick = {
                                    navController.navigate(RouteYtClip) {
                                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (isYtClip) Icons.Filled.ContentCut else Icons.Outlined.ContentCut,
                                        contentDescription = "YT Clipping"
                                    )
                                },
                                label = { Text("YT Clip") },
                                colors = itemColors,
                                modifier = Modifier.testTag("nav_tab_ytclip")
                            )
                            NavigationBarItem(
                                selected = isCampaigns,
                                onClick = {
                                    navController.navigate(RouteCampaigns) {
                                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (isCampaigns) Icons.Filled.RocketLaunch else Icons.Outlined.RocketLaunch,
                                        contentDescription = "Campaigns"
                                    )
                                },
                                label = { Text("Campaigns") },
                                colors = itemColors,
                                modifier = Modifier.testTag("nav_tab_campaigns")
                            )
                            NavigationBarItem(
                                selected = isExports,
                                onClick = {
                                    navController.navigate(RouteExports) {
                                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (isExports) Icons.Filled.VideoLibrary else Icons.Outlined.VideoLibrary,
                                        contentDescription = "Exports"
                                    )
                                },
                                label = { Text("Exports") },
                                colors = itemColors,
                                modifier = Modifier.testTag("nav_tab_exports")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .then(
                        if (!showBottomBar) Modifier.navigationBarsPadding().imePadding() else Modifier
                    )
            ) {
            NavHost(
                navController = navController,
                startDestination = RouteHome,
                enterTransition = {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(240)
                    ) + fadeIn(animationSpec = tween(200))
                },
                exitTransition = {
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(240)
                    ) + fadeOut(animationSpec = tween(160))
                },
                popEnterTransition = {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(240)
                    ) + fadeIn(animationSpec = tween(200))
                },
                popExitTransition = {
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(240)
                    ) + fadeOut(animationSpec = tween(160))
                }
            ) {
                composable<RouteHome> {
                    LinkInputScreen(
                        uiState = uiState,
                        onUpdatePartUrl = viewModel::updatePartUrl,
                        onAddPartSlot = viewModel::addVideoPartSlot,
                        onRemovePartSlot = viewModel::removeVideoPartSlot,
                        onSelectMode = viewModel::setPresetMode,
                        onSetCreatorAttributionName = viewModel::setCreatorAttributionName,
                        onSelectLanguage = viewModel::setLanguage,
                        onSelectDuration = viewModel::setTargetDuration,
                        onStartProcess = {
                            viewModel.startFetchingVideoParts {
                                navController.navigate(RouteEditor) {
                                    launchSingleTop = true
                                }
                            }
                        }
                    )
                }

                composable<RouteEditor> {
                    StudioEditorScreen(
                        uiState = uiState,
                        onSelectPreviewPart = viewModel::selectPreviewPart,
                        onSetAspectFormat = viewModel::setAspectFormat,
                        onUpdateCropRect = viewModel::updateCropRect,
                        onResetCrop = viewModel::resetCropRect,
                        onSetCaptionFont = viewModel::setCaptionFont,
                        onSetCaptionStyle = viewModel::setCaptionStyle,
                        onSetCaptionSizeScale = viewModel::setCaptionSizeScale,
                        onSetCaptionColorTheme = viewModel::setCaptionColorTheme,
                        onSetCaptionPresetPosition = viewModel::setCaptionPresetPosition,
                        onDragCaptionPosition = viewModel::dragCaptionPosition,
                        onSetMotionEffect = viewModel::setMotionEffect,
                        onSetTransitionEffect = viewModel::setTransitionEffect,
                        onSetVoiceGenderFilter = viewModel::setVoiceGenderFilter,
                        onSelectVoice = viewModel::selectVoice,
                        onTestVoice = viewModel::testVoiceSample,
                        onSetPresetMode = viewModel::setPresetMode,
                        onSetCreatorAttributionName = viewModel::setCreatorAttributionName,
                        onSetLanguage = viewModel::setLanguage,
                        onSetDuration = viewModel::setTargetDuration,
                        onSetQuality = viewModel::setRenderQuality,
                        onSetBackgroundRender = viewModel::setBackgroundRenderEnabled,
                        onPreviewScript = viewModel::generateScriptPreview,
                        onGenerateAndRender = triggerRenderWithPermissionCheck,
                        onRetryPreview = viewModel::retryRecapPreviewStream
                    )
                }

                composable<RouteYtClip> {
                    YtClippingScreen(
                        uiState = ytClipState,
                        onUpdateUrl = viewModel::updateClipSourceUrl,
                        onFetchVideo = viewModel::fetchClipSourceVideo,
                        onSetClipMode = viewModel::setClipMode,
                        onUpdateGameplayCrop = viewModel::updateClipGameplayCrop,
                        onUpdateFacecamCrop = viewModel::updateClipFacecamCrop,
                        onSetFacecamPlacement = viewModel::setClipFacecamPlacement,
                        onSetBackgroundMode = viewModel::setClipBackgroundMode,
                        onSetBackgroundColor = viewModel::setClipBackgroundColor,
                        onSetCaptionFont = viewModel::setClipCaptionFont,
                        onSetCaptionStyle = viewModel::setClipCaptionStyle,
                        onSetCaptionSizeScale = viewModel::setClipCaptionSizeScale,
                        onSetCaptionColorTheme = viewModel::setClipCaptionColorTheme,
                        onSetCaptionPresetPosition = viewModel::setClipCaptionPresetPosition,
                        onDragCaptionPosition = viewModel::dragClipCaptionPosition,
                        onSetLanguage = viewModel::setClipLanguage,
                        onSelectVoice = viewModel::setClipVoice,
                        onSetAutoBgMusic = viewModel::setClipAutoBgMusic,
                        onSetQuality = viewModel::setClipQuality,
                        onAutoDetectAreas = { posSec ->
                            viewModel.autoDetectClipAreas(userTriggered = true, sampleTimeSec = posSec)
                        },
                        onAnalyzeViralMoments = viewModel::analyzeClipViralMoments,
                        onToggleMomentSelection = viewModel::toggleViralMomentSelected,
                        onSelectAllMoments = viewModel::setAllViralMomentsSelected,
                        onGenerateClips = triggerClipBatchWithPermissionCheck,
                        onResetCropBoxes = viewModel::resetClipCropBoxes,
                        onRetryPreview = viewModel::retryClipPreviewStream
                    )
                }

                composable<RouteCampaigns> {
                    CampaignsScreen(
                        campaigns = savedCampaigns,
                        savedFbPages = savedFbPages,
                        onSaveCampaign = viewModel::saveAutoPostCampaign,
                        onToggleCampaign = viewModel::toggleAutoPostCampaign,
                        onDeleteCampaign = viewModel::deleteAutoPostCampaign,
                        onTestCampaign = viewModel::testAutoPostCampaignNow,
                        onChangeCampaignPage = viewModel::updateCampaignTargetPage,
                        onOpenFbPageSetup = { viewModel.openFbSetupDialog(null) }
                    )
                }

                composable<RouteExports> {
                    ExportsAndRenderScreen(
                        renderState = renderState,
                        renderQueueState = renderQueueState,
                        projects = renderedProjects,
                        connectedFbPageCount = savedFbPages.size,
                        isPostingToFb = uiState.isPostingToFb,
                        onCancelRender = viewModel::cancelRender,
                        onRemoveQueuedTask = viewModel::removeQueuedRenderTask,
                        onClearQueue = viewModel::clearRenderQueue,
                        onDeleteProject = viewModel::deleteRenderedProject,
                        onCreateNewProject = {
                            navController.navigate(RouteHome) {
                                popUpTo(RouteHome) { inclusive = false }
                                launchSingleTop = true
                            }
                        },
                        onOpenFbSetup = { viewModel.openFbSetupDialog(null) },
                        onAutoPostFacebook = viewModel::requestAutoPostToFacebook
                    )
                }
            }
        }
    }

    if (uiState.showApiKeyDialog) {
        ApiKeyVaultDialog(
            savedKeys = savedKeys,
            isVerifying = uiState.isVerifyingKey,
            errorMessage = uiState.keyDialogError,
            successMessage = uiState.keyDialogSuccess,
            onSaveAndVerify = { name, key ->
                viewModel.saveAndVerifyApiKey(name, key) {
                    triggerRenderWithPermissionCheck()
                }
            },
            onSelectActive = viewModel::setActiveApiKey,
            onDeleteKey = viewModel::deleteApiKey,
            onDismiss = viewModel::dismissApiKeyDialog
        )
    }

    if (uiState.showFbSetupDialog) {
        FacebookPageSetupDialog(
            savedPages = savedFbPages,
            autoPilotConfig = fbAutoPilotConfig,
            isVerifying = uiState.isVerifyingFbPage,
            errorMessage = uiState.fbSetupError,
            successMessage = uiState.fbSetupSuccess,
            pendingVideoTitle = uiState.pendingAutoPostVideo?.title,
            onVerifyAndSavePage = viewModel::verifyAndSaveFacebookPage,
            onSelectDefaultPage = viewModel::setDefaultFacebookPage,
            onDeletePage = viewModel::deleteFacebookPage,
            onPostPendingToPage = viewModel::postPendingVideoToPage,
            onSaveAutoPilotConfig = viewModel::saveFbAutoPilotConfig,
            onRunAutoPilotNow = viewModel::runAutoPilotNow,
            onDismiss = viewModel::dismissFbSetupDialog
        )
    }

        StartupSplashOverlay(visible = showStartupSplash)
    }
}
