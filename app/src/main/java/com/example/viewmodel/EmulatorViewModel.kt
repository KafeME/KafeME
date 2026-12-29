package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.local.KafeDatabase
import com.example.data.local.SettingsDataStore
import com.example.data.model.AppColorStyle
import com.example.data.model.AppStyle
import com.example.data.model.AppThemeMode
import com.example.data.model.AppUpdateDownloadState
import com.example.data.model.AppUpdateStatus
import com.example.data.model.AppUpdateUiState
import com.example.data.model.ControlPalettePreset
import com.example.data.model.EmulatorSettings
import com.example.data.model.J2meGame
import com.example.data.model.JoystickStyle
import com.example.data.model.LandscapeControlLayout
import com.example.data.model.PortraitControlLayout
import com.example.data.model.ResolutionProfile
import com.example.data.repository.GameRepository
import com.example.data.updater.AppUpdateManager
import com.example.data.updater.UpdateCheckResult
import com.example.engine.AmbientColorExtractor
import com.example.engine.AmbientEdgeFrames
import com.example.engine.AmbientEdgeSampler
import com.example.engine.AmbientPalette
import com.example.engine.DetectedInputProfile
import com.example.engine.GameHapticsController
import com.example.engine.J2meFramebuffer
import com.example.engine.JarValidationResult
import com.example.engine.RetroToneSynth
import com.example.engine.games.J2meMidletGame
import com.example.engine.shader.J2meShaderLibrary
import com.example.engine.shader.ShaderPreset
import com.example.engine.vm.J2meLoaderRuntime
import com.example.engine.vm.JarMidletRuntime
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class MainTab {
    HOME,
    SETTINGS,
    STORE
}

data class StoreInstallEvent(
    val key: String,
    val status: String, // "downloading" | "installed" | "error"
    val title: String,
    val message: String? = null,
    val seq: Long = System.nanoTime()
)

enum class CustomizerOrientation {
    PORTRAIT,
    LANDSCAPE
}

enum class SettingsSubPage {
    APPEARANCE,
    CONTENT_PREFERENCES,
    CONTROLS_THEME,
    STORAGE_MANAGEMENT,
    SHADERS,
    ENGINE_PERFORMANCE,
    ABOUT_KAFEME,
    UPDATE_INFO
}

enum class LibraryResolutionFilter(val label: String) {
    ALL("All"),
    PORTRAIT("240×320"),
    LANDSCAPE("320×240")
}

enum class GameSortOrder(val label: String) {
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)"),
    RECENTLY_PLAYED("Recently Played"),
    VENDOR_ASC("Vendor (A–Z)"),
    ORIENTATION("Orientation (240×320 first)")
}

data class GameFramePacket(
    val bitmap: Bitmap,
    val tick: Long
)

data class ActiveSessionUiState(
    val game: J2meGame,
    val frameBitmap: Bitmap,
    val frameTick: Long = 0L,
    val fps: Int = 60,
    val ambientPalette: AmbientPalette = AmbientPalette(),
    val ambientEdgeFrames: AmbientEdgeFrames = AmbientEdgeFrames(),
    val pressedKeyCodes: Set<Int> = emptySet(),
    val inputProfile: DetectedInputProfile = DetectedInputProfile.NOKIA_DEFAULT,
    val lastAutoSaveMs: Long? = null,
    val isLaunching: Boolean = false,
    val launchStatus: String = "Preparing game…",
    val launchError: String? = null
)

class EmulatorViewModel(application: Application) : AndroidViewModel(application) {

    private val database = KafeDatabase.getInstance(application)
    private val repository = GameRepository(application, database.gameDao())
    private val settingsStore = SettingsDataStore(application)
    private val toneSynth = RetroToneSynth()
    private val gameHapticsController = GameHapticsController(application)

    val games: StateFlow<List<J2meGame>> = repository.allGames
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<EmulatorSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), EmulatorSettings())

    private val _selectedTab = MutableStateFlow(MainTab.HOME)
    val selectedTab: StateFlow<MainTab> = _selectedTab.asStateFlow()

    private val _resolutionFilter = MutableStateFlow(LibraryResolutionFilter.ALL)
    val resolutionFilter: StateFlow<LibraryResolutionFilter> = _resolutionFilter.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _sortOrder = MutableStateFlow(GameSortOrder.NAME_ASC)
    val sortOrder: StateFlow<GameSortOrder> = _sortOrder.asStateFlow()

    private val _rejectionDialog = MutableStateFlow<JarValidationResult.Rejected?>(null)
    val rejectionDialog: StateFlow<JarValidationResult.Rejected?> = _rejectionDialog.asStateFlow()

    private val _symbianRejectionDialog = MutableStateFlow<com.example.data.repository.ExternalImportResult.SymbianRejected?>(null)
    val symbianRejectionDialog: StateFlow<com.example.data.repository.ExternalImportResult.SymbianRejected?> =
        _symbianRejectionDialog.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _activeSession = MutableStateFlow<ActiveSessionUiState?>(null)
    val activeSession: StateFlow<ActiveSessionUiState?> = _activeSession.asStateFlow()

    private val _gameFrame = MutableStateFlow<GameFramePacket?>(null)
    val gameFrame: StateFlow<GameFramePacket?> = _gameFrame.asStateFlow()

    private val _ambientEdgeFrames = MutableStateFlow(AmbientEdgeFrames())
    val ambientEdgeFrames: StateFlow<AmbientEdgeFrames> = _ambientEdgeFrames.asStateFlow()

    private val _customizerOrientation = MutableStateFlow<CustomizerOrientation?>(null)
    val customizerOrientation: StateFlow<CustomizerOrientation?> = _customizerOrientation.asStateFlow()

    private val _activeSettingsSubPage = MutableStateFlow<SettingsSubPage?>(null)
    val activeSettingsSubPage: StateFlow<SettingsSubPage?> = _activeSettingsSubPage.asStateFlow()

    private val _editingGame = MutableStateFlow<J2meGame?>(null)
    val editingGame: StateFlow<J2meGame?> = _editingGame.asStateFlow()

    private val _isImportingJar = MutableStateFlow(false)
    val isImportingJar: StateFlow<Boolean> = _isImportingJar.asStateFlow()

    private val _storeInstallEvent = MutableStateFlow<StoreInstallEvent?>(null)
    val storeInstallEvent: StateFlow<StoreInstallEvent?> = _storeInstallEvent.asStateFlow()

    private val _updateUiState = MutableStateFlow(
        AppUpdateUiState(currentVersion = BuildConfig.VERSION_NAME)
    )
    val updateUiState: StateFlow<AppUpdateUiState> = _updateUiState.asStateFlow()

    private val _storageSnapshot = MutableStateFlow<com.example.ui.screens.StorageSnapshot?>(null)
    internal val storageSnapshot: StateFlow<com.example.ui.screens.StorageSnapshot?> = _storageSnapshot.asStateFlow()

    data class PendingSymbianDownload(
        val key: String,
        val title: String,
        val fileName: String,
        val downloadUrl: String,
        val iconUrl: String?,
        val expectedSha256: String?,
        val resolutionHint: String?,
        val vendor: String,
        val linkedJ2meId: String?,
        val deviceProfile: com.example.engine.symbian.SymbianDeviceProfile =
            com.example.engine.symbian.SymbianDeviceManager.profileForResolution(resolutionHint)
    )

    private val _pendingSymbianDownload = MutableStateFlow<PendingSymbianDownload?>(null)
    val pendingSymbianDownload: StateFlow<PendingSymbianDownload?> = _pendingSymbianDownload.asStateFlow()
    val symbianRomDownloadState = com.example.engine.symbian.SymbianDeviceManager.downloadState

    private val _gameDownloads = MutableStateFlow<Map<String, com.example.data.model.ActiveDownloadItem>>(emptyMap())
    val activeStoreDownloadKeys: StateFlow<Set<String>> = _gameDownloads
        .map { map -> map.values.mapNotNull { it.storeKey }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())
    private val symbianQueueLock = Any()
    private val queuedSymbianByProfile = LinkedHashMap<
        com.example.engine.symbian.SymbianDeviceProfile,
        MutableList<PendingSymbianDownload>
    >()
    private val activeSymbianRomJobs = HashMap<com.example.engine.symbian.SymbianDeviceProfile, Job>()
    private val _morphDownloadsFromDialog = MutableStateFlow(false)
    val morphDownloadsFromDialog: StateFlow<Boolean> = _morphDownloadsFromDialog.asStateFlow()

    val activeDownloads: StateFlow<List<com.example.data.model.ActiveDownloadItem>> = kotlinx.coroutines.flow.combine(
        _updateUiState,
        symbianRomDownloadState,
        _gameDownloads
    ) { upd, rom, gamesMap ->
        val list = ArrayList<com.example.data.model.ActiveDownloadItem>(gamesMap.size + 2)
        // App Update task (continues seamlessly when backing out of Update page)
        val updLabel = upd.latestRelease?.versionName?.let { "KafeME v$it" } ?: "KafeME Update"
        when (val ds = upd.downloadState) {
            is AppUpdateDownloadState.Downloading -> list.add(
                com.example.data.model.ActiveDownloadItem(
                    id = "app_update",
                    kind = com.example.data.model.ActiveDownloadKind.APP_UPDATE,
                    fileName = updLabel,
                    subtitle = "App update",
                    bytesDownloaded = ds.bytesDownloaded,
                    totalBytes = ds.totalBytes,
                    progressFraction = ds.progressFraction,
                    status = com.example.data.model.ActiveDownloadStatus.DOWNLOADING
                )
            )
            is AppUpdateDownloadState.Paused -> list.add(
                com.example.data.model.ActiveDownloadItem(
                    id = "app_update",
                    kind = com.example.data.model.ActiveDownloadKind.APP_UPDATE,
                    fileName = updLabel,
                    subtitle = "Paused",
                    bytesDownloaded = ds.bytesDownloaded,
                    totalBytes = ds.totalBytes,
                    progressFraction = ds.progressFraction,
                    status = com.example.data.model.ActiveDownloadStatus.PAUSED
                )
            )
            is AppUpdateDownloadState.ReadyToInstall,
            is AppUpdateDownloadState.NeedsInstallPermission -> list.add(
                com.example.data.model.ActiveDownloadItem(
                    id = "app_update",
                    kind = com.example.data.model.ActiveDownloadKind.APP_UPDATE,
                    fileName = updLabel,
                    subtitle = "Ready to install",
                    progressFraction = 1f,
                    status = com.example.data.model.ActiveDownloadStatus.READY_TO_INSTALL
                )
            )
            is AppUpdateDownloadState.Error -> list.add(
                com.example.data.model.ActiveDownloadItem(
                    id = "app_update",
                    kind = com.example.data.model.ActiveDownloadKind.APP_UPDATE,
                    fileName = updLabel,
                    status = com.example.data.model.ActiveDownloadStatus.ERROR,
                    errorMessage = ds.message
                )
            )
            AppUpdateDownloadState.Idle -> Unit
        }

        // Symbian system ROM task (N95 portrait or E71 landscape)
        if (rom.isDownloading || rom.isInstalling || !rom.errorMessage.isNullOrBlank()) {
            val status = when {
                !rom.errorMessage.isNullOrBlank() -> com.example.data.model.ActiveDownloadStatus.ERROR
                rom.isInstalling -> com.example.data.model.ActiveDownloadStatus.INSTALLING
                else -> com.example.data.model.ActiveDownloadStatus.DOWNLOADING
            }
            list.add(
                com.example.data.model.ActiveDownloadItem(
                    id = "symbian_${rom.deviceProfile.id}_rom",
                    kind = com.example.data.model.ActiveDownloadKind.SYSTEM_ROM,
                    fileName = rom.activeFileName.ifBlank { "${rom.deviceProfile.shortName} ROM" },
                    subtitle = rom.stageLabel,
                    bytesDownloaded = rom.downloadedBytes,
                    totalBytes = rom.totalBytes,
                    progressFraction = if (rom.isInstalling) null else rom.progressFraction,
                    status = status,
                    errorMessage = rom.errorMessage,
                    displayName = "${rom.deviceProfile.shortName} ROM"
                )
            )
        }

        // Store game downloads (J2ME & Symbian)
        list.addAll(gamesMap.values)
        list
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @Volatile
    private var activeMidlet: J2meMidletGame? = null
    private var activeFramebuffer: J2meFramebuffer? = null
    private var emulatorLoopJob: Job? = null
    private var updateCheckJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var lastUpdateCheckMs: Long = 0L
    private var settingsReturnPage: SettingsSubPage? = null
    private val inputLock = Any()
    private val exitInProgress = java.util.concurrent.atomic.AtomicBoolean(false)

    init {
        viewModelScope.launch {
            repository.removeDefaultBundledGames()
        }
        viewModelScope.launch {
            settings.collect { current ->
                toneSynth.enabled = current.enableRetroAudio
                gameHapticsController.enabled = current.gameHaptics
                synchronized(inputLock) {
                    activeMidlet?.setAudioEnabled(current.enableRetroAudio)
                    activeMidlet?.setGameHapticsEnabled(current.gameHaptics)
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            repository.allGames.collect { list ->
                refreshStorageSnapshotNow(list)
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            var wasBusy = false
            symbianRomDownloadState.collect { st ->
                val isBusy = st.isDownloading || st.isInstalling
                if (wasBusy && !isBusy) {
                    refreshStorageSnapshotNow(games.value)
                }
                wasBusy = isBusy
            }
        }
        checkForAppUpdate(force = true, allowPopup = true)
    }

    fun refreshStorageSnapshot(currentGames: List<J2meGame>? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            refreshStorageSnapshotNow(currentGames ?: games.value)
        }
    }

    private fun refreshStorageSnapshotNow(currentGames: List<J2meGame>) {
        runCatching {
            _storageSnapshot.value = com.example.ui.screens.measureKafeMeStorage(
                getApplication(),
                currentGames
            )
        }
    }

    fun selectTab(tab: MainTab) {
        _selectedTab.value = tab
    }

    fun setResolutionFilter(filter: LibraryResolutionFilter) {
        _resolutionFilter.value = filter
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSortOrder(order: GameSortOrder) {
        _sortOrder.value = order
    }

    fun dismissRejectionDialog() {
        _rejectionDialog.value = null
    }

    fun dismissSymbianRejectionDialog() {
        _symbianRejectionDialog.value = null
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun importJarUri(uri: Uri) {
        viewModelScope.launch {
            _isImportingJar.value = true
            try {
                when (val result = repository.importJarFromUri(uri)) {
                    is com.example.data.repository.ExternalImportResult.Accepted -> {
                        _statusBanner.value = "Added ${result.validation.title} (${result.validation.resolution.label})"
                    }
                    is com.example.data.repository.ExternalImportResult.ResolutionRejected -> {
                        _rejectionDialog.value = result.rejection
                    }
                    is com.example.data.repository.ExternalImportResult.SymbianRejected -> {
                        _symbianRejectionDialog.value = result
                    }
                }
            } finally {
                _isImportingJar.value = false
            }
        }
    }

    fun launchGameById(gameId: Long) {
        val game = games.value.firstOrNull { it.id == gameId } ?: return
        launchGame(game)
    }

    fun dismissPendingSymbianDownload() {
        _pendingSymbianDownload.value = null
    }

    fun cancelSymbianRomDownload() {
        com.example.engine.symbian.SymbianDeviceManager.cancelDownload()
    }

    fun dismissSymbianRomError() {
        com.example.engine.symbian.SymbianDeviceManager.clearDownloadError()
    }

    private fun enqueueSymbianGame(pending: PendingSymbianDownload, waitingForRom: Boolean) {
        val dlId = "sym_${pending.key}"
        val profile = pending.deviceProfile
        val alreadyQueued = synchronized(symbianQueueLock) {
            val queue = queuedSymbianByProfile.getOrPut(profile) { ArrayList() }
            if (queue.any { it.key == pending.key }) {
                true
            } else {
                queue.add(pending)
                false
            }
        }
        if (waitingForRom) {
            _gameDownloads.update { map ->
                if (map[dlId]?.status == com.example.data.model.ActiveDownloadStatus.DOWNLOADING ||
                    map[dlId]?.status == com.example.data.model.ActiveDownloadStatus.INSTALLING
                ) {
                    map
                } else {
                    map + (dlId to com.example.data.model.ActiveDownloadItem(
                        id = dlId,
                        kind = com.example.data.model.ActiveDownloadKind.GAME,
                        fileName = pending.fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "game.sisx" },
                        subtitle = "Queued · Waiting for ${profile.shortName} ROM",
                        status = com.example.data.model.ActiveDownloadStatus.QUEUED,
                        storeKey = pending.key,
                        displayName = pending.title,
                        iconUrl = pending.iconUrl
                    ))
                }
            }
        }
        if (!alreadyQueued || waitingForRom) {
            _storeInstallEvent.value = StoreInstallEvent(
                key = pending.key,
                status = "downloading",
                title = pending.title
            )
        }
    }

    private fun startSymbianRomAndDrainQueue(profile: com.example.engine.symbian.SymbianDeviceProfile) {
        val app = getApplication<Application>()
        synchronized(symbianQueueLock) {
            if (activeSymbianRomJobs[profile]?.isActive == true) {
                return
            }
            val otherActiveJobs = activeSymbianRomJobs.values.filter { it.isActive }
            val job = viewModelScope.launch(Dispatchers.IO) {
                // SymbianDeviceManager exposes a single active downloadState stream; serialize distinct ROM profiles.
                otherActiveJobs.forEach { runCatching { it.join() } }

                val romResult = if (com.example.engine.symbian.SymbianDeviceManager.isDeviceInstalled(app, profile)) {
                    Result.success(Unit)
                } else {
                    com.example.engine.symbian.SymbianDeviceManager.downloadAndInstallDevice(app, profile)
                }

                if (romResult.isFailure) {
                    val rawMsg = romResult.exceptionOrNull()?.message
                    val msg = rawMsg ?: "${profile.shortName} ROM download failed"
                    val failedItems = synchronized(symbianQueueLock) {
                        activeSymbianRomJobs.remove(profile)
                        val q = queuedSymbianByProfile.remove(profile).orEmpty()
                        q
                    }
                    if (failedItems.isNotEmpty()) {
                        val failedIds = failedItems.map { "sym_${it.key}" }.toSet()
                        _gameDownloads.update { it - failedIds }
                        failedItems.forEach { item ->
                            _storeInstallEvent.value = StoreInstallEvent(
                                key = item.key,
                                status = "error",
                                title = item.title,
                                message = msg
                            )
                        }
                    }
                    return@launch
                }

                while (true) {
                    val next = synchronized(symbianQueueLock) {
                        val q = queuedSymbianByProfile[profile]
                        if (q.isNullOrEmpty()) {
                            queuedSymbianByProfile.remove(profile)
                            activeSymbianRomJobs.remove(profile)
                            null
                        } else {
                            q.removeAt(0)
                        }
                    } ?: break
                    downloadAndInstallSymbianInternal(next)
                }
            }
            activeSymbianRomJobs[profile] = job
        }
    }

    fun confirmDownloadSymbianRomAndGame() {
        val pending = _pendingSymbianDownload.value ?: return
        _pendingSymbianDownload.value = null
        _morphDownloadsFromDialog.value = true
        enqueueSymbianGame(pending, waitingForRom = true)
        startSymbianRomAndDrainQueue(pending.deviceProfile)
    }

    fun consumeMorphDownloadsFromDialog() {
        _morphDownloadsFromDialog.value = false
    }

    fun pauseActiveDownload(item: com.example.data.model.ActiveDownloadItem) {
        if (item.kind == com.example.data.model.ActiveDownloadKind.APP_UPDATE) {
            pauseUpdateDownload()
        }
    }

    fun resumeActiveDownload(item: com.example.data.model.ActiveDownloadItem) {
        if (item.kind == com.example.data.model.ActiveDownloadKind.APP_UPDATE) {
            resumeUpdateDownload()
        }
    }

    fun cancelActiveDownload(item: com.example.data.model.ActiveDownloadItem) {
        when (item.kind) {
            com.example.data.model.ActiveDownloadKind.APP_UPDATE -> cancelUpdateDownload()
            com.example.data.model.ActiveDownloadKind.SYSTEM_ROM -> {
                if (item.status == com.example.data.model.ActiveDownloadStatus.ERROR) {
                    dismissSymbianRomError()
                } else {
                    cancelSymbianRomDownload()
                }
            }
            com.example.data.model.ActiveDownloadKind.GAME -> {
                if (item.status == com.example.data.model.ActiveDownloadStatus.QUEUED) {
                    val key = item.storeKey ?: item.id.removePrefix("sym_")
                    synchronized(symbianQueueLock) {
                        queuedSymbianByProfile.values.forEach { list ->
                            list.removeAll { it.key == key }
                        }
                    }
                    _gameDownloads.update { it - item.id }
                    _storeInstallEvent.value = StoreInstallEvent(
                        key = key,
                        status = "cancelled",
                        title = item.fileName
                    )
                } else {
                    _gameDownloads.update { it - item.id }
                }
            }
        }
    }

    fun installActiveDownload(item: com.example.data.model.ActiveDownloadItem) {
        if (item.kind == com.example.data.model.ActiveDownloadKind.APP_UPDATE) {
            installDownloadedUpdate()
        }
    }

    fun downloadAndInstallStoreGame(
        key: String,
        title: String,
        fileName: String,
        downloadUrl: String,
        iconUrl: String?,
        expectedSha256: String?,
        resolutionHint: String? = null,
        platform: String = "j2me",
        vendor: String = "",
        linkedJ2meId: String? = null
    ) {
        val allowedHosts = setOf(
            "raw.githubusercontent.com",
            "github.com",
            "objects.githubusercontent.com",
            "cdn.jsdelivr.net",
            "kafeme.github.io"
        )
        val parsedUri = android.net.Uri.parse(downloadUrl)
        if (parsedUri.scheme != "https" || parsedUri.host?.lowercase() !in allowedHosts) {
            _storeInstallEvent.value = StoreInstallEvent(
                key = key,
                status = "error",
                title = title,
                message = "Untrusted download host"
            )
            _statusBanner.value = "Blocked download from untrusted host."
            return
        }

        val isSymbian = platform.equals("symbian", ignoreCase = true) ||
            com.example.engine.symbian.SymbianDeviceManager.isSymbianFileName(fileName)
        if (isSymbian) {
            val pending = PendingSymbianDownload(
                key = key,
                title = title,
                fileName = fileName,
                downloadUrl = downloadUrl,
                iconUrl = iconUrl,
                expectedSha256 = expectedSha256,
                resolutionHint = resolutionHint,
                vendor = vendor,
                linkedJ2meId = linkedJ2meId
            )
            if (!com.example.engine.symbian.SymbianDeviceManager.isDeviceInstalled(
                    getApplication(),
                    pending.deviceProfile
                )
            ) {
                val romState = symbianRomDownloadState.value
                val sameRomInFlight = synchronized(symbianQueueLock) {
                    activeSymbianRomJobs[pending.deviceProfile]?.isActive == true
                } || ((romState.isDownloading || romState.isInstalling) &&
                    romState.deviceProfile == pending.deviceProfile)
                if (sameRomInFlight) {
                    // Same device ROM is already downloading/installing: show buffering & queue without re-prompting.
                    enqueueSymbianGame(pending, waitingForRom = true)
                    startSymbianRomAndDrainQueue(pending.deviceProfile)
                    return
                }
                _pendingSymbianDownload.value = pending
                return
            }
            viewModelScope.launch(Dispatchers.IO) {
                downloadAndInstallSymbianInternal(pending)
            }
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            _storeInstallEvent.value = StoreInstallEvent(
                key = key,
                status = "downloading",
                title = title
            )
            val app = getApplication<Application>()
            val jarsDir = File(app.filesDir, "jars").apply { mkdirs() }
            val iconsDir = File(app.filesDir, "icons").apply { mkdirs() }
            val safeFileName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "store_game.jar" }
            val stagingJar = File(jarsDir, "store_${java.util.UUID.randomUUID()}.jar")
            var stagingIcon: File? = null

            val dlId = "game_$key"
            try {
                _gameDownloads.update {
                    it + (dlId to com.example.data.model.ActiveDownloadItem(
                        id = dlId,
                        kind = com.example.data.model.ActiveDownloadKind.GAME,
                        fileName = safeFileName,
                        subtitle = title,
                        status = com.example.data.model.ActiveDownloadStatus.DOWNLOADING,
                        storeKey = key,
                        displayName = title,
                        iconUrl = iconUrl
                    ))
                }
                downloadUrlToFile(downloadUrl, stagingJar) { read, total ->
                    val frac = if (total > 0L) (read.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
                    _gameDownloads.update { map ->
                        val cur = map[dlId] ?: return@update map
                        map + (dlId to cur.copy(bytesDownloaded = read, totalBytes = total, progressFraction = frac))
                    }
                }

                if (!expectedSha256.isNullOrBlank()) {
                    val digest = java.security.MessageDigest.getInstance("SHA-256")
                    stagingJar.inputStream().use { input ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            digest.update(buf, 0, read)
                        }
                    }
                    val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actualHex.equals(expectedSha256.trim(), ignoreCase = true)) {
                        stagingJar.delete()
                        _gameDownloads.update { it - dlId }
                        _storeInstallEvent.value = StoreInstallEvent(
                            key = key,
                            status = "error",
                            title = title,
                            message = "SHA-256 verification failed"
                        )
                        _statusBanner.value = "Checksum mismatch for $title."
                        return@launch
                    }
                }

                if (!iconUrl.isNullOrBlank()) {
                    val iconUri = android.net.Uri.parse(iconUrl)
                    if (iconUri.scheme == "https" && iconUri.host?.lowercase() in allowedHosts) {
                        val tmpIcon = File(iconsDir, "tmp_icon_${java.util.UUID.randomUUID()}.png")
                        if (runCatching { downloadUrlToFile(iconUrl, tmpIcon) }.isSuccess && tmpIcon.length() > 0L) {
                            stagingIcon = tmpIcon
                        } else {
                            tmpIcon.delete()
                        }
                    }
                }

                val preferredResolution = when (resolutionHint?.trim()?.lowercase()?.replace('×', 'x')) {
                    "240x320", "portrait" -> ResolutionProfile.PORTRAIT_240X320
                    "320x240", "landscape" -> ResolutionProfile.LANDSCAPE_320X240
                    else -> null
                }

                when (val result = repository.importJarFile(
                    stagingJar = stagingJar,
                    displayName = safeFileName,
                    customIconFile = stagingIcon,
                    titleOverride = title,
                    preferredResolution = preferredResolution
                )) {
                    is JarValidationResult.Accepted -> {
                        _storeInstallEvent.value = StoreInstallEvent(
                            key = key,
                            status = "installed",
                            title = result.title
                        )
                        _statusBanner.value = "Installed ${result.title} (${result.resolution.label})"
                    }
                    is JarValidationResult.Rejected -> {
                        _storeInstallEvent.value = StoreInstallEvent(
                            key = key,
                            status = "error",
                            title = title,
                            message = result.reason
                        )
                        _rejectionDialog.value = result
                    }
                }
            } catch (e: Exception) {
                stagingJar.delete()
                stagingIcon?.delete()
                val msg = e.message ?: "Download failed"
                _storeInstallEvent.value = StoreInstallEvent(
                    key = key,
                    status = "error",
                    title = title,
                    message = msg
                )
                _statusBanner.value = "Failed to download $title: $msg"
            } finally {
                _gameDownloads.update { it - dlId }
            }
        }
    }

    private suspend fun downloadAndInstallSymbianInternal(pending: PendingSymbianDownload) {
        val allowedHosts = setOf(
            "raw.githubusercontent.com",
            "github.com",
            "objects.githubusercontent.com",
            "cdn.jsdelivr.net",
            "kafeme.github.io"
        )
        _storeInstallEvent.value = StoreInstallEvent(
            key = pending.key,
            status = "downloading",
            title = pending.title
        )
        val app = getApplication<Application>()
        val symDir = File(app.filesDir, "symbian_staging").apply { mkdirs() }
        val iconsDir = File(app.filesDir, "icons").apply { mkdirs() }
        val safeFileName = pending.fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "game.sisx" }
        val stagingPkg = File(symDir, "${java.util.UUID.randomUUID()}_$safeFileName")
        var stagingIcon: File? = null

        val dlId = "sym_${pending.key}"
        try {
            _gameDownloads.update {
                it + (dlId to com.example.data.model.ActiveDownloadItem(
                    id = dlId,
                    kind = com.example.data.model.ActiveDownloadKind.GAME,
                    fileName = safeFileName,
                    subtitle = pending.title,
                    status = com.example.data.model.ActiveDownloadStatus.DOWNLOADING,
                    storeKey = pending.key,
                    displayName = pending.title,
                    iconUrl = pending.iconUrl
                ))
            }
            downloadUrlToFile(pending.downloadUrl, stagingPkg) { read, total ->
                val frac = if (total > 0L) (read.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
                _gameDownloads.update { map ->
                    val cur = map[dlId] ?: return@update map
                    map + (dlId to cur.copy(bytesDownloaded = read, totalBytes = total, progressFraction = frac))
                }
            }

            if (!pending.expectedSha256.isNullOrBlank()) {
                val digest = java.security.MessageDigest.getInstance("SHA-256")
                stagingPkg.inputStream().use { input ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        digest.update(buf, 0, read)
                    }
                }
                val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actualHex.equals(pending.expectedSha256.trim(), ignoreCase = true)) {
                    stagingPkg.delete()
                    _storeInstallEvent.value = StoreInstallEvent(
                        key = pending.key,
                        status = "error",
                        title = pending.title,
                        message = "SHA-256 verification failed"
                    )
                    _statusBanner.value = "Checksum mismatch for ${pending.title}."
                    return
                }
            }

            if (!pending.iconUrl.isNullOrBlank()) {
                val iconUri = android.net.Uri.parse(pending.iconUrl)
                if (iconUri.scheme == "https" && iconUri.host?.lowercase() in allowedHosts) {
                    val tmpIcon = File(iconsDir, "tmp_sym_icon_${java.util.UUID.randomUUID()}.png")
                    if (runCatching { downloadUrlToFile(pending.iconUrl, tmpIcon) }.isSuccess && tmpIcon.length() > 0L) {
                        stagingIcon = tmpIcon
                    } else {
                        tmpIcon.delete()
                    }
                }
            }

            _gameDownloads.update { map ->
                val cur = map[dlId] ?: return@update map
                map + (dlId to cur.copy(subtitle = "Installing into ${pending.deviceProfile.shortName}…", status = com.example.data.model.ActiveDownloadStatus.INSTALLING, progressFraction = null))
            }

            val preferredRes = when (pending.resolutionHint?.trim()?.lowercase()?.replace('×', 'x')) {
                "320x240", "landscape" -> ResolutionProfile.LANDSCAPE_320X240
                else -> ResolutionProfile.PORTRAIT_240X320
            }

            val res = repository.importStoreSymbianGame(
                stagingPackage = stagingPkg,
                displayName = safeFileName,
                title = pending.title,
                vendor = pending.vendor,
                customIconFile = stagingIcon,
                linkedJ2meId = pending.linkedJ2meId,
                resolutionHint = preferredRes,
                deviceProfile = pending.deviceProfile
            )
            res.onSuccess { inserted ->
                _storeInstallEvent.value = StoreInstallEvent(
                    key = pending.key,
                    status = "installed",
                    title = inserted.title
                )
                _statusBanner.value = "Installed ${inserted.title} (Symbian HD)"
            }.onFailure { err ->
                val msg = err.message ?: "Failed to install Symbian package"
                _storeInstallEvent.value = StoreInstallEvent(
                    key = pending.key,
                    status = "error",
                    title = pending.title,
                    message = msg
                )
                _statusBanner.value = msg
            }
        } catch (e: Exception) {
            stagingPkg.delete()
            stagingIcon?.delete()
            val msg = e.message ?: "Download failed"
            _storeInstallEvent.value = StoreInstallEvent(
                key = pending.key,
                status = "error",
                title = pending.title,
                message = msg
            )
            _statusBanner.value = "Failed to download ${pending.title}: $msg"
        } finally {
            _gameDownloads.update { it - dlId }
        }
    }

    fun consumeStoreInstallEvent(seq: Long) {
        if (_storeInstallEvent.value?.seq == seq) {
            _storeInstallEvent.value = null
        }
    }

    private fun downloadUrlToFile(
        urlString: String,
        target: File,
        onProgress: ((downloaded: Long, total: Long) -> Unit)? = null
    ) {
        var currentUrl = urlString
        var redirects = 0
        while (redirects < 5) {
            val conn = (java.net.URL(currentUrl).openConnection() as java.net.HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "KafeME-Android/1.0")
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: error("Redirect missing Location header")
                    currentUrl = java.net.URL(java.net.URL(currentUrl), loc).toString()
                    redirects++
                    continue
                }
                if (code !in 200..299) {
                    error("HTTP $code")
                }
                val total = conn.contentLengthLong
                conn.inputStream.use { src ->
                    target.outputStream().use { dst ->
                        if (onProgress == null) {
                            src.copyTo(dst)
                        } else {
                            val buf = ByteArray(16 * 1024)
                            var readTotal = 0L
                            var lastEmit = 0L
                            while (true) {
                                val read = src.read(buf)
                                if (read <= 0) break
                                dst.write(buf, 0, read)
                                readTotal += read
                                if (readTotal - lastEmit >= 32 * 1024) {
                                    lastEmit = readTotal
                                    onProgress(readTotal, total)
                                }
                            }
                            onProgress(readTotal, total)
                        }
                    }
                }
                return
            } finally {
                conn.disconnect()
            }
        }
        error("Too many redirects")
    }

    fun deleteGame(game: J2meGame) {
        viewModelScope.launch {
            repository.deleteGame(game)
            _statusBanner.value = "Removed ${game.title}"
        }
    }

    fun deleteGames(gamesToDelete: List<J2meGame>) {
        if (gamesToDelete.isEmpty()) return
        viewModelScope.launch {
            repository.deleteGames(gamesToDelete)
            _statusBanner.value = if (gamesToDelete.size == 1) {
                "Removed ${gamesToDelete.first().title}"
            } else {
                "Removed ${gamesToDelete.size} games"
            }
        }
    }

    fun updateGameDetails(
        game: J2meGame,
        newTitle: String,
        newIconUri: Uri?,
        newSoundBank: String? = game.soundBank
    ) {
        viewModelScope.launch {
            val trimmed = newTitle.trim().ifEmpty { game.title }
            repository.updateGameDetails(game, trimmed, newIconUri, newSoundBank)
            _statusBanner.value = "Updated $trimmed"
        }
    }

    suspend fun listSoundBanks(): List<com.example.data.repository.SoundBankInfo> =
        repository.listSoundBanks()

    suspend fun importSoundBank(uri: Uri): com.example.data.repository.SoundBankImportResult {
        val result = repository.importSoundBank(uri)
        if (result is com.example.data.repository.SoundBankImportResult.Imported) {
            refreshStorageSnapshot()
        }
        return result
    }

    suspend fun deleteSoundBank(fileName: String): Boolean {
        val ok = repository.deleteSoundBank(fileName)
        if (ok) refreshStorageSnapshot()
        return ok
    }

    fun launchGame(game: J2meGame) {
        stopActiveSessionSync()
        exitInProgress.set(false)

        if (game.isSymbian) {
            val app = getApplication<Application>()
            val profile = if (game.resolution.isLandscape) {
                com.example.engine.symbian.SymbianDeviceProfile.E71
            } else {
                com.example.engine.symbian.SymbianDeviceProfile.N95
            }
            if (!com.example.engine.symbian.SymbianDeviceManager.isDeviceInstalled(app, profile)) {
                _statusBanner.value = "${profile.shortName} Symbian ROM is required. Re-download ${game.title} from the Store."
                return
            }
            viewModelScope.launch {
                repository.markGamePlayed(game.id)
            }
            val intent = com.example.ui.screens.SymbianEmulatorActivity.createIntent(app, game, settings.value).apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(intent)
            return
        }

        // Enforce strict 240x320 portrait / 320x240 landscape resolution lock at runtime too
        val profile = ResolutionProfile.fromDimensions(game.resolution.width, game.resolution.height)
        if (profile == null) {
            _rejectionDialog.value = JarValidationResult.Rejected(
                title = game.title,
                detectedResolution = "${game.resolution.width}×${game.resolution.height}",
                reason = "Runtime Resolution Guard refused launch. Only 240×320 and 320×240 are supported."
            )
            return
        }

        val jarPath = game.jarLocalPath
        if (jarPath.isNullOrBlank() || !File(jarPath).exists()) {
            _statusBanner.value = "JAR file missing for ${game.title}. Please re-import the game."
            return
        }

        val fb = J2meFramebuffer(profile.width, profile.height)
        val bitmapRing = Array(3) {
            Bitmap.createBitmap(profile.width, profile.height, Bitmap.Config.ARGB_8888)
        }
        val initialBitmap = bitmapRing[0]

        val appFilesDir = getApplication<Application>().filesDir
        val rmsRoot = File(appFilesDir, "rms").apply { mkdirs() }
        gameHapticsController.enabled = settings.value.gameHaptics
        val midlet: J2meMidletGame = J2meLoaderRuntime(
            context = getApplication(),
            game = game,
            haptics = gameHapticsController,
            onStatusMessage = { msg -> _statusBanner.value = msg }
        )

        // Hook in-game exit (MIDlet.notifyDestroyed / System.exit) -> save and return to library
        midlet.setExitListener {
            saveAndExitToLibrary(exitedByGame = true, expectedMidlet = midlet)
        }
        midlet.setAutoSaveListener {
            val now = System.currentTimeMillis()
            _activeSession.update { it?.copy(lastAutoSaveMs = now) }
        }

        synchronized(inputLock) {
            activeFramebuffer = fb
            activeMidlet = midlet
            midlet.startApp()
            midlet.paint(fb)
            synchronized(initialBitmap) {
                fb.copyToBitmap(initialBitmap)
            }
        }

        val edgeSampler = AmbientEdgeSampler()
        val initialAmbient = AmbientColorExtractor.extract(fb)
        val initialEdgeFrames = edgeSampler.sample(
            framebuffer = fb,
            isLandscape = profile.isLandscape,
            smoothingSeconds = settings.value.ambientSmoothing,
            blurAmount = settings.value.ambientBlur,
            immediate = true
        )
        _gameFrame.value = GameFramePacket(initialBitmap, 1L)
        _ambientEdgeFrames.value = initialEdgeFrames
        val initialBooting = midlet.frameGeneration() < 0L
        val initialLaunchError = midlet.launchErrorText
        _activeSession.value = ActiveSessionUiState(
            game = game,
            frameBitmap = initialBitmap,
            frameTick = 1L,
            fps = settings.value.targetFps,
            ambientPalette = initialAmbient,
            ambientEdgeFrames = initialEdgeFrames,
            inputProfile = midlet.inputProfile,
            lastAutoSaveMs = null,
            isLaunching = initialBooting || initialLaunchError != null,
            launchStatus = midlet.launchStatusText.ifBlank { "Preparing game…" },
            launchError = initialLaunchError
        )

        viewModelScope.launch {
            repository.markGamePlayed(game.id)
        }

        emulatorLoopJob = viewModelScope.launch(Dispatchers.IO) {
            var nextRingIdx = 1
            var frameCounter = 1L
            var lastPresentedGen = -1L
            var bootTickCounter = 0L
            var fpsFrames = 0
            var fpsWindowStart = System.nanoTime()
            var measuredFps = settings.value.targetFps
            var lastTickNs = System.nanoTime()
            var lastAmbientSampleNs = System.nanoTime()
            var lastPaletteSampleNs = System.nanoTime()
            var lastPeriodicSaveMs = System.currentTimeMillis()
            var currentAmbient = initialAmbient
            var nextAllowedPresentNs = System.nanoTime()
            var lastObservedLaunching = initialBooting || initialLaunchError != null
            var lastObservedStatus = midlet.launchStatusText.ifBlank { "Preparing game…" }
            var lastObservedError = initialLaunchError

            while (isActive) {
                if (midlet.hasRequestedExit) {
                    saveAndExitToLibrary(exitedByGame = true, expectedMidlet = midlet)
                    break
                }

                val curSettings = settings.value
                val targetFps = curSettings.targetFps.coerceIn(30, 60)
                val frameBudgetNs = 1_000_000_000L / targetFps

                // Wait event-driven for the VM to publish a new frame (wakes in <0.1ms via notifyAll)
                var gen = midlet.frameGeneration()
                if (gen < 0L || gen == lastPresentedGen) {
                    val waitMs = if (gen < 0L) 33L else 20L
                    gen = midlet.awaitNextFrame(lastPresentedGen, waitMs)
                }

                if (!isActive) break

                val loopStartNs = System.nanoTime()
                val dt = ((loopStartNs - lastTickNs) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.05f)
                lastTickNs = loopStartNs

                midlet.tick(dt)

                if (midlet.hasRequestedExit) {
                    saveAndExitToLibrary(exitedByGame = true, expectedMidlet = midlet)
                    break
                }

                val isBooting = gen < 0L
                val curLaunchError = midlet.launchErrorText
                val curLaunchStatus = midlet.launchStatusText.ifBlank { "Preparing game…" }
                val curLaunching = isBooting || curLaunchError != null
                if (curLaunching != lastObservedLaunching ||
                    curLaunchStatus != lastObservedStatus ||
                    curLaunchError != lastObservedError
                ) {
                    lastObservedLaunching = curLaunching
                    lastObservedStatus = curLaunchStatus
                    lastObservedError = curLaunchError
                    val prof = midlet.inputProfile
                    _activeSession.update { existing ->
                        existing?.copy(
                            isLaunching = curLaunching,
                            launchStatus = curLaunchStatus,
                            launchError = curLaunchError,
                            inputProfile = prof
                        )
                    }
                }

                val hasNewFrame = if (isBooting) {
                    (bootTickCounter++ % 6L) == 0L
                } else {
                    gen != lastPresentedGen
                }

                // Cap presentation rate ONLY when a game pushes frames faster than targetFps
                if (hasNewFrame && !isBooting) {
                    val remNs = nextAllowedPresentNs - System.nanoTime()
                    if (remNs > 1_000_000L) {
                        delay((remNs / 1_000_000L).coerceAtMost(33L))
                        gen = midlet.frameGeneration()
                    }
                }

                val nowNs = System.nanoTime()

                // Periodic auto-save every 15 seconds while playing
                val nowMs = System.currentTimeMillis()
                if (curSettings.autoSaveEnabled && nowMs - lastPeriodicSaveMs >= 15_000L) {
                    lastPeriodicSaveMs = nowMs
                    launch(Dispatchers.IO) {
                        runCatching { midlet.saveProgress() }
                    }
                }

                if (hasNewFrame) {
                    val ambientIntervalNs = if (curSettings.ambientBlur > 0.01f) 100_000_000L else 66_000_000L
                    val shouldSampleAmbient = curSettings.liveAmbientTheme &&
                        (nowNs - lastAmbientSampleNs) >= ambientIntervalNs

                    val targetBmp = bitmapRing[nextRingIdx]
                    var capturedForAmbient = false
                    synchronized(targetBmp) {
                        val directPainted = midlet.paintToBitmap(targetBmp, fb)
                        if (!directPainted) {
                            fb.resetState()
                            midlet.paint(fb)
                            fb.copyToBitmap(targetBmp)
                        }
                        if (shouldSampleAmbient) {
                            capturedForAmbient = edgeSampler.captureBitmapPixels(targetBmp)
                        }
                    }
                    if (!isBooting) {
                        lastPresentedGen = gen
                        // Use 90% of frameBudgetNs so games running right at targetFps never get quantized down
                        val minIntervalNs = (frameBudgetNs * 9L) / 10L
                        nextAllowedPresentNs = nowNs + minIntervalNs
                    }

                    frameCounter++
                    // Push directly to OpenGL viewport without recomposing Compose controls!
                    _gameFrame.value = GameFramePacket(targetBmp, frameCounter)
                    nextRingIdx = (nextRingIdx + 1) % bitmapRing.size

                    fpsFrames++
                    var metadataChanged = false
                    if (nowNs - fpsWindowStart >= 500_000_000L) {
                        val elapsedSec = (nowNs - fpsWindowStart) / 1_000_000_000.0
                        measuredFps = (fpsFrames / elapsedSec).toInt().coerceIn(1, 120)
                        fpsFrames = 0
                        fpsWindowStart = nowNs
                        metadataChanged = true
                    }

                    // Process Live Ambient outside any lock using the pixels already captured from targetBmp
                    if (capturedForAmbient) {
                        val ambientDt = ((nowNs - lastAmbientSampleNs) / 1_000_000_000.0)
                            .toFloat()
                            .coerceIn(0.004f, 0.25f)
                        lastAmbientSampleNs = nowNs
                        _ambientEdgeFrames.value = edgeSampler.sampleCaptured(
                            isLandscape = profile.isLandscape,
                            dtSeconds = ambientDt,
                            smoothingSeconds = curSettings.ambientSmoothing,
                            blurAmount = curSettings.ambientBlur,
                            immediate = false
                        )
                        if (nowNs - lastPaletteSampleNs >= 450_000_000L) {
                            lastPaletteSampleNs = nowNs
                            currentAmbient = edgeSampler.extractCapturedPalette()
                            metadataChanged = true
                        }
                    }

                    if (metadataChanged) {
                        val prof = midlet.inputProfile
                        val pal = currentAmbient
                        val fpsVal = measuredFps
                        _activeSession.update { existing ->
                            existing?.copy(
                                fps = fpsVal,
                                ambientPalette = pal,
                                inputProfile = prof
                            )
                        }
                    }
                } else if (nowNs - fpsWindowStart >= 1_000_000_000L) {
                    val elapsedSec = (nowNs - fpsWindowStart) / 1_000_000_000.0
                    measuredFps = (fpsFrames / elapsedSec).toInt().coerceIn(0, 120)
                    fpsFrames = 0
                    fpsWindowStart = nowNs
                    val prof = midlet.inputProfile
                    val fpsVal = measuredFps
                    _activeSession.update { existing ->
                        if (existing != null && (existing.fps != fpsVal || existing.inputProfile != prof)) {
                            existing.copy(fps = fpsVal, inputProfile = prof)
                        } else {
                            existing
                        }
                    }
                }
            }
        }
    }

    fun resetActiveGame() {
        synchronized(inputLock) {
            activeMidlet?.reset()
        }
    }

    fun saveActiveGameNow() {
        val midlet = synchronized(inputLock) { activeMidlet } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { midlet.saveProgress() }
            val now = System.currentTimeMillis()
            _activeSession.update { it?.copy(lastAutoSaveMs = now) }
            _statusBanner.value = "Game progress saved"
        }
    }

    fun onAppBackgrounded() {
        gameHapticsController.cancel()
        val midlet = synchronized(inputLock) { activeMidlet } ?: return
        val shouldAutoSave = settings.value.autoSaveEnabled
        viewModelScope.launch(Dispatchers.IO) {
            if (shouldAutoSave) {
                runCatching { midlet.onPauseLifecycle() }
            } else {
                runCatching { midlet.setAudioEnabled(false) }
            }
        }
    }

    fun onAppResumed() {
        retryPendingInstallIfPermitted()
        checkForAppUpdate(force = false, allowPopup = true)
        val midlet = synchronized(inputLock) { activeMidlet } ?: return
        val audioOn = settings.value.enableRetroAudio
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                midlet.setAudioEnabled(audioOn)
                midlet.onResumeLifecycle()
            }
        }
    }

    fun onKeyDown(keyCode: Int) {
        // Dispatch directly without acquiring render inputLock so heavy frames never freeze UI input
        activeMidlet?.keyPressed(keyCode)
        _activeSession.update { current ->
            current?.copy(pressedKeyCodes = current.pressedKeyCodes + keyCode)
        }
    }

    fun onKeyUp(keyCode: Int) {
        activeMidlet?.keyReleased(keyCode)
        _activeSession.update { current ->
            current?.copy(pressedKeyCodes = current.pressedKeyCodes - keyCode)
        }
    }

    fun onRawKeyDown(keyCode: Int) {
        activeMidlet?.rawKeyPressed(keyCode)
    }

    fun onRawKeyUp(keyCode: Int) {
        activeMidlet?.rawKeyReleased(keyCode)
    }

    fun saveAndExitToLibrary(exitedByGame: Boolean = false, expectedMidlet: J2meMidletGame? = null) {
        if (expectedMidlet != null) {
            val matches = synchronized(inputLock) { activeMidlet === expectedMidlet }
            if (!matches) return
        }
        if (!exitInProgress.compareAndSet(false, true)) return
        val sessionTitle = _activeSession.value?.game?.title
        emulatorLoopJob?.cancel()
        emulatorLoopJob = null

        val midletToClose = synchronized(inputLock) {
            val m = activeMidlet
            activeMidlet = null
            activeFramebuffer = null
            m
        }
        _gameFrame.value = null
        _ambientEdgeFrames.value = AmbientEdgeFrames()
        _activeSession.value = null

        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                midletToClose?.setExitListener(null)
                midletToClose?.setAutoSaveListener(null)
                midletToClose?.saveProgress()
                midletToClose?.destroyApp()
            }
            if (sessionTitle != null) {
                _statusBanner.value = if (exitedByGame) {
                    "$sessionTitle saved & exited"
                } else {
                    "$sessionTitle progress saved"
                }
            }
            exitInProgress.set(false)
        }
    }

    fun stopActiveSession() {
        saveAndExitToLibrary(exitedByGame = false)
    }

    private fun stopActiveSessionSync() {
        emulatorLoopJob?.cancel()
        emulatorLoopJob = null
        val midletToClose = synchronized(inputLock) {
            val m = activeMidlet
            activeMidlet = null
            activeFramebuffer = null
            m
        }
        runCatching {
            midletToClose?.setExitListener(null)
            midletToClose?.setAutoSaveListener(null)
            midletToClose?.saveProgress()
            midletToClose?.destroyApp()
        }
        _activeSession.value = null
    }

    fun openControlCustomizer(landscape: Boolean = false) {
        _customizerOrientation.value = if (landscape) {
            CustomizerOrientation.LANDSCAPE
        } else {
            CustomizerOrientation.PORTRAIT
        }
    }

    fun setCustomizerLandscape(landscape: Boolean) {
        if (_customizerOrientation.value != null) {
            _customizerOrientation.value = if (landscape) {
                CustomizerOrientation.LANDSCAPE
            } else {
                CustomizerOrientation.PORTRAIT
            }
        }
    }

    fun closeControlCustomizer() {
        _customizerOrientation.value = null
    }

    fun openSettingsSubPage(page: SettingsSubPage) {
        if (page == SettingsSubPage.UPDATE_INFO) {
            val current = _activeSettingsSubPage.value
            settingsReturnPage = if (current == SettingsSubPage.ABOUT_KAFEME) current else null
            _updateUiState.update { it.copy(showUpdatePopup = false) }
        } else {
            settingsReturnPage = null
        }
        _activeSettingsSubPage.value = page
        if (page == SettingsSubPage.ABOUT_KAFEME &&
            _updateUiState.value.status != AppUpdateStatus.UPDATE_AVAILABLE
        ) {
            checkForAppUpdate(force = true, allowPopup = false)
        }
    }

    fun closeSettingsSubPage() {
        val current = _activeSettingsSubPage.value
        val backTarget = settingsReturnPage
        settingsReturnPage = null
        _activeSettingsSubPage.value = if (current == SettingsSubPage.UPDATE_INFO) backTarget else null
    }

    fun checkForAppUpdate(
        force: Boolean = false,
        allowPopup: Boolean = true,
        channelOverride: com.example.data.model.UpdateChannel? = null
    ) {
        val now = System.currentTimeMillis()
        if (!force && lastUpdateCheckMs > 0L && now - lastUpdateCheckMs < 15L * 60L * 1000L) {
            return
        }
        if (updateCheckJob?.isActive == true && channelOverride == null) return
        if (channelOverride != null) {
            updateCheckJob?.cancel()
        }
        updateCheckJob = viewModelScope.launch {
            val channel = channelOverride ?: settingsStore.getUpdateChannel()
            if (_updateUiState.value.status != AppUpdateStatus.UPDATE_AVAILABLE || channelOverride != null) {
                _updateUiState.update {
                    it.copy(
                        status = AppUpdateStatus.CHECKING,
                        latestRelease = if (channelOverride != null) null else it.latestRelease,
                        errorMessage = null,
                        showUpdatePopup = if (channelOverride != null) false else it.showUpdatePopup,
                        showUpdateDot = if (channelOverride != null) false else it.showUpdateDot
                    )
                }
            }
            when (val result = AppUpdateManager.checkForUpdate(BuildConfig.VERSION_NAME, channel)) {
                is UpdateCheckResult.UpdateAvailable -> {
                    lastUpdateCheckMs = System.currentTimeMillis()
                    val snooze = settingsStore.getUpdateSnooze()
                    val isSnoozed = snooze.version == result.release.versionName &&
                        System.currentTimeMillis() < snooze.snoozedUntilMs
                    val onUpdatePage = _activeSettingsSubPage.value == SettingsSubPage.UPDATE_INFO
                    val shouldShowPopup = allowPopup && !isSnoozed && !onUpdatePage
                    _updateUiState.update {
                        it.copy(
                            status = AppUpdateStatus.UPDATE_AVAILABLE,
                            latestRelease = result.release,
                            errorMessage = null,
                            showUpdatePopup = if (allowPopup) shouldShowPopup else it.showUpdatePopup,
                            showUpdateDot = isSnoozed || (!shouldShowPopup && it.showUpdateDot)
                        )
                    }
                }
                UpdateCheckResult.UpToDate -> {
                    lastUpdateCheckMs = System.currentTimeMillis()
                    settingsStore.clearUpdateSnooze()
                    _updateUiState.update {
                        it.copy(
                            status = AppUpdateStatus.UP_TO_DATE,
                            latestRelease = null,
                            errorMessage = null,
                            showUpdatePopup = false,
                            showUpdateDot = false,
                            downloadState = AppUpdateDownloadState.Idle
                        )
                    }
                }
                is UpdateCheckResult.Error -> {
                    _updateUiState.update { current ->
                        if (current.status == AppUpdateStatus.UPDATE_AVAILABLE) {
                            current
                        } else {
                            current.copy(
                                status = AppUpdateStatus.ERROR,
                                errorMessage = result.message,
                                showUpdatePopup = false
                            )
                        }
                    }
                }
            }
        }
    }

    fun dismissUpdatePopupFor24Hours() {
        val release = _updateUiState.value.latestRelease
        _updateUiState.update {
            it.copy(
                showUpdatePopup = false,
                showUpdateDot = release != null
            )
        }
        if (release != null) {
            val untilMs = System.currentTimeMillis() + AppUpdateManager.SNOOZE_DURATION_MS
            viewModelScope.launch {
                settingsStore.snoozeUpdate(release.versionName, untilMs)
            }
        }
    }

    fun openUpdateInfoFromPopup() {
        _updateUiState.update { it.copy(showUpdatePopup = false) }
        settingsReturnPage = null
        _activeSettingsSubPage.value = SettingsSubPage.UPDATE_INFO
    }

    fun startUpdateDownload(resumeExisting: Boolean = false) {
        val release = _updateUiState.value.latestRelease ?: return
        val app = getApplication<Application>()
        if (release.apkDownloadUrl.isNullOrBlank()) {
            AppUpdateManager.openExternalUrl(app, release.htmlUrl)
            return
        }
        if (updateDownloadJob?.isActive == true) return
        val existingPaused = _updateUiState.value.downloadState as? AppUpdateDownloadState.Paused
        val initialBytes = if (resumeExisting && existingPaused != null) existingPaused.bytesDownloaded else 0L
        val initialTotal = if (resumeExisting && existingPaused != null && existingPaused.totalBytes > 0L) {
            existingPaused.totalBytes
        } else {
            release.apkSizeBytes ?: -1L
        }
        val initialFraction = if (initialTotal > 0L && initialBytes > 0L) {
            (initialBytes.toFloat() / initialTotal.toFloat()).coerceIn(0f, 1f)
        } else if (resumeExisting) {
            existingPaused?.progressFraction
        } else {
            0f
        }

        updateDownloadJob = viewModelScope.launch {
            _updateUiState.update {
                it.copy(
                    downloadState = AppUpdateDownloadState.Downloading(
                        progressFraction = initialFraction,
                        bytesDownloaded = initialBytes,
                        totalBytes = initialTotal
                    )
                )
            }
            try {
                val apkFile = AppUpdateManager.downloadApk(
                    context = app,
                    release = release,
                    resumeExisting = resumeExisting
                ) { read, total ->
                    val fraction = if (total > 0L) (read.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
                    _updateUiState.update {
                        if (it.downloadState is AppUpdateDownloadState.Downloading) {
                            it.copy(
                                downloadState = AppUpdateDownloadState.Downloading(
                                    progressFraction = fraction,
                                    bytesDownloaded = read,
                                    totalBytes = total
                                )
                            )
                        } else {
                            it
                        }
                    }
                }
                if (AppUpdateManager.canInstallPackages(app)) {
                    _updateUiState.update {
                        it.copy(downloadState = AppUpdateDownloadState.ReadyToInstall(apkFile))
                    }
                    AppUpdateManager.launchApkInstaller(app, apkFile).onFailure { err ->
                        _updateUiState.update {
                            it.copy(downloadState = AppUpdateDownloadState.Error(err.message ?: "Failed to launch installer"))
                        }
                    }
                } else {
                    _updateUiState.update {
                        it.copy(downloadState = AppUpdateDownloadState.NeedsInstallPermission(apkFile))
                    }
                    AppUpdateManager.openInstallPermissionSettings(app)
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (e: Exception) {
                _updateUiState.update {
                    it.copy(downloadState = AppUpdateDownloadState.Error(e.message ?: "Download failed"))
                }
            }
        }
    }

    fun pauseUpdateDownload() {
        val current = _updateUiState.value.downloadState as? AppUpdateDownloadState.Downloading ?: return
        _updateUiState.update {
            it.copy(
                downloadState = AppUpdateDownloadState.Paused(
                    progressFraction = current.progressFraction,
                    bytesDownloaded = current.bytesDownloaded,
                    totalBytes = current.totalBytes
                )
            )
        }
        updateDownloadJob?.cancel()
        updateDownloadJob = null
    }

    fun resumeUpdateDownload() {
        if (_updateUiState.value.downloadState !is AppUpdateDownloadState.Paused) return
        startUpdateDownload(resumeExisting = true)
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        val release = _updateUiState.value.latestRelease
        AppUpdateManager.deletePartialDownload(getApplication<Application>(), release)
        _updateUiState.update {
            it.copy(downloadState = AppUpdateDownloadState.Idle)
        }
    }

    fun installDownloadedUpdate() {
        val app = getApplication<Application>()
        val apkFile = when (val state = _updateUiState.value.downloadState) {
            is AppUpdateDownloadState.ReadyToInstall -> state.apkFile
            is AppUpdateDownloadState.NeedsInstallPermission -> state.apkFile
            else -> return
        }
        if (!apkFile.exists()) {
            startUpdateDownload()
            return
        }
        if (!AppUpdateManager.canInstallPackages(app)) {
            _updateUiState.update {
                it.copy(downloadState = AppUpdateDownloadState.NeedsInstallPermission(apkFile))
            }
            AppUpdateManager.openInstallPermissionSettings(app)
            return
        }
        _updateUiState.update {
            it.copy(downloadState = AppUpdateDownloadState.ReadyToInstall(apkFile))
        }
        AppUpdateManager.launchApkInstaller(app, apkFile).onFailure { err ->
            _updateUiState.update {
                it.copy(downloadState = AppUpdateDownloadState.Error(err.message ?: "Failed to launch installer"))
            }
        }
    }

    private fun retryPendingInstallIfPermitted() {
        val state = _updateUiState.value.downloadState
        if (state is AppUpdateDownloadState.NeedsInstallPermission) {
            val app = getApplication<Application>()
            if (state.apkFile.exists() && AppUpdateManager.canInstallPackages(app)) {
                _updateUiState.update {
                    it.copy(downloadState = AppUpdateDownloadState.ReadyToInstall(state.apkFile))
                }
                AppUpdateManager.launchApkInstaller(app, state.apkFile)
            }
        }
    }

    fun openEditGame(game: J2meGame) {
        _editingGame.value = game
    }

    fun closeEditGame() {
        _editingGame.value = null
    }

    fun updatePortraitLayout(layout: PortraitControlLayout) = updateSettings {
        it.copy(portraitLayout = layout)
    }

    fun updateLandscapeLayout(layout: LandscapeControlLayout) = updateSettings {
        it.copy(landscapeLayout = layout)
    }

    fun resetPortraitLayout() {
        updateSettings { it.copy(portraitLayout = PortraitControlLayout()) }
        _statusBanner.value = "Portrait controls reset to default"
    }

    fun resetLandscapeLayout() {
        updateSettings { it.copy(landscapeLayout = LandscapeControlLayout()) }
        _statusBanner.value = "Landscape controls reset to default"
    }

    // Settings updates
    fun setLiveAmbientTheme(enabled: Boolean) = updateSettings { it.copy(liveAmbientTheme = enabled) }
    fun setAmbientIntensity(value: Float) = updateSettings { it.copy(ambientIntensity = value.coerceIn(0f, 1.0f)) }
    fun setAmbientSmoothing(seconds: Float) = updateSettings { it.copy(ambientSmoothing = seconds.coerceIn(0f, 2.0f)) }
    fun setAmbientBlur(value: Float) = updateSettings { it.copy(ambientBlur = value.coerceIn(0f, 1.0f)) }
    fun resetAmbientSettings() {
        updateSettings {
            it.copy(
                ambientIntensity = EmulatorSettings.DEFAULT_AMBIENT_INTENSITY,
                ambientSmoothing = EmulatorSettings.DEFAULT_AMBIENT_SMOOTHING,
                ambientBlur = EmulatorSettings.DEFAULT_AMBIENT_BLUR,
                controlPreset = ControlPalettePreset.MONOCHROME
            )
        }
        _statusBanner.value = "Ambient mode settings reset to default"
    }
    fun setControlPreset(preset: ControlPalettePreset) = updateSettings { it.copy(controlPreset = preset) }
    fun setControlBackgroundColor(argb: Int) = updateSettings {
        it.copy(controlBackgroundColorArgb = argb or 0xFF000000.toInt())
    }
    fun setControlOpacity(opacity: Float) = updateSettings { it.copy(controlOpacity = opacity) }
    fun setHapticFeedback(enabled: Boolean) = updateSettings { it.copy(hapticFeedback = enabled) }
    fun setGameHaptics(enabled: Boolean) = updateSettings { it.copy(gameHaptics = enabled) }
    fun setShowNsfwListings(enabled: Boolean) = updateSettings { it.copy(showNsfwListings = enabled) }
    fun setCustomFilePicker(enabled: Boolean) = updateSettings { it.copy(customFilePicker = enabled) }
    fun setUpdateChannel(channel: com.example.data.model.UpdateChannel) {
        if (settings.value.updateChannel == channel) return
        updateSettings { it.copy(updateChannel = channel) }
        viewModelScope.launch {
            settingsStore.clearUpdateSnooze()
        }
        checkForAppUpdate(force = true, allowPopup = false, channelOverride = channel)
    }
    fun setProgressiveBlur(enabled: Boolean) = updateSettings { it.copy(progressiveBlur = enabled) }
    fun setShowJoystickKeyHints(show: Boolean) = updateSettings { it.copy(showJoystickKeyHints = show) }
    fun setJoystickStyle(style: JoystickStyle) = updateSettings { it.copy(joystickStyle = style) }
    fun setIntegerPixelScaling(enabled: Boolean) = updateSettings { it.copy(integerPixelScaling = enabled) }
    fun setCrtScanlines(enabled: Boolean) = updateSettings { cur ->
        val nextPreset = when {
            enabled -> ShaderPreset.CRT_SCANLINES
            cur.shaderPreset == ShaderPreset.CRT_SCANLINES -> ShaderPreset.PIXEL_PERFECT
            else -> cur.shaderPreset
        }
        cur.copy(crtScanlines = enabled, shaderPreset = nextPreset)
    }
    fun setShaderPreset(preset: ShaderPreset) = updateSettings { cur ->
        if (preset == ShaderPreset.CUSTOM_GLSL && cur.customShaderSource.isBlank()) {
            cur
        } else {
            cur.copy(
                shaderPreset = preset,
                crtScanlines = preset == ShaderPreset.CRT_SCANLINES
            )
        }
    }

    fun setActiveGameShaderPreset(preset: ShaderPreset) {
        val currentSession = _activeSession.value ?: return
        if (preset == ShaderPreset.CUSTOM_GLSL && settings.value.customShaderSource.isBlank()) {
            return
        }
        val gameId = currentSession.game.id
        _activeSession.update { sess ->
            sess?.copy(game = sess.game.copy(shaderPreset = preset.name))
        }
        viewModelScope.launch {
            repository.updateGameShaderPreset(gameId, preset.name)
        }
    }

    fun setActiveGameCrtScanlines(enabled: Boolean) {
        val currentSession = _activeSession.value ?: return
        val currentEffective = currentSession.game.shaderPreset
            ?.let { runCatching { ShaderPreset.valueOf(it) }.getOrNull() }
            ?: settings.value.shaderPreset
        val nextPreset = when {
            enabled -> ShaderPreset.CRT_SCANLINES
            currentEffective == ShaderPreset.CRT_SCANLINES -> ShaderPreset.PIXEL_PERFECT
            else -> currentEffective
        }
        setActiveGameShaderPreset(nextPreset)
    }

    fun setShaderIntensity(intensity: Float) = updateSettings {
        it.copy(shaderIntensity = intensity.coerceIn(0f, 1.0f))
    }
    fun importCustomShaderUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val resolver = getApplication<Application>().contentResolver
            val displayName = (if (uri.scheme == "content") {
                runCatching {
                    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val col = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (col >= 0) cursor.getString(col) else null
                        } else null
                    }
                }.getOrNull()
            } else {
                uri.lastPathSegment?.substringAfterLast('/')
            })?.takeIf { it.isNotBlank() } ?: "custom_shader.fsh"

            val rawText = runCatching {
                resolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull()

            if (rawText == null) {
                _statusBanner.value = "Could not read shader file."
                return@launch
            }

            val validationError = J2meShaderLibrary.validateCustomShaderText(rawText)
            if (validationError != null) {
                _statusBanner.value = "Invalid shader: $validationError"
                return@launch
            }

            settingsStore.update { cur ->
                cur.copy(
                    customShaderName = displayName,
                    customShaderSource = rawText,
                    shaderPreset = ShaderPreset.CUSTOM_GLSL,
                    crtScanlines = false
                )
            }
            _statusBanner.value = "Loaded custom shader: $displayName"
        }
    }
    fun clearCustomShader() {
        updateSettings { cur ->
            val fallback = if (cur.shaderPreset == ShaderPreset.CUSTOM_GLSL) {
                ShaderPreset.PIXEL_PERFECT
            } else {
                cur.shaderPreset
            }
            cur.copy(
                customShaderName = "",
                customShaderSource = "",
                shaderPreset = fallback,
                crtScanlines = fallback == ShaderPreset.CRT_SCANLINES
            )
        }
        _statusBanner.value = "Removed custom shader"
    }
    fun reportShaderError(error: String?) {
        if (!error.isNullOrBlank()) {
            _statusBanner.value = "Shader fallback active: $error"
        }
    }
    fun setShowFpsCounter(show: Boolean) = updateSettings { it.copy(showFpsCounter = show) }
    fun setTargetFps(fps: Int) = updateSettings { it.copy(targetFps = fps) }
    fun setEnableRetroAudio(enabled: Boolean) = updateSettings { it.copy(enableRetroAudio = enabled) }
    fun setAutoSaveEnabled(enabled: Boolean) = updateSettings { it.copy(autoSaveEnabled = enabled) }
    fun setThemeMode(mode: AppThemeMode) = updateSettings { it.copy(themeMode = mode) }
    fun setAppStyle(style: AppStyle) = updateSettings { it.copy(appStyle = style) }
    fun setColorStyle(style: AppColorStyle) = updateSettings {
        it.copy(
            colorStyle = style,
            dynamicColor = style == AppColorStyle.MATERIAL_YOU
        )
    }
    fun setAppAccentColor(argb: Int) = updateSettings {
        it.copy(
            colorStyle = AppColorStyle.MONOCHROME,
            appAccentColorArgb = argb or 0xFF000000.toInt(),
            dynamicColor = false
        )
    }
    fun resetAppAccentColor() = updateSettings {
        it.copy(
            colorStyle = AppColorStyle.MONOCHROME,
            appAccentColorArgb = EmulatorSettings.NO_ACCENT_COLOR_ARGB,
            dynamicColor = false
        )
    }
    fun setPureBlackBackground(enabled: Boolean) = updateSettings {
        it.copy(pureBlackBackground = enabled)
    }

    private fun updateSettings(transform: (EmulatorSettings) -> EmulatorSettings) {
        viewModelScope.launch {
            settingsStore.update(transform)
        }
    }

    override fun onCleared() {
        gameHapticsController.cancel()
        stopActiveSessionSync()
        super.onCleared()
    }
}
