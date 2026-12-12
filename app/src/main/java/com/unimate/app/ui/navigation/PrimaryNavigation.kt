package com.unimate.app.ui.navigation

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
internal fun PrimaryNavigation(
    selected: Destination?,
    modifier: Modifier = Modifier,
    onSelect: (Destination) -> Unit,
) {
    BoxWithConstraints(
        modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        val density = LocalDensity.current
        val labelStyle = MaterialTheme.typography.labelSmall
        val measurer = rememberTextMeasurer()
        val labels = primaryDestinations.map { stringResource(it.label) }
        val labelWidth = with(density) { (maxWidth / primaryDestinations.size - 8.dp).toPx() }
        val largeText = LocalDensity.current.fontScale >= 1.30f
        val labelsFit = labels.all { measurer.measure(it, style = labelStyle, maxLines = 1).size.width <= labelWidth }
        val rows = if (!labelsFit || maxWidth < 288.dp || (largeText && maxWidth < 420.dp)) {
            primaryDestinations.chunked(3)
        } else {
            listOf(primaryDestinations)
        }
        Column {
            rows.forEachIndexed { index, destinations ->
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    windowInsets = if (index == rows.lastIndex) NavigationBarDefaults.windowInsets else WindowInsets(0, 0, 0, 0),
                ) {
                    destinations.forEach { tab ->
                        NavigationBarItem(
                            modifier = Modifier.testTag("primary:${tab.name}"),
                            selected = selected == tab,
                            onClick = { onSelect(tab) },
                            icon = { Icon(painterResource(requireNotNull(tab.icon)), contentDescription = null) },
                            label = {
                                Text(
                                    stringResource(tab.label),
                                    style = labelStyle,
                                    textAlign = TextAlign.Center,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}
