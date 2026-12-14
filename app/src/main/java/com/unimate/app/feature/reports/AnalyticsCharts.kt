package com.unimate.app.feature.reports

import com.unimate.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unimate.app.domain.analytics.TrendPoint
import com.unimate.app.ui.components.Panel
import com.unimate.app.ui.components.SectionHeader
import com.unimate.app.ui.components.SupportingText
import kotlin.math.atan2
import kotlin.math.hypot

data class ChartSlice(val label: String, val count: Int, val color: Color)

@Composable
fun CompositionChart(title: String, slices: List<ChartSlice>, onSlice: (Int) -> Unit) {
    val selectSlice by rememberUpdatedState(onSlice)
    val total = slices.sumOf { it.count }
    val arcs = slices.map { if (total == 0) 0f else 360f * it.count / total }
    Panel(compact = true) {
        SectionHeader(title)
        if (total == 0) SupportingText(stringResource(R.string.ui_no_sessions_in_this_selection))
        ChartLayout(donut = total > 0, chart = { modifier ->
            if (total > 0) Canvas(modifier.height(112.dp)
                .semantics { contentDescription = slices.joinToString { "${it.label} ${it.count}" } }
                .pointerInput(arcs) {
                    detectTapGestures { at ->
                        val x = at.x - size.width / 2f
                        val y = at.y - size.height / 2f
                        val radius = minOf(size.width, size.height) * .36f
                        if (hypot(x,y) in radius * .78f..radius * 1.22f) {
                            val angle = (Math.toDegrees(atan2(y,x).toDouble()) + 450) % 360
                            var next = 0f
                            val index = arcs.indexOfFirst { next += it; next > angle }
                            if (index >= 0) selectSlice(index)
                        }
                    }
                }) {
                val diameter = size.minDimension * .72f
                val corner = Offset(center.x - diameter/2, center.y - diameter/2)
                var degrees = -90f
                slices.forEachIndexed { index, slice ->
                    val sweep = arcs[index]
                    if (sweep > 0) drawArc(slice.color, degrees, sweep, false,
                        topLeft = corner, size = Size(diameter, diameter), style = Stroke(diameter * .20f))
                    degrees += sweep
                }
            }
        }) {
            slices.forEachIndexed { index, slice ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = slice.count > 0) { onSlice(index) },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(10.dp).background(slice.color, CircleShape))
                    Text(slice.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(if (total == 0) "0" else "${slice.count} · ${percent(slice.count * 100.0 / total)}")
                }
            }
        }
    }
}

@Composable
fun ComparisonBar(value: Double?, target: Int, color: Color, description: String? = null) {
    if (value == null) {
        SupportingText(stringResource(R.string.report_unavailable_target, targetLabel(target)))
        return
    }
    val track = MaterialTheme.colorScheme.surfaceVariant
    val marker = MaterialTheme.colorScheme.onSurface
    val markerOutline = MaterialTheme.colorScheme.surface
    val label = description ?: stringResource(R.string.report_bar_description, percent(value), targetLabel(target))
    Canvas(Modifier.fillMaxWidth().height(12.dp).semantics { contentDescription = label }) {
        drawRect(track)
        drawRect(color, size = Size((size.width * value / 100).toFloat(), size.height))
        val x = (size.width * target / 10_000f).coerceIn(0f, size.width - 1f)
        drawLine(markerOutline, Offset(x,0f), Offset(x,size.height), 4.dp.toPx())
        drawLine(marker, Offset(x,0f), Offset(x,size.height), 2.dp.toPx())
    }
}

@Composable
fun TrendGraph(points: List<TrendPoint>, cumulative: Boolean) {
    val color = MaterialTheme.colorScheme.primary
    val axis = MaterialTheme.colorScheme.outlineVariant
    val visible = points.takeLast(52)
    val rates = visible.map { if (cumulative) it.cumulative else it.period }
    if (rates.all { it == null }) {
        SupportingText(stringResource(R.string.ui_no_confirmed_attendance_in_these_periods))
        return
    }
    val description = stringResource(if (cumulative) R.string.ui_cumulative_attendance_chart_values_follow_below
        else R.string.ui_period_attendance_chart_values_follow_below)
    Canvas(Modifier.fillMaxWidth().height(135.dp).semantics { contentDescription = description }) {
        val bottom = size.height - 8.dp.toPx()
        val height = bottom - 8.dp.toPx()
        val step = size.width / visible.size
        for (index in 0..4) {
            val y = bottom - height * index / 4
            drawLine(axis, Offset(0f,y), Offset(size.width,y))
        }
        var previous: Offset? = null
        rates.forEachIndexed { index, rate ->
            val point = rate?.let { Offset(step * (index + .5f), bottom - (height * it / 100).toFloat()) }
            if (point != null) {
                previous?.let { drawLine(color, it, point, 2.dp.toPx()) }
                drawCircle(color, 3.dp.toPx(), point)
            }
            previous = point
        }
    }
}
