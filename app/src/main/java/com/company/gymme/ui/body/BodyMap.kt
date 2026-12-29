package com.company.gymme.ui.body

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.exercise.labelRes
import com.company.gymme.exercise.model.Muscle
import com.company.gymme.profile.model.Sex
import com.company.gymme.ui.theme.GymTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One ready-to-draw view: a single path per muscle, and one for the rest of the body. */
private class BodyDrawing(val sex: Sex, val box: BodyBox, val parts: List<Pair<Muscle?, Path>>)

/** The four views, read and parsed once per process. */
private object BodyDrawings {
    @Volatile var ready: List<BodyDrawing>? = null
        private set

    private val mutex = Mutex()

    /** Several maps can ask at once: only the first one reads the file. */
    suspend fun load(context: Context): List<BodyDrawing> = ready ?: mutex.withLock {
        ready ?: withContext(Dispatchers.IO) { read(context) }.also { ready = it }
    }

    private fun read(context: Context): List<BodyDrawing> {
        val text = context.assets.open(BodyShapes.ASSET).bufferedReader().use { it.readText() }
        return BodyShapes.parse(text).sortedBy { it.side }.map { view ->
            BodyDrawing(view.sex, view.box, view.parts.map { it.muscle to pathOf(it.paths) })
        }
    }

    private fun pathOf(data: List<String>) = Path().apply {
        data.forEach { addPath(PathParser().parsePathString(it).toPath()) }
    }
}

// Two bodies side by side, each at most half as wide as tall, with a small gap.
private const val ASPECT = 1.06f

/**
 * The body from the front, then from the back, with each muscle in [colorOf] (null: at rest, [base]). Give it a
 * height; the width follows. Never mirrored in Arabic. While [sex] or the outline is not known yet the space stays
 * empty. A null [description] means the text next to it already says the same.
 */
@Composable
fun BodyMap(
    sex: Sex?,
    colorOf: (Muscle) -> Color?,
    description: String?,
    modifier: Modifier = Modifier,
    base: Color = GymTheme.colors.bodyBase,
) {
    val context = LocalContext.current.applicationContext
    val drawings by produceState(BodyDrawings.ready) { value = BodyDrawings.load(context) }
    val semantics = if (description == null) {
        Modifier
    } else {
        Modifier.semantics {
            contentDescription = description
            role = Role.Image
        }
    }
    Canvas(modifier.aspectRatio(ASPECT, matchHeightConstraintsFirst = true).then(semantics)) {
        val views = drawings?.filter { it.sex == sex }.orEmpty()
        val slot = size.width / 2
        views.forEachIndexed { index, view ->
            val scale = minOf(size.height / view.box.height, slot / view.box.width)
            withTransform({
                translate(
                    left = slot * index + (slot - view.box.width * scale) / 2,
                    top = (size.height - view.box.height * scale) / 2,
                )
                scale(scale, scale, pivot = Offset.Zero)
                translate(-view.box.x, -view.box.y)
            }) {
                view.parts.forEach { (muscle, path) -> drawPath(path, muscle?.let(colorOf) ?: base) }
            }
        }
    }
}

// The narrowest column that still fits words such as "Quadriceps" next to a map, at the normal text size.
private val MIN_TEXT_WIDTH = 105.dp

/**
 * A map of [mapWidth] with its [text] beside it, or under each other when the text would be too narrow (small phone or
 * large text). [mapFirst] puts the map at the start or on top.
 */
@Composable
fun BesideBodyMap(
    mapWidth: Dp,
    map: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    mapFirst: Boolean = true,
    text: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier) {
        val gap = 16.dp
        if (maxWidth < mapWidth + gap + MIN_TEXT_WIDTH * LocalDensity.current.fontScale) {
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                if (mapFirst) map()
                text()
                if (!mapFirst) map()
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
                if (mapFirst) map()
                Box(Modifier.weight(1f)) { text() }
                if (!mapFirst) map()
            }
        }
    }
}

/** The width a [BodyMap] of this [height] takes. */
fun bodyMapWidth(height: Dp): Dp = height * ASPECT

/** A small colour square and what it stands for. */
@Composable
fun ColorKey(color: Color, label: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(12.dp).background(color, RoundedCornerShape(4.dp)))
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

/** "Chest, shoulders" in the app language, in body order. */
@Composable
fun muscleNames(muscles: Collection<Muscle>): String {
    val names = muscles.sorted().map { stringResource(it.labelRes()) }
    return names.joinToString(stringResource(R.string.list_separator))
}

/** The spoken text of a map that highlights [muscles]. */
@Composable
fun bodyMapDescription(muscles: Collection<Muscle>): String = stringResource(R.string.body_map_cd, muscleNames(muscles))
