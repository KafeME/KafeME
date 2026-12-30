package com.example

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.AppThemeMode
import com.example.ui.components.FloatingNavBar
import com.example.ui.components.ResolutionRejectedDialog
import com.example.ui.components.UpdateAvailableBottomPopup
import com.example.ui.screens.AppUpdateFullScreen
import com.example.ui.screens.CustomizeControlsScreen
import com.example.ui.screens.CustomFilePickerScreen
import com.example.ui.screens.EditGameScreen
import com.example.ui.screens.FilePickerRequest
import com.example.ui.screens.StorageManagementScreen
import com.example.ui.screens.EmulatorScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SettingsSubPageScreen
import com.example.ui.screens.StoreScreen
import com.example.ui.theme.AdaptiveSnackbarHost
import com.example.ui.theme.KafeMETheme
import com.example.ui.theme.LiquidGlassBackdrop
import com.example.viewmodel.CustomizerOrientation
import com.example.viewmodel.EmulatorViewModel
import com.example.viewmodel.MainTab
import com.example.viewmodel.SettingsSubPage

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        javax.microedition.shell.MicroActivity.setGlobalHostActivity(this)
        enableEdgeToEdge()
        setContent {
            KafeMEApp()
        }
    }

    override fun onDestroy() {
        if (javax.microedition.shell.MicroActivity.getGlobalHostActivity() === this) {
            javax.microedition.shell.MicroActivity.setGlobalHostActivity(null)
        }
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == javax.microedition.media.CameraController.REQUEST_CAMERA_PERMISSION) {
            val granted = grantResults.isNotEmpty() &&
                grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED
            javax.microedition.media.CameraController.onPermissionResult(granted)
        }
    }
}

@Composable
private fun KafeMEApp(
    viewModel: EmulatorViewModel = viewModel()
) {
    val games by viewModel.games.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val sortOrder by viewModel.sortOrder.collectAsStateWithLifecycle()
    val rejectionDialog by viewModel.rejectionDialog.collectAsStateWithLifecycle()
    val symbianRejectionDialog by viewModel.symbianRejectionDialog.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val activeSession by viewModel.activeSession.collectAsStateWithLifecycle()
    val customizerOrientation by viewModel.customizerOrientation.collectAsStateWithLifecycle()
    val activeSettingsSubPage by viewModel.activeSettingsSubPage.collectAsStateWithLifecycle()
    val editingGame by viewModel.editingGame.collectAsStateWithLifecycle()
    val isImportingJar by viewModel.isImportingJar.collectAsStateWithLifecycle()
    val storeInstallEvent by viewModel.storeInstallEvent.collectAsStateWithLifecycle()
    val updateUiState by viewModel.updateUiState.collectAsStateWithLifecycle()
    val pendingSymbianDownload by viewModel.pendingSymbianDownload.collectAsStateWithLifecycle()
    val activeDownloads by viewModel.activeDownloads.collectAsStateWithLifecycle()
    val activeStoreDownloadKeys by viewModel.activeStoreDownloadKeys.collectAsStateWithLifecycle()
    val morphDownloadsFromDialog by viewModel.morphDownloadsFromDialog.collectAsStateWithLifecycle()
    val storageSnapshot by viewModel.storageSnapshot.collectAsStateWithLifecycle()

    var showActiveDownloadsSheet by remember { mutableStateOf(false) }
    LaunchedEffect(activeDownloads.isEmpty()) {
        if (activeDownloads.isEmpty()) {
            showActiveDownloadsSheet = false
            viewModel.consumeMorphDownloadsFromDialog()
        }
    }

    var homeSearchExpanded by remember { mutableStateOf(false) }
    var storeSearchExpanded by remember { mutableStateOf(false) }
    var storeSearchQuery by remember { mutableStateOf("") }
    var settingsSearchExpanded by remember { mutableStateOf(false) }
    var settingsSearchQuery by remember { mutableStateOf("") }
    var homeSortMenuExpanded by remember { mutableStateOf(false) }
    var homeSortAnchorRect by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var homeRootBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val homeSortMorphState = com.example.ui.components.rememberLiquidGlassMenuMorphState(
        visible = settings.isLiquidGlass && homeSortMenuExpanded
    )
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val view = LocalView.current
    val configuration = LocalConfiguration.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current

    // Auto-save & pause audio when backgrounded; resume audio when returning to foreground
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> viewModel.onAppBackgrounded()
                Lifecycle.Event.ON_RESUME -> viewModel.onAppResumed()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Automatically orient screen strictly to Portrait (240x320) or Landscape (320x240)
    // during active gameplay OR inside the 1:1 Control Customizer
    val lockedLandscape: Boolean? = when {
        activeSession != null -> activeSession?.game?.resolution?.isLandscape
        customizerOrientation != null -> customizerOrientation == CustomizerOrientation.LANDSCAPE
        else -> null
    }
    DisposableEffect(lockedLandscape) {
        if (activity != null) {
            activity.requestedOrientation = when (lockedLandscape) {
                true -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                false -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                null -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
        onDispose {
            if (lockedLandscape != null && activity != null) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    val isInActiveGame = activeSession != null
    DisposableEffect(activity, isInActiveGame) {
        if (activity != null && isInActiveGame) {
            activity.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        }
        onDispose {
            if (activity != null && isInActiveGame) {
                @Suppress("DEPRECATION")
                activity.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            }
        }
    }

    val useDarkTheme = when (settings.themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    // Hide system bars in landscape games (immersive mode: navigation & status bars appear only
    // transiently on edge swipe) and hide status bar in general landscape orientation.
    val isLandscapeNow = lockedLandscape == true ||
        (lockedLandscape == null && configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
    val isLandscapeImmersive = activeSession?.game?.resolution?.isLandscape == true ||
        customizerOrientation == CustomizerOrientation.LANDSCAPE
    DisposableEffect(activity, view, isLandscapeNow, isLandscapeImmersive, useDarkTheme, lifecycleOwner) {
        fun applySystemBarVisibility() {
            val window = activity?.window ?: return
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !useDarkTheme
            controller.isAppearanceLightNavigationBars = !useDarkTheme
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            when {
                isLandscapeImmersive -> {
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                }
                isLandscapeNow -> {
                    controller.hide(WindowInsetsCompat.Type.statusBars())
                    controller.show(WindowInsetsCompat.Type.navigationBars())
                }
                else -> {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }

        applySystemBarVisibility()

        val resumeObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                applySystemBarVisibility()
            }
        }
        val focusListener = android.view.ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus) {
                applySystemBarVisibility()
            }
        }
        lifecycleOwner.lifecycle.addObserver(resumeObserver)
        view.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(resumeObserver)
            if (view.viewTreeObserver.isAlive) {
                view.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
            }
            if (isLandscapeImmersive || isLandscapeNow) {
                activity?.window?.let { window ->
                    WindowCompat.getInsetsController(window, view)
                        .show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }

    LaunchedEffect(statusBanner) {
        statusBanner?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusBanner()
        }
    }

    // Zero-permission Storage Access Framework document picker for .jar / .jad files
    val jarPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importJarUri(uri)
        }
    }

    // Zero-permission SAF document picker for custom GLSL / J2ME-Loader .fsh / .glsl shaders
    val shaderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importCustomShaderUri(uri)
        }
    }

    var activeFilePickerRequest by remember { mutableStateOf<FilePickerRequest?>(null) }
    val scope = rememberCoroutineScope()

    KafeMETheme(
        themeMode = settings.themeMode,
        colorStyle = settings.colorStyle,
        accentColorArgb = settings.appAccentColorArgb,
        pureBlackBackground = settings.effectivePureBlackBackground,
        appStyle = settings.appStyle
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            val session = activeSession
            val customizerMode = customizerOrientation
            val gameToEdit = editingGame
            val settingsPage = activeSettingsSubPage
            val filePickerReq = activeFilePickerRequest
            val showUpdatePopupNow = updateUiState.showUpdatePopup &&
                session == null &&
                customizerMode == null &&
                gameToEdit == null &&
                filePickerReq == null &&
                settingsPage != SettingsSubPage.UPDATE_INFO &&
                settingsPage != SettingsSubPage.STORAGE_MANAGEMENT
            val updateBackdropBlur by animateDpAsState(
                targetValue = if (showUpdatePopupNow) 12.dp else 0.dp,
                animationSpec = tween(durationMillis = 220),
                label = "update_popup_backdrop_blur"
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && updateBackdropBlur > 0.2.dp) {
                            Modifier.blur(
                                radius = updateBackdropBlur,
                                edgeTreatment = BlurredEdgeTreatment.Unbounded
                            )
                        } else {
                            Modifier
                        }
                    )
            ) {
            if (settings.isLiquidGlass && session == null && customizerMode == null) {
                LiquidGlassBackdrop(modifier = Modifier.fillMaxSize())
            }
            if (session != null) {
                EmulatorScreen(
                    session = session,
                    settings = settings,
                    onKeyDown = viewModel::onKeyDown,
                    onKeyUp = viewModel::onKeyUp,
                    onRawKeyDown = viewModel::onRawKeyDown,
                    onRawKeyUp = viewModel::onRawKeyUp,
                    onToggleLiveAmbient = viewModel::setLiveAmbientTheme,
                    onToggleCrtScanlines = viewModel::setActiveGameCrtScanlines,
                    onSelectShaderPreset = viewModel::setActiveGameShaderPreset,
                    onShaderError = viewModel::reportShaderError,
                    onToggleAudio = viewModel::setEnableRetroAudio,
                    onToggleAutoSave = viewModel::setAutoSaveEnabled,
                    onSaveNow = viewModel::saveActiveGameNow,
                    onResetGame = viewModel::resetActiveGame,
                    onExitGame = viewModel::stopActiveSession,
                    gameFrameFlow = viewModel.gameFrame,
                    ambientEdgeFramesFlow = viewModel.ambientEdgeFrames
                )
            } else if (customizerMode != null) {
                CustomizeControlsScreen(
                    settings = settings,
                    isLandscapeMode = customizerMode == CustomizerOrientation.LANDSCAPE,
                    onSwitchOrientationMode = viewModel::setCustomizerLandscape,
                    onUpdatePortraitLayout = viewModel::updatePortraitLayout,
                    onUpdateLandscapeLayout = viewModel::updateLandscapeLayout,
                    onControlOpacityChange = viewModel::setControlOpacity,
                    onToggleJoystickHints = viewModel::setShowJoystickKeyHints,
                    onSelectJoystickStyle = viewModel::setJoystickStyle,
                    onResetPortraitLayout = viewModel::resetPortraitLayout,
                    onResetLandscapeLayout = viewModel::resetLandscapeLayout,
                    onClose = viewModel::closeControlCustomizer
                )
            } else if (gameToEdit != null) {
                EditGameScreen(
                    game = gameToEdit,
                    progressiveBlurEnabled = settings.effectiveProgressiveBlur,
                    useCustomFilePicker = settings.customFilePicker,
                    onOpenCustomFilePicker = { activeFilePickerRequest = it },
                    onLoadSoundBanks = viewModel::listSoundBanks,
                    onImportSoundBank = viewModel::importSoundBank,
                    onDeleteSoundBank = viewModel::deleteSoundBank,
                    onSave = { newTitle, newIconUri, newSoundBank ->
                        viewModel.updateGameDetails(gameToEdit, newTitle, newIconUri, newSoundBank)
                        viewModel.closeEditGame()
                    },
                    onBack = viewModel::closeEditGame
                )
            } else if (settingsPage == SettingsSubPage.STORAGE_MANAGEMENT) {
                StorageManagementScreen(
                    games = games,
                    precomputedSnapshot = storageSnapshot,
                    onRefreshSnapshot = { viewModel.refreshStorageSnapshot(games) },
                    progressiveBlurEnabled = settings.effectiveProgressiveBlur,
                    useCustomFilePicker = settings.customFilePicker,
                    onOpenCustomFilePicker = { activeFilePickerRequest = it },
                    onLaunchSymbianDevice = { profile ->
                        context.startActivity(
                            com.example.ui.screens.SymbianEmulatorActivity.createDeviceIntent(
                                context = context,
                                profile = profile,
                                settings = settings
                            )
                        )
                    },
                    onDeleteGames = viewModel::deleteGames,
                    onDeleteSoundBank = viewModel::deleteSoundBank,
                    onShowMessage = { msg ->
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                    },
                    onBack = viewModel::closeSettingsSubPage
                )
            } else if (settingsPage == SettingsSubPage.UPDATE_INFO) {
                AppUpdateFullScreen(
                    updateState = updateUiState,
                    progressiveBlurEnabled = settings.effectiveProgressiveBlur,
                    onBack = viewModel::closeSettingsSubPage,
                    onRetryCheck = { viewModel.checkForAppUpdate(force = true, allowPopup = false) },
                    onStartDownload = { viewModel.startUpdateDownload(resumeExisting = false) },
                    onPauseDownload = viewModel::pauseUpdateDownload,
                    onResumeDownload = viewModel::resumeUpdateDownload,
                    onCancelDownload = viewModel::cancelUpdateDownload,
                    onInstallUpdate = viewModel::installDownloadedUpdate
                )
            } else if (settingsPage != null) {
                SettingsSubPageScreen(
                    page = settingsPage,
                    settings = settings,
                    onBack = viewModel::closeSettingsSubPage,
                    onSelectAppStyle = viewModel::setAppStyle,
                    onSelectThemeMode = viewModel::setThemeMode,
                    onSelectColorStyle = viewModel::setColorStyle,
                    onSelectAppAccentColor = viewModel::setAppAccentColor,
                    onResetAppAccentColor = viewModel::resetAppAccentColor,
                    onTogglePureBlackBackground = viewModel::setPureBlackBackground,
                    onToggleLiveAmbient = viewModel::setLiveAmbientTheme,
                    onAmbientIntensityChange = viewModel::setAmbientIntensity,
                    onAmbientSmoothingChange = viewModel::setAmbientSmoothing,
                    onAmbientBlurChange = viewModel::setAmbientBlur,
                    onResetAmbientSettings = viewModel::resetAmbientSettings,
                    onSelectControlPreset = viewModel::setControlPreset,
                    onSelectControlBackgroundColor = viewModel::setControlBackgroundColor,
                    onSelectShaderPreset = viewModel::setShaderPreset,
                    onShaderIntensityChange = viewModel::setShaderIntensity,
                    onImportCustomShaderClick = {
                        val openSystem = {
                            shaderPickerLauncher.launch(
                                arrayOf(
                                    "text/plain",
                                    "application/octet-stream",
                                    "*/*"
                                )
                            )
                        }
                        if (settings.customFilePicker) {
                            activeFilePickerRequest = FilePickerRequest(
                                extensions = listOf("glsl", "fsh", "frag", "txt"),
                                subtitle = ".glsl · .fsh · .frag",
                                onUseSystemPicker = openSystem,
                                onFilePicked = viewModel::importCustomShaderUri
                            )
                        } else {
                            openSystem()
                        }
                    },
                    onClearCustomShader = viewModel::clearCustomShader,
                    onSelectTargetFps = viewModel::setTargetFps,
                    onToggleFpsCounter = viewModel::setShowFpsCounter,
                    onToggleRetroAudio = viewModel::setEnableRetroAudio,
                    onToggleShowNsfwListings = viewModel::setShowNsfwListings,
                    updateUiState = updateUiState,
                    onSelectUpdateChannel = viewModel::setUpdateChannel,
                    onOpenUpdateInfoPage = { viewModel.openSettingsSubPage(SettingsSubPage.UPDATE_INFO) },
                    onRetryUpdateCheck = { viewModel.checkForAppUpdate(force = true, allowPopup = false) },
                    onStartUpdateDownload = viewModel::startUpdateDownload,
                    onInstallUpdate = viewModel::installDownloadedUpdate
                )
            } else {
                Crossfade(
                    targetState = selectedTab,
                    label = "main_tab_crossfade",
                    modifier = Modifier.fillMaxSize()
                ) { tab ->
                    when (tab) {
                        MainTab.HOME -> HomeScreen(
                            games = games,
                            searchQuery = searchQuery,
                            sortOrder = sortOrder,
                            progressiveBlurEnabled = settings.effectiveProgressiveBlur,
                            searchExpanded = homeSearchExpanded,
                            onSearchExpandedChange = { expanded ->
                                homeSearchExpanded = expanded
                                if (!expanded) viewModel.setSearchQuery("")
                            },
                            onSearchQueryChange = viewModel::setSearchQuery,
                            onSortOrderChange = viewModel::setSortOrder,
                            onPlayGame = viewModel::launchGame,
                            onDeleteGames = viewModel::deleteGames,
                            onOpenEditGame = viewModel::openEditGame,
                            onAddGameClick = {
                                val openSystem = {
                                    jarPickerLauncher.launch(
                                        arrayOf(
                                            "application/java-archive",
                                            "application/x-java-archive",
                                            "application/octet-stream",
                                            "*/*"
                                        )
                                    )
                                }
                                if (settings.customFilePicker) {
                                    activeFilePickerRequest = FilePickerRequest(
                                        extensions = listOf("jar", "jad", "sis", "sisx"),
                                        subtitle = ".jar · .jad · .sis · .sisx",
                                        onUseSystemPicker = openSystem,
                                        onFilePicked = viewModel::importJarUri
                                    )
                                } else {
                                    openSystem()
                                }
                            },
                            onOpenStore = { viewModel.selectTab(MainTab.STORE) },
                            isImportingJar = isImportingJar,
                            externalSortMenuExpanded = homeSortMenuExpanded,
                            onExternalSortMenuExpandedChange = { homeSortMenuExpanded = it },
                            externalSortMorphState = homeSortMorphState,
                            onSortAnchorRectChange = { homeSortAnchorRect = it },
                            onHomeRootBoundsChange = { homeRootBounds = it }
                        )

                        MainTab.STORE -> {
                            val accentHex = if (settings.appAccentColorArgb != com.example.data.model.EmulatorSettings.NO_ACCENT_COLOR_ARGB) {
                                String.format("#%06X", 0xFFFFFF and settings.appAccentColorArgb)
                            } else {
                                null
                            }
                            StoreScreen(
                                settings = settings,
                                isDarkTheme = useDarkTheme,
                                accentHex = accentHex,
                                games = games,
                                searchQuery = storeSearchQuery,
                                installEvent = storeInstallEvent,
                                onDownloadStoreGame = viewModel::downloadAndInstallStoreGame,
                                onOpenInstalledGame = viewModel::launchGameById,
                                onConsumeInstallEvent = viewModel::consumeStoreInstallEvent,
                                hasActiveDownloads = activeDownloads.isNotEmpty(),
                                activeDownloadKeys = activeStoreDownloadKeys,
                                onSwitchTab = { tabName ->
                                    when (tabName) {
                                        "home" -> viewModel.selectTab(MainTab.HOME)
                                        "settings" -> viewModel.selectTab(MainTab.SETTINGS)
                                        else -> viewModel.selectTab(MainTab.STORE)
                                    }
                                }
                            )
                        }

                        MainTab.SETTINGS -> SettingsScreen(
                            settings = settings,
                            currentVersion = updateUiState.currentVersion,
                            showAboutUpdateDot = updateUiState.showUpdateDot,
                            searchQuery = settingsSearchQuery,
                            onSearchQueryChange = { settingsSearchQuery = it },
                            searchExpanded = settingsSearchExpanded,
                            onSearchExpandedChange = { expanded ->
                                settingsSearchExpanded = expanded
                                if (!expanded) settingsSearchQuery = ""
                            },
                            onOpenCustomizeControls = {
                                viewModel.openControlCustomizer(
                                    landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                                )
                            },
                            onOpenSubPage = viewModel::openSettingsSubPage,
                            onToggleProgressiveBlur = viewModel::setProgressiveBlur,
                            onToggleHaptics = viewModel::setHapticFeedback,
                            onToggleGameHaptics = viewModel::setGameHaptics,
                            onToggleIntegerScaling = viewModel::setIntegerPixelScaling,
                            onToggleCrtScanlines = viewModel::setCrtScanlines,
                            onToggleAutoSave = viewModel::setAutoSaveEnabled,
                            onToggleCustomFilePicker = viewModel::setCustomFilePicker
                        )
                    }
                }

                // Floating Navigation Bar (3-tab KafeME pill OR native SwiftUI 26/27 Liquid Glass TabView + morphing Search)
                val activeTabSearchOpen = when (selectedTab) {
                    MainTab.HOME -> homeSearchExpanded
                    MainTab.STORE -> storeSearchExpanded
                    MainTab.SETTINGS -> settingsSearchExpanded
                }
                val activeSearchQuery = when (selectedTab) {
                    MainTab.HOME -> searchQuery
                    MainTab.STORE -> storeSearchQuery
                    MainTab.SETTINGS -> settingsSearchQuery
                }
                val activeSearchPlaceholder = when (selectedTab) {
                    MainTab.HOME -> androidx.compose.ui.res.stringResource(R.string.search_games_hint)
                    MainTab.STORE -> androidx.compose.ui.res.stringResource(R.string.search_store_hint)
                    MainTab.SETTINGS -> androidx.compose.ui.res.stringResource(R.string.search_settings_hint)
                }
                val isWideLayout = com.example.ui.theme.isHorizontalOrTabletLayout()
                androidx.compose.animation.AnimatedContent(
                    targetState = isWideLayout,
                    transitionSpec = {
                        if (targetState) {
                            (androidx.compose.animation.fadeIn(
                                animationSpec = androidx.compose.animation.core.tween(220)
                            ) + androidx.compose.animation.slideInHorizontally(
                                animationSpec = androidx.compose.animation.core.spring(
                                    dampingRatio = 0.80f,
                                    stiffness = 380f
                                ),
                                initialOffsetX = { it / 6 }
                            ) + androidx.compose.animation.scaleIn(
                                initialScale = 0.90f,
                                animationSpec = androidx.compose.animation.core.spring(
                                    dampingRatio = 0.82f,
                                    stiffness = 400f
                                )
                            )) togetherWith (androidx.compose.animation.fadeOut(
                                animationSpec = androidx.compose.animation.core.tween(160)
                            ) + androidx.compose.animation.slideOutVertically(
                                animationSpec = androidx.compose.animation.core.tween(180),
                                targetOffsetY = { it / 5 }
                            ) + androidx.compose.animation.scaleOut(
                                targetScale = 0.92f,
                                animationSpec = androidx.compose.animation.core.tween(160)
                            ))
                        } else {
                            (androidx.compose.animation.fadeIn(
                                animationSpec = androidx.compose.animation.core.tween(220)
                            ) + androidx.compose.animation.slideInVertically(
                                animationSpec = androidx.compose.animation.core.spring(
                                    dampingRatio = 0.80f,
                                    stiffness = 380f
                                ),
                                initialOffsetY = { it / 5 }
                            ) + androidx.compose.animation.scaleIn(
                                initialScale = 0.90f,
                                animationSpec = androidx.compose.animation.core.spring(
                                    dampingRatio = 0.82f,
                                    stiffness = 400f
                                )
                            )) togetherWith (androidx.compose.animation.fadeOut(
                                animationSpec = androidx.compose.animation.core.tween(160)
                            ) + androidx.compose.animation.slideOutHorizontally(
                                animationSpec = androidx.compose.animation.core.tween(180),
                                targetOffsetX = { it / 6 }
                            ) + androidx.compose.animation.scaleOut(
                                targetScale = 0.92f,
                                animationSpec = androidx.compose.animation.core.tween(160)
                            ))
                        }
                    },
                    label = "navbar_orientation_transition",
                    modifier = Modifier.fillMaxSize()
                ) { targetWide ->
                    Box(modifier = Modifier.fillMaxSize()) {
                        FloatingNavBar(
                            selectedTab = selectedTab,
                            onSelectTab = { tab ->
                                if (tab != selectedTab) {
                                    homeSortMenuExpanded = false
                                    homeSearchExpanded = false
                                    storeSearchExpanded = false
                                    settingsSearchExpanded = false
                                    viewModel.setSearchQuery("")
                                    storeSearchQuery = ""
                                    settingsSearchQuery = ""
                                }
                                viewModel.selectTab(tab)
                            },
                            isSearchActive = activeTabSearchOpen,
                            searchQuery = activeSearchQuery,
                            onSearchQueryChange = { query ->
                                when (selectedTab) {
                                    MainTab.HOME -> viewModel.setSearchQuery(query)
                                    MainTab.STORE -> storeSearchQuery = query
                                    MainTab.SETTINGS -> settingsSearchQuery = query
                                }
                            },
                            searchPlaceholder = activeSearchPlaceholder,
                            onToggleSearch = {
                                when (selectedTab) {
                                    MainTab.HOME -> {
                                        val next = !homeSearchExpanded
                                        homeSearchExpanded = next
                                        if (!next) viewModel.setSearchQuery("")
                                    }
                                    MainTab.STORE -> {
                                        val next = !storeSearchExpanded
                                        storeSearchExpanded = next
                                        if (!next) storeSearchQuery = ""
                                    }
                                    MainTab.SETTINGS -> {
                                        val next = !settingsSearchExpanded
                                        settingsSearchExpanded = next
                                        if (!next) settingsSearchQuery = ""
                                    }
                                }
                            },
                            showSettingsBadge = updateUiState.showUpdateDot,
                            isWideOverride = targetWide,
                            modifier = Modifier.align(
                                if (targetWide) Alignment.BottomEnd else Alignment.BottomCenter
                            )
                        )
                    }
                }
            }

            }

            val isWideForChrome = com.example.ui.theme.isHorizontalOrTabletLayout()
            val activeSearchForPill = when (selectedTab) {
                MainTab.HOME -> homeSearchExpanded
                MainTab.STORE -> storeSearchExpanded
                MainTab.SETTINGS -> settingsSearchExpanded
            }
            val showDownloadsPill = activeDownloads.isNotEmpty() &&
                session == null &&
                customizerMode == null &&
                gameToEdit == null &&
                filePickerReq == null &&
                settingsPage != SettingsSubPage.UPDATE_INFO &&
                settingsPage != SettingsSubPage.STORAGE_MANAGEMENT &&
                !showActiveDownloadsSheet

            val snackbarBottomPad by animateDpAsState(
                targetValue = when {
                    isWideForChrome && showDownloadsPill && settings.isLiquidGlass && activeSearchForPill -> 148.dp
                    isWideForChrome && showDownloadsPill -> 82.dp
                    isWideForChrome && settings.isLiquidGlass && activeSearchForPill -> 82.dp
                    isWideForChrome -> 20.dp
                    showDownloadsPill -> if (com.example.ui.theme.isLiquidGlassStyle()) 150.dp else 160.dp
                    else -> 92.dp
                },
                animationSpec = androidx.compose.animation.core.spring(
                    dampingRatio = 0.80f,
                    stiffness = 380f
                ),
                label = "snackbar_bottom_pad"
            )
            val snackbarEndPad by animateDpAsState(
                targetValue = if (isWideForChrome) 92.dp else 16.dp,
                animationSpec = androidx.compose.animation.core.spring(
                    dampingRatio = 0.80f,
                    stiffness = 380f
                ),
                label = "snackbar_end_pad"
            )

            AdaptiveSnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(
                        bottom = snackbarBottomPad,
                        start = 16.dp,
                        end = snackbarEndPad
                    )
            )

            // Floating swipeable downloads pill: above navbar in portrait, extreme bottom in horizontal/tablet mode
            com.example.ui.components.FloatingActiveDownloadsPill(
                items = if (showDownloadsPill) activeDownloads else emptyList(),
                morphFromDialog = morphDownloadsFromDialog,
                onClick = { showActiveDownloadsSheet = true },
                isSearchBarExpanded = activeSearchForPill,
                modifier = Modifier.align(Alignment.BottomCenter)
            )

            // Hoisted Liquid Glass Sort menu overlay so it always animates smoothly above FloatingNavBar & FAB
            if (settings.isLiquidGlass &&
                homeSortMorphState.isMounted &&
                selectedTab == MainTab.HOME &&
                session == null &&
                customizerMode == null &&
                gameToEdit == null &&
                settingsPage == null
            ) {
                com.example.ui.components.LiquidGlassMorphingSortMenuOverlay(
                    visible = homeSortMenuExpanded,
                    morphState = homeSortMorphState,
                    anchorRectInRoot = homeSortAnchorRect,
                    rootBoundsInRoot = homeRootBounds,
                    sortOrder = sortOrder,
                    onSelectSortOrder = { order ->
                        viewModel.setSortOrder(order)
                        homeSortMenuExpanded = false
                    },
                    onDismiss = { homeSortMenuExpanded = false }
                )
            }

            com.example.ui.components.ActiveDownloadsSheet(
                visible = showActiveDownloadsSheet && activeDownloads.isNotEmpty(),
                items = activeDownloads,
                onDismiss = { showActiveDownloadsSheet = false },
                onPauseItem = viewModel::pauseActiveDownload,
                onResumeItem = viewModel::resumeActiveDownload,
                onCancelItem = viewModel::cancelActiveDownload,
                onInstallItem = viewModel::installActiveDownload,
                progressiveBlurEnabled = settings.effectiveProgressiveBlur
            )

            filePickerReq?.let { request ->
                CustomFilePickerScreen(
                    request = request,
                    progressiveBlurEnabled = settings.effectiveProgressiveBlur,
                    onClose = { activeFilePickerRequest = null }
                )
            }

            rejectionDialog?.let { rejected ->
                ResolutionRejectedDialog(
                    rejection = rejected,
                    onDismiss = viewModel::dismissRejectionDialog
                )
            }

            symbianRejectionDialog?.let { rejected ->
                com.example.ui.components.ExternalSymbianRejectedDialog(
                    fileName = rejected.fileName,
                    reason = rejected.reason,
                    onOpenStore = {
                        viewModel.dismissSymbianRejectionDialog()
                        viewModel.selectTab(MainTab.STORE)
                    },
                    onDismiss = viewModel::dismissSymbianRejectionDialog
                )
            }

            pendingSymbianDownload?.let { pending ->
                com.example.ui.components.SymbianRomRequiredDialog(
                    romName = pending.deviceProfile.displayName,
                    romSizeLabel = pending.deviceProfile.sizeLabel,
                    onContinue = viewModel::confirmDownloadSymbianRomAndGame,
                    onCancel = viewModel::dismissPendingSymbianDownload
                )
            }

            UpdateAvailableBottomPopup(
                visible = showUpdatePopupNow,
                currentVersion = updateUiState.currentVersion,
                release = updateUiState.latestRelease,
                onUpdateNow = viewModel::openUpdateInfoFromPopup,
                onUpdateLater = viewModel::dismissUpdatePopupFor24Hours
            )
        }
    }
}
