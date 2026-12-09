package com.spotineil.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A screen is wide enough for two panes side by side (tablet, unfolded foldable, landscape). */
private const val TwoPaneWidthDp = 600

/** True when the window is wide enough to show a list and a detail pane at the same time. */
@Composable
fun IsTwoPane(): Boolean = LocalConfiguration.current.screenWidthDp >= TwoPaneWidthDp

/**
 * List on the left, detail on the right, when the window is wide enough; otherwise just the list.
 * The caller's modifier is applied once, to the whole layout.
 */
@Composable
fun AdaptivePaneLayout(
    listPane: @Composable () -> Unit,
    detailPane: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    listPaneWidth: Dp = 360.dp,
) {
    if (!IsTwoPane()) {
        Box(modifier.fillMaxSize()) { listPane() }
        return
    }
    Row(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxHeight().width(listPaneWidth).padding(16.dp)) { listPane() }
        Box(
            Modifier.fillMaxHeight().width(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant)
        )
        Box(Modifier.fillMaxHeight().weight(1f).padding(16.dp)) { detailPane() }
    }
}
