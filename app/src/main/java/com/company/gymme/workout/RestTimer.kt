package com.company.gymme.workout

import com.company.gymme.data.profile.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf

/** App-scoped rest timer shared by the workout screens and the rest notification ([RestShade]). */
@Singleton
class RestTimer @Inject constructor(
    private val clock: Clock,
    private val shade: RestShade = RestShade.None,
    private val alert: RestAlert,
) {
    // A rest still running when Android closed the app goes on from its saved end.
    private val _endsAt = MutableStateFlow(shade.saved())

    init {
        // A force stop also cancelled its alarm and its notification.
        _endsAt.value?.takeIf { it > clock.now() }?.let(shade::running)
    }

    /** Epoch millis when the rest ends; null when idle. */
    val endsAt: StateFlow<Long?> = _endsAt.asStateFlow()

    /** Starts a rest, replacing a running one. */
    fun start(seconds: Int) {
        val end = clock.now() + seconds * 1000L
        _endsAt.value = end
        shade.running(end)
    }

    /** Adds time to a running rest; does nothing when idle. */
    fun extend(seconds: Int) {
        val end = _endsAt.value?.takeIf { it > clock.now() } ?: return
        val later = end + seconds * 1000L
        if (_endsAt.compareAndSet(end, later)) shade.running(later)
    }

    /** Stops the rest without alerting. */
    fun skip() {
        _endsAt.value = null
        shade.stopped()
    }

    /**
     * The alarm set for the rest ending at [end]. Alerts unless the workout on screen already did, the rest was
     * skipped or extended since, or the alarm is more than [LATE_MS] late (the phone was off).
     */
    fun endReached(end: Long) {
        if (!_endsAt.compareAndSet(end, null)) return
        if (clock.now() - end > LATE_MS) {
            shade.stopped()
        } else {
            alert.restOver()
            shade.over()
        }
    }

    /**
     * Whole seconds left (rounded up), emitted about every second while running; null when idle.
     * When it reaches 0 it emits null, clears [endsAt] and calls the alert exactly once, even
     * with several collectors. A rest that ended more than [STALE_MS] before a collector (re)starts, e.g. while
     * the app was in the background, is cleared without alerting.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun remaining(): Flow<Int?> = _endsAt.flatMapLatest { end ->
        if (end == null) {
            flowOf<Int?>(null)
        } else {
            flow<Int?> {
                if (end - clock.now() < -STALE_MS) {
                    if (_endsAt.compareAndSet(end, null)) shade.stopped()
                    emit(null)
                    return@flow
                }
                while (true) {
                    val leftMs = end - clock.now()
                    if (leftMs <= 0) {
                        if (_endsAt.compareAndSet(end, null)) {
                            alert.restOver()
                            shade.over()
                        }
                        emit(null)
                        return@flow
                    }
                    emit(((leftMs + 999) / 1000).toInt())
                    // Sleep until the next whole second boundary of the remaining time.
                    delay(leftMs - (leftMs - 1) / 1000 * 1000)
                }
            }
        }
    }.distinctUntilChanged()

    private companion object {
        const val STALE_MS = 2_000L
        const val LATE_MS = 60_000L
    }
}
