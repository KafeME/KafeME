package com.example.ui.screens

import android.content.Context
import android.graphics.BitmapFactory
import android.os.StatFs
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.StayCurrentLandscape
import androidx.compose.material.icons.rounded.StayCurrentPortrait
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.J2meGame
import com.example.engine.symbian.SymbianDeviceManager
import com.example.engine.symbian.SymbianDeviceProfile
import com.example.ui.components.ProgressiveBlurScrollContainer
import com.example.ui.theme.AdaptiveAppCard
import com.example.ui.theme.AdaptiveCircleIconButton
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.isLiquidGlassStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private val CacheClearRose = Color(0xFFF27C84)

data class StorageCategory(
    val id: String,
    val label: String,
    val color: Color,
    val bytes: Long
)

data class StorageSnapshot(
    val categories: List<StorageCategory>,
    val totalUsedBytes: Long,
    val deviceFreeBytes: Long,
    val gameRomBytes: Long,
    val deviceRomBytes: Long,
    val soundBankBytes: Long,
    val networkCacheBytes: Long,
    val updateCacheBytes: Long,
    val tempBytes: Long
)

private enum class StoredFolderKind(
    val title: String,
    val singularUnit: String,
    val pluralUnit: String
) {
    GAME_ROMS("Game ROMs", "game", "games"),
    DEVICE_ROMS("Device ROMs", "ROM", "ROMs"),
    SOUND_BANKS("Sound banks", "file", "files")
}

private enum class FolderSortMode(val label: String) {
    NAME_ASC("Name (A–Z)"),
    SIZE_DESC("Size (largest first)"),
    SIZE_ASC("Size (smallest first)")
}

private data class StorageListEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val detailLine: String,
    val sizeBytes: Long,
    val iconPath: String? = null,
    val fallbackIcon: ImageVector,
    val game: J2meGame? = null,
    val deviceProfile: SymbianDeviceProfile? = null,
    val file: File? = null
)

private sealed class DeleteConfirmAction {
    data class SingleItem(val entry: StorageListEntry) : DeleteConfirmAction()
    data class DeleteAll(val kind: StoredFolderKind, val items: List<StorageListEntry>) : DeleteConfirmAction()
}

/**
 * Storage Management screen matching reference Pics 4, 5 & 6 plus the full-page
 * ROM/audio browser (Pic 1) and direct-clear Cache cards (Pic 2).
 */
@Composable
fun StorageManagementScreen(
    games: List<J2meGame>,
    precomputedSnapshot: StorageSnapshot? = null,
    onRefreshSnapshot: () -> Unit = {},
    progressiveBlurEnabled: Boolean,
    useCustomFilePicker: Boolean = true,
    onOpenCustomFilePicker: ((FilePickerRequest) -> Unit)? = null,
    onLaunchSymbianDevice: ((SymbianDeviceProfile) -> Unit)? = null,
    onDeleteGames: (List<J2meGame>) -> Unit,
    onDeleteSoundBank: suspend (String) -> Boolean,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = LocalIsDarkTheme.current
    val liquid = isLiquidGlassStyle()
    val listState = rememberLazyListState()

    var refreshNonce by remember { mutableIntStateOf(0) }
    var snapshot by remember { mutableStateOf(precomputedSnapshot) }
    var barKey by remember { mutableIntStateOf(if (precomputedSnapshot != null) 1 else 0) }
    val fillProgress = remember { Animatable(0f) }

    var activeFolder by remember { mutableStateOf<StoredFolderKind?>(null) }
    var folderEntries by remember { mutableStateOf<List<StorageListEntry>>(emptyList()) }
    var pendingImportProfile by remember { mutableStateOf<SymbianDeviceProfile?>(null) }
    var importingProfileId by remember { mutableStateOf<String?>(null) }
    val isBetaDeviceToolsEnabled = remember { SymbianDeviceManager.isBetaBuild() }

    val handleImportUri: (android.net.Uri, SymbianDeviceProfile) -> Unit = { uri, profile ->
        if (importingProfileId == null) {
            importingProfileId = profile.id
            onShowMessage("Importing to ${profile.shortName}…")
            scope.launch {
                val res = SymbianDeviceManager.importFileToDevice(context, uri, profile)
                importingProfileId = null
                res.onSuccess { msg ->
                    refreshNonce++
                    onShowMessage(msg)
                }.onFailure { err ->
                    onShowMessage("Import failed: ${err.message ?: "Unknown error"}")
                }
            }
        }
    }

    val systemDeviceImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val profile = pendingImportProfile
        pendingImportProfile = null
        if (uri != null && profile != null) {
            handleImportUri(uri, profile)
        }
    }

    val openDeviceImportPicker: (SymbianDeviceProfile) -> Unit = { profile ->
        if (importingProfileId == null) {
            pendingImportProfile = profile
            if (useCustomFilePicker && onOpenCustomFilePicker != null) {
                onOpenCustomFilePicker(
                    FilePickerRequest(
                        extensions = emptyList(),
                        subtitle = "All files · .sis · .sisx · .jar · media",
                        onUseSystemPicker = {
                            systemDeviceImportLauncher.launch(arrayOf("*/*"))
                        },
                        onFilePicked = { uri ->
                            pendingImportProfile = null
                            handleImportUri(uri, profile)
                        }
                    )
                )
            } else {
                systemDeviceImportLauncher.launch(arrayOf("*/*"))
            }
        }
    }

    BackHandler {
        if (activeFolder != null) {
            activeFolder = null
        } else {
            onBack()
        }
    }

    LaunchedEffect(precomputedSnapshot) {
        if (precomputedSnapshot != null) {
            val wasNull = snapshot == null
            snapshot = precomputedSnapshot
            if (wasNull && barKey == 0) {
                barKey++
            }
        }
    }

    LaunchedEffect(refreshNonce, games) {
        if (refreshNonce == 0 && precomputedSnapshot != null) {
            snapshot = precomputedSnapshot
            return@LaunchedEffect
        }
        val measured = withContext(Dispatchers.IO) { measureKafeMeStorage(context, games) }
        snapshot = measured
        onRefreshSnapshot()
        barKey++
    }

    // Smooth bottom-to-top fill animation
    LaunchedEffect(barKey) {
        if (snapshot == null) return@LaunchedEffect
        fillProgress.snapTo(0f)
        fillProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 880, easing = FastOutSlowInEasing)
        )
    }

    LaunchedEffect(activeFolder, refreshNonce, games) {
        val kind = activeFolder ?: run {
            folderEntries = emptyList()
            return@LaunchedEffect
        }
        folderEntries = withContext(Dispatchers.IO) {
            loadFolderEntries(context, kind, games)
        }
    }

    if (activeFolder != null) {
        val kind = activeFolder!!
        StorageFolderFullPage(
            kind = kind,
            entries = folderEntries,
            progressiveBlurEnabled = progressiveBlurEnabled,
            isBetaDeviceToolsEnabled = isBetaDeviceToolsEnabled,
            importingProfileId = importingProfileId,
            onImportToDevice = openDeviceImportPicker,
            onLaunchDevice = onLaunchSymbianDevice,
            onDeleteSingle = { entry ->
                scope.launch {
                    when {
                        entry.game != null -> {
                            onDeleteGames(listOf(entry.game))
                            refreshNonce++
                            onShowMessage("Deleted ${entry.title}")
                        }
                        entry.deviceProfile != null -> {
                            withContext(Dispatchers.IO) {
                                deleteDeviceRomFiles(context, entry.deviceProfile)
                            }
                            refreshNonce++
                            onShowMessage("Deleted ${entry.title}")
                        }
                        entry.file != null -> {
                            val ok = if (kind == StoredFolderKind.SOUND_BANKS) {
                                onDeleteSoundBank(entry.file.name)
                            } else {
                                withContext(Dispatchers.IO) { entry.file.deleteRecursively() }
                            }
                            if (ok) {
                                refreshNonce++
                                onShowMessage("Deleted ${entry.title}")
                            }
                        }
                    }
                }
            },
            onDeleteAll = { items ->
                scope.launch {
                    when (kind) {
                        StoredFolderKind.GAME_ROMS -> {
                            val toDelete = items.mapNotNull { it.game }
                            if (toDelete.isNotEmpty()) {
                                onDeleteGames(toDelete)
                                refreshNonce++
                                onShowMessage("Deleted ${toDelete.size} ${if (toDelete.size == 1) "game" else "games"}")
                            }
                        }
                        StoredFolderKind.DEVICE_ROMS -> {
                            withContext(Dispatchers.IO) {
                                items.mapNotNull { it.deviceProfile }.forEach { profile ->
                                    deleteDeviceRomFiles(context, profile)
                                }
                                items.mapNotNull { it.file }.forEach { f ->
                                    f.deleteRecursively()
                                }
                            }
                            refreshNonce++
                            onShowMessage("Deleted all device ROMs")
                        }
                        StoredFolderKind.SOUND_BANKS -> {
                            var deletedCount = 0
                            items.mapNotNull { it.file }.forEach { f ->
                                if (onDeleteSoundBank(f.name)) deletedCount++
                            }
                            refreshNonce++
                            onShowMessage("Deleted $deletedCount sound ${if (deletedCount == 1) "bank" else "banks"}")
                        }
                    }
                }
            },
            onClose = { activeFolder = null },
            modifier = modifier
        )
        return
    }

    val isWideStorage = com.example.ui.theme.isHorizontalOrTabletLayout()
    ProgressiveBlurScrollContainer(
        listState = listState,
        progressiveBlurEnabled = progressiveBlurEnabled,
        modifier = modifier
            .fillMaxSize()
            .then(if (liquid) Modifier else Modifier.background(MaterialTheme.colorScheme.background))
            .testTag("screen_storage_management"),
        header = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AdaptiveCircleIconButton(
                    onClick = onBack,
                    buttonTestTag = "btn_storage_back"
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = "Storage management",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    ) { topContentPadding ->
        val savedRomsContent: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StorageSectionHeader(
                    icon = Icons.Outlined.Inventory2,
                    title = "Saved ROMs"
                )
                StorageActionRow(
                    icon = Icons.Outlined.Folder,
                    title = "Game ROMs",
                    subtitle = formatStorageBytes(snapshot?.gameRomBytes ?: 0L),
                    onClick = { activeFolder = StoredFolderKind.GAME_ROMS },
                    testTag = "storage_row_game_roms"
                )
                StorageActionRow(
                    icon = Icons.Outlined.Folder,
                    title = "Device ROMs",
                    subtitle = formatStorageBytes(snapshot?.deviceRomBytes ?: 0L),
                    onClick = { activeFolder = StoredFolderKind.DEVICE_ROMS },
                    testTag = "storage_row_device_roms"
                )
                StorageActionRow(
                    icon = Icons.Outlined.Folder,
                    title = "Sound banks",
                    subtitle = formatStorageBytes(snapshot?.soundBankBytes ?: 0L),
                    onClick = { activeFolder = StoredFolderKind.SOUND_BANKS },
                    testTag = "storage_row_sound_banks"
                )
            }
        }

        val cachesContent: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StorageSectionHeader(
                    icon = Icons.Outlined.Sync,
                    title = "Caches"
                )
                val clearAction: (String, String) -> Unit = { id, label ->
                    scope.launch {
                        val freed = withContext(Dispatchers.IO) { clearCacheCategory(context, id, games) }
                        refreshNonce++
                        onShowMessage(
                            if (freed > 0L) "Cleared $label (${formatStorageBytes(freed)})"
                            else "$label is already empty"
                        )
                    }
                }

                StorageCacheCard(
                    icon = Icons.Outlined.CloudQueue,
                    iconTint = Color(0xFFF97316),
                    title = "Network cache",
                    description = "Store and HTTP responses cached to speed up loading",
                    bytes = snapshot?.networkCacheBytes ?: 0L,
                    onClear = { clearAction("network", "Network cache") },
                    testTag = "cache_clear_network"
                )
                StorageCacheCard(
                    icon = Icons.Outlined.SystemUpdateAlt,
                    iconTint = Color(0xFFEF4444),
                    title = "Update downloads",
                    description = "Downloaded app update APK packages waiting to install",
                    bytes = snapshot?.updateCacheBytes ?: 0L,
                    onClear = { clearAction("updates", "Update downloads") },
                    testTag = "cache_clear_updates"
                )
                StorageCacheCard(
                    icon = Icons.Outlined.HourglassEmpty,
                    iconTint = Color(0xFF93A3B8),
                    title = "Temporary files",
                    description = "Audio playback cache and incomplete firmware files",
                    bytes = snapshot?.tempBytes ?: 0L,
                    onClear = { clearAction("temp", "Temporary files") },
                    testTag = "cache_clear_temp"
                )
                val totalCacheBytes = (snapshot?.networkCacheBytes ?: 0L) +
                    (snapshot?.updateCacheBytes ?: 0L) +
                    (snapshot?.tempBytes ?: 0L)
                StorageCacheCard(
                    icon = Icons.Rounded.DeleteSweep,
                    iconTint = CacheClearRose,
                    title = "Clear all caches",
                    description = "Every cache listed above",
                    bytes = totalCacheBytes,
                    onClear = {
                        scope.launch {
                            val freed = withContext(Dispatchers.IO) {
                                clearCacheCategory(context, "network", games) +
                                    clearCacheCategory(context, "updates", games) +
                                    clearCacheCategory(context, "temp", games)
                            }
                            refreshNonce++
                            onShowMessage(
                                if (freed > 0L) "Cleared all caches (${formatStorageBytes(freed)})"
                                else "Caches are already empty"
                            )
                        }
                    },
                    testTag = "cache_clear_all"
                )
            }
        }

        val summaryCardContent: @Composable () -> Unit = {
            val data = snapshot
            AdaptiveAppCard(
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(if (isWideStorage) 14.dp else 20.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.14f else 0.10f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = if (isWideStorage) 12.dp else 18.dp, horizontal = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (data != null) formatStorageBytes(data.totalUsedBytes) else "Calculating…",
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.5).sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (data != null) "${formatStorageBytes(data.deviceFreeBytes)} free" else "Checking disk space…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        val trackColor = if (isDark) Color(0xFF23222A) else Color(0xFFE6E8EF)
                        VerticalStorageBar(
                            categories = data?.categories.orEmpty(),
                            totalBytes = data?.totalUsedBytes ?: 0L,
                            fillFraction = fillProgress.value,
                            trackColor = trackColor,
                            modifier = Modifier
                                .width(56.dp)
                                .height(if (isWideStorage) 200.dp else 300.dp)
                        )

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            val categories = data?.categories ?: placeholderCategories()
                            categories.forEach { cat ->
                                val isEmpty = cat.bytes <= 0L
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isEmpty) cat.color.copy(alpha = 0.35f) else cat.color
                                            )
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = cat.label,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface.copy(
                                                alpha = if (isEmpty) 0.42f else 1f
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = formatStorageBytes(cat.bytes),
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                                alpha = if (isEmpty) 0.45f else 0.90f
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            if (isWideStorage) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                        .widthIn(max = 1040.dp)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    // Left pane: storage details & animated vertical bar (pinned while right list scrolls)
                    Column(
                        modifier = Modifier
                            .weight(0.92f)
                            .verticalScroll(rememberScrollState())
                            .padding(top = topContentPadding + 8.dp, bottom = 28.dp)
                    ) {
                        summaryCardContent()
                    }

                    // Right pane: Saved ROMs and Caches action buttons
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1.08f),
                        contentPadding = PaddingValues(
                            top = topContentPadding + 8.dp,
                            bottom = 36.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        item(key = "saved_roms_section") {
                            savedRomsContent()
                        }
                        item(key = "cache_section") {
                            cachesContent()
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                        .widthIn(max = 620.dp)
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = topContentPadding + 8.dp,
                        bottom = 36.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item(key = "storage_summary_card") {
                        summaryCardContent()
                    }
                    item(key = "saved_roms_section") {
                        savedRomsContent()
                    }
                    item(key = "cache_section") {
                        cachesContent()
                    }
                }
            }
        }
    }
}

/**
 * Full-page viewer for Game ROMs, Device ROMs, and Sound banks matching reference Pic 1:
 * - Header with title + count/size subtitle + Sort, Delete All (red-tinted), and Search orbs
 * - Item cards with leading icon, metadata lines, and trailing Delete icon button (no 3 dots)
 * - Confirmation dialog on EVERY delete action (individual and Delete all)
 * - Floating bottom Close pill
 */
@Composable
private fun StorageFolderFullPage(
    kind: StoredFolderKind,
    entries: List<StorageListEntry>,
    progressiveBlurEnabled: Boolean,
    isBetaDeviceToolsEnabled: Boolean = false,
    importingProfileId: String? = null,
    onImportToDevice: (SymbianDeviceProfile) -> Unit = {},
    onLaunchDevice: ((SymbianDeviceProfile) -> Unit)? = null,
    onDeleteSingle: (StorageListEntry) -> Unit,
    onDeleteAll: (List<StorageListEntry>) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val listState = rememberLazyListState()
    var sortMode by remember { mutableStateOf(FolderSortMode.NAME_ASC) }
    var sortExpanded by remember { mutableStateOf(false) }
    var searchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var confirmAction by remember { mutableStateOf<DeleteConfirmAction?>(null) }

    val sortedAndFiltered = remember(entries, sortMode, searchQuery) {
        val base = if (searchQuery.isBlank()) entries else {
            val q = searchQuery.trim()
            entries.filter {
                it.title.contains(q, ignoreCase = true) ||
                    it.subtitle.contains(q, ignoreCase = true)
            }
        }
        when (sortMode) {
            FolderSortMode.NAME_ASC -> base.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            FolderSortMode.SIZE_DESC -> base.sortedWith(
                compareByDescending<StorageListEntry> { it.sizeBytes }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            )
            FolderSortMode.SIZE_ASC -> base.sortedWith(
                compareBy<StorageListEntry> { it.sizeBytes }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            )
        }
    }

    val totalBytes = remember(entries) { entries.sumOf { it.sizeBytes } }
    val countLabel = if (entries.size == 1) "1 ${kind.singularUnit}" else "${entries.size} ${kind.pluralUnit}"

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("screen_storage_folder_${kind.name.lowercase()}")
    ) {
        ProgressiveBlurScrollContainer(
            listState = listState,
            progressiveBlurEnabled = progressiveBlurEnabled,
            modifier = Modifier.fillMaxSize(),
            header = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = kind.title,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.3).sp
                                ),
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$countLabel · ${formatStorageBytes(totalBytes)}",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }

                        // Sort button with menu matching Pic 1
                        Box {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.16f else 0.12f),
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .clickable { sortExpanded = true }
                                    .testTag("btn_folder_sort")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Sort,
                                        contentDescription = "Sort",
                                        tint = if (isDark) Color(0xFFD6D1EE) else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = sortExpanded,
                                onDismissRequest = { sortExpanded = false },
                                shape = RoundedCornerShape(22.dp),
                                containerColor = if (isDark) Color(0xFF1A1922) else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.25f else 0.45f)
                                )
                            ) {
                                FolderSortMode.entries.forEach { mode ->
                                    val selected = sortMode == mode
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = mode.label,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        trailingIcon = if (selected) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        } else null,
                                        modifier = Modifier
                                            .padding(horizontal = 6.dp, vertical = 1.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(
                                                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
                                                else Color.Transparent
                                            ),
                                        onClick = {
                                            sortMode = mode
                                            sortExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        // Delete all button (red-tinted orb matching Pic 1)
                        val canDeleteAll = entries.isNotEmpty()
                        Surface(
                            shape = CircleShape,
                            color = if (canDeleteAll) {
                                Color(0xFFEF4444).copy(alpha = if (isDark) 0.16f else 0.12f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable(enabled = canDeleteAll) {
                                    confirmAction = DeleteConfirmAction.DeleteAll(kind, entries)
                                }
                                .testTag("btn_folder_delete_all")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteSweep,
                                    contentDescription = "Delete all",
                                    tint = if (canDeleteAll) CacheClearRose else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }

                        // Search toggle button
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (isDark) 0.85f else 1f),
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable {
                                    searchExpanded = !searchExpanded
                                    if (!searchExpanded) searchQuery = ""
                                }
                                .testTag("btn_folder_search")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                                    contentDescription = "Search",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = searchExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search ${kind.title.lowercase(Locale.US)}…") },
                            singleLine = true,
                            leadingIcon = {
                                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                            },
                            trailingIcon = if (searchQuery.isNotEmpty()) {
                                {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Clear")
                                    }
                                }
                            } else null,
                            shape = RoundedCornerShape(18.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        ) { topContentPadding ->
            val isWideFolder = com.example.ui.theme.isHorizontalOrTabletLayout()
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                        .widthIn(max = if (isWideFolder) 980.dp else 640.dp),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = topContentPadding + 8.dp,
                        bottom = 112.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (sortedAndFiltered.isEmpty()) {
                        item(key = "empty_folder") {
                            AdaptiveAppCard(
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 30.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Folder,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(34.dp)
                                    )
                                    Text(
                                        text = if (searchQuery.isNotBlank()) "No matching items" else "Nothing stored here",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    } else if (isWideFolder && sortedAndFiltered.size > 1) {
                        val rows = sortedAndFiltered.chunked(2)
                        items(rows, key = { row -> "folder_row_${row.first().id}" }) { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                row.forEach { entry ->
                                    val deviceProfile = entry.deviceProfile
                                    val enableBetaDeviceActions = isBetaDeviceToolsEnabled && deviceProfile != null
                                    Box(modifier = Modifier.weight(1f)) {
                                        StorageFolderEntryCard(
                                            entry = entry,
                                            isDark = isDark,
                                            showBetaDeviceActions = enableBetaDeviceActions,
                                            isImporting = enableBetaDeviceActions && importingProfileId == deviceProfile.id,
                                            onOpenDevice = if (enableBetaDeviceActions && onLaunchDevice != null) {
                                                { onLaunchDevice(deviceProfile) }
                                            } else null,
                                            onImportClick = if (enableBetaDeviceActions) {
                                                { onImportToDevice(deviceProfile) }
                                            } else null,
                                            onDeleteClick = { confirmAction = DeleteConfirmAction.SingleItem(entry) }
                                        )
                                    }
                                }
                                if (row.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    } else {
                        items(sortedAndFiltered, key = { it.id }) { entry ->
                            val deviceProfile = entry.deviceProfile
                            val enableBetaDeviceActions = isBetaDeviceToolsEnabled && deviceProfile != null
                            StorageFolderEntryCard(
                                entry = entry,
                                isDark = isDark,
                                showBetaDeviceActions = enableBetaDeviceActions,
                                isImporting = enableBetaDeviceActions && importingProfileId == deviceProfile.id,
                                onOpenDevice = if (enableBetaDeviceActions && onLaunchDevice != null) {
                                    { onLaunchDevice(deviceProfile) }
                                } else null,
                                onImportClick = if (enableBetaDeviceActions) {
                                    { onImportToDevice(deviceProfile) }
                                } else null,
                                onDeleteClick = { confirmAction = DeleteConfirmAction.SingleItem(entry) }
                            )
                        }
                    }
                }
            }
        }

        // Floating bottom Close pill matching Pic 1
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.45f to MaterialTheme.colorScheme.background.copy(alpha = 0.65f),
                        1f to MaterialTheme.colorScheme.background.copy(alpha = 0.96f)
                    )
                )
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = CircleShape,
                color = if (isDark) Color(0xFF0E0E14).copy(alpha = 0.94f) else Color.White.copy(alpha = 0.94f),
                border = BorderStroke(
                    1.dp,
                    if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f)
                ),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .height(54.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClose)
                    .testTag("btn_folder_close")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "Close",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }

    // Mandatory confirmation dialog for every delete action in Game ROMs / Device ROMs / Sound banks
    confirmAction?.let { action ->
        when (action) {
            is DeleteConfirmAction.SingleItem -> {
                val entry = action.entry
                AlertDialog(
                    onDismissRequest = { confirmAction = null },
                    shape = RoundedCornerShape(26.dp),
                    title = { Text("Delete ${entry.title}?") },
                    text = {
                        Text(
                            when {
                                entry.game != null ->
                                    "This will uninstall ${entry.title} and free ${formatStorageBytes(entry.sizeBytes)}."
                                entry.deviceProfile != null ->
                                    "This will remove the ${entry.title} firmware ROM (${formatStorageBytes(entry.sizeBytes)}). You can re-download it from the Store anytime."
                                else ->
                                    "This will delete ${entry.title} (${formatStorageBytes(entry.sizeBytes)}). Games using it will fall back to the Default MIDI bank."
                            }
                        )
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmAction = null }) { Text("Cancel") }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                confirmAction = null
                                onDeleteSingle(entry)
                            }
                        ) {
                            Text("Delete", color = CacheClearRose)
                        }
                    }
                )
            }
            is DeleteConfirmAction.DeleteAll -> {
                AlertDialog(
                    onDismissRequest = { confirmAction = null },
                    shape = RoundedCornerShape(26.dp),
                    title = { Text("Delete all ${action.kind.title}?") },
                    text = {
                        val total = formatStorageBytes(action.items.sumOf { it.sizeBytes })
                        Text(
                            "This will permanently delete all ${action.items.size} items ($total). This action cannot be undone."
                        )
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmAction = null }) { Text("Cancel") }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                confirmAction = null
                                onDeleteAll(action.items)
                            }
                        ) {
                            Text("Delete all", color = CacheClearRose)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun StorageFolderEntryCard(
    entry: StorageListEntry,
    isDark: Boolean,
    showBetaDeviceActions: Boolean = false,
    isImporting: Boolean = false,
    onOpenDevice: (() -> Unit)? = null,
    onImportClick: (() -> Unit)? = null,
    onDeleteClick: () -> Unit
) {
    val iconBitmap = remember(entry.iconPath) {
        entry.iconPath?.let { path ->
            val f = File(path)
            if (f.exists()) runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull() else null
        }
    }

    AdaptiveAppCard(
        shape = RoundedCornerShape(22.dp),
        containerColor = if (isDark) Color(0xFF111017) else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (showBetaDeviceActions && onOpenDevice != null) {
                    Modifier
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(onClick = onOpenDevice)
                } else {
                    Modifier
                }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.14f else 0.11f)),
                contentAlignment = Alignment.Center
            ) {
                if (iconBitmap != null) {
                    Image(
                        bitmap = iconBitmap,
                        contentDescription = entry.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = entry.fallbackIcon,
                        contentDescription = null,
                        tint = if (isDark) Color(0xFFD6D1EE) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.detailLine,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showBetaDeviceActions && onImportClick != null) {
                    IconButton(
                        onClick = onImportClick,
                        enabled = !isImporting,
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("btn_import_device_${entry.id}")
                    ) {
                        if (isImporting) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.UploadFile,
                                contentDescription = "Import file to ${entry.title}",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                if (showBetaDeviceActions && onOpenDevice != null) {
                    IconButton(
                        onClick = onOpenDevice,
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("btn_launch_device_${entry.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Launch ${entry.title}",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onDeleteClick,
                    modifier = Modifier
                        .size(38.dp)
                        .testTag("btn_delete_${entry.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete ${entry.title}",
                        tint = CacheClearRose,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }
    }
}

/**
 * Cache card matching attached reference Pic 2:
 * Icon + title + description + centered outlined pill `Clear (size)` button (no confirmation).
 */
@Composable
private fun StorageCacheCard(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    description: String,
    bytes: Long,
    onClear: () -> Unit,
    testTag: String
) {
    val isDark = LocalIsDarkTheme.current
    val enabled = bytes > 0L
    val borderColor = if (enabled) {
        CacheClearRose.copy(alpha = if (isDark) 0.50f else 0.65f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
    }
    val containerColor = if (enabled) {
        CacheClearRose.copy(alpha = if (isDark) 0.12f else 0.10f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = if (isDark) 0.55f else 0.70f)
    }
    val textColor = if (enabled) {
        CacheClearRose
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.50f)
    }

    AdaptiveAppCard(
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(22.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = containerColor,
                    border = BorderStroke(1.dp, borderColor),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(enabled = enabled, onClick = onClear)
                        .testTag(testTag)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = null,
                            tint = textColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Clear (${formatStorageBytes(bytes)})",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = textColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VerticalStorageBar(
    categories: List<StorageCategory>,
    totalBytes: Long,
    fillFraction: Float,
    trackColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val radius = size.width / 2f
        val cornerRadius = CornerRadius(radius, radius)
        drawRoundRect(
            color = trackColor,
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = cornerRadius
        )

        val nonZero = categories.filter { it.bytes > 0L }
        if (totalBytes <= 0L || nonZero.isEmpty() || fillFraction <= 0f) return@Canvas

        val capsulePath = Path().apply {
            addRoundRect(
                RoundRect(
                    left = 0f,
                    top = 0f,
                    right = size.width,
                    bottom = size.height,
                    cornerRadius = cornerRadius
                )
            )
        }

        val animatedTotalHeight = size.height * fillFraction.coerceIn(0f, 1f)
        val orderedBottomToTop = nonZero.asReversed()

        clipPath(capsulePath) {
            var cursorBottomY = size.height
            orderedBottomToTop.forEachIndexed { idx, cat ->
                val rawH = (cat.bytes.toFloat() / totalBytes.toFloat()) * animatedTotalHeight
                val segH = if (idx == orderedBottomToTop.lastIndex) {
                    (cursorBottomY - (size.height - animatedTotalHeight)).coerceAtLeast(0f)
                } else {
                    rawH.coerceAtLeast(if (animatedTotalHeight > 12f) 2f else 0f)
                }
                val topY = (cursorBottomY - segH).coerceAtLeast(size.height - animatedTotalHeight)
                if (cursorBottomY > topY) {
                    drawRect(
                        color = cat.color,
                        topLeft = Offset(0f, topY),
                        size = Size(size.width, cursorBottomY - topY)
                    )
                }
                cursorBottomY = topY
            }
        }
    }
}

@Composable
private fun StorageSectionHeader(
    icon: ImageVector,
    title: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(19.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun StorageActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    val isDark = LocalIsDarkTheme.current
    AdaptiveAppCard(
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isDark) Color(0xFFD6D1EE) else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private fun placeholderCategories(): List<StorageCategory> = listOf(
    StorageCategory("game_roms", "Game ROMs", Color(0xFF3B82F6), 0L),
    StorageCategory("device_roms", "Device ROMs", Color(0xFF4ADE80), 0L),
    StorageCategory("sound_banks", "Sound banks", Color(0xFFFACC15), 0L),
    StorageCategory("game_data", "App data & saves", Color(0xFF6366F1), 0L),
    StorageCategory("network_cache", "Network cache", Color(0xFFF97316), 0L),
    StorageCategory("update_cache", "Update downloads", Color(0xFFB91C1C), 0L),
    StorageCategory("temp", "Temporary files", Color(0xFF64748B), 0L)
)

internal fun measureKafeMeStorage(context: Context, games: List<J2meGame>): StorageSnapshot {
    val files = context.filesDir
    val cache = context.cacheDir
    val ekaRoot = SymbianDeviceManager.getRootDir(context)
    val ekaStorageDir = resolveEka2l1StorageDir(ekaRoot)

    // Game ROMs: strictly measure installed games present in Room DB so empty library == 0 byte.
    val convertedRoot = File(files, "j2me/converted")
    val jarsDir = File(files, "jars")
    val symbianStagingDir = File(files, "symbian_staging")

    val trackedGamePaths = HashSet<String>()
    val trackedConvertedDirs = HashSet<String>()
    var gameRomsTotal = 0L

    games.forEach { game ->
        if (game.isSymbian) {
            game.symbianPackagePath?.let { path ->
                val f = File(path)
                if (f.exists() && f.isFile) {
                    trackedGamePaths.add(f.absolutePath)
                    gameRomsTotal += f.length()
                }
            }
        } else {
            game.jarLocalPath?.let { path ->
                val f = File(path)
                if (f.exists() && f.isFile) {
                    trackedGamePaths.add(f.absolutePath)
                    gameRomsTotal += f.length()
                }
            }
            val convDir = File(convertedRoot, "game_${game.id}")
            if (convDir.exists()) {
                trackedConvertedDirs.add(convDir.absolutePath)
                gameRomsTotal += directorySize(convDir)
            }
        }
    }

    // Any leftover files in jars/, j2me/converted/, or symbian_staging/ not owned by an installed
    // game are orphaned temp files (counted & clearable under Temporary files).
    val orphanedJarBytes = jarsDir.listFiles()
        ?.filter { it.isFile && it.absolutePath !in trackedGamePaths }
        ?.sumOf { it.length() } ?: 0L
    val orphanedConvertedBytes = convertedRoot.listFiles()
        ?.filter { it.absolutePath !in trackedConvertedDirs }
        ?.sumOf { directorySize(it) } ?: 0L
    val orphanedStagingBytes = symbianStagingDir.listFiles()
        ?.filter { it.absolutePath !in trackedGamePaths }
        ?.sumOf { directorySize(it) } ?: 0L

    // Device ROMs: EKA2L1 defaults `conf.storage` to "data" (config.h:140), so installed ROMs live
    // under eka2l1/data/drives/z/ and eka2l1/data/roms/ (also check legacy root paths just in case).
    val fwCacheDir = File(ekaRoot, "firmware_cache")
    val fwPartBytes = tempPartFilesSize(fwCacheDir)
    val fwCompleteCacheBytes = (directorySize(fwCacheDir) - fwPartBytes).coerceAtLeast(0L)

    val romDirs = buildSet {
        add(File(ekaStorageDir, "drives/z").absolutePath)
        add(File(ekaStorageDir, "roms").absolutePath)
        add(File(ekaRoot, "drives/z").absolutePath)
        add(File(ekaRoot, "roms").absolutePath)
    }.map(::File)
    val deviceRomsTotal = romDirs.sumOf { directorySize(it) } + fwCompleteCacheBytes

    val soundBanks = directorySize(File(files, "j2me/soundbanks"))

    // App data & saves: exclude ekaStorageDir/drives/z and ekaStorageDir/roms to avoid double counting.
    val romAbsPaths = romDirs.map { it.absolutePath }.toSet()
    val ekaNonRomDataBytes = ekaStorageDir.listFiles()?.sumOf { child ->
        when {
            child.absolutePath in romAbsPaths -> 0L
            child.name.equals("roms", ignoreCase = true) -> 0L
            child.name.equals("drives", ignoreCase = true) -> {
                child.listFiles()
                    ?.filterNot { it.name.equals("z", ignoreCase = true) }
                    ?.sumOf { directorySize(it) } ?: 0L
            }
            else -> directorySize(child)
        }
    } ?: 0L

    val dbDir = context.getDatabasePath("kafeme_j2me_vault.db").parentFile
    val appData = directorySize(File(files, "j2me/data")) +
        directorySize(File(files, "j2me/fs")) +
        directorySize(File(files, "j2me/configs")) +
        directorySize(File(files, "saves")) +
        directorySize(File(files, "icons")) +
        ekaNonRomDataBytes +
        directorySize(dbDir)

    val updatesDir = File(cache, "updates")
    val audioCacheDir = File(cache, "_audio_cache")
    val updateCache = directorySize(updatesDir)
    val tempFiles = directorySize(audioCacheDir) +
        directorySize(context.externalCacheDir) +
        fwPartBytes +
        orphanedJarBytes +
        orphanedConvertedBytes +
        orphanedStagingBytes

    val networkCache = cache
        .listFiles()
        ?.filterNot { it.name == "updates" || it.name == "_audio_cache" }
        ?.sumOf { directorySize(it) } ?: 0L

    val codeCache = directorySize(context.codeCacheDir)
    val totalNetwork = networkCache + codeCache

    val categories = listOf(
        StorageCategory("game_roms", "Game ROMs", Color(0xFF3B82F6), gameRomsTotal),
        StorageCategory("device_roms", "Device ROMs", Color(0xFF4ADE80), deviceRomsTotal),
        StorageCategory("sound_banks", "Sound banks", Color(0xFFFACC15), soundBanks),
        StorageCategory("game_data", "App data & saves", Color(0xFF6366F1), appData),
        StorageCategory("network_cache", "Network cache", Color(0xFFF97316), totalNetwork),
        StorageCategory("update_cache", "Update downloads", Color(0xFFB91C1C), updateCache),
        StorageCategory("temp", "Temporary files", Color(0xFF64748B), tempFiles)
    )
    val totalUsed = categories.sumOf { it.bytes }
    val freeBytes = runCatching { StatFs(files.absolutePath).availableBytes }.getOrDefault(0L)

    return StorageSnapshot(
        categories = categories,
        totalUsedBytes = totalUsed,
        deviceFreeBytes = freeBytes,
        gameRomBytes = gameRomsTotal,
        deviceRomBytes = deviceRomsTotal,
        soundBankBytes = soundBanks,
        networkCacheBytes = totalNetwork,
        updateCacheBytes = updateCache,
        tempBytes = tempFiles
    )
}

private fun resolveEka2l1StorageDir(ekaRoot: File): File {
    val configFile = File(ekaRoot, "config.yml")
    if (configFile.exists()) {
        val rawStorage = runCatching {
            configFile.useLines { lines ->
                lines.firstOrNull { it.trimStart().startsWith("storage:") }
                    ?.substringAfter(':')
                    ?.trim()
                    ?.trim('"', '\'')
            }
        }.getOrNull()
        if (!rawStorage.isNullOrBlank()) {
            val f = File(rawStorage)
            val resolved = if (f.isAbsolute) f else File(ekaRoot, rawStorage)
            if (resolved.exists()) return resolved
        }
    }
    return File(ekaRoot, "data")
}

private fun loadFolderEntries(
    context: Context,
    kind: StoredFolderKind,
    games: List<J2meGame>
): List<StorageListEntry> = when (kind) {
    StoredFolderKind.GAME_ROMS -> {
        val convertedRoot = File(context.filesDir, "j2me/converted")
        games.map { game ->
            val size = if (game.isSymbian) {
                game.symbianPackagePath?.let { File(it).takeIf(File::exists)?.length() } ?: 0L
            } else {
                val jarBytes = game.jarLocalPath?.let { File(it).takeIf(File::exists)?.length() } ?: 0L
                val convBytes = directorySize(File(convertedRoot, "game_${game.id}"))
                jarBytes + convBytes
            }
            val platformLabel = if (game.isSymbian) "Symbian S60v3" else "J2ME"
            StorageListEntry(
                id = "game_${game.id}",
                title = game.title,
                subtitle = "$platformLabel • ${game.vendor.ifBlank { "Unknown" }}",
                detailLine = "${game.resolution.label} • ${formatStorageBytes(size)}",
                sizeBytes = size,
                iconPath = game.iconLocalPath,
                fallbackIcon = Icons.Rounded.SportsEsports,
                game = game
            )
        }
    }
    StoredFolderKind.DEVICE_ROMS -> {
        val root = SymbianDeviceManager.getRootDir(context)
        val storageDir = resolveEka2l1StorageDir(root)
        val searchRoots = buildSet {
            add(File(storageDir, "roms").absolutePath)
            add(File(storageDir, "drives/z").absolutePath)
            add(File(root, "roms").absolutePath)
            add(File(root, "drives/z").absolutePath)
        }.map(::File)
        val matchedPaths = HashSet<String>()
        val results = ArrayList<StorageListEntry>()

        SymbianDeviceProfile.entries.forEach { profile ->
            val size = measureDeviceRomSize(root, profile, matchedPaths)
            val installed = SymbianDeviceManager.isDeviceInstalled(context, profile) || size > 0L
            if (!installed) return@forEach
            // Explicit user-requested icons: landscape phone icon for N95, portrait phone icon for E71
            val deviceIcon = if (profile == SymbianDeviceProfile.N95) {
                Icons.Rounded.StayCurrentLandscape
            } else {
                Icons.Rounded.StayCurrentPortrait
            }
            results.add(
                StorageListEntry(
                    id = "device_${profile.id}",
                    title = profile.shortName,
                    subtitle = "${profile.firmwarePrefix} • Symbian S60v3 firmware ROM",
                    detailLine = formatStorageBytes(if (size > 0L) size else profile.totalBytes),
                    sizeBytes = size,
                    fallbackIcon = deviceIcon,
                    deviceProfile = profile
                )
            )
        }

        // Fallback: surface any unmatched ROM files/folders contributing to Device ROMs total so the
        // folder view never appears empty when Device ROMs reports storage used.
        val seenExtra = HashSet<String>()
        searchRoots.forEach { dir ->
            dir.listFiles()
                ?.filter { it.absolutePath !in matchedPaths && seenExtra.add(it.absolutePath) }
                ?.forEach { f ->
                    val sz = directorySize(f)
                    if (sz > 0L) {
                        results.add(
                            StorageListEntry(
                                id = "device_extra_${f.absolutePath.hashCode()}",
                                title = f.name,
                                subtitle = "Symbian S60v3 firmware ROM",
                                detailLine = formatStorageBytes(sz),
                                sizeBytes = sz,
                                fallbackIcon = Icons.Rounded.StayCurrentPortrait,
                                file = f
                            )
                        )
                    }
                }
        }
        val fwCacheDir = File(root, "firmware_cache")
        fwCacheDir.listFiles()
            ?.filter {
                it.isFile &&
                    !it.name.endsWith(".part") &&
                    !it.name.endsWith(".tmp") &&
                    it.absolutePath !in matchedPaths &&
                    seenExtra.add(it.absolutePath)
            }
            ?.forEach { f ->
                val sz = f.length()
                if (sz > 0L) {
                    results.add(
                        StorageListEntry(
                            id = "device_extra_${f.absolutePath.hashCode()}",
                            title = f.name,
                            subtitle = "Cached Symbian firmware file",
                            detailLine = formatStorageBytes(sz),
                            sizeBytes = sz,
                            fallbackIcon = Icons.Rounded.StayCurrentPortrait,
                            file = f
                        )
                    )
                }
            }
        results
    }
    StoredFolderKind.SOUND_BANKS -> {
        File(context.filesDir, "j2me/soundbanks")
            .listFiles { f -> f.isFile && !f.name.startsWith(".") }
            ?.map { f ->
                val fmt = if (f.name.endsWith(".sf2", ignoreCase = true)) "SoundFont (SF2)" else "DLS sound bank"
                StorageListEntry(
                    id = "sb_${f.name}",
                    title = f.name,
                    subtitle = fmt,
                    detailLine = formatStorageBytes(f.length()),
                    sizeBytes = f.length(),
                    fallbackIcon = Icons.Rounded.AudioFile,
                    file = f
                )
            }
            .orEmpty()
    }
}

private fun measureDeviceRomSize(
    root: File,
    profile: SymbianDeviceProfile,
    matchedPathsOut: MutableSet<String>? = null
): Long {
    var total = 0L
    val storageDir = resolveEka2l1StorageDir(root)
    val cacheDir = if (profile == SymbianDeviceProfile.E71) {
        File(root, "firmware_cache/e71")
    } else {
        File(root, "firmware_cache")
    }
    if (profile == SymbianDeviceProfile.E71) {
        cacheDir.listFiles()
            ?.filter { !it.name.endsWith(".part") && !it.name.endsWith(".tmp") }
            ?.forEach { f ->
                val sz = directorySize(f) - tempPartFilesSize(f)
                if (sz > 0L) {
                    matchedPathsOut?.add(f.absolutePath)
                    total += sz
                }
            }
    } else {
        cacheDir.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".tmp") }
            ?.forEach { f ->
                matchedPathsOut?.add(f.absolutePath)
                total += f.length()
            }
    }
    val matchesProfile: (File) -> Boolean = { f -> profile.matchesFirmwareCode(f.name) }
    val searchRoots = buildSet {
        add(File(storageDir, "roms").absolutePath)
        add(File(storageDir, "drives/z").absolutePath)
        add(File(root, "roms").absolutePath)
        add(File(root, "drives/z").absolutePath)
    }.map(::File)
    searchRoots.forEach { dir ->
        dir.listFiles()?.filter(matchesProfile)?.forEach { f ->
            matchedPathsOut?.add(f.absolutePath)
            total += directorySize(f)
        }
    }
    return total.coerceAtLeast(0L)
}

private fun deleteDeviceRomFiles(context: Context, profile: SymbianDeviceProfile) {
    val root = SymbianDeviceManager.getRootDir(context)
    val storageDir = resolveEka2l1StorageDir(root)
    File(root, profile.markerFileName).delete()
    if (profile == SymbianDeviceProfile.E71) {
        File(root, "firmware_cache/e71").deleteRecursively()
    } else {
        File(root, "firmware_cache").listFiles()?.filter { it.isFile }?.forEach { it.delete() }
    }
    val matchesProfile: (File) -> Boolean = { f -> profile.matchesFirmwareCode(f.name) }
    val searchRoots = buildSet {
        add(File(storageDir, "roms").absolutePath)
        add(File(storageDir, "drives/z").absolutePath)
        add(File(root, "roms").absolutePath)
        add(File(root, "drives/z").absolutePath)
    }.map(::File)
    searchRoots.forEach { dir ->
        dir.listFiles()?.filter(matchesProfile)?.forEach { it.deleteRecursively() }
    }
}

private fun clearCacheCategory(context: Context, id: String, games: List<J2meGame> = emptyList()): Long {
    var freed = 0L
    when (id) {
        "network" -> {
            context.cacheDir.listFiles()
                ?.filterNot { it.name == "updates" || it.name == "_audio_cache" }
                ?.forEach { f ->
                    freed += directorySize(f)
                    f.deleteRecursively()
                }
            context.codeCacheDir?.listFiles()?.forEach { f ->
                freed += directorySize(f)
                f.deleteRecursively()
            }
        }
        "updates" -> {
            val dir = File(context.cacheDir, "updates")
            freed += directorySize(dir)
            dir.deleteRecursively()
        }
        "temp" -> {
            val audio = File(context.cacheDir, "_audio_cache")
            freed += directorySize(audio)
            audio.deleteRecursively()
            context.externalCacheDir?.listFiles()?.forEach { f ->
                freed += directorySize(f)
                f.deleteRecursively()
            }
            collectFilesRecursive(File(context.filesDir, "eka2l1/firmware_cache"))
                .filter { it.name.endsWith(".part") || it.name.endsWith(".tmp") }
                .forEach { f ->
                    val len = f.length()
                    if (f.delete()) freed += len
                }
            // Clear orphaned files left behind from previously deleted games
            val files = context.filesDir
            val convertedRoot = File(files, "j2me/converted")
            val trackedPaths = HashSet<String>()
            val trackedConv = HashSet<String>()
            games.forEach { g ->
                g.jarLocalPath?.let { trackedPaths.add(File(it).absolutePath) }
                g.symbianPackagePath?.let { trackedPaths.add(File(it).absolutePath) }
                if (!g.isSymbian) trackedConv.add(File(convertedRoot, "game_${g.id}").absolutePath)
            }
            File(files, "jars").listFiles()
                ?.filter { it.isFile && it.absolutePath !in trackedPaths }
                ?.forEach { f ->
                    val len = f.length()
                    if (f.delete()) freed += len
                }
            convertedRoot.listFiles()
                ?.filter { it.absolutePath !in trackedConv }
                ?.forEach { f ->
                    val sz = directorySize(f)
                    if (f.deleteRecursively()) freed += sz
                }
            File(files, "symbian_staging").listFiles()
                ?.filter { it.absolutePath !in trackedPaths }
                ?.forEach { f ->
                    val sz = directorySize(f)
                    if (f.deleteRecursively()) freed += sz
                }
        }
    }
    return freed
}

private fun directorySize(file: File?): Long {
    if (file == null || !file.exists()) return 0L
    if (file.isFile) return file.length()
    var sum = 0L
    file.listFiles()?.forEach { child ->
        sum += if (child.isDirectory) directorySize(child) else child.length()
    }
    return sum
}

private fun tempPartFilesSize(dir: File?): Long {
    if (dir == null || !dir.exists()) return 0L
    return collectFilesRecursive(dir)
        .filter { it.name.endsWith(".part") || it.name.endsWith(".tmp") }
        .sumOf { it.length() }
}

private fun collectFilesRecursive(dir: File?): List<File> {
    if (dir == null || !dir.exists()) return emptyList()
    if (dir.isFile) return listOf(dir)
    val out = mutableListOf<File>()
    dir.listFiles()?.forEach { child ->
        if (child.isDirectory) out.addAll(collectFilesRecursive(child))
        else out.add(child)
    }
    return out
}

private fun formatStorageBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 byte"
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.2f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}
