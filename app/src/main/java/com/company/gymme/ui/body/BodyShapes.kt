package com.company.gymme.ui.body

import com.company.gymme.exercise.model.Muscle
import com.company.gymme.profile.model.Sex
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class BodySide { FRONT, BACK }

/** Tight bounds of a drawing, in the units of its paths. */
data class BodyBox(val x: Float, val y: Float, val width: Float, val height: Float)

/** SVG path data of one [muscle], or of the rest of the body (head, hands, feet...) when it is null. */
data class BodyPart(val muscle: Muscle?, val paths: List<String>)

data class BodyView(val sex: Sex, val side: BodySide, val box: BodyBox, val parts: List<BodyPart>)

/** Reads `assets/body_map.json` (made by `library/tools/body_map.js`). */
object BodyShapes {
    const val ASSET = "body_map.json"

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private class FileDto(val views: List<ViewDto>)

    @Serializable
    private class ViewDto(val sex: String, val side: String, val box: List<Float>, val parts: List<PartDto>)

    @Serializable
    private class PartDto(val muscle: String?, val paths: List<String>)

    /** Throws on an unknown sex, side or muscle token: the file ships with the app. */
    fun parse(text: String): List<BodyView> = json.decodeFromString<FileDto>(text).views.map { view ->
        val (x, y, width, height) = view.box
        BodyView(
            sex = Sex.valueOf(view.sex.uppercase()),
            side = BodySide.valueOf(view.side.uppercase()),
            box = BodyBox(x, y, width, height),
            parts = view.parts.map { part ->
                BodyPart(part.muscle?.let { token -> Muscle.entries.first { it.token == token } }, part.paths)
            },
        )
    }
}
