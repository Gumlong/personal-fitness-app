package com.personalfitness.app.ui

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.personalfitness.app.data.SaveWorkoutResult
import com.personalfitness.app.data.WorkoutEntry
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicLong
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class WorkoutTimerScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun notificationFollowsTimerAndIsRemovedAfterSave() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.POST_NOTIFICATIONS,
            )
        }
        val notifications = context.getSystemService(NotificationManager::class.java)
        fun timerNotification(): Notification? = notifications.activeNotifications
            .firstOrNull { it.notification.channelId == "workout_timer" }?.notification

        val clock = AtomicLong(10_000L)
        var saved: WorkoutEntry? = null
        var showEditor by mutableStateOf(true)

        compose.setContent {
            MaterialTheme {
                if (showEditor) {
                    WorkoutEditor(
                        date = LocalDate.now(),
                        existing = null,
                        onSave = { record, _ ->
                            saved = record
                            SaveWorkoutResult.SAVED
                        },
                        onClose = { showEditor = false },
                        clock = clock::get,
                    )
                }
            }
        }

        val timerValue = compose.onNodeWithTag("workout-timer-value")
        val toggle = compose.onNodeWithTag("workout-timer-toggle")
        timerValue.assertTextEquals("00:00")
        toggle.performScrollTo().performClick()
        compose.waitUntil(5_000L) {
            timerNotification()?.extras?.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) == true
        }
        clock.set(75_500L)
        toggle.performClick()
        timerValue.assertTextEquals("01:05")
        compose.waitUntil(5_000L) {
            timerNotification()?.extras?.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) == false
        }

        clock.set(125_500L)
        timerValue.assertTextEquals("01:05")
        toggle.performClick()
        clock.set(158_300L)

        compose.onNodeWithTag("workout-title").performScrollTo().performTextInput("胸部")
        compose.onNodeWithTag("save-workout").performClick()

        compose.runOnIdle {
            assertEquals(98L, saved?.durationSeconds)
        }
        compose.waitUntil(5_000L) { timerNotification() == null }
    }
}
