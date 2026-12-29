package com.example.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.StayCurrentLandscape
import androidx.compose.material.icons.rounded.StayCurrentPortrait
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.J2meGame
import com.example.data.repository.SoundBankImportResult
import com.example.data.repository.SoundBankInfo
import com.example.ui.components.ProgressiveBlurScrollContainer
import com.example.ui.theme.AdaptiveAppButton
import com.example.ui.theme.AdaptiveAppCard
import com.example.ui.theme.AdaptiveCircleIconButton
import com.example.ui.theme.GlassButtonVariant
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.SwiftUiCheckmarkButton
import com.example.ui.theme.isLiquidGlassStyle
import java.io.File
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Full-screen Material 3 Expressive Edit Game page (replacing the Home screen AlertDialog pop-up).
 * Allows renaming the J2ME title and picking a custom icon via the zero-permission Android Photo Picker.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditGameScreen(
    game: J2meGame,
    progressiveBlurEnabled: Boolean,
    useCustomFilePicker: Boolean = true,
    onOpenCustomFilePicker: ((FilePickerRequest) -> Unit)? = null,
    onLoadSoundBanks: suspend () -> List<SoundBankInfo>,
    onImportSoundBank: suspend (Uri) -> SoundBankImportResult,
    onDeleteSoundBank: suspend (String) -> Boolean,
    onSave: (String, Uri?, String?) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var gameName by remember(game.id) { mutableStateOf(game.title) }
    var pickedIconUri by remember(game.id) { mutableStateOf<Uri?>(null) }
    var selectedSoundBank by remember(game.id) { mutableStateOf(game.soundBank) }
    var soundBanks by remember(game.id) { mutableStateOf<List<SoundBankInfo>>(emptyList()) }
    var importingSoundBank by remember(game.id) { mutableStateOf(false) }
    var soundBankError by remember(game.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(game.id, game.isSymbian) {
        if (!game.isSymbian) {
            val loaded = onLoadSoundBanks()
            soundBanks = loaded
            if (selectedSoundBank != null && loaded.none { it.fileName == selectedSoundBank }) {
                selectedSoundBank = null
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pickedIconUri = uri
        }
    }

    val handleSoundBankUri: (Uri) -> Unit = { uri ->
        soundBankError = null
        importingSoundBank = true
        scope.launch {
            when (val result = onImportSoundBank(uri)) {
                is SoundBankImportResult.Imported -> {
                    soundBanks = onLoadSoundBanks()
                    selectedSoundBank = result.info.fileName
                }
                is SoundBankImportResult.Invalid -> {
                    soundBankError = result.message
                }
            }
            importingSoundBank = false
        }
    }

    val soundBankPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            handleSoundBankUri(uri)
        }
    }

    val previewBitmap = remember(pickedIconUri, game.iconLocalPath) {
        if (pickedIconUri != null) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(pickedIconUri!!)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
                var sample = 1
                while (maxDim / sample > 256) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                context.contentResolver.openInputStream(pickedIconUri!!)?.use {
                    BitmapFactory.decodeStream(it, null, opts)?.asImageBitmap()
                }
            }.getOrNull()
        } else {
            game.iconLocalPath?.let { path ->
                val file = File(path)
                if (file.exists()) BitmapFactory.decodeFile(path)?.asImageBitmap() else null
            }
        }
    }

    val launchIconPicker = {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val canSave = gameName.isNotBlank()
    val liquid = isLiquidGlassStyle()
    val isDark = LocalIsDarkTheme.current

    ProgressiveBlurScrollContainer(
        listState = listState,
        progressiveBlurEnabled = progressiveBlurEnabled,
        modifier = modifier
            .fillMaxSize()
            .then(
                if (liquid) Modifier else Modifier.background(MaterialTheme.colorScheme.background)
            )
            .imePadding()
            .testTag("edit_game_screen"),
        header = {
            if (liquid) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .windowInsetsPadding(
                            androidx.compose.foundation.layout.WindowInsets.displayCutout.only(
                                androidx.compose.foundation.layout.WindowInsetsSides.Horizontal
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    AdaptiveCircleIconButton(
                        onClick = onBack,
                        buttonTestTag = "btn_edit_game_back",
                        modifier = Modifier.align(Alignment.CenterStart)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Text(
                        text = stringResource(R.string.edit_game_title),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.25).sp
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 64.dp)
                    )

                    SwiftUiCheckmarkButton(
                        onClick = { onSave(gameName.trim(), pickedIconUri, selectedSoundBank) },
                        contentDescription = stringResource(R.string.action_save),
                        enabled = canSave,
                        size = 48.dp,
                        iconSize = 24.dp,
                        buttonTestTag = "btn_edit_game_save",
                        modifier = Modifier.align(Alignment.CenterEnd)
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .windowInsetsPadding(
                            androidx.compose.foundation.layout.WindowInsets.displayCutout.only(
                                androidx.compose.foundation.layout.WindowInsetsSides.Horizontal
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AdaptiveCircleIconButton(
                        onClick = onBack,
                        buttonTestTag = "btn_edit_game_back"
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Text(
                        text = stringResource(R.string.edit_game_title),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    AdaptiveAppButton(
                        onClick = { onSave(gameName.trim(), pickedIconUri, selectedSoundBank) },
                        enabled = canSave,
                        variant = GlassButtonVariant.PRIMARY_TINTED,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier.testTag("btn_edit_game_save")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_save))
                    }
                }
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
                    .windowInsetsPadding(
                        androidx.compose.foundation.layout.WindowInsets.displayCutout.only(
                            androidx.compose.foundation.layout.WindowInsetsSides.Horizontal
                        )
                    )
                    .widthIn(max = if (com.example.ui.theme.isHorizontalOrTabletLayout()) 840.dp else 600.dp)
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = topContentPadding + 8.dp,
                    bottom = 32.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Game Icon Card
                item(key = "edit_icon_card") {
                    AdaptiveAppCard(
                        shape = RoundedCornerShape(26.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(104.dp)
                                    .testTag("edit_game_icon_preview")
                                    .clickable(onClick = launchIconPicker),
                                contentAlignment = Alignment.Center
                            ) {
                                val iconShape = RoundedCornerShape(24.dp)
                                if (previewBitmap != null) {
                                    Image(
                                        bitmap = previewBitmap,
                                        contentDescription = stringResource(R.string.cd_game_cover),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(iconShape)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(iconShape)
                                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.FolderZip,
                                            contentDescription = stringResource(R.string.cd_game_cover),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(42.dp)
                                        )
                                    }
                                }

                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(32.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.PhotoLibrary,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                            }

                            AdaptiveAppButton(
                                onClick = launchIconPicker,
                                variant = GlassButtonVariant.TONAL_GLASS,
                                modifier = Modifier.testTag("btn_edit_change_icon")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhotoLibrary,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.edit_game_change_icon))
                            }
                        }
                    }
                }

                // Game Name & Info Card
                item(key = "edit_details_card") {
                    AdaptiveAppCard(
                        shape = RoundedCornerShape(26.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Text(
                                text = "Game details",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            OutlinedTextField(
                                value = gameName,
                                onValueChange = { gameName = it },
                                label = { Text(stringResource(R.string.edit_game_name_label)) },
                                singleLine = true,
                                trailingIcon = if (gameName.isNotEmpty()) {
                                    {
                                        IconButton(onClick = { gameName = "" }) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = stringResource(R.string.action_clear)
                                            )
                                        }
                                    }
                                } else null,
                                shape = RoundedCornerShape(18.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = if (liquid) {
                                        if (isDark) Color(0xFF141822).copy(alpha = 0.70f) else Color.White.copy(alpha = 0.78f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    unfocusedContainerColor = if (liquid) {
                                        if (isDark) Color(0xFF0F1219).copy(alpha = 0.62f) else Color.White.copy(alpha = 0.64f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("input_edit_game_name")
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                GameMetaPill(label = game.vendor)
                                AdaptiveAppCard(
                                    shape = CircleShape,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (game.resolution.isLandscape) {
                                                Icons.Rounded.StayCurrentLandscape
                                            } else {
                                                Icons.Rounded.StayCurrentPortrait
                                            },
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = game.resolution.label,
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                GameMetaPill(label = "v${game.version}", monospace = true)
                            }
                        }
                    }
                }

                // Audio (Sound bank) Card — J2ME only
                if (!game.isSymbian) {
                    item(key = "edit_soundbank_card") {
                        AdaptiveAppCard(
                            shape = RoundedCornerShape(26.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("edit_game_soundbank_card")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.LibraryMusic,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.edit_game_soundbank_title),
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = selectedSoundBank ?: stringResource(R.string.edit_game_soundbank_default),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    AdaptiveAppButton(
                                        onClick = {
                                            soundBankError = null
                                            if (useCustomFilePicker && onOpenCustomFilePicker != null) {
                                                onOpenCustomFilePicker(
                                                    FilePickerRequest(
                                                        extensions = listOf("dls", "sf2"),
                                                        subtitle = ".dls · .sf2",
                                                        onUseSystemPicker = {
                                                            soundBankPickerLauncher.launch(arrayOf("*/*"))
                                                        },
                                                        onFilePicked = handleSoundBankUri
                                                    )
                                                )
                                            } else {
                                                soundBankPickerLauncher.launch(arrayOf("*/*"))
                                            }
                                        },
                                        enabled = !importingSoundBank,
                                        variant = GlassButtonVariant.TONAL_GLASS,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        modifier = Modifier.testTag("btn_edit_import_soundbank")
                                    ) {
                                        if (importingSoundBank) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(15.dp),
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.UploadFile,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(R.string.edit_game_soundbank_import),
                                            maxLines = 1
                                        )
                                    }
                                }

                                Text(
                                    text = stringResource(R.string.edit_game_soundbank_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                soundBankError?.let { err ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = err,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                                        )
                                    }
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SoundBankOptionRow(
                                        title = stringResource(R.string.edit_game_soundbank_default),
                                        subtitle = stringResource(R.string.edit_game_soundbank_default_desc),
                                        selected = selectedSoundBank == null,
                                        onClick = {
                                            soundBankError = null
                                            selectedSoundBank = null
                                        },
                                        onDelete = null,
                                        testTag = "soundbank_option_default"
                                    )

                                    soundBanks.forEach { bank ->
                                        val formatLabel = if (bank.fileName.endsWith(".sf2", ignoreCase = true)) "SF2" else "DLS"
                                        SoundBankOptionRow(
                                            title = bank.fileName,
                                            subtitle = "$formatLabel • ${formatSoundBankSize(bank.sizeBytes)}",
                                            selected = selectedSoundBank == bank.fileName,
                                            onClick = {
                                                soundBankError = null
                                                selectedSoundBank = bank.fileName
                                            },
                                            onDelete = {
                                                scope.launch {
                                                    if (onDeleteSoundBank(bank.fileName)) {
                                                        if (selectedSoundBank == bank.fileName) {
                                                            selectedSoundBank = null
                                                        }
                                                        soundBanks = onLoadSoundBanks()
                                                    }
                                                }
                                            },
                                            testTag = "soundbank_option_${bank.fileName}"
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom Save CTA for KafeME mode (Liquid Glass uses the single top-right SwiftUI checkmark orb)
                if (!liquid) {
                    item(key = "edit_save_footer") {
                        Spacer(modifier = Modifier.height(4.dp))
                        AdaptiveAppButton(
                            onClick = { onSave(gameName.trim(), pickedIconUri, selectedSoundBank) },
                            enabled = canSave,
                            variant = GlassButtonVariant.PRIMARY_TINTED,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("btn_edit_game_save_bottom")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Save changes", style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GameMetaPill(
    label: String,
    monospace: Boolean = false
) {
    AdaptiveAppCard(
        shape = CircleShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Text(
            text = label,
            fontFamily = if (monospace) JetBrainsMonoFamily else null,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun SoundBankOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    onDelete: (() -> Unit)?,
    testTag: String
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val subtitleColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    AdaptiveAppCard(
        shape = RoundedCornerShape(18.dp),
        containerColor = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = if (onDelete != null) 6.dp else 14.dp, top = 11.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = stringResource(R.string.cd_selected_game),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            if (onDelete != null) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete sound bank",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

private fun formatSoundBankSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}
