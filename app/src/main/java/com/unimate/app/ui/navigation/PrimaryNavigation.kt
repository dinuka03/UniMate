package com.unimate.app.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

@Composable
internal fun PrimaryNavigation(
    selected: Destination?,
    modifier: Modifier = Modifier,
    onSelect: (Destination) -> Unit,
) {
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        BoxWithConstraints(Modifier.windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
        )) {
            val density = LocalDensity.current
            val labelStyle = MaterialTheme.typography.labelSmall.copy(letterSpacing = TextUnit.Unspecified)
            val measurer = rememberTextMeasurer()
            val labels = primaryDestinations.map { stringResource(it.label) }
            val labelWidth = with(density) { (maxWidth / primaryDestinations.size - 6.dp).toPx() }
            val largeText = density.fontScale >= 1.30f
            val labelsFit = labels.all { measurer.measure(it, style = labelStyle, maxLines = 1).size.width <= labelWidth }
            val rows = if (!labelsFit || maxWidth < 288.dp || (largeText && maxWidth < 420.dp)) {
                primaryDestinations.chunked(3)
            } else {
                listOf(primaryDestinations)
            }
            Column(Modifier.selectableGroup()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                rows.forEach { destinations ->
                    Row(Modifier.fillMaxWidth()) {
                        destinations.forEach { tab ->
                            val active = selected == tab
                            val colors = MaterialTheme.colorScheme
                            val ink = if (active) colors.primary else colors.onSurfaceVariant
                            Column(
                                Modifier.weight(1f).heightIn(min = 50.dp)
                                    .testTag("primary:${tab.name}")
                                    .selectable(active, role = Role.Tab, onClick = { onSelect(tab) })
                                    .padding(horizontal = 3.dp, vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
                            ) {
                                Box(
                                    Modifier.background(
                                        if (active) colors.primaryContainer else Color.Transparent,
                                        MaterialTheme.shapes.small,
                                    ).padding(horizontal = 9.dp, vertical = 2.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(painterResource(requireNotNull(tab.icon)), null, Modifier.size(19.dp),
                                        tint = if (active) colors.onPrimaryContainer else ink)
                                }
                                Text(stringResource(tab.label), style = labelStyle, color = ink, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
            }
        }
    }
}
