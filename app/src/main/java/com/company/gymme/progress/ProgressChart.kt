package com.company.gymme.progress

import android.text.format.DateFormat
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberBottom
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberStart
import com.patrykandpatrick.vico.compose.cartesian.layer.point
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLine
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoScrollState
import com.patrykandpatrick.vico.compose.common.ProvideVicoTheme
import com.patrykandpatrick.vico.compose.common.component.rememberShapeComponent
import com.patrykandpatrick.vico.compose.common.fill
import com.patrykandpatrick.vico.compose.m3.common.rememberM3VicoTheme
import com.patrykandpatrick.vico.core.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.core.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.core.cartesian.data.CartesianChartModel
import com.patrykandpatrick.vico.core.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.core.cartesian.data.CartesianLayerRangeProvider
import com.patrykandpatrick.vico.core.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.core.cartesian.data.lineSeries
import com.patrykandpatrick.vico.core.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.core.common.shape.CorneredShape
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/** Axis maths kept out of Compose so it stays simple to read. */
internal object ChartScale {
    /** Days between two bottom labels so that at most [MAX_X_LABELS] labels fit the date span. */
    fun labelSpacing(first: LocalDate, last: LocalDate): Int {
        val span = (last.toEpochDay() - first.toEpochDay()).toInt()
        return max(1, ceil(span / (MAX_X_LABELS - 1).toDouble()).toInt())
    }

    /** A y range with some room around the values, never below 0. */
    fun yRange(values: List<Double>): Pair<Double, Double> {
        val min = values.min()
        val max = values.max()
        val pad = max((max - min) * 0.2, 1.0)
        return floor(max(0.0, min - pad)) to ceil(max + pad)
    }

    /** A whole-number step between y labels giving at most [MAX_Y_LABELS] labels over [minY]..[maxY]. */
    fun wholeStep(minY: Double, maxY: Double): Double = max(1.0, ceil((maxY - minY) / (MAX_Y_LABELS - 1)))

    private const val MAX_X_LABELS = 4
}

/**
 * A line chart of [points] (date, value), oldest first, with time running left to right in every language.
 * [formatValue] formats a y value for the axis (Latin digits); [description] is read by TalkBack. With
 * [wholeNumbers] the y labels fall on whole values only (e.g. centimetres).
 * [highlighted] points (e.g. records) get a larger dot in the tertiary colour.
 * Call it with at least 2 points; the caller shows a hint otherwise.
 */
@Composable
fun ProgressChart(
    points: List<Pair<LocalDate, Double>>,
    formatValue: (Double) -> String,
    description: String,
    modifier: Modifier = Modifier,
    wholeNumbers: Boolean = false,
    highlighted: List<Pair<LocalDate, Double>> = emptyList(),
) {
    val producer = remember { CartesianChartModelProducer() }
    LaunchedEffect(points, highlighted) {
        producer.runTransaction {
            lineSeries {
                series(points.map { it.first.toEpochDay() }, points.map { it.second })
                // A second series draws only larger dots (no line) on the highlighted points.
                if (highlighted.isNotEmpty()) series(highlighted.map { it.first.toEpochDay() }, highlighted.map { it.second })
            }
        }
    }
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "dMMM"), locale)
            .withDecimalStyle(DecimalStyle.STANDARD)
    }
    val spacing = ChartScale.labelSpacing(points.first().first, points.last().first)
    val (minY, maxY) = ChartScale.yRange(points.map { it.second })
    val color = MaterialTheme.colorScheme.primary
    val line = LineCartesianLayer.rememberLine(
        fill = remember(color) { LineCartesianLayer.LineFill.single(fill(color)) },
        pointProvider = LineCartesianLayer.PointProvider.single(
            LineCartesianLayer.point(rememberShapeComponent(fill(color), CorneredShape.Pill), 8.dp),
        ),
    )
    val highlightColor = MaterialTheme.colorScheme.tertiary
    val highlightLine = LineCartesianLayer.rememberLine(
        fill = remember { LineCartesianLayer.LineFill.single(fill(Color.Transparent)) },
        pointProvider = LineCartesianLayer.PointProvider.single(
            LineCartesianLayer.point(rememberShapeComponent(fill(highlightColor), CorneredShape.Pill), 14.dp),
        ),
    )
    // Charts read left to right (time) even in Arabic.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        ProvideVicoTheme(rememberM3VicoTheme()) {
            CartesianChartHost(
                chart = rememberCartesianChart(
                    rememberLineCartesianLayer(
                        lineProvider = if (highlighted.isEmpty()) {
                            LineCartesianLayer.LineProvider.series(line)
                        } else {
                            LineCartesianLayer.LineProvider.series(line, highlightLine)
                        },
                        rangeProvider = remember(minY, maxY) { CartesianLayerRangeProvider.fixed(minY = minY, maxY = maxY) },
                    ),
                    startAxis = VerticalAxis.rememberStart(
                        valueFormatter = remember(formatValue) { CartesianValueFormatter { _, value, _ -> formatValue(value) } },
                        itemPlacer = remember(wholeNumbers, minY, maxY) {
                            if (wholeNumbers) {
                                val step = ChartScale.wholeStep(minY, maxY)
                                VerticalAxis.ItemPlacer.step({ step })
                            } else {
                                VerticalAxis.ItemPlacer.count({ MAX_Y_LABELS })
                            }
                        },
                    ),
                    bottomAxis = HorizontalAxis.rememberBottom(
                        valueFormatter = remember(dateFormatter) {
                            CartesianValueFormatter { _, value, _ -> dateFormatter.format(LocalDate.ofEpochDay(value.toLong())) }
                        },
                        itemPlacer = remember(spacing) { HorizontalAxis.ItemPlacer.aligned(spacing = { spacing }) },
                    ),
                    getXStep = ONE_DAY_STEP,
                ),
                modelProducer = producer,
                // No scrolling: the whole history fits the width.
                scrollState = rememberVicoScrollState(scrollEnabled = false),
                animateIn = false,
                modifier = modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .semantics { contentDescription = description },
            )
        }
    }
}

private const val MAX_Y_LABELS = 5

// One x step per day, so the spacing between points reflects time.
private val ONE_DAY_STEP: (CartesianChartModel) -> Double = { 1.0 }
