package com.company.gymme.checkin

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.body.BodyMeasure
import com.company.gymme.data.body.BodyMetric
import com.company.gymme.data.body.BodyMetricRepository
import com.company.gymme.data.body.SaveResult
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.profile.model.NumberInput
import com.company.gymme.reminder.Reminders
import com.company.gymme.ui.formatStepperValue
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlin.math.floor

enum class CheckInError { EMPTY, OUT_OF_RANGE, FAILED }

/** The open check-in form. */
data class CheckInDraft(
    val date: LocalDate,
    /** The last day that can be picked. */
    val today: LocalDate,
    /** The field texts; a missing or blank one is not recorded. */
    val texts: Map<BodyMeasure, String> = emptyMap(),
    /** The latest known values, shown under the fields and never saved by themselves. */
    val hints: Map<BodyMeasure, Double> = emptyMap(),
    /** The optional measures are unfolded. */
    val showMore: Boolean = false,
    val error: CheckInError? = null,
    val invalid: Set<BodyMeasure> = emptySet(),
    /** The fields the user changed; the others follow the entry of [date]. */
    val typed: Set<BodyMeasure> = emptySet(),
)

/** The "Bilan" sheet, shared by Home, Progress and the check-in notification. */
@HiltViewModel
class CheckInViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val body: BodyMetricRepository,
    private val profiles: ProfileRepository,
    private val reminders: Reminders,
    private val clock: Clock,
) : ViewModel() {
    private val state = MutableStateFlow<CheckInDraft?>(null)

    /** Null while the sheet is closed. */
    val draft: StateFlow<CheckInDraft?> = state

    private var metrics: List<BodyMetric> = emptyList()
    private var openJob: Job? = null
    private var saveJob: Job? = null

    fun open() {
        if (state.value != null || openJob?.isActive == true) return
        val uid = auth.currentUid.value ?: return
        openJob = viewModelScope.launch {
            metrics = body.observe(uid).first()
            val profile = profiles.getLocal(uid)
            val hints = BodyMeasure.entries.mapNotNull { measure ->
                val last = metrics.mapNotNull { it.value(measure) }.lastOrNull() ?: when (measure) {
                    BodyMeasure.WEIGHT -> profile?.weightKg
                    BodyMeasure.WAIST -> profile?.waistCm?.toDouble()
                    else -> null
                }
                last?.let { measure to it }
            }.toMap()
            val today = Instant.ofEpochMilli(clock.now()).atZone(ZoneId.systemDefault()).toLocalDate()
            state.value = CheckInDraft(
                date = today,
                today = today,
                texts = textsOf(today),
                hints = hints,
                showMore = hints.keys.any { it.optional },
            )
        }
    }

    /**
     * What was typed stays; the other fields take the values of the entry of that day, if any. A field left blank
     * counts as untouched: saving replaces the whole entry, so the day's value has to be seen before it is erased.
     */
    fun onDate(date: LocalDate) = edit { d ->
        val kept = d.texts.filter { (measure, text) -> measure in d.typed && text.isNotBlank() }
        d.copy(date = date, texts = textsOf(date) + kept, typed = kept.keys)
    }

    fun onValue(measure: BodyMeasure, text: String) = edit { d ->
        d.copy(texts = d.texts + (measure to text), typed = d.typed + measure)
    }

    fun onShowMore() = state.update { it?.copy(showMore = true) }

    fun dismiss() {
        openJob?.cancel()
        state.value = null
    }

    fun save() {
        if (saveJob?.isActive == true) return
        val uid = auth.currentUid.value ?: return
        val draft = state.value ?: return
        val filled = draft.texts.filterValues { it.isNotBlank() }
        val values = filled.mapNotNull { (measure, text) -> parse(measure, text)?.let { measure to it } }.toMap()
        val invalid = filled.keys - values.keys
        if (invalid.isNotEmpty() || values.isEmpty()) {
            state.value = draft.copy(
                error = if (invalid.isEmpty()) CheckInError.EMPTY else CheckInError.OUT_OF_RANGE,
                invalid = invalid,
            )
            return
        }
        saveJob = viewModelScope.launch {
            val result = try {
                body.save(uid, BodyMetric.of(draft.date, values))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("CheckInViewModel", "Could not save a check-in: " + e.javaClass.simpleName)
                SaveResult.INVALID
            }
            if (result == SaveResult.SAVED) {
                reminders.checkInSaved(last = (metrics.map { it.date } + draft.date).max(), today = draft.today)
                state.compareAndSet(draft, null)
            } else {
                state.compareAndSet(draft, draft.copy(error = CheckInError.FAILED))
            }
        }
    }

    private fun edit(change: (CheckInDraft) -> CheckInDraft) =
        state.update { d -> d?.let(change)?.copy(error = null, invalid = emptySet()) }

    private fun textsOf(date: LocalDate): Map<BodyMeasure, String> {
        val metric = metrics.firstOrNull { it.date == date } ?: return emptyMap()
        return BodyMeasure.entries.mapNotNull { m -> metric.value(m)?.let { m to formatStepperValue(it) } }.toMap()
    }

    /** Null when unreadable or out of range. Centimetres are kept whole: 80.5 becomes 81. */
    private fun parse(measure: BodyMeasure, text: String): Double? {
        val value = NumberInput.parseDecimal(text, measure.range) ?: return null
        return if (measure == BodyMeasure.WEIGHT) value else floor(value + 0.5)
    }
}
