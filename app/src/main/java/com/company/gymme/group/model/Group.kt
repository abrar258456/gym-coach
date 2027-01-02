package com.company.gymme.group.model

/** What the group tries to do together; one at a time. Never about weights. */
enum class ChallengeType { TOGETHER, PERFECT_WEEK, STREAK }

/** [target] is sessions this month (TOGETHER), weeks in a row (STREAK) or always 1 (PERFECT_WEEK). */
data class Challenge(val type: ChallengeType, val target: Int) {
    companion object {
        val DEFAULT = Challenge(ChallengeType.TOGETHER, 20)

        fun presets(type: ChallengeType): List<Int> = when (type) {
            ChallengeType.TOGETHER -> listOf(10, 20, 30, 40, 60, 80)
            ChallengeType.PERFECT_WEEK -> listOf(1)
            ChallengeType.STREAK -> listOf(2, 4, 8, 12)
        }
    }
}

/** The group I am in. [members] is in joining order: the first one may remove others. */
data class TrainingGroup(
    val id: String,
    val name: String,
    val members: List<String>,
    val challenge: Challenge,
    val inviteCode: String?,
    val inviteExpiresAt: Long?,
) {
    val leader: String get() = members.first()
    val full: Boolean get() = members.size >= MAX_MEMBERS

    /** The code to share, or null when there is none that still works at [now]. */
    fun liveCode(now: Long): String? = inviteCode?.takeIf { !full && (inviteExpiresAt ?: 0) > now }

    companion object {
        const val MAX_MEMBERS = 8
        const val NAME_MAX = 30
    }
}

/**
 * Everything a member shares: regularity only. [month] is yyyy-MM; [weekStart], [activeWeeks] and [joinedWeek] are
 * Mondays (yyyy-MM-dd). A card may be old, so read the week and month figures through [doneIn] and [workoutsIn].
 */
data class GroupCard(
    val name: String,
    val streakWeeks: Int,
    val workoutsThisMonth: Int,
    val month: String,
    val prCount: Int,
    val weekStart: String,
    val weekDone: Int,
    val weekPlanned: Int,
    val activeWeeks: List<String>,
    val joinedWeek: String,
) {
    fun doneIn(week: String): Int = if (weekStart == week) weekDone else 0
    fun workoutsIn(month: String): Int = if (this.month == month) workoutsThisMonth else 0
}

enum class GroupEventType { JOINED, WORKOUT_DONE, RECORD, CHALLENGE_SET, CHALLENGE_DONE, CHEER }

enum class CheerKind(val emoji: String) { CLAP("👏"), FIRE("🔥"), MUSCLE("💪"), HEART("❤️") }

/** One line of the feed. [params] holds Int and String values only, with the keys of its type. */
data class GroupEvent(
    val id: String,
    val type: GroupEventType,
    val uid: String,
    val params: Map<String, Any>,
    val createdAt: Long,
)

/** Invite codes: 6 characters that cannot be mistaken for one another (no 0, O, 1, I, L). */
object GroupCodes {
    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    const val LENGTH = 6

    fun generate(random: kotlin.random.Random): String = buildString { repeat(LENGTH) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }

    /** Uppercase without spaces or dashes, or null when it cannot be a code. */
    fun normalize(raw: String): String? =
        raw.filterNot { it.isWhitespace() || it == '-' }.uppercase(java.util.Locale.ROOT)
            .takeIf { it.length == LENGTH && it.all { c -> c in ALPHABET } }
}
