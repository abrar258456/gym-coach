package com.company.gymme.ui.figure

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class FigureMode {
    /** From the first frame to the last, then back. */
    @SerialName("rep") REP,

    /** The last frame continues to the first: walking, cycling. */
    @SerialName("loop") LOOP,

    /** Like [REP], for a position that is held. */
    @SerialName("hold") HOLD,
}

/** One line (or a dot when [points] is 1) or one closed shape of the drawing; sizes are tenths of a unit, like the points. */
@Serializable
class FigureStroke(
    @SerialName("n") val points: Int,
    /** Of the line, or of the gap around a shape. */
    @SerialName("w") val width: Int,
    /**
     * 0 equipment, 1 what is held or moved, 2 main muscles, 3 other muscles that work, 4 the rest of the body,
     * 5 the far arm and leg, 6 background (hides what is behind a limb).
     */
    @SerialName("c") val tone: Int,
    /** 0 solid line, 1 outlined line, 2 filled shape with a smooth edge through its points. */
    @SerialName("s") val style: Int,
)

/**
 * The animation of one exercise, from `assets/animations/<id>.json` (made by `library/tools/animate.js`): [draw] back
 * to front, and for each frame the x, y of every point of every stroke, in the same order.
 */
@Serializable
class Figure(
    val mode: FigureMode,
    /** Width and height of the drawing. */
    val box: List<Int>,
    /** Milliseconds to go, hold, come back and rest; a loop only goes. */
    val tempoMs: List<Int>,
    val draw: List<FigureStroke>,
    val frames: List<IntArray>,
) {
    val cycleMs: Long get() = tempoMs.sumOf { it.toLong() }
    private val last: Float get() = (frames.size - 1).toFloat()

    /** The position between the first frame (0) and the last one, [elapsedMs] after the start. */
    fun positionAt(elapsedMs: Long): Float {
        val (go, hold, back) = tempoMs
        val t = elapsedMs.mod(cycleMs)
        return last * when {
            mode == FigureMode.LOOP -> t.toFloat() / go
            t < go -> ease(t.toFloat() / go)
            t < go + hold -> 1f
            t < go + hold + back -> 1f - ease((t - go - hold).toFloat() / back)
            else -> 0f
        }
    }

    /** The frames that tell the exercise without moving: start and effort, or only the held position. */
    fun stillPositions(): List<Float> = when (mode) {
        FigureMode.REP -> listOf(0f, last)
        FigureMode.LOOP -> listOf(0f, last / 2)
        FigureMode.HOLD -> listOf(last)
    }

    /** Writes the points at [position] into [out], which has the size of a frame. */
    fun pointsAt(position: Float, out: FloatArray) {
        val from = position.toInt().coerceIn(0, frames.size - 2)
        val part = position - from
        val a = frames[from]
        val b = frames[from + 1]
        for (i in out.indices) out[i] = a[i] + (b[i] - a[i]) * part
    }

    private fun ease(x: Float) = x * x * (3 - 2 * x)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** Throws when the file does not describe a drawing. */
        fun parse(text: String): Figure = json.decodeFromString<Figure>(text).also { f ->
            require(f.box.size == 2 && f.box.all { it > 0 }) { "box" }
            require(f.tempoMs.size == 4 && f.tempoMs[0] > 0 && f.tempoMs.all { it >= 0 }) { "tempo" }
            val size = f.draw.sumOf { it.points } * 2
            require(size > 0 && f.draw.all { it.points > 0 && it.width > 0 }) { "draw" }
            require(f.frames.size >= 2 && f.frames.all { it.size == size }) { "frames" }
        }
    }
}
