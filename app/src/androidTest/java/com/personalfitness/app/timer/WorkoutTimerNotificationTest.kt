package com.personalfitness.app.timer

import android.app.Notification
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkoutTimerNotificationTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun runningNotificationUsesTimeFromAllElapsedIntervals() {
        val resumedTimer = WorkoutTimer(accumulatedMillis = 7_000L).start(10_000L)
        val notification = checkNotNull(
            buildWorkoutTimerNotification(
                context,
                resumedTimer,
                elapsedRealtime = 13_000L,
                wallTime = 1_800_000_000_000L,
            ),
        )

        assertEquals("workout_timer", notification.channelId)
        assertEquals(1_799_999_990_000L, notification.`when`)
        assertTrue(notification.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertTrue(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
        assertNotNull(notification.contentIntent)
    }

    @Test
    fun pausedNotificationKeepsFixedElapsedText() {
        val timer = WorkoutTimer(accumulatedMillis = 65_500L)
        val notification = checkNotNull(
            buildWorkoutTimerNotification(
                context,
                timer,
                elapsedRealtime = 100_000L,
                wallTime = 1_800_000_000_000L,
            ),
        )

        assertFalse(notification.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertFalse(notification.extras.getBoolean(Notification.EXTRA_SHOW_WHEN))
        assertEquals("已暂停 · 01:05", notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    @Test
    fun resetTimerProducesNoNotification() {
        assertNull(
            buildWorkoutTimerNotification(
                context,
                WorkoutTimer(),
                elapsedRealtime = 100_000L,
                wallTime = 1_800_000_000_000L,
            ),
        )
    }
}
