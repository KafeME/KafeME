package com.example.ui.theme

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Returns true on landscape phones, foldables unfolded, and tablets (portrait or landscape).
 */
@Composable
fun isHorizontalOrTabletLayout(): Boolean {
    val configuration = LocalConfiguration.current
    return configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
        configuration.screenWidthDp >= 600
}

/**
 * Returns true on larger tablets / wide desktop-class screens where 3 columns fit comfortably.
 */
@Composable
fun isExpandedTabletLayout(): Boolean {
    val configuration = LocalConfiguration.current
    return configuration.screenWidthDp >= 960
}

/**
 * Trailing safe clearance reserved for the vertical bottom-right icon navigation rail
 * when [isHorizontalOrTabletLayout] is active.
 */
val HorizontalNavRailEndClearance: Dp = 90.dp
