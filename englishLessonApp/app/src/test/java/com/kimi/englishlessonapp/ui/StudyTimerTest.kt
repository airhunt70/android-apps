package com.kimi.englishlessonapp.ui

import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Test

class StudyTimerTest {
    private var now = 0L
    private val flushes = mutableListOf<Int>()
    private val session = StudyTimerSession(clock = { now }) { flushes += it }

    @Test
    fun foregroundTimeBetweenStartAndStopIsCounted() {
        session.onLifecycleEvent(Lifecycle.Event.ON_START)
        session.setStudying(true)
        now += 90_000

        session.setStudying(false)

        assertEquals(listOf(90), flushes)
    }

    @Test
    fun timeWhileStoppedOrBackgroundedIsNotCounted() {
        session.onLifecycleEvent(Lifecycle.Event.ON_START)
        session.setStudying(true)
        now += 30_000
        session.onLifecycleEvent(Lifecycle.Event.ON_STOP)

        now += 600_000
        session.onLifecycleEvent(Lifecycle.Event.ON_START)
        session.setStudying(true)
        now += 15_000
        session.dispose()

        assertEquals(listOf(30, 15), flushes)
    }

    @Test
    fun timeSpentAsleepIsExcludedByAnUptimeLikeClock() {
        session.onLifecycleEvent(Lifecycle.Event.ON_START)
        session.setStudying(true)
        now += 10_000
        val beforeSleep = now

        // Deep sleep: an uptime clock does not advance while elapsedRealtime would.
        session.dispose()

        assertEquals(beforeSleep, now)
        assertEquals(listOf(10), flushes)
    }

    @Test
    fun screenOffPauseStopsAccrualBeforeStop() {
        session.onLifecycleEvent(Lifecycle.Event.ON_RESUME)
        session.setStudying(true)
        now += 20_000
        session.onLifecycleEvent(Lifecycle.Event.ON_PAUSE)

        now += 120_000
        session.onLifecycleEvent(Lifecycle.Event.ON_RESUME)
        session.setStudying(true)
        now += 10_000
        session.dispose()

        assertEquals(listOf(20, 10), flushes)
    }

    @Test
    fun nothingAccruesBeforeStartOrWhileNotStudying() {
        session.setStudying(true)
        now += 5_000
        session.setStudying(false)

        session.onLifecycleEvent(Lifecycle.Event.ON_START)
        now += 5_000
        session.dispose()

        assertEquals(emptyList<Int>(), flushes)
    }
}
