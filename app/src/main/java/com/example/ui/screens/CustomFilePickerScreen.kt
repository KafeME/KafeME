package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.components.ProgressiveBlurScrollContainer
import com.example.ui.theme.AdaptiveAppButton
import com.example.ui.theme.AdaptiveAppCard
import com.example.ui.theme.AdaptiveCircleIconButton
import com.example.ui.theme.GlassButtonVariant
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.isLiquidGlassStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class FilePickerRequest(
    val extensions: List<String>,
    val subtitle: String,
    val onUseSystemPicker: () -> Unit,
    val onFilePicked: (Uri) -> Unit
)

private enum class FilePickerSortMode(val label: String) {
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)"),
    SIZE_DESC("Size (largest first)"),
    SIZE_ASC("Size (smallest first)"),
    DATE_DESC("Date (newest first)"),
    DATE_ASC("Date (oldest first)")
}

private data class FilePickerEntry(
    val file: File,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val childCount: Int
)

/**
 * Built-in Morphe-style Custom File Picker.
 * Opens the device's Download folder by default, with breadcrumbs, search, sort menu,
 * hidden-files toggle, refresh, and a floating Close pill at the bottom.
 */
@Composable
fun CustomFilePickerScreen(
    request: FilePickerRequest,
    progressiveBlurEnabled: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isDark = LocalIsDarkTheme.current
    val liquid = isLiquidGlassStyle()

    val rootStorageDir = remember {
        Environment.getExternalStorageDirectory()
    }
    val initialDir = remember {
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (downloads != null && downloads.exists() && downloads.isDirectory) downloads else rootStorageDir
    }

    var hasStorageAccess by remember { mutableStateOf(hasAllFilesAccess()) }
    var currentDir by remember { mutableStateOf(initialDir) }
    var sortMode by remember { mutableStateOf(FilePickerSortMode.DATE_DESC) }
    var showHidden by remember { mutableStateOf(true) }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var searchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf<List<FilePickerEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }

    // Automatically re-check MANAGE_EXTERNAL_STORAGE when returning from Android Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = hasAllFilesAccess()
                if (granted != hasStorageAccess) {
                    hasStorageAccess = granted
                    refreshNonce++
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val normalizedExts = remember(request.extensions) {
        request.extensions.map { it.trim().trimStart('.').lowercase(Locale.US) }.filter { it.isNotEmpty() }.toSet()
    }

    LaunchedEffect(currentDir, sortMode, showHidden, refreshNonce, hasStorageAccess, normalizedExts) {
        if (!hasStorageAccess) {
            entries = emptyList()
            return@LaunchedEffect
        }
        isLoading = true
        entries = withContext(Dispatchers.IO) {
            val raw = currentDir.listFiles().orEmpty()
            val mapped = raw.mapNotNull { f ->
                if (!showHidden && f.name.startsWith(".")) return@mapNotNull null
                if (f.isDirectory) {
                    val count = runCatching {
                        f.listFiles()?.count { showHidden || !it.name.startsWith(".") } ?: 0
                    }.getOrDefault(0)
                    FilePickerEntry(
                        file = f,
                        name = f.name,
                        isDirectory = true,
                        sizeBytes = 0L,
                        lastModified = f.lastModified(),
                        childCount = count
                    )
                } else {
                    val ext = f.extension.lowercase(Locale.US)
                    if (normalizedExts.isNotEmpty() && ext !in normalizedExts) return@mapNotNull null
                    FilePickerEntry(
                        file = f,
                        name = f.name,
                        isDirectory = false,
                        sizeBytes = f.length(),
                        lastModified = f.lastModified(),
                        childCount = 0
                    )
                }
            }
            val comparator: Comparator<FilePickerEntry> = when (sortMode) {
                FilePickerSortMode.NAME_ASC -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                FilePickerSortMode.NAME_DESC -> compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.name }
                FilePickerSortMode.SIZE_DESC -> compareByDescending<FilePickerEntry> { it.sizeBytes }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                FilePickerSortMode.SIZE_ASC -> compareBy<FilePickerEntry> { it.sizeBytes }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                FilePickerSortMode.DATE_DESC -> compareByDescending<FilePickerEntry> { it.lastModified }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                FilePickerSortMode.DATE_ASC -> compareBy<FilePickerEntry> { it.lastModified }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            }
            val dirs = mapped.filter { it.isDirectory }.sortedWith(comparator)
            val files = mapped.filterNot { it.isDirectory }.sortedWith(comparator)
            dirs + files
        }
        isLoading = false
    }

    val filteredEntries = remember(entries, searchQuery) {
        if (searchQuery.isBlank()) entries
        else {
            val q = searchQuery.trim()
            entries.filter { it.name.contains(q, ignoreCase = true) }
        }
    }

    val breadcrumbs = remember(currentDir, rootStorageDir) {
        buildBreadcrumbs(currentDir, rootStorageDir)
    }

    BackHandler {
        when {
            searchExpanded -> {
                searchExpanded = false
                searchQuery = ""
            }
            currentDir.absolutePath != rootStorageDir.absolutePath &&
                currentDir.parentFile != null &&
                currentDir.absolutePath.startsWith(rootStorageDir.absolutePath) -> {
                currentDir = currentDir.parentFile!!
            }
            else -> onClose()
        }
    }

    val listState = rememberLazyListState()
    val bgColor = if (liquid) Color.Transparent else MaterialTheme.colorScheme.background

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("screen_custom_file_picker")
    ) {
        ProgressiveBlurScrollContainer(
            listState = listState,
            progressiveBlurEnabled = progressiveBlurEnabled,
            modifier = Modifier
                .fillMaxSize()
                .background(bgColor),
            header = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .windowInsetsPadding(
                            androidx.compose.foundation.layout.WindowInsets.displayCutout.only(
                                androidx.compose.foundation.layout.WindowInsetsSides.Horizontal
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.16f else 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(23.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Select file",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.3).sp
                                ),
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = request.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Sort menu button
                        Box {
                            AdaptiveCircleIconButton(
                                onClick = { sortMenuExpanded = true },
                                buttonTestTag = "btn_file_picker_sort"
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Sort,
                                    contentDescription = "Sort options",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false },
                                shape = RoundedCornerShape(22.dp),
                                containerColor = if (isDark) Color(0xFF1A1922) else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.25f else 0.45f)
                                )
                            ) {
                                FilePickerSortMode.entries.forEach { mode ->
                                    val selected = sortMode == mode
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = mode.label,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (selected) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                }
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
                                                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                                                else Color.Transparent
                                            ),
                                        onClick = {
                                            sortMode = mode
                                            sortMenuExpanded = false
                                        }
                                    )
                                }
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Show hidden files",
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    trailingIcon = {
                                        Box(
                                            modifier = Modifier
                                                .size(24.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (showHidden) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                                    else MaterialTheme.colorScheme.surfaceContainerHighest
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (showHidden) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            }
                                        }
                                    },
                                    onClick = { showHidden = !showHidden }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Refresh",
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    trailingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        refreshNonce++
                                        sortMenuExpanded = false
                                    }
                                )
                            }
                        }

                        // Search toggle button
                        AdaptiveCircleIconButton(
                            onClick = {
                                searchExpanded = !searchExpanded
                                if (!searchExpanded) searchQuery = ""
                            },
                            buttonTestTag = "btn_file_picker_search"
                        ) {
                            Icon(
                                imageVector = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                                contentDescription = "Search files",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    // Expandable search bar
                    AnimatedVisibility(
                        visible = searchExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search in ${currentDir.name}…") },
                            singleLine = true,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            trailingIcon = if (searchQuery.isNotEmpty()) {
                                {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                    }
                                }
                            } else null,
                            shape = RoundedCornerShape(18.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_file_picker_search")
                        )
                    }

                    // Breadcrumb navigation chips
                    if (hasStorageAccess) {
                        val scrollState = rememberScrollState()
                        LaunchedEffect(breadcrumbs.size) {
                            scrollState.animateScrollTo(scrollState.maxValue)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(scrollState),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            breadcrumbs.forEachIndexed { idx, crumb ->
                                val isLast = idx == breadcrumbs.lastIndex
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isLast) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.28f else 0.16f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (isDark) 0.65f else 0.85f)
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (isLast) MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
                                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f)
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            currentDir = crumb.file
                                            searchQuery = ""
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (isLast) {
                                            Icon(
                                                imageVector = Icons.Outlined.Folder,
                                                contentDescription = null,
                                                tint = if (isDark) Color.White else MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Text(
                                            text = crumb.label,
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Medium
                                            ),
                                            color = if (isLast && isDark) {
                                                Color.White
                                            } else if (isLast) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            maxLines = 1
                                        )
                                    }
                                }
                                if (!isLast) {
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        ) { topContentPadding ->
            if (!hasStorageAccess) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = topContentPadding + 24.dp, start = 20.dp, end = 20.dp, bottom = 100.dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    AdaptiveAppCard(
                        shape = RoundedCornerShape(26.dp),
                        modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(22.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOpen,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Text(
                                text = "Allow file access",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "KafeME's built-in file picker needs All Files Access to open your Downloads folder and browse ROM files directly.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AdaptiveAppButton(
                                    onClick = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                                                        data = Uri.parse("package:${context.packageName}")
                                                    }
                                                )
                                            }.onFailure {
                                                runCatching {
                                                    context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                                                }
                                            }
                                        }
                                    },
                                    variant = GlassButtonVariant.PRIMARY_TINTED,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Grant access")
                                }
                                AdaptiveAppButton(
                                    onClick = {
                                        onClose()
                                        request.onUseSystemPicker()
                                    },
                                    variant = GlassButtonVariant.TONAL_GLASS,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("System picker")
                                }
                            }
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                            .widthIn(max = if (com.example.ui.theme.isHorizontalOrTabletLayout()) 920.dp else 640.dp),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = topContentPadding + 6.dp,
                            bottom = 112.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!isLoading && filteredEntries.isEmpty()) {
                            item(key = "empty_state") {
                                AdaptiveAppCard(
                                    shape = RoundedCornerShape(22.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 20.dp, vertical = 28.dp),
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
                                        text = if (searchQuery.isNotBlank()) "No matching files" else "Folder is empty",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (searchQuery.isNotBlank()) {
                                            "Try another search term."
                                        } else {
                                            "Showing folders and ${request.subtitle} files."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        items(filteredEntries, key = { it.file.absolutePath }) { entry ->
                            FilePickerRow(
                                entry = entry,
                                isDark = isDark,
                                onClick = {
                                    if (entry.isDirectory) {
                                        currentDir = entry.file
                                        searchQuery = ""
                                    } else {
                                        onClose()
                                        request.onFilePicked(Uri.fromFile(entry.file))
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
        }

        // Bottom soft fade + floating frosted Close pill (matching Pic 1)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.45f to MaterialTheme.colorScheme.background.copy(alpha = 0.65f),
                        1f to MaterialTheme.colorScheme.background.copy(alpha = 0.94f)
                    )
                )
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = CircleShape,
                color = if (isDark) Color(0xFF1A1822).copy(alpha = 0.92f) else Color.White.copy(alpha = 0.92f),
                shadowElevation = 10.dp,
                border = BorderStroke(
                    1.dp,
                    if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.08f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .height(54.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClose)
                    .testTag("btn_file_picker_close")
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
}

@Composable
private fun FilePickerRow(
    entry: FilePickerEntry,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val icon = when {
        entry.isDirectory -> Icons.Outlined.Folder
        entry.name.endsWith(".dls", ignoreCase = true) -> Icons.Rounded.MusicNote
        entry.name.endsWith(".glsl", ignoreCase = true) ||
            entry.name.endsWith(".fsh", ignoreCase = true) ||
            entry.name.endsWith(".frag", ignoreCase = true) -> Icons.Rounded.Code
        entry.name.endsWith(".jar", ignoreCase = true) ||
            entry.name.endsWith(".jad", ignoreCase = true) ||
            entry.name.endsWith(".sis", ignoreCase = true) ||
            entry.name.endsWith(".sisx", ignoreCase = true) -> Icons.Rounded.SportsEsports
        else -> Icons.Rounded.Description
    }
    val subtitle = if (entry.isDirectory) {
        if (entry.childCount == 1) "1 item" else "${entry.childCount} items"
    } else {
        "${formatFileSize(entry.sizeBytes)} · ${formatPickerDate(entry.lastModified)}"
    }

    AdaptiveAppCard(
        shape = RoundedCornerShape(18.dp),
        containerColor = if (isDark) Color(0xFF111017) else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.14f else 0.11f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (entry.isDirectory) {
                        if (isDark) Color(0xFFD6D1EE) else MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(23.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 20.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private data class BreadcrumbItem(val label: String, val file: File)

private fun buildBreadcrumbs(current: File, root: File): List<BreadcrumbItem> {
    val rootPath = root.absolutePath.trimEnd(File.separatorChar)
    val curPath = current.absolutePath.trimEnd(File.separatorChar)
    if (!curPath.startsWith(rootPath)) {
        return listOf(BreadcrumbItem(current.name.ifEmpty { "/" }, current))
    }
    val items = mutableListOf(BreadcrumbItem("Internal storage", root))
    val relative = curPath.removePrefix(rootPath).trimStart(File.separatorChar)
    if (relative.isNotEmpty()) {
        var walk = root
        relative.split(File.separatorChar).forEach { seg ->
            if (seg.isNotEmpty()) {
                walk = File(walk, seg)
                items.add(BreadcrumbItem(seg, walk))
            }
        }
    }
    return items
}

private fun hasAllFilesAccess(): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        true
    }
}

private fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 byte"
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.2f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}

private fun formatPickerDate(millis: Long): String {
    if (millis <= 0L) return ""
    return SimpleDateFormat("dd.MM.yyyy, HH:mm", Locale.getDefault()).format(Date(millis))
}
