package com.company.gymme.plan.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** library/templates.json: starter plan templates (rules in library/README.md). */
@Serializable
data class TemplatesFile(val templatesVersion: Int, val templates: List<Template>) {

    /**
     * The template for [archetype], [days] and [stage]: among the templates with those days,
     * the one whose stage range holds [stage]; else the one with the highest `fromStage` at or below it; else the
     * one with the lowest `fromStage` (a 4–5-day profile before the stage its split starts). When the archetype
     * has no template with [days], the one with the most days below them is used (its days repeat, see
     * [Template.daysFor]), else the one with the fewest days. Null only when the archetype has no template.
     */
    fun select(archetype: Archetype, days: Int, stage: Int): Template? {
        val own = templates.filter { it.archetype == archetype.name }
        if (own.isEmpty()) return null
        val dayCount = own.map { it.days }.filter { it <= days }.maxOrNull() ?: own.minOf { it.days }
        val candidates = own.filter { it.days == dayCount }
        return candidates.firstOrNull { stage in it.fromStage..(it.toStage ?: Int.MAX_VALUE) }
            ?: candidates.filter { it.fromStage <= stage }.maxByOrNull { it.fromStage }
            ?: candidates.minBy { it.fromStage }
    }
}

/**
 * [archetype] is an [Archetype] name and [days] the number of plan days (2 to 5). The template serves stages
 * [fromStage] to [toStage] (null: no end). [warmupActivation] is an ordered candidate list; the builder picks the
 * first 2 that suit the user.
 */
@Serializable
data class Template(
    val archetype: String,
    val days: Int,
    val fromStage: Int = 1,
    val toStage: Int? = null,
    val warmupCardio: List<String>,
    val warmupActivation: List<String>,
    val plan: List<TemplateDay>,
) {
    /** [count] plan days: the template's days in order, repeated from the first when [count] is larger. */
    fun daysFor(count: Int): List<TemplateDay> = List(count) { plan[it % plan.size] }
}

/** [name] is the English day name stored in [PlanDay.name]; [nameKey] picks its localized label ([DayNames]). */
@Serializable
data class TemplateDay(val name: String, val nameKey: String, val slots: List<Slot>)

/**
 * [candidates] are ordered preferred → fallback; an [optional] slot is dropped when no candidate fits. A [main]
 * slot (at most one per day) holds the day's main lift: its reps, sets and rest follow the [Phase] and it never
 * rotates. [rotations] are alternative candidate lists for later stages ([candidatesAt]).
 */
@Serializable
data class Slot(
    val candidates: List<String>,
    val sets: Int,
    val reps: String,
    val restSec: Int,
    val optional: Boolean = false,
    val main: Boolean = false,
    val rotations: List<List<String>> = emptyList(),
) {
    /**
     * The candidate list for [stage]: `[candidates] + rotations` at index `((stage − 1) / 2) % (rotations + 1)`,
     * so stages 1–2 use [candidates], 3–4 the first rotation and so on. A main slot always uses [candidates].
     * The builder falls back to [candidates] when nothing in the rotation fits.
     */
    fun candidatesAt(stage: Int): List<String> {
        if (main || rotations.isEmpty()) return candidates
        val lists = listOf(candidates) + rotations
        return lists[((stage - 1) / 2) % lists.size]
    }
}

/** The day names of the templates: the English name stored in a plan for each [TemplateDay.nameKey]. */
object DayNames {
    val ENGLISH: Map<String, String> = linkedMapOf(
        "full_body_a" to "Full body A",
        "full_body_b" to "Full body B",
        "full_body_c" to "Full body C",
        "upper_a" to "Upper A",
        "lower_a" to "Lower A",
        "upper_b" to "Upper B",
        "lower_b" to "Lower B",
        "upper_pump" to "Upper pump",
        "glutes_legs" to "Glutes and legs",
        "upper_core" to "Upper body and core",
        "glutes_hamstrings" to "Glutes and hamstrings",
        "glute_pump" to "Glute pump and core",
    )

    private val KEYS: Map<String, String> = ENGLISH.entries.associate { (key, name) -> name to key }

    /** The key of a stored English day name; null for names the templates never give (AI plans, old data). */
    fun keyOf(name: String): String? = KEYS[name]

    /**
     * A repeated template day's stored name, such as "Glutes and legs 2" ([numbered]): its template name and number;
     * null for any other name.
     */
    fun repeatOf(name: String): Pair<String, Int>? {
        val base = name.substringBeforeLast(' ', "")
        val n = name.substringAfterLast(' ').takeIf { it.isNotEmpty() && it.all { c -> c in '0'..'9' } }?.toIntOrNull()
        return if (n != null && n >= 2 && base in KEYS) base to n else null
    }

    /** [names] with " 2", " 3"… after each repeat of a name, so no two days share one (a 5-day plan from a 4-day template). */
    fun numbered(names: List<String>): List<String> = names.mapIndexed { i, name ->
        val seen = names.take(i).count { it == name }
        if (seen == 0) name else "$name ${seen + 1}"
    }
}

object TemplatesJson {
    /** Strict (default [Json]): an unknown key, such as a typo like "optinal", fails instead of being ignored. */
    fun parse(json: String): TemplatesFile = Json.decodeFromString(json)
}
