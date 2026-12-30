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

    private class FakeShade(private val savedEnd: Long? = null) : RestShade {
        val calls = mutableListOf<String>()
        override fun saved() = savedEnd
        override fun running(endsAt: Long) {
            calls += "running $endsAt"
        }
        override fun stopped() {
            calls += "stopped"
        }
        override fun over() {
            calls += "over"
        }
    }

    private fun TestScope.timer(alert: RestAlert, shade: RestShade = RestShade.None) =
        RestTimer({ testScheduler.currentTime }, shade, alert)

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

    @Test
    fun theShadeFollowsStartExtendAndSkip() = runTest {
        val shade = FakeShade()
        val timer = timer(CountingAlert(), shade)
        timer.start(60)
        timer.extend(30)
        timer.skip()
        assertEquals(listOf("running 60000", "running 90000", "stopped"), shade.calls)
    }

    @Test
    fun theAlarmEndsARestNobodyWatches() = runTest {
        val alert = CountingAlert()
        val shade = FakeShade()
        val timer = timer(alert, shade)
        timer.start(60)
        advanceTimeBy(60_500)
        timer.endReached(60_000)
        // A second delivery finds nothing to end.
        timer.endReached(60_000)
        assertEquals(1, alert.count)
        assertNull(timer.endsAt.value)
        assertEquals(listOf("running 60000", "over"), shade.calls)
    }

    @Test
    fun theAlarmIsSilentOnceTheScreenAlerted() = runTest {
        val alert = CountingAlert()
        val shade = FakeShade()
        val timer = timer(alert, shade)
        timer.start(2)
        val job = launch { timer.remaining().collect { } }
        advanceUntilIdle()
        job.cancel()
        timer.endReached(2_000)
        assertEquals(1, alert.count)
        assertEquals(listOf("running 2000", "over"), shade.calls)
    }

    @Test
    fun theAlarmOfAnExtendedRestIsIgnored() = runTest {
        val alert = CountingAlert()
        val timer = timer(alert)
        timer.start(60)
        advanceTimeBy(59_000)
        timer.extend(30)
        advanceTimeBy(1_500)
        timer.endReached(60_000)
        assertEquals(0, alert.count)
        assertEquals(90_000L, timer.endsAt.value)
    }

    @Test
    fun aRestSavedBeforeTheAppWasClosedGoesOn() = runTest {
        val alert = CountingAlert()
        val shade = FakeShade(savedEnd = 40_000)
        val timer = timer(alert, shade)
        advanceTimeBy(43_000)
        timer.endReached(40_000)
        assertEquals(1, alert.count)
        assertEquals(listOf("running 40000", "over"), shade.calls)
    }

    @Test
    fun aVeryLateAlarmStaysSilent() = runTest {
        val alert = CountingAlert()
        val shade = FakeShade(savedEnd = 40_000)
        val timer = timer(alert, shade)
        advanceTimeBy(40_000 + 60_001)
        timer.endReached(40_000)
        assertEquals(0, alert.count)
        assertEquals(listOf("running 40000", "stopped"), shade.calls)
    }

    @Test
    fun extendDoesNothingOnceTheRestIsOver() = runTest {
        val timer = timer(CountingAlert(), FakeShade(savedEnd = 1_000))
        advanceTimeBy(5_000)
        timer.extend(30)
        assertEquals(1_000L, timer.endsAt.value)
    }
}
