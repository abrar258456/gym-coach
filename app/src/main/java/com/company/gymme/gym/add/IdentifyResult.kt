package com.company.gymme.gym.add

enum class IdentifyFailure { OFFLINE, LIMIT_REACHED, UNAVAILABLE }

sealed interface IdentifyResult {
    /** [photoUrls] are the download URLs of the uploaded photos, in the input order. */
    data class Suggested(
        val name: String,
        val exerciseIds: List<String>,
        val confidence: Double,
        val photoUrls: List<String>,
    ) : IdentifyResult

    data class NotRecognised(val photoUrls: List<String>) : IdentifyResult

    data class Failed(val reason: IdentifyFailure) : IdentifyResult
}

object IdentifyResultParser {
    /** Turns the callable's `data` into a result. Ids outside [knownIds] are dropped. */
    fun parse(data: Any?, knownIds: Set<String>, photoUrls: List<String>): IdentifyResult {
        val failed = IdentifyResult.Failed(IdentifyFailure.UNAVAILABLE)
        val map = data as? Map<*, *> ?: return failed
        val name = map["name"] as? String ?: return failed
        val rawIds = map["exerciseIds"] as? List<*> ?: return failed
        val confidence = (map["confidence"] as? Number)?.toDouble() ?: return failed
        if (rawIds.any { it !is String }) return failed
        val ids = rawIds.filterIsInstance<String>().filter { it in knownIds }.distinct()
        if (name.isBlank() || ids.isEmpty()) return IdentifyResult.NotRecognised(photoUrls)
        return IdentifyResult.Suggested(name.trim(), ids, confidence, photoUrls)
    }
}
