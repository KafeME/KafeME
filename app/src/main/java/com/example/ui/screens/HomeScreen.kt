package com.example.ui.screens

import android.graphics.BitmapFactory
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.StayCurrentLandscape
import androidx.compose.material.icons.rounded.StayCurrentPortrait
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.J2meGame
import com.example.ui.components.LiquidGlassMorphingSortMenuOverlay
import com.example.ui.components.ProgressiveBlurScrollContainer
import com.example.ui.components.rememberLiquidGlassMenuMorphState
import com.example.ui.theme.AdaptiveAppButton
import com.example.ui.theme.AdaptiveAppCard
import com.example.ui.theme.AdaptiveAppDialog
import com.example.ui.theme.AdaptiveCircleIconButton
import com.example.ui.theme.AdaptiveDropdownMenu
import com.example.ui.theme.AdaptiveDropdownMenuItem
import com.example.ui.theme.AdaptiveSelectableCard
import com.example.ui.theme.GlassButtonVariant
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.SwiftUiDestructiveAlertDialog
import com.example.ui.theme.SwiftUiSelectionActionGroup
import com.example.ui.theme.isLiquidGlassStyle
import com.example.ui.theme.liquidGlassSurface
import com.example.viewmodel.GameSortOrder
import java.io.File

@Composable
fun HomeScreen(
    games: List<J2meGame>,
    searchQuery: String,
    sortOrder: GameSortOrder,
    progressiveBlurEnabled: Boolean,
    searchExpanded: Boolean = false,
    onSearchExpandedChange: (Boolean) -> Unit = {},
    onSearchQueryChange: (String) -> Unit,
    onSortOrderChange: (GameSortOrder) -> Unit,
    onPlayGame: (J2meGame) -> Unit,
    onDeleteGames: (List<J2meGame>) -> Unit,
    onOpenEditGame: (J2meGame) -> Unit,
    onAddGameClick: () -> Unit,
    onOpenStore: () -> Unit = {},
    isImportingJar: Boolean = false,
    externalSortMenuExpanded: Boolean? = null,
    onExternalSortMenuExpandedChange: ((Boolean) -> Unit)? = null,
    externalSortMorphState: com.example.ui.components.LiquidGlassMenuMorphState? = null,
    onSortAnchorRectChange: ((Rect) -> Unit)? = null,
    onHomeRootBoundsChange: ((Rect) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val liquid = isLiquidGlassStyle()
    val isDark = LocalIsDarkTheme.current
    val isWide = com.example.ui.theme.isHorizontalOrTabletLayout()
    val isExpanded = com.example.ui.theme.isExpandedTabletLayout()
    val listState = rememberLazyListState()
    var localSortMenuExpanded by remember { mutableStateOf(false) }
    val sortMenuExpanded = externalSortMenuExpanded ?: localSortMenuExpanded
    val setSortMenuExpanded: (Boolean) -> Unit = { expanded ->
        if (onExternalSortMenuExpandedChange != null) {
            onExternalSortMenuExpandedChange(expanded)
        } else {
            localSortMenuExpanded = expanded
        }
    }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var homeRootBounds by remember { mutableStateOf<Rect?>(null) }
    var sortAnchorRect by remember { mutableStateOf<Rect?>(null) }
    val localSortMorphState = rememberLiquidGlassMenuMorphState(
        visible = externalSortMorphState == null && liquid && sortMenuExpanded
    )
    val sortMorphState = externalSortMorphState ?: localSortMorphState
    val sortButtonAlpha = if (liquid && sortMorphState.isMounted) 0f else 1f
    val deleteBackdropBlur by animateDpAsState(
        targetValue = if (liquid && showDeleteConfirm) 10.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 460f),
        label = "delete_dialog_backdrop_blur"
    )
    val sortMorphBlur = if (liquid) (6f * sortMorphState.heightProgress.coerceIn(0f, 1f)).dp else 0.dp
    val sortBackdropBlur = maxOf(deleteBackdropBlur, sortMorphBlur)

    val validSelectedIds = remember(selectedIds, games) {
        val existingIds = games.map { it.id }.toSet()
        selectedIds.intersect(existingIds)
    }
    val selectedGames = remember(validSelectedIds, games) {
        games.filter { it.id in validSelectedIds }
    }
    val isSelectionMode = validSelectedIds.isNotEmpty()

    BackHandler(enabled = liquid && sortMenuExpanded) {
        setSortMenuExpanded(false)
    }

    BackHandler(enabled = isSelectionMode) {
        selectedIds = emptySet()
    }

    val visibleGames = remember(games, searchQuery, sortOrder) {
        val filtered = if (searchQuery.isBlank()) {
            games
        } else {
            val q = searchQuery.trim()
            games.filter {
                it.title.contains(q, ignoreCase = true) ||
                    it.vendor.contains(q, ignoreCase = true)
            }
        }
        when (sortOrder) {
            GameSortOrder.NAME_ASC -> filtered.sortedBy { it.title.lowercase() }
            GameSortOrder.NAME_DESC -> filtered.sortedByDescending { it.title.lowercase() }
            GameSortOrder.RECENTLY_PLAYED -> filtered.sortedWith(
                compareByDescending<J2meGame> { it.lastPlayedAt }.thenByDescending { it.addedAt }
            )
            GameSortOrder.VENDOR_ASC -> filtered.sortedWith(
                compareBy<J2meGame> { it.vendor.lowercase() }.thenBy { it.title.lowercase() }
            )
            GameSortOrder.ORIENTATION -> filtered.sortedWith(
                compareBy<J2meGame> { it.resolution.isLandscape }.thenBy { it.title.lowercase() }
            )
        }
    }

    fun toggleSelection(gameId: Long) {
        selectedIds = if (gameId in validSelectedIds) {
            validSelectedIds - gameId
        } else {
            validSelectedIds + gameId
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                val bounds = coords.boundsInRoot()
                homeRootBounds = bounds
                onHomeRootBoundsChange?.invoke(bounds)
            }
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
                ) {
                    // Top App Bar: switches to Contextual Multi-Select Bar when games are selected
                    if (isSelectionMode) {
                        if (liquid) {
                            // Native SwiftUI iOS 26/27 contextual selection bar:
                            // Circular Liquid Glass dismiss button left, centered "N Selected" title,
                            // and .glassProminent circular Edit (Apple Blue) / Delete (Apple Red) orbs right.
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 14.dp)
                                    .testTag("selection_top_bar")
                            ) {
                                AdaptiveCircleIconButton(
                                    onClick = { selectedIds = emptySet() },
                                    buttonTestTag = "btn_selection_clear",
                                    modifier = Modifier.align(Alignment.CenterStart)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.cd_clear_selection),
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                Text(
                                    text = "${selectedGames.size} Selected",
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
                                        .padding(horizontal = 104.dp)
                                )

                                SwiftUiSelectionActionGroup(
                                    showEdit = selectedGames.size == 1,
                                    editIcon = Icons.Outlined.Edit,
                                    editContentDescription = stringResource(R.string.cd_edit_game),
                                    onEditClick = {
                                        val target = selectedGames.first()
                                        selectedIds = emptySet()
                                        onOpenEditGame(target)
                                    },
                                    deleteIcon = Icons.Outlined.DeleteOutline,
                                    deleteContentDescription = stringResource(R.string.cd_delete_selected),
                                    onDeleteClick = { showDeleteConfirm = true },
                                    modifier = Modifier.align(Alignment.CenterEnd)
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 14.dp)
                                    .testTag("selection_top_bar"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    AdaptiveCircleIconButton(
                                        onClick = { selectedIds = emptySet() },
                                        buttonTestTag = "btn_selection_clear"
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.cd_clear_selection),
                                            tint = MaterialTheme.colorScheme.onSurface
                                        )
                                    }

                                    Text(
                                        text = "${selectedGames.size} selected",
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Show Edit button only when a single game is selected
                                    if (selectedGames.size == 1) {
                                        AdaptiveCircleIconButton(
                                            onClick = {
                                                val target = selectedGames.first()
                                                selectedIds = emptySet()
                                                onOpenEditGame(target)
                                            },
                                            buttonTestTag = "btn_selection_edit",
                                            isActive = true
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = stringResource(R.string.cd_edit_game),
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }

                                    // Show Delete button for both single and multiple selection
                                    AdaptiveCircleIconButton(
                                        onClick = { showDeleteConfirm = true },
                                        buttonTestTag = "btn_selection_delete",
                                        isDestructive = true
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = stringResource(R.string.cd_delete_selected),
                                            tint = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(
                                SpanStyle(
                                    brush = Brush.linearGradient(
                                        colors = listOf(
                                            MaterialTheme.colorScheme.primary,
                                            MaterialTheme.colorScheme.tertiary
                                        )
                                    ),
                                    fontWeight = FontWeight.Bold
                                )
                            ) {
                                append("K")
                            }
                            append("afeME")
                        },
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontSize = if (liquid) 34.sp else 28.sp,
                            lineHeight = if (liquid) 40.sp else 34.sp,
                            fontWeight = if (liquid) FontWeight.Bold else FontWeight.SemiBold,
                            letterSpacing = if (liquid) (-0.8).sp else (-0.5).sp
                        ),
                        color = MaterialTheme.colorScheme.onBackground
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // In landscape / tablet mode, place the '+' button right before Sort in both styles
                        if (isWide) {
                            val addIconTint = if (liquid) {
                                if (MaterialTheme.colorScheme.primary.luminance() > 0.52f) Color(0xFF0A0A0F) else Color.White
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            }
                            AdaptiveCircleIconButton(
                                onClick = onAddGameClick,
                                isActive = true,
                                buttonTestTag = "fab_add_game"
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = stringResource(R.string.cd_add_game_fab),
                                    tint = addIconTint,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }

                        // Circular Sort Button
                        Box {
                            AdaptiveCircleIconButton(
                                onClick = { setSortMenuExpanded(true) },
                                buttonTestTag = "btn_home_sort",
                                modifier = Modifier
                                    .alpha(sortButtonAlpha)
                                    .onGloballyPositioned { coords ->
                                        val rect = coords.boundsInRoot()
                                        sortAnchorRect = rect
                                        onSortAnchorRectChange?.invoke(rect)
                                    }
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Sort,
                                    contentDescription = stringResource(R.string.cd_sort_games),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            if (!liquid) {
                                AdaptiveDropdownMenu(
                                    expanded = sortMenuExpanded,
                                    onDismissRequest = { setSortMenuExpanded(false) },
                                    offset = if (isWide) {
                                        androidx.compose.ui.unit.DpOffset((-72).dp, 4.dp)
                                    } else {
                                        androidx.compose.ui.unit.DpOffset.Zero
                                    }
                                ) {
                                    GameSortOrder.entries.forEach { order ->
                                        AdaptiveDropdownMenuItem(
                                            text = order.label,
                                            selected = order == sortOrder,
                                            trailingIcon = if (order == sortOrder) {
                                                {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            } else null,
                                            onClick = {
                                                onSortOrderChange(order)
                                                setSortMenuExpanded(false)
                                            },
                                            modifier = Modifier.testTag("sort_option_${order.name.lowercase()}")
                                        )
                                    }
                                }
                            }
                        }

                        // Circular Search Button (in KafeME mode; in Liquid Glass mode Search lives in the bottom tab bar)
                        if (!liquid) {
                            val searchActive = searchExpanded || searchQuery.isNotEmpty()
                            AdaptiveCircleIconButton(
                                onClick = {
                                    if (searchExpanded) {
                                        onSearchQueryChange("")
                                        onSearchExpandedChange(false)
                                    } else {
                                        onSearchExpandedChange(true)
                                    }
                                },
                                buttonTestTag = "btn_home_search",
                                isActive = searchActive
                            ) {
                                Icon(
                                    imageVector = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                                    contentDescription = stringResource(R.string.cd_search_games),
                                    tint = if (searchActive) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Expandable Top Search Input (KafeME mode; top-right compact pill on horizontal/tablet)
            AnimatedVisibility(
                visible = !liquid && searchExpanded && !isSelectionMode,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 20.dp,
                            end = 20.dp,
                            bottom = 12.dp
                        ),
                    contentAlignment = if (isWide) Alignment.CenterEnd else Alignment.Center
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = {
                            Text(
                                text = stringResource(R.string.search_games_hint),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        singleLine = true,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    if (searchQuery.isNotEmpty()) {
                                        onSearchQueryChange("")
                                    } else {
                                        onSearchExpandedChange(false)
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_clear)
                                )
                            }
                        },
                        shape = CircleShape,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = if (liquid) {
                                if (isDark) Color(0xFF1C1C1E) else Color.White
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            unfocusedContainerColor = if (liquid) {
                                if (isDark) Color(0xFF1C1C1E) else Color.White
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = if (liquid) {
                                if (isDark) Color(0xFF38383A) else Color(0xFFD1D1D6)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_home_search")
                    )
                }
            }

            AnimatedVisibility(
                visible = isImportingJar,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                AdaptiveAppCard(
                    shape = CircleShape,
                    isTinted = true,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 12.dp)
                        .testTag("banner_importing_jar")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 2.2.dp,
                            color = if (liquid && isDark) Color.White else MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Checking game screen resolution...",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (liquid && isDark) Color.White else MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
                }
            }
        ) { topContentPadding ->
            // Segmented Material 3 Expressive Game List View
            if (visibleGames.isEmpty()) {
                val isSearching = searchQuery.isNotBlank()
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                        .padding(
                            start = 24.dp,
                            end = 24.dp,
                            top = topContentPadding + 16.dp,
                            bottom = if (isWide) 84.dp else 148.dp
                        )
                        .testTag("empty_library_state"),
                    contentAlignment = Alignment.Center
                ) {
                    AdaptiveAppCard(
                        shape = RoundedCornerShape(28.dp),
                        modifier = Modifier
                            .widthIn(max = 460.dp)
                            .fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 28.dp, vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                modifier = Modifier.size(64.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isSearching) {
                                            Icons.Rounded.Search
                                        } else {
                                            Icons.Rounded.SportsEsports
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                            }

                            Text(
                                text = if (isSearching) {
                                    stringResource(R.string.empty_search_title)
                                } else {
                                    stringResource(R.string.empty_library_title)
                                },
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )

                            Text(
                                text = if (isSearching) {
                                    stringResource(R.string.empty_search_body)
                                } else {
                                    stringResource(R.string.empty_library_body)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )

                            if (!isSearching) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AdaptiveAppButton(
                                        onClick = onOpenStore,
                                        variant = GlassButtonVariant.PRIMARY_TINTED,
                                        shape = CircleShape,
                                        modifier = Modifier.testTag("empty_state_store_hint")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Storefront,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = stringResource(R.string.empty_library_store_cta),
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }

                                    AdaptiveAppCard(
                                        onClick = onAddGameClick,
                                        shape = CircleShape,
                                        isTinted = false,
                                        isElevated = false,
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        modifier = Modifier.testTag("empty_state_add_hint")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = null,
                                                tint = if (liquid && isDark) Color.White else MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = stringResource(R.string.empty_library_cta),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (liquid && isDark) Color.White else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                val columns = when {
                    isExpanded -> 3
                    isWide -> 2
                    else -> 1
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                        .then(
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && sortBackdropBlur > 0.2.dp) {
                                Modifier.blur(
                                    radius = sortBackdropBlur,
                                    edgeTreatment = BlurredEdgeTreatment.Unbounded
                                )
                            } else {
                                Modifier
                            }
                        ),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = topContentPadding + 4.dp,
                        bottom = if (isWide) 116.dp else 164.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(
                        if (columns > 1) 10.dp else if (liquid) 0.dp else 3.dp
                    )
                ) {
                    if (columns > 1) {
                        val rows = visibleGames.chunked(columns)
                        itemsIndexed(rows, key = { idx, row -> "grid_${row.firstOrNull()?.id ?: idx}" }) { _, rowGames ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowGames.forEach { game ->
                                    val isSelected = game.id in validSelectedIds
                                    Box(modifier = Modifier.weight(1f)) {
                                        GameListItemRow(
                                            game = game,
                                            shape = RoundedCornerShape(22.dp),
                                            isSelected = isSelected,
                                            isSelectionMode = isSelectionMode,
                                            showBottomDivider = false,
                                            onClick = {
                                                if (isSelectionMode) {
                                                    toggleSelection(game.id)
                                                } else {
                                                    onPlayGame(game)
                                                }
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                toggleSelection(game.id)
                                            }
                                        )
                                    }
                                }
                                repeat(columns - rowGames.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    } else {
                        itemsIndexed(visibleGames, key = { _, game -> game.id }) { index, game ->
                            val shape = if (liquid) {
                                when {
                                    visibleGames.size <= 1 -> RoundedCornerShape(26.dp)
                                    index == 0 -> RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                                    index == visibleGames.lastIndex -> RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp)
                                    else -> RoundedCornerShape(0.dp)
                                }
                            } else {
                                segmentedItemShape(index = index, totalCount = visibleGames.size)
                            }
                            val isSelected = game.id in validSelectedIds
                            GameListItemRow(
                                game = game,
                                shape = shape,
                                isSelected = isSelected,
                                isSelectionMode = isSelectionMode,
                                showBottomDivider = liquid && index < visibleGames.lastIndex,
                                onClick = {
                                    if (isSelectionMode) {
                                        toggleSelection(game.id)
                                    } else {
                                        onPlayGame(game)
                                    }
                                },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    toggleSelection(game.id)
                                }
                            )
                        }
                    }
                }
            }
        }

        // Expressive Floating '+' Button on Home tab (portrait only; moves before Sort in landscape/tablet)
        if (!isWide && !isSelectionMode && !(liquid && searchExpanded)) {
            if (liquid) {
                val fabInteraction = remember { MutableInteractionSource() }
                val fabPressed by fabInteraction.collectIsPressedAsState()
                val fabScale by animateFloatAsState(
                    targetValue = if (fabPressed) 1.08f else 1f,
                    animationSpec = spring(dampingRatio = 0.52f, stiffness = 520f),
                    label = "glass_fab_swell"
                )
                val fabFillBoost by animateFloatAsState(
                    targetValue = if (fabPressed) -0.08f else 0f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
                    label = "glass_fab_clarity"
                )
                val fabAccent = MaterialTheme.colorScheme.primary
                val fabSecondary = MaterialTheme.colorScheme.tertiary
                val useDarkPlus = fabAccent.luminance() > 0.52f
                val plusTint = if (useDarkPlus) Color(0xFF0A0A0F) else Color.White
                val plusContrastShadow = if (useDarkPlus) {
                    Color.White.copy(alpha = 0.28f)
                } else {
                    Color.Black.copy(alpha = 0.28f)
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.End))
                        .padding(
                            end = if (isWide) 92.dp else 20.dp,
                            bottom = if (isWide) 18.dp else 96.dp
                        )
                        .size(58.dp)
                        .graphicsLayer {
                            scaleX = fabScale
                            scaleY = fabScale
                        }
                        .clip(CircleShape)
                        .drawWithCache {
                            val strokePx = 1.4.dp.toPx()
                            val topAlpha = ((if (isDark) 0.72f else 0.76f) + fabFillBoost).coerceIn(0.45f, 0.85f)
                            val midAlpha = ((if (isDark) 0.56f else 0.62f) + fabFillBoost).coerceIn(0.36f, 0.75f)
                            val botAlpha = ((if (isDark) 0.66f else 0.70f) + fabFillBoost).coerceIn(0.42f, 0.82f)

                            // Translucent glassy accent color strictly inside the circle (no outside shadow)
                            val bodyBrush = Brush.linearGradient(
                                colorStops = arrayOf(
                                    0.00f to fabAccent.copy(alpha = topAlpha),
                                    0.52f to fabAccent.copy(alpha = midAlpha),
                                    1.00f to fabSecondary.copy(alpha = botAlpha)
                                ),
                                start = Offset(0f, 0f),
                                end = Offset(size.width, size.height)
                            )

                            // Curved-glass top specular dome & bottom refraction glint (keeps center saturated)
                            val glassSheenBrush = Brush.verticalGradient(
                                0.00f to Color.White.copy(alpha = if (isDark) 0.38f else 0.48f),
                                0.24f to Color.White.copy(alpha = 0.08f),
                                0.34f to Color.Transparent,
                                0.82f to Color.Transparent,
                                1.00f to Color.White.copy(alpha = if (isDark) 0.20f else 0.28f)
                            )

                            // Crisp Fresnel specular glass rim
                            val rimBrush = Brush.linearGradient(
                                colorStops = arrayOf(
                                    0.00f to Color.White.copy(alpha = if (isDark) 0.78f else 0.90f),
                                    0.32f to fabAccent.copy(alpha = 0.55f),
                                    0.64f to Color.White.copy(alpha = 0.22f),
                                    1.00f to Color.White.copy(alpha = if (isDark) 0.54f else 0.68f)
                                ),
                                start = Offset(0f, 0f),
                                end = Offset(size.width, size.height)
                            )

                            onDrawBehind {
                                drawCircle(brush = bodyBrush)
                                drawCircle(brush = glassSheenBrush)
                                drawCircle(
                                    brush = rimBrush,
                                    radius = (size.minDimension - strokePx) / 2f,
                                    style = Stroke(width = strokePx)
                                )
                            }
                        }
                        .testTag("fab_add_game")
                        .clickable(
                            interactionSource = fabInteraction,
                            indication = ripple(bounded = true),
                            role = Role.Button,
                            onClick = onAddGameClick
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    // Subtle 1.dp contrast contour keeps the '+' crisp against bright/dark scrolled content
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = plusContrastShadow,
                        modifier = Modifier
                            .size(28.dp)
                            .graphicsLayer { translationY = 1.dp.toPx() }
                    )
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.cd_add_game_fab),
                        tint = plusTint,
                        modifier = Modifier.size(28.dp)
                    )
                }
            } else {
                FloatingActionButton(
                    onClick = onAddGameClick,
                    shape = RoundedCornerShape(18.dp),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    elevation = FloatingActionButtonDefaults.elevation(
                        defaultElevation = 6.dp,
                        pressedElevation = 10.dp
                    ),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.End))
                        .padding(
                            end = if (isWide) 92.dp else 20.dp,
                            bottom = if (isWide) 18.dp else 96.dp
                        )
                        .size(58.dp)
                        .testTag("fab_add_game")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.cd_add_game_fab),
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }

        // Shared-geometry Liquid Glass fluid morph Sort menu overlay (fallback when not hoisted)
        if (liquid && externalSortMorphState == null) {
            LiquidGlassMorphingSortMenuOverlay(
                visible = sortMenuExpanded,
                morphState = sortMorphState,
                anchorRectInRoot = sortAnchorRect,
                rootBoundsInRoot = homeRootBounds,
                sortOrder = sortOrder,
                onSelectSortOrder = { order ->
                    onSortOrderChange(order)
                    setSortMenuExpanded(false)
                },
                onDismiss = { setSortMenuExpanded(false) }
            )
        }

        // Confirm delete dialog for 1 or multiple selected games
        if (showDeleteConfirm && selectedGames.isNotEmpty()) {
            val isSingle = selectedGames.size == 1
            val dialogTitle = if (isSingle) {
                "Remove ${selectedGames.first().title}?"
            } else {
                "Remove ${selectedGames.size} games?"
            }
            val dialogBody = if (isSingle) {
                "This removes the imported J2ME archive from your local library."
            } else {
                "This removes the ${selectedGames.size} selected J2ME archives from your local library."
            }

            if (liquid) {
                SwiftUiDestructiveAlertDialog(
                    title = dialogTitle,
                    message = dialogBody,
                    confirmLabel = stringResource(R.string.action_remove),
                    cancelLabel = stringResource(R.string.action_cancel),
                    confirmTestTag = "btn_confirm_delete",
                    onConfirm = {
                        onDeleteGames(selectedGames)
                        selectedIds = emptySet()
                        showDeleteConfirm = false
                    },
                    onDismissRequest = { showDeleteConfirm = false }
                )
            } else {
                AdaptiveAppDialog(
                    onDismissRequest = { showDeleteConfirm = false },
                    icon = {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(28.dp)
                        )
                    },
                    title = { Text(dialogTitle) },
                    text = {
                        Text(
                            dialogBody,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    confirmButton = {
                        AdaptiveAppButton(
                            onClick = {
                                onDeleteGames(selectedGames)
                                selectedIds = emptySet()
                                showDeleteConfirm = false
                            },
                            variant = GlassButtonVariant.DESTRUCTIVE,
                            modifier = Modifier.testTag("btn_confirm_delete")
                        ) {
                            Text(stringResource(R.string.action_remove))
                        }
                    },
                    dismissButton = {
                        AdaptiveAppButton(
                            onClick = { showDeleteConfirm = false },
                            variant = GlassButtonVariant.SUBTLE_TEXT
                        ) {
                            Text(stringResource(R.string.action_cancel))
                        }
                    }
                )
            }
        }
    }
}

/**
 * Clean Material 3 Expressive list row for each J2ME game:
 * - Left: small original game icon (48.dp) with selection badge when selected
 * - Middle: Game Name and Vendor Name below it
 * - Top-right corner: Portrait or Landscape orientation icon
 * - Bottom-right corner: Version number
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GameListItemRow(
    game: J2meGame,
    shape: RoundedCornerShape,
    isSelected: Boolean,
    isSelectionMode: Boolean = false,
    showBottomDivider: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val isLandscape = game.resolution.isLandscape
    val liquid = isLiquidGlassStyle()
    val isDark = LocalIsDarkTheme.current

    AdaptiveSelectableCard(
        shape = shape,
        isSelected = isSelected,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("game_card_${game.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Native SwiftUI iOS 26/27 List(selection:) leading circular radio-checkmark
                if (liquid) {
                    AnimatedVisibility(
                        visible = isSelectionMode,
                        enter = expandHorizontally(
                            animationSpec = spring(dampingRatio = 0.78f, stiffness = 480f)
                        ) + fadeIn(),
                        exit = shrinkHorizontally(
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = 520f)
                        ) + fadeOut()
                    ) {
                        val checkPopScale by animateFloatAsState(
                            targetValue = if (isSelected) 1f else 0.92f,
                            animationSpec = spring(dampingRatio = 0.52f, stiffness = 560f),
                            label = "swiftui_game_select_pop_${game.id}"
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .graphicsLayer {
                                        scaleX = checkPopScale
                                        scaleY = checkPopScale
                                    }
                                    .clip(CircleShape)
                                    .then(
                                        if (isSelected) {
                                            Modifier.background(MaterialTheme.colorScheme.primary)
                                        } else {
                                            Modifier.border(
                                                width = 1.75.dp,
                                                color = if (isDark) Color(0xFF48484A) else Color(0xFFC7C7CC),
                                                shape = CircleShape
                                            )
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = stringResource(R.string.cd_selected_game),
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                        }
                    }
                }

                // Left: Small original game icon (KafeME keeps corner badge when selected)
                Box(modifier = Modifier.size(48.dp)) {
                    GameSmallIcon(
                        game = game,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (isSelected && !liquid) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            border = BorderStroke(2.dp, MaterialTheme.colorScheme.secondaryContainer),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(22.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = stringResource(R.string.cd_selected_game),
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))

                // Middle: Game Name + Vendor Name below
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = game.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = when {
                            isSelected && liquid && isDark -> Color.White
                            isSelected && !liquid -> MaterialTheme.colorScheme.onSecondaryContainer
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = game.vendor,
                        style = MaterialTheme.typography.bodyMedium,
                        color = when {
                            isSelected && liquid && isDark -> Color.White.copy(alpha = 0.80f)
                            isSelected && !liquid -> MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                // Right column: Top-right Portrait/Landscape icon, Bottom-right Version number
                Column(
                    modifier = Modifier.height(48.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Icon(
                        imageVector = if (isLandscape) {
                            Icons.Rounded.StayCurrentLandscape
                        } else {
                            Icons.Rounded.StayCurrentPortrait
                        },
                        contentDescription = if (isLandscape) {
                            stringResource(R.string.cd_orientation_landscape)
                        } else {
                            stringResource(R.string.cd_orientation_portrait)
                        },
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp)
                    )

                    Text(
                        text = "v${game.version}",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = when {
                            isSelected && liquid && isDark -> Color.White.copy(alpha = 0.80f)
                            isSelected && !liquid -> MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1
                    )
                }
            }

            if (showBottomDivider) {
                HorizontalDivider(
                    modifier = Modifier.padding(
                        start = if (isSelectionMode) 114.dp else 78.dp,
                        end = 16.dp
                    ),
                    thickness = if (isDark) 0.65.dp else 0.9.dp,
                    color = if (isDark) Color(0xFF38383A) else Color(0xFFC2C2CC)
                )
            }
        }
    }
}

@Composable
private fun GameSmallIcon(
    game: J2meGame,
    modifier: Modifier = Modifier
) {
    val iconShape = RoundedCornerShape(12.dp)

    val importedIconBitmap = remember(game.iconLocalPath) {
        game.iconLocalPath?.let { path ->
            val file = File(path)
            if (file.exists()) BitmapFactory.decodeFile(path)?.asImageBitmap() else null
        }
    }

    if (importedIconBitmap != null) {
        Image(
            bitmap = importedIconBitmap,
            contentDescription = stringResource(R.string.cd_game_cover),
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(iconShape)
        )
    } else {
        Box(
            modifier = modifier
                .clip(iconShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.FolderZip,
                contentDescription = stringResource(R.string.cd_game_cover),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

internal fun segmentedItemShape(index: Int, totalCount: Int): RoundedCornerShape {
    return when {
        totalCount <= 1 -> RoundedCornerShape(24.dp)
        index == 0 -> RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
        index == totalCount - 1 -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 24.dp, bottomEnd = 24.dp)
        else -> RoundedCornerShape(6.dp)
    }
}
