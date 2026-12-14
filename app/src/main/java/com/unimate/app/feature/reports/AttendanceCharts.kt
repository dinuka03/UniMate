package com.unimate.app.feature.reports

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.unimate.app.R
import com.unimate.app.ui.components.Panel
import com.unimate.app.ui.components.SectionHeader
import com.unimate.app.ui.components.SupportingText

data class ChartValue(val label: String, val value: Int, val color: Color, val displayValue: String = value.toString())

enum class AttendanceChart { DONUT, BAR, LINE }

@Composable
fun ChartPanel(title: String, type: AttendanceChart, values: List<ChartValue>, emptyText: String? = null) {
    Panel(compact = true) {
        SectionHeader(title)
        if (values.isEmpty() || (type == AttendanceChart.DONUT && values.none { it.value > 0 })) {
            SupportingText(emptyText ?: stringResource(R.string.reports_empty))
        } else {
            val grid = MaterialTheme.colorScheme.outlineVariant
            ChartLayout(type == AttendanceChart.DONUT, chart = { modifier ->
                Canvas(modifier.height(if (type == AttendanceChart.DONUT) 112.dp else 136.dp)) {
                    when (type) {
                        AttendanceChart.DONUT -> drawDonut(values)
                        AttendanceChart.BAR -> drawSeries(values, grid, false)
                        AttendanceChart.LINE -> drawSeries(values, grid, true)
                    }
                }
            }) {
                values.forEach { value ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(9.dp).background(value.color, CircleShape))
                        Text(
                            stringResource(R.string.chart_value, value.label, value.displayValue),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ChartLayout(donut: Boolean, chart: @Composable (Modifier) -> Unit, labels: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (donut && maxWidth >= 300.dp && LocalDensity.current.fontScale <= 1.25f) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                chart(Modifier.weight(1f))
                Column(Modifier.weight(1.65f), verticalArrangement = Arrangement.spacedBy(3.dp)) { labels() }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                chart(Modifier.fillMaxWidth())
                labels()
            }
        }
    }
}

private fun DrawScope.drawDonut(values: List<ChartValue>) {
    val total = values.sumOf { it.value.coerceAtLeast(0).toLong() }.toFloat()
    val diameter = size.minDimension * .74f
    val topLeft = Offset(center.x - diameter / 2, center.y - diameter / 2)
    var start = -90f
    values.filter { it.value > 0 }.forEach { value ->
        val sweep = 360f * (value.value / total)
        drawArc(
            value.color, start, sweep, useCenter = false, topLeft = topLeft,
            size = Size(diameter, diameter), style = Stroke(width = diameter * .20f),
        )
        start += sweep
    }
}

private fun DrawScope.drawSeries(values: List<ChartValue>, grid: Color, line: Boolean) {
    val baseline = size.height * .9f
    val height = baseline * .86f
    val maximum = values.maxOf { it.value }.coerceAtLeast(1)
    val slot = size.width / values.size
    repeat(5) { index ->
        val y = baseline - index * height / 4
        drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
    }
    val points = values.mapIndexed { index, value ->
        Offset(slot * (index + .5f), baseline - height * value.value.coerceAtLeast(0) / maximum)
    }
    points.forEachIndexed { index, point ->
        val color = values[index].color
        if (line) {
            if (index > 0) drawLine(color, points[index - 1], point, strokeWidth = 3.dp.toPx())
            drawCircle(color, radius = 4.dp.toPx(), center = point)
        } else {
            drawRoundRect(
                color, topLeft = Offset(point.x - slot * .28f, point.y),
                size = Size(slot * .56f, baseline - point.y),
                cornerRadius = CornerRadius(4.dp.toPx()),
            )
        }
    }
}
