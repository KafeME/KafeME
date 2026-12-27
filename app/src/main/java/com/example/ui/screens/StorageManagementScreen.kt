package com.example.ui.screens

import android.content.Context
import android.os.StatFs
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

private data class StorageCategory(
    val id: String,
    val label: String,
    val color: Color,
    val bytes: Long
)

private data class StorageSnapshot(
    val categories: List<StorageCategory>,
    val totalUsedBytes: Long,
    val deviceFreeBytes: Long,
    val j2meRomBytes: Long,
    val symbianRomBytes: Long,
    val soundBankBytes: Long,
    val networkCacheBytes: Long,
    val updateCacheBytes: Long,
    val tempBytes: Long
)

private enum class StoredFolderKind(val title: String, val warning: String?) {
    J2ME_ROMS("J2ME ROMs", "Deleting a ROM file removes the local copy used to launch that title."),
    SYMBIAN_FIRMWARE_CACHE("Symbian device ROMs", "Clears cached Symbian firmware downloads. Installed N95/E71 system drives remain intact."),
    SOUND_BANKS("Sound banks", "Deleting a sound bank resets any game using it back to the Default MIDI bank.")
}

private data class ClearCacheTarget(
    val id: String,
    val label: String,
    val bytes: Long
)

/**
 * Storage Management screen modeled after Pics 4, 5 & 6:
 * - Hero card with total KafeME usage, device free space, and tall vertical stacked pill bar
 *   animating smoothly from bottom to top.
 * - "Saved ROMs" section (NO toggles) with clickable folder rows.
 * - "Cache & temporary files" section with one-tap clear actions.
 */
@Composable
fun StorageManagementScreen(
    progressiveBlurEnabled: Boolean,
    onDeleteSoundBank: suspend (String) -> Boolean,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = LocalIsDarkTheme.current
    val liquid = isLiquidGlassStyle()
    val listState = rememberLazyListState()

    var refreshNonce by remember { mutableIntStateOf(0) }
    var snapshot by remember { mutableStateOf<StorageSnapshot?>(null) }
    var barKey by remember { mutableIntStateOf(0) }
    val fillProgress = remember { Animatable(0f) }

    var inspectFolder by remember { mutableStateOf<StoredFolderKind?>(null) }
    var folderFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    var clearTarget by remember { mutableStateOf<ClearCacheTarget?>(null) }

    LaunchedEffect(refreshNonce) {
        val measured = withContext(Dispatchers.IO) { measureKafeMeStorage(context) }
        snapshot = measured
        barKey++
    }

    // Smooth bottom-to-top fill animation matching Pics 4 → 5
    LaunchedEffect(barKey) {
        if (snapshot == null) return@LaunchedEffect
        fillProgress.snapTo(0f)
        fillProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 880, easing = FastOutSlowInEasing)
        )
    }

    LaunchedEffect(inspectFolder, refreshNonce) {
        val kind = inspectFolder ?: run {
            folderFiles = emptyList()
            return@LaunchedEffect
        }
        folderFiles = withContext(Dispatchers.IO) {
            when (kind) {
                StoredFolderKind.J2ME_ROMS -> {
                    File(context.filesDir, "jars")
                        .listFiles { f -> f.isFile }
                        ?.sortedByDescending { it.length() }
                        .orEmpty()
                }
                StoredFolderKind.SYMBIAN_FIRMWARE_CACHE -> {
                    collectFilesRecursive(File(context.filesDir, "eka2l1/firmware_cache"))
                        .sortedByDescending { it.length() }
                }
                StoredFolderKind.SOUND_BANKS -> {
                    File(context.filesDir, "j2me/soundbanks")
                        .listFiles { f -> f.isFile && !f.name.startsWith(".") }
                        ?.sortedBy { it.name.lowercase(Locale.US) }
                        .orEmpty()
                }
            }
        }
    }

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
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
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
                // Hero summary card with vertical bottom-to-top animated bar (Pics 4 & 5)
                item(key = "storage_summary_card") {
                    val data = snapshot
                    AdaptiveAppCard(
                        shape = RoundedCornerShape(28.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            // Top inner tinted total banner
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.14f else 0.10f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 18.dp, horizontal = 16.dp),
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

                            // Vertical pill bar + legend rows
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
                                        .height(320.dp)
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

                // "Saved ROMs" section (NO toggles, per user request)
                item(key = "saved_roms_header") {
                    StorageSectionHeader(
                        icon = Icons.Outlined.Inventory2,
                        title = "Saved ROMs"
                    )
                }

                item(key = "saved_roms_rows") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        StorageActionRow(
                            icon = Icons.Outlined.Folder,
                            title = "J2ME ROMs",
                            subtitle = formatStorageBytes(snapshot?.j2meRomBytes ?: 0L),
                            onClick = { inspectFolder = StoredFolderKind.J2ME_ROMS },
                            testTag = "storage_row_j2me_roms"
                        )
                        StorageActionRow(
                            icon = Icons.Outlined.Folder,
                            title = "Symbian ROMs",
                            subtitle = formatStorageBytes(snapshot?.symbianRomBytes ?: 0L),
                            onClick = { inspectFolder = StoredFolderKind.SYMBIAN_FIRMWARE_CACHE },
                            testTag = "storage_row_symbian_roms"
                        )
                        StorageActionRow(
                            icon = Icons.Outlined.Folder,
                            title = "Sound banks",
                            subtitle = formatStorageBytes(snapshot?.soundBankBytes ?: 0L),
                            onClick = { inspectFolder = StoredFolderKind.SOUND_BANKS },
                            testTag = "storage_row_sound_banks"
                        )
                    }
                }

                // Cache & temporary files section
                item(key = "cache_section_header") {
                    StorageSectionHeader(
                        icon = Icons.Outlined.CleaningServices,
                        title = "Cache & temporary files"
                    )
                }

                item(key = "cache_section_rows") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        StorageActionRow(
                            icon = Icons.Outlined.Folder,
                            title = "Network cache",
                            subtitle = formatStorageBytes(snapshot?.networkCacheBytes ?: 0L),
                            onClick = {
                                val bytes = snapshot?.networkCacheBytes ?: 0L
                                if (bytes > 0L) {
                                    clearTarget = ClearCacheTarget("network", "Network cache", bytes)
                                } else {
                                    onShowMessage("Network cache is already empty")
                                }
                            },
                            testTag = "storage_row_network_cache"
                        )
                        StorageActionRow(
                            icon = Icons.Outlined.Folder,
                            title = "Update downloads",
                            subtitle = formatStorageBytes(snapshot?.updateCacheBytes ?: 0L),
                            onClick = {
                                val bytes = snapshot?.updateCacheBytes ?: 0L
                                if (bytes > 0L) {
                                    clearTarget = ClearCacheTarget("updates", "Update downloads", bytes)
                                } else {
                                    onShowMessage("No cached update downloads")
                                }
                            },
                            testTag = "storage_row_update_cache"
                        )
                        StorageActionRow(
                            icon = Icons.Outlined.Folder,
                            title = "Temporary files",
                            subtitle = formatStorageBytes(snapshot?.tempBytes ?: 0L),
                            onClick = {
                                val bytes = snapshot?.tempBytes ?: 0L
                                if (bytes > 0L) {
                                    clearTarget = ClearCacheTarget("temp", "Temporary files", bytes)
                                } else {
                                    onShowMessage("No temporary files to clear")
                                }
                            },
                            testTag = "storage_row_temp_files"
                        )
                    }
                }
            }
        }
    }

    // Stored folder viewer dialog
    inspectFolder?.let { kind ->
        AlertDialog(
            onDismissRequest = { inspectFolder = null },
            shape = RoundedCornerShape(26.dp),
            title = { Text(kind.title) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    kind.warning?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (folderFiles.isEmpty()) {
                        Text(
                            text = "No files stored in this folder.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height((folderFiles.size * 58).coerceAtMost(280).dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(folderFiles, key = { it.absolutePath }) { file ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = file.name,
                                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = formatStorageBytes(file.length()),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                scope.launch {
                                                    val deleted = if (kind == StoredFolderKind.SOUND_BANKS) {
                                                        onDeleteSoundBank(file.name)
                                                    } else {
                                                        withContext(Dispatchers.IO) { file.delete() }
                                                    }
                                                    if (deleted) {
                                                        refreshNonce++
                                                        onShowMessage("Deleted ${file.name}")
                                                    }
                                                }
                                            },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Delete",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectFolder = null }) {
                    Text("Done")
                }
            }
        )
    }

    // Confirm cache clear dialog
    clearTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { clearTarget = null },
            shape = RoundedCornerShape(26.dp),
            title = { Text("Clear ${target.label}?") },
            text = {
                Text(
                    "This will free ${formatStorageBytes(target.bytes)} of storage. Your installed games and saves will not be affected."
                )
            },
            dismissButton = {
                TextButton(onClick = { clearTarget = null }) {
                    Text("Cancel")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val toClear = target
                        clearTarget = null
                        scope.launch {
                            val freed = withContext(Dispatchers.IO) {
                                clearCacheCategory(context, toClear.id)
                            }
                            refreshNonce++
                            onShowMessage("Cleared ${formatStorageBytes(freed)}")
                        }
                    }
                ) {
                    Text("Clear")
                }
            }
        )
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
                androidx.compose.ui.geometry.RoundRect(
                    left = 0f,
                    top = 0f,
                    right = size.width,
                    bottom = size.height,
                    cornerRadius = cornerRadius
                )
            )
        }

        val animatedTotalHeight = size.height * fillFraction.coerceIn(0f, 1f)
        // Reverse order so the legend's top category ("J2ME ROMs", blue) forms the tallest
        // top band while smaller categories stack neatly at the bottom (matching Pics 4 & 5)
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
    StorageCategory("j2me_roms", "J2ME ROMs", Color(0xFF3B82F6), 0L),
    StorageCategory("symbian_games", "Symbian packages", Color(0xFF9333EA), 0L),
    StorageCategory("symbian_roms", "Symbian device ROMs", Color(0xFF4ADE80), 0L),
    StorageCategory("sound_banks", "Sound banks", Color(0xFFFACC15), 0L),
    StorageCategory("game_data", "App data & saves", Color(0xFF6366F1), 0L),
    StorageCategory("network_cache", "Network cache", Color(0xFFF97316), 0L),
    StorageCategory("update_cache", "Update downloads", Color(0xFFB91C1C), 0L),
    StorageCategory("temp", "Temporary files", Color(0xFF64748B), 0L)
)

private fun measureKafeMeStorage(context: Context): StorageSnapshot {
    val files = context.filesDir
    val cache = context.cacheDir

    val j2meJars = directorySize(File(files, "jars"))
    val j2meConverted = directorySize(File(files, "j2me/converted"))
    val j2meTotal = j2meJars + j2meConverted

    val symbianStaging = directorySize(File(files, "symbian_staging"))
    val symbianDrives = directorySize(File(files, "eka2l1/drives"))
    val symbianRomsDir = directorySize(File(files, "eka2l1/roms"))
    val symbianFwCache = directorySize(File(files, "eka2l1/firmware_cache"))
    val symbianRomTotal = symbianDrives + symbianRomsDir + symbianFwCache

    val soundBanks = directorySize(File(files, "j2me/soundbanks"))

    val dbDir = context.getDatabasePath("kafeme_j2me_vault.db").parentFile
    val appData = directorySize(File(files, "j2me/data")) +
        directorySize(File(files, "j2me/fs")) +
        directorySize(File(files, "j2me/configs")) +
        directorySize(File(files, "saves")) +
        directorySize(File(files, "icons")) +
        directorySize(File(files, "eka2l1/data")) +
        directorySize(dbDir)

    val updatesDir = File(cache, "updates")
    val audioCacheDir = File(cache, "_audio_cache")
    val updateCache = directorySize(updatesDir)
    val tempFiles = directorySize(audioCacheDir) +
        directorySize(context.externalCacheDir) +
        tempPartFilesSize(File(files, "eka2l1/firmware_cache"))

    val networkCache = cache
        .listFiles()
        ?.filterNot { it.name == "updates" || it.name == "_audio_cache" }
        ?.sumOf { directorySize(it) } ?: 0L

    val codeCache = directorySize(context.codeCacheDir)
    val totalNetwork = networkCache + codeCache

    val categories = listOf(
        StorageCategory("j2me_roms", "J2ME ROMs", Color(0xFF3B82F6), j2meTotal),
        StorageCategory("symbian_games", "Symbian packages", Color(0xFF9333EA), symbianStaging),
        StorageCategory("symbian_roms", "Symbian device ROMs", Color(0xFF4ADE80), symbianRomTotal),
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
        j2meRomBytes = j2meJars,
        symbianRomBytes = symbianRomTotal,
        soundBankBytes = soundBanks,
        networkCacheBytes = totalNetwork,
        updateCacheBytes = updateCache,
        tempBytes = tempFiles
    )
}

private fun clearCacheCategory(context: Context, id: String): Long {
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
