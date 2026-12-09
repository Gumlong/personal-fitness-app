package com.personalfitness.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onChildAt
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.personalfitness.app.data.SaveWorkoutResult
import com.personalfitness.app.data.PlannedExercise
import com.personalfitness.app.data.WorkoutDraft
import com.personalfitness.app.data.WorkoutEntry
import com.personalfitness.app.data.WorkoutKind
import com.personalfitness.app.data.WorkoutPlan
import com.personalfitness.app.data.WorkoutSet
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

    @Test
    fun resumesSameDayPlanAndKeepsExcludedGroupsOutOfTheHomeSummary() {
        val date = today.minusDays(1)
        val plan = WorkoutPlan(1L, "练肩", listOf(PlannedExercise("哑铃侧平举", "0334")))
        val activeDraft = mutableStateOf<WorkoutDraft?>(null)
        val completed = WorkoutEntry(7L, date, WorkoutKind.STRENGTH, "练肩", sets = listOf(
            WorkoutSet("哑铃侧平举", 15.0, 8, "0334"),
            WorkoutSet("哑铃侧平举", 15.0, 10, "0334"),
            WorkoutSet("哑铃侧平举", 15.0, 12, "0334", isWarmup = true),
        ), planId = plan.id)
        compose.setContent {
            MaterialTheme {
                WorkoutCalendarScreen(
                    entries = listOf(completed),
                    onSave = { _, _ -> SaveWorkoutResult.SAVED },
                    onDelete = {},
                    today = today,
                    planActions = CalendarPlanActions(
                        plans = listOf(plan),
                        draft = activeDraft.value,
                        startPlan = { selectedDate, selectedPlan ->
                            assertEquals(completed.date, selectedDate)
                            WorkoutDraft(completed, selectedPlan).also { activeDraft.value = it }
                        },
                        saveDraft = { activeDraft.value = it },
                        deleteDraft = { activeDraft.value = null },
                        finishDraft = { _, _ -> SaveWorkoutResult.SAVED },
                    ),
                )
            }
        }

        compose.onNodeWithTag("calendar-day-$date").performClick()
        compose.onNodeWithTag("calendar-list").performScrollToNode(hasTestTag("record-7"))
        compose.onNodeWithText("哑铃侧平举 · 15 kg · 2 组 · 共 18 次").assertIsDisplayed()
        compose.onNodeWithTag("calendar-list").performScrollToNode(hasTestTag("add-workout"))
        compose.onNodeWithTag("add-workout").performClick()
        compose.onNodeWithText("继续记录 练肩").performClick()
        compose.runOnIdle {
            assertEquals(date, activeDraft.value?.entry?.date)
            assertEquals(plan, activeDraft.value?.plan)
            assertEquals(completed.id, activeDraft.value?.entry?.id)
            assertEquals(completed.sets, activeDraft.value?.entry?.sets)
        }
    }
}
