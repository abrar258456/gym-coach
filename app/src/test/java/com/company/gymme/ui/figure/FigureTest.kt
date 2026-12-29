package com.company.gymme.ui.figure

import com.company.gymme.exercise.model.ExerciseLibraryJson
import com.company.gymme.testing.repoFile
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Assert.assertThrows
import org.junit.Test

class FigureTest {
    private val folder = repoFile("app/src/main/assets/body_map.json").resolveSibling("animations")

    private fun figure(mode: String = "rep", tempo: String = "2000,1000,4000,500", frames: String = "[0,0],[10,20],[20,40]") =
        Figure.parse("""{"mode":"$mode","box":[1600,1000],"tempoMs":[$tempo],"draw":[{"n":1,"w":30,"c":1,"s":0}],"frames":[$frames]}""")

    @Test fun everyExerciseHasADrawingAndNothingElse() {
        val ids = ExerciseLibraryJson.parse(repoFile("library/exercises.json").readText()).exercises.map { it.id }
        assertThat(folder.list()!!.toList()).containsExactlyElementsIn(ids.map { "$it.json" })
    }

    @Test fun everyDrawingIsReadableAndInsideItsBox() {
        for (file in folder.listFiles()!!) {
            val figure = Figure.parse(file.readText())
            assertWithMessage("${file.name} accent").that(figure.draw.map { it.tone }).contains(2)
            assertWithMessage("${file.name} tones").that(figure.draw.all { it.tone in 0..6 && it.style in 0..2 }).isTrue()
            assertWithMessage("${file.name} cycle").that(figure.cycleMs).isAtLeast(800)
            for (frame in figure.frames) {
                assertWithMessage(file.name).that(frame.filterIndexed { i, _ -> i % 2 == 0 }.all { it in 0..figure.box[0] }).isTrue()
                assertWithMessage(file.name).that(frame.filterIndexed { i, _ -> i % 2 == 1 }.all { it in 0..figure.box[1] }).isTrue()
            }
        }
    }

    @Test fun aLoopEndsWhereItStarts() {
        folder.listFiles()!!.map { it.name to Figure.parse(it.readText()) }.filter { it.second.mode == FigureMode.LOOP }
            .forEach { (name, figure) -> assertWithMessage(name).that(figure.frames.last()).isEqualTo(figure.frames.first()) }
    }

    @Test fun aRepGoesHoldsAndComesBack() {
        val f = figure()
        assertThat(f.positionAt(0)).isEqualTo(0f)
        assertThat(f.positionAt(1000)).isWithin(1e-4f).of(1f)
        assertThat(f.positionAt(2000)).isEqualTo(2f)
        assertThat(f.positionAt(2999)).isEqualTo(2f)
        assertThat(f.positionAt(5000)).isWithin(1e-4f).of(1f)
        assertThat(f.positionAt(7200)).isEqualTo(0f)
        assertThat(f.positionAt(7500 + 1000)).isWithin(1e-4f).of(1f)
    }

    @Test fun aLoopRunsAtASteadySpeed() {
        val f = figure(mode = "loop", tempo = "2000,0,0,0")
        assertThat(f.positionAt(500)).isWithin(1e-4f).of(0.5f)
        assertThat(f.positionAt(1500)).isWithin(1e-4f).of(1.5f)
        assertThat(f.positionAt(2000)).isEqualTo(0f)
    }

    @Test fun pointsAreMixedBetweenFrames() {
        val out = FloatArray(2)
        val f = figure()
        f.pointsAt(0.5f, out)
        assertThat(out).usingTolerance(1e-4).containsExactly(floatArrayOf(5f, 10f)).inOrder()
        f.pointsAt(2f, out)
        assertThat(out).usingTolerance(1e-4).containsExactly(floatArrayOf(20f, 40f)).inOrder()
    }

    @Test fun stillPositionsShowStartAndEffort() {
        assertThat(figure().stillPositions()).containsExactly(0f, 2f).inOrder()
        assertThat(figure(mode = "loop").stillPositions()).containsExactly(0f, 1f).inOrder()
        assertThat(figure(mode = "hold").stillPositions()).containsExactly(2f)
    }

    @Test fun aBrokenFileIsRefused() {
        assertThrows(IllegalArgumentException::class.java) { Figure.parse("{}") }
        assertThrows(IllegalArgumentException::class.java) { figure(frames = "[0,0]") }
        assertThrows(IllegalArgumentException::class.java) { figure(frames = "[0,0],[1]") }
        assertThrows(IllegalArgumentException::class.java) { figure(tempo = "0,0,0,0") }
        assertThrows(IllegalArgumentException::class.java) { figure(mode = "spin") }
    }

    @Test fun secondsAreShort() {
        assertThat(seconds(2000)).isEqualTo("2")
        assertThat(seconds(1500)).isEqualTo("1.5")
        assertThat(seconds(10_000)).isEqualTo("10")
    }
}
