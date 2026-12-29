package com.company.gymme.ui.body

import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.PathParser
import com.company.gymme.exercise.model.Muscle
import com.company.gymme.profile.model.Sex
import com.company.gymme.testing.repoFile
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class BodyShapesTest {
    private val views = BodyShapes.parse(repoFile("app/src/main/assets/body_map.json").readText())

    @Test fun oneFrontAndOneBackPerSex() {
        assertThat(views.map { it.sex to it.side }).containsExactly(
            Sex.MALE to BodySide.FRONT, Sex.MALE to BodySide.BACK, Sex.FEMALE to BodySide.FRONT, Sex.FEMALE to BodySide.BACK,
        )
    }

    @Test fun everyMuscleIsDrawnForBothSexes() {
        for (sex in Sex.entries) {
            val drawn = views.filter { it.sex == sex }.flatMap { view -> view.parts.mapNotNull { it.muscle } }.toSet()
            assertWithMessage("$sex").that(drawn).containsExactlyElementsIn(Muscle.entries)
        }
    }

    @Test fun musclesAreOnTheRightSide() {
        fun on(side: BodySide) = views.filter { it.side == side }.map { view -> view.parts.mapNotNull { it.muscle } }
        on(BodySide.FRONT).forEach {
            assertThat(it).containsAtLeast(Muscle.CHEST, Muscle.CORE, Muscle.QUADS, Muscle.BICEPS)
            assertThat(it).containsNoneOf(Muscle.LATS, Muscle.UPPER_BACK, Muscle.LOWER_BACK, Muscle.GLUTES, Muscle.HAMSTRINGS)
        }
        on(BodySide.BACK).forEach {
            assertThat(it).containsAtLeast(Muscle.LATS, Muscle.UPPER_BACK, Muscle.LOWER_BACK, Muscle.GLUTES, Muscle.HIP_ABDUCTORS)
            assertThat(it).containsNoneOf(Muscle.CHEST, Muscle.CORE, Muscle.QUADS, Muscle.BICEPS)
        }
    }

    /** The app's own parser reads every path, and each path is closed or starts with a move. */
    @Test fun everyPathParses() {
        for (view in views) {
            assertThat(view.box.width).isGreaterThan(0f)
            assertThat(view.box.height).isGreaterThan(view.box.width)
            for (path in view.parts.flatMap { it.paths }) {
                val nodes = PathParser().parsePathString(path).toNodes()
                assertWithMessage(path.take(40)).that(nodes.size).isAtLeast(3)
                assertThat(nodes.first() is PathNode.MoveTo || nodes.first() is PathNode.RelativeMoveTo).isTrue()
            }
        }
    }

    @Test fun licenceShipsWithTheApp() {
        assertThat(repoFile("app/src/main/assets/body_map.json").readText()).contains("MIT License")
    }
}
