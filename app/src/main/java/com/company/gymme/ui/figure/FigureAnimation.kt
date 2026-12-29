package com.company.gymme.ui.figure

import android.content.Context
import android.provider.Settings
import android.util.Log
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.ui.theme.GymTheme
import java.io.IOException
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val RATIO = 1.6f
private const val OUTLINE = 30f // both edges of an outlined line, in tenths of a unit
private const val MAX_STEP_MS = 64L // after a pause of the app the figure goes on where it was

private sealed interface FigureLoad {
    data object Loading : FigureLoad
    data object Missing : FigureLoad
    class Ready(val figure: Figure) : FigureLoad
}

private suspend fun loadFigure(context: Context, exerciseId: String): FigureLoad = withContext(Dispatchers.IO) {
    try {
        FigureLoad.Ready(Figure.parse(context.assets.open("animations/$exerciseId.json").bufferedReader().use { it.readText() }))
    } catch (e: IOException) {
        Log.w("FigureAnimation", "No animation for $exerciseId", e)
        FigureLoad.Missing
    } catch (e: IllegalArgumentException) {
        Log.w("FigureAnimation", "Unreadable animation for $exerciseId", e)
        FigureLoad.Missing
    }
}

/** True when the phone is set to "remove animations". */
private fun animationsOff(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

/**
 * The moving body of an exercise with its working muscles in colour, and its tempo below. A tap pauses it.
 * With animations removed on the phone it shows the key positions side by side. Never mirrored in Arabic. Shows nothing
 * for an exercise without a drawing.
 */
@Composable
fun FigureAnimation(exerciseId: String, exerciseName: String, modifier: Modifier = Modifier) {
    // Another exercise in the same place starts from nothing: no old drawing, no old pause.
    key(exerciseId) { ExerciseFigure(exerciseId, exerciseName, modifier) }
}

@Composable
private fun ExerciseFigure(exerciseId: String, exerciseName: String, modifier: Modifier) {
    val context = LocalContext.current.applicationContext
    val load by produceState<FigureLoad>(FigureLoad.Loading, exerciseId) { value = loadFigure(context, exerciseId) }
    if (load == FigureLoad.Missing) return
    val figure = (load as? FigureLoad.Ready)?.figure
    val still = remember { animationsOff(context) }
    val description = stringResource(R.string.figure_cd, exerciseName)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val panel = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(GymTheme.colors.raised)
        when {
            figure == null -> Box(panel.aspectRatio(RATIO))
            still -> StillFigure(figure, panel.semantics { contentDescription = description })
            else -> MovingFigure(figure, description, panel)
        }
        // The line keeps its place while the drawing loads, so nothing below moves.
        Text(
            figure?.let { tempoText(it) }.orEmpty(),
            style = MaterialTheme.typography.bodyMedium,
            color = GymTheme.colors.textDim,
        )
    }
}

@Composable
private fun MovingFigure(figure: Figure, description: String, modifier: Modifier) {
    var playing by rememberSaveable { mutableStateOf(true) }
    // Read only while drawing, so a new frame redraws the figure without composing anything again.
    val elapsed = remember(figure) { mutableLongStateOf(0L) }
    LaunchedEffect(figure, playing) {
        if (!playing) return@LaunchedEffect
        var before = withInfiniteAnimationFrameMillis { it }
        while (true) {
            withInfiniteAnimationFrameMillis { now ->
                elapsed.longValue += (now - before).coerceIn(0, MAX_STEP_MS)
                before = now
            }
        }
    }
    Box(
        modifier
            .aspectRatio(RATIO)
            .clickable(
                onClickLabel = stringResource(if (playing) R.string.figure_pause else R.string.figure_play),
                role = Role.Button,
            ) { playing = !playing }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        FigureCanvas(figure, { figure.positionAt(elapsed.longValue) }, Modifier.fillMaxSize())
        if (!playing) {
            Box(
                Modifier.size(56.dp).background(GymTheme.colors.accent, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = GymTheme.colors.onAccent)
            }
        }
    }
}

@Composable
private fun StillFigure(figure: Figure, modifier: Modifier) {
    Row(modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        figure.stillPositions().forEach { position ->
            FigureCanvas(figure, { position }, Modifier.weight(1f).aspectRatio(RATIO))
        }
    }
}

@Composable
private fun FigureCanvas(figure: Figure, position: () -> Float, modifier: Modifier) {
    val g = GymTheme.colors
    val background = g.raised
    val tones = listOf(
        lerp(g.raised, g.textDim, 0.7f),
        MaterialTheme.colorScheme.onSurface,
        g.bodyMain,
        g.bodySecond,
        lerp(g.bodyBase, g.textDim, 0.25f),
        g.bodyBase,
        background,
    )
    val path = remember { Path() }
    val points = remember(figure) { FloatArray(figure.frames[0].size) }
    Canvas(modifier) {
        figure.pointsAt(position(), points)
        drawFigure(figure, points, tones, background, path)
    }
}

/** Turns [points] into pixels and draws them. */
private fun DrawScope.drawFigure(
    figure: Figure,
    points: FloatArray,
    tones: List<Color>,
    background: Color,
    path: Path,
) {
    val scale = minOf(size.width / figure.box[0], size.height / figure.box[1])
    val left = (size.width - figure.box[0] * scale) / 2
    val top = (size.height - figure.box[1] * scale) / 2
    for (i in points.indices) points[i] = (if (i % 2 == 0) left else top) + points[i] * scale
    fun at(i: Int) = Offset(points[2 * i], points[2 * i + 1])
    var first = 0
    for (stroke in figure.draw) {
        fun line(width: Float, color: Color) {
            if (stroke.points == 1) drawCircle(color, width * scale / 2, at(first))
            for (i in first until first + stroke.points - 1) {
                drawLine(color, at(i), at(i + 1), width * scale, StrokeCap.Round)
            }
        }
        val color = tones[stroke.tone.coerceIn(tones.indices)]
        if (stroke.style == 2) {
            path.smooth(points, first, stroke.points)
            // The gap between two muscles, or around a limb in front of the body.
            drawPath(path, background, style = Stroke(stroke.width * scale, join = StrokeJoin.Round))
            drawPath(path, color)
        } else if (stroke.style == 1) {
            line(stroke.width + OUTLINE / 2, color)
            line(stroke.width - OUTLINE / 2, background)
        } else {
            line(stroke.width.toFloat(), color)
        }
        first += stroke.points
    }
}

/** A closed curve through [count] of the x, y [points], from the one at [first]. */
private fun Path.smooth(points: FloatArray, first: Int, count: Int) {
    rewind()
    moveTo(points[2 * first], points[2 * first + 1])
    for (i in 0 until count) {
        val before = 2 * (first + (i + count - 1) % count)
        val from = 2 * (first + i)
        val to = 2 * (first + (i + 1) % count)
        val after = 2 * (first + (i + 2) % count)
        cubicTo(
            points[from] + (points[to] - points[before]) / 6,
            points[from + 1] + (points[to + 1] - points[before + 1]) / 6,
            points[to] - (points[after] - points[from]) / 6,
            points[to + 1] - (points[after + 1] - points[from + 1]) / 6,
            points[to],
            points[to + 1],
        )
    }
}

@Composable
private fun tempoText(figure: Figure): String {
    val (go, hold, back) = figure.tempoMs
    return when {
        figure.mode == FigureMode.HOLD -> stringResource(R.string.figure_hold)
        figure.mode == FigureMode.LOOP -> stringResource(R.string.figure_loop)
        hold == 0 -> stringResource(R.string.figure_tempo, seconds(go), seconds(back))
        else -> stringResource(R.string.figure_tempo_hold, seconds(go), seconds(hold), seconds(back))
    }
}

/** "2" or "1.5", with Latin digits in every language. */
internal fun seconds(ms: Int): String = BigDecimal(ms).movePointLeft(3).stripTrailingZeros().toPlainString()
