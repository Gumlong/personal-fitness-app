package com.personalfitness.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onChildAt
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.personalfitness.app.data.SaveWorkoutResult
import com.personalfitness.app.data.WorkoutEntry
import com.personalfitness.app.data.WorkoutKind
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class WorkoutCalendarScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val today = LocalDate.of(2026, 12, 7)

    @Test
    fun recordsTwoDifferentWorkoutKindsOnSelectedDate() {
        val recordingDate = today.minusDays(1)
        val entries = mutableStateOf(listOf(
            WorkoutEntry(1L, recordingDate, WorkoutKind.STRENGTH, "胸部")
        ))
        compose.setContent {
            MaterialTheme {
                WorkoutCalendarScreen(
                    entries = entries.value,
                    onSave = { record, _ ->
                        entries.value = entries.value + record.copy(id = 2L)
                        SaveWorkoutResult.SAVED
                    },
                    onDelete = {},
                    today = today,
                )
            }
        }

        compose.onNodeWithTag("calendar-day-$recordingDate").performClick()
        compose.onNodeWithTag("calendar-list").performScrollToNode(hasTestTag("add-workout"))
        compose.onNodeWithTag("add-workout").performClick()
        compose.onNodeWithTag("kind-CARDIO").performClick()
        compose.onNodeWithTag("workout-title").performScrollTo().performTextInput("跑步机")
        compose.onNodeWithTag("workout-duration").performScrollTo().performTextInput("20")
        compose.onNodeWithTag("save-workout").performClick()

        compose.runOnIdle {
            val saved = entries.value.single { it.id == 2L }
            assertEquals(recordingDate, saved.date)
            assertEquals(WorkoutKind.CARDIO, saved.kind)
            assertEquals("跑步机", saved.title)
            assertEquals(1_200L, saved.durationSeconds)
        }
        compose.onNodeWithTag("calendar-list").performScrollToNode(hasTestTag("stat-total"))
        compose.onNodeWithTag("stat-total").onChildAt(0).assertTextEquals("1 天")
        compose.onNodeWithTag("calendar-list").performScrollToNode(hasTestTag("record-2"))
        compose.onNodeWithTag("record-2").assertIsDisplayed()
    }
}
