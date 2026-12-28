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
import kotlinx.coroutines.flow.update

/** App-scoped rest timer shared by the workout screens. */
@Singleton
class RestTimer @Inject constructor(
    private val clock: Clock,
    private val alert: RestAlert,
) {
    private val _endsAt = MutableStateFlow<Long?>(null)

    /** Epoch millis when the rest ends; null when idle. */
    val endsAt: StateFlow<Long?> = _endsAt.asStateFlow()

    /** Starts a rest, replacing a running one. */
    fun start(seconds: Int) {
        _endsAt.value = clock.now() + seconds * 1000L
    }

    /** Adds time to a running rest; does nothing when idle. */
    fun extend(seconds: Int) {
        _endsAt.update { end -> end?.plus(seconds * 1000L) }
    }

    /** Stops the rest without alerting. */
    fun skip() {
        _endsAt.value = null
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
                    _endsAt.compareAndSet(end, null)
                    emit(null)
                    return@flow
                }
                while (true) {
                    val leftMs = end - clock.now()
                    if (leftMs <= 0) {
                        if (_endsAt.compareAndSet(end, null)) alert.restOver()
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
    }
}
