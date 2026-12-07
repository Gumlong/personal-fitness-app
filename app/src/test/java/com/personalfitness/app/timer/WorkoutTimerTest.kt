package com.personalfitness.app.timer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class WorkoutTimerTest {
    @Test
    fun runningTimerUsesElapsedTimeEvenWithoutIntermediateUpdates() {
        val timer = WorkoutTimer().start(0)

        assertTrue(timer.isRunning)
        assertEquals(timer, timer.start(10_000))
        assertEquals(61_900L, timer.elapsedMillis(61_900))
        assertEquals(61L, timer.elapsedSeconds(61_900))
    }

    @Test
    fun resumingExcludesPausedTimeAndKeepsFractionalSeconds() {
        val paused = WorkoutTimer().start(1_000).pause(3_600)

        assertFalse(paused.isRunning)
        assertEquals(paused, paused.pause(100_000))
        assertEquals(2_600L, paused.elapsedMillis(100_000))
        assertEquals(3L, paused.start(101_000).elapsedSeconds(101_500))
    }

    @Test
    fun earlierClockReadingDoesNotReducePreviouslyAccumulatedTime() {
        val restored = WorkoutTimer(accumulatedMillis = 12_300, startedAtMillis = 90_000)

        assertEquals(12_300L, restored.elapsedMillis(1_000))
        assertEquals(WorkoutTimer(accumulatedMillis = 12_300), restored.pause(1_000))
    }

    @Test
    fun displaysAsciiDigitsAndIncludesHoursWhenNeeded() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            assertEquals("00:00", stopwatchText(0))
            assertEquals("09:03", stopwatchText(543))
            assertEquals("59:59", stopwatchText(3_599))
            assertEquals("01:01:02", stopwatchText(3_662))
            assertEquals("100:00:00", stopwatchText(360_000))
        } finally {
            Locale.setDefault(original)
        }
    }
}
