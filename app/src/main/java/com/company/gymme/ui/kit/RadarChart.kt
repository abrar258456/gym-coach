package com.company.gymme.ui.kit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.company.gymme.ui.theme.GymTheme
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** One axis of a [RadarChart]: its label, its value and the value of the previous period (null when there is none). */
data class RadarAxis(val label: String, val value: Int, val previous: Int?)

object RadarGeometry {
    /** Unit vector of axis [index] of [count]: the first points up, then clockwise (screen coordinates, y down). */
    fun direction(index: Int, count: Int): Offset {
        val angle = -PI / 2 + 2 * PI * index / count
        return Offset(cos(angle).toFloat(), sin(angle).toFloat())
    }

    /** The polygon of [values] scaled to [radius] around [center]; null when every value is 0. */
    fun polygon(values: List<Int>, scaleMax: Int, center: Offset, radius: Float): List<Offset>? {
        if (values.all { it == 0 }) return null
        val scale = scaleMax.coerceAtLeast(1).toFloat()
        return values.mapIndexed { i, v ->
            center + direction(i, values.size) * (radius * (v / scale).coerceIn(0f, 1f))
        }
    }
}

private const val RINGS = 4
private const val ASPECT_RATIO = 1.15f

/**
 * A radar of [axes] (first on top, then clockwise), never mirrored: four rings up to [scaleMax], the previous period as
 * a dashed outline and the current one filled; each axis end shows its label and its value.
 */
@Composable
fun RadarChart(axes: List<RadarAxis>, scaleMax: Int, contentDescription: String, modifier: Modifier = Modifier) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val colors = GymTheme.colors
    val labelStyle = MaterialTheme.typography.labelMedium.copy(color = colors.info)
    val countStyle = MaterialTheme.typography.titleMedium.copy(color = colors.accentText)
    // The chart is a picture: Arabic keeps the same axis order.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        val measurer = rememberTextMeasurer()
        val description = contentDescription
        Canvas(
            modifier
                .fillMaxWidth()
                .aspectRatio(ASPECT_RATIO)
                .semantics { this.contentDescription = description },
        ) {
            if (axes.size < 3) return@Canvas
            val blocks = axes.map { axis ->
                LabelBlock(
                    label = measure(measurer, axis.label, labelStyle, size.width / 3),
                    count = measure(measurer, String.format(Locale.ROOT, "%d", axis.value), countStyle, size.width / 3),
                )
            }
            val gap = 6.dp.toPx()
            val center = Offset(size.width / 2, size.height / 2)
            val radius = fittingRadius(axes.size, blocks, center, gap)
            val n = axes.size

            for (ring in 1..RINGS) {
                val r = radius * ring / RINGS
                drawClosed(List(n) { center + RadarGeometry.direction(it, n) * r }, Stroke(1.dp.toPx()), gridColor)
            }
            for (i in 0 until n) {
                drawLine(gridColor, center, center + RadarGeometry.direction(i, n) * radius, strokeWidth = 1.dp.toPx())
            }

            // Only when some previous value is above 0: the polygon is null otherwise.
            RadarGeometry.polygon(axes.map { it.previous ?: 0 }, scaleMax, center, radius)?.let { points ->
                val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
                drawClosed(points, Stroke(1.5.dp.toPx(), pathEffect = dash), colors.info)
            }
            RadarGeometry.polygon(axes.map { it.value }, scaleMax, center, radius)?.let { points ->
                drawPath(path(points), colors.accent.copy(alpha = 0.25f))
                drawClosed(points, Stroke(2.5.dp.toPx()), colors.accentText)
                points.forEach { drawCircle(colors.accentText, radius = 3.5.dp.toPx(), center = it) }
            }

            blocks.forEachIndexed { i, block -> drawBlock(block, RadarGeometry.direction(i, n), center, radius + gap) }
        }
    }
}

private class LabelBlock(val label: TextLayoutResult, val count: TextLayoutResult) {
    val width: Float get() = max(label.size.width, count.size.width).toFloat()
    val height: Float get() = (label.size.height + count.size.height).toFloat()
}

private fun measure(measurer: TextMeasurer, text: String, style: TextStyle, maxWidth: Float): TextLayoutResult =
    measurer.measure(
        text, style, overflow = TextOverflow.Ellipsis, maxLines = 1,
        constraints = Constraints(maxWidth = maxWidth.toInt().coerceAtLeast(1)),
    )

/** How far a label block leans away from the axis end: -1 (before), 0 (centred) or 1 (after). */
private fun side(component: Float): Int = when {
    component > 0.3f -> 1
    component < -0.3f -> -1
    else -> 0
}

/** The top-left corner of [block] placed outside [anchor] in direction [dir]. */
private fun blockOrigin(block: LabelBlock, dir: Offset, anchor: Offset): Offset {
    val x = when (side(dir.x)) {
        1 -> anchor.x
        -1 -> anchor.x - block.width
        else -> anchor.x - block.width / 2
    }
    val y = when (side(dir.y)) {
        1 -> anchor.y
        -1 -> anchor.y - block.height
        else -> anchor.y - block.height / 2
    }
    return Offset(x, y)
}

/** The largest radius that leaves room for every label block inside the canvas. */
private fun DrawScope.fittingRadius(n: Int, blocks: List<LabelBlock>, center: Offset, gap: Float): Float {
    var radius = min(center.x, center.y)
    blocks.forEachIndexed { i, block ->
        val dir = RadarGeometry.direction(i, n)
        // Room the block needs beyond the axis end, horizontally and vertically.
        val needX = when (side(dir.x)) { 0 -> block.width / 2; else -> block.width }
        val needY = when (side(dir.y)) { 0 -> block.height / 2; else -> block.height }
        if (abs(dir.x) > 0.01f) radius = min(radius, (center.x - needX) / abs(dir.x) - gap)
        if (abs(dir.y) > 0.01f) radius = min(radius, (center.y - needY) / abs(dir.y) - gap)
    }
    return radius.coerceAtLeast(min(size.width, size.height) / 6)
}

private fun DrawScope.drawBlock(block: LabelBlock, dir: Offset, center: Offset, distance: Float) {
    val origin = blockOrigin(block, dir, center + dir * distance)
    // Kept inside the canvas when the space is tight.
    val x = origin.x.coerceIn(0f, max(0f, size.width - block.width))
    val y = origin.y.coerceIn(0f, max(0f, size.height - block.height))
    drawText(block.label, topLeft = Offset(x + (block.width - block.label.size.width) / 2, y))
    drawText(block.count, topLeft = Offset(x + (block.width - block.count.size.width) / 2, y + block.label.size.height))
}

private fun path(points: List<Offset>): Path = Path().apply {
    moveTo(points[0].x, points[0].y)
    for (p in points.drop(1)) lineTo(p.x, p.y)
    close()
}

private fun DrawScope.drawClosed(points: List<Offset>, stroke: Stroke, color: Color) {
    drawPath(path(points), color, style = stroke)
}
