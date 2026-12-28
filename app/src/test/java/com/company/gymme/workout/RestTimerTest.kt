package com.company.gymme.workout

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RestTimerTest {
    private class CountingAlert : RestAlert {
        var count = 0
        override fun restOver() {
            count++
        }
    }

    private fun TestScope.timer(alert: RestAlert) = RestTimer({ testScheduler.currentTime }, alert)

    @Test
    fun countsDownAndAlertsOnce() = runTest {
        val alert = CountingAlert()
        val timer = timer(alert)
        val seen = mutableListOf<Int?>()
        timer.start(3)
        val job = launch { timer.remaining().collect { seen += it } }
        advanceUntilIdle()
        job.cancel()
        assertEquals(listOf<Int?>(3, 2, 1, null), seen)
        assertEquals(1, alert.count)
        assertNull(timer.endsAt.value)
    }

    @Test
    fun extendAddsThirtySeconds() = runTest {
        val timer = timer(CountingAlert())
        timer.start(60)
        timer.extend(30)
        assertEquals(90_000L, timer.endsAt.value)
    }

    @Test
    fun extendDoesNothingWhenIdle() = runTest {
        val timer = timer(CountingAlert())
        timer.extend(30)
        assertNull(timer.endsAt.value)
    }

    @Test
    fun skipStopsWithoutAlert() = runTest {
        val alert = CountingAlert()
        val timer = timer(alert)
        val seen = mutableListOf<Int?>()
        timer.start(10)
        val job = launch { timer.remaining().collect { seen += it } }
        advanceTimeBy(2_500)
        timer.skip()
        advanceUntilIdle()
        job.cancel()
        assertNull(timer.endsAt.value)
        assertNull(seen.last())
        assertEquals(0, alert.count)
    }

    @Test
    fun twoCollectorsAlertOnce() = runTest {
        val alert = CountingAlert()
        val timer = timer(alert)
        timer.start(2)
        val a = launch { timer.remaining().collect { } }
        val b = launch { timer.remaining().collect { } }
        advanceUntilIdle()
        a.cancel()
        b.cancel()
        assertEquals(1, alert.count)
    }

    @Test
    fun startReplacesRunning() = runTest {
        val alert = CountingAlert()
        val timer = timer(alert)
        val seen = mutableListOf<Int?>()
        timer.start(5)
        val job = launch { timer.remaining().collect { seen += it } }
        advanceTimeBy(1_000)
        timer.start(2)
        advanceUntilIdle()
        job.cancel()
        assertEquals(listOf<Int?>(5, 4, 2, 1, null), seen)
        assertEquals(1, alert.count)
    }

    @Test
    fun staleRestClearsWithoutAlert() = runTest {
        val alert = CountingAlert()
        val timer = timer(alert)
        val seen = mutableListOf<Int?>()
        timer.start(3)
        // No collector while the rest runs out, e.g. the app was in the background.
        advanceTimeBy(10_000)
        val job = launch { timer.remaining().collect { seen += it } }
        advanceUntilIdle()
        job.cancel()
        assertEquals(listOf<Int?>(null), seen)
        assertNull(timer.endsAt.value)
        assertEquals(0, alert.count)
    }

    @Test
    fun restEndedJustNowStillAlerts() = runTest {
        val alert = CountingAlert()
        val timer = timer(alert)
        timer.start(1)
        advanceTimeBy(2_500)
        val job = launch { timer.remaining().collect { } }
        advanceUntilIdle()
        job.cancel()
        assertNull(timer.endsAt.value)
        assertEquals(1, alert.count)
    }
}
