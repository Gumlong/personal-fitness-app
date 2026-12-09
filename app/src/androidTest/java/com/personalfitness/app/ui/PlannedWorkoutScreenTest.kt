package com.personalfitness.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.personalfitness.app.data.PlannedExercise
import com.personalfitness.app.data.SaveWorkoutResult
import com.personalfitness.app.data.WorkoutEntry
import com.personalfitness.app.data.WorkoutDraft
import com.personalfitness.app.data.WorkoutKind
import com.personalfitness.app.data.WorkoutPlan
import com.personalfitness.app.data.WorkoutSet
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class PlannedWorkoutScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun plannedWorkoutUsesAlignedFieldsAndStoresActualSet() {
        val plan = WorkoutPlan(
            name = "练肩",
            exercises = listOf(PlannedExercise("哑铃侧平举", "0334", targetWeightKg = 15.0)),
        )
        var saved: WorkoutEntry? = null
        compose.setContent {
            MaterialTheme {
                WorkoutEditor(
                    date = LocalDate.now(),
                    existing = null,
                    onSave = { record, _ ->
                        saved = record
                        SaveWorkoutResult.SAVED
                    },
                    onClose = {},
                    plan = plan,
                )
            }
        }
        compose.onNodeWithTag("plan-add-set").performScrollTo().performClick()
        val weight = compose.onNodeWithTag("set-weight")
        val repetitions = compose.onNodeWithTag("set-repetitions")
        val weightBounds = weight.fetchSemanticsNode().boundsInRoot
        val repetitionsBounds = repetitions.fetchSemanticsNode().boundsInRoot
        assertEquals(weightBounds.top, repetitionsBounds.top, 1f)
        assertEquals(weightBounds.bottom, repetitionsBounds.bottom, 1f)
        assertEquals(weightBounds.width, repetitionsBounds.width, 1f)
        compose.onNodeWithText("热身组").assertDoesNotExist()

        weight.performClick()
        compose.onNodeWithText("12.5").performScrollTo().performClick()
        repetitions.performTextInput("8")
        compose.onNodeWithTag("plan-confirm-set").performClick()
        compose.onNodeWithTag("save-workout").performClick()
        compose.runOnIdle {
            val set = requireNotNull(saved).sets.single()
            assertEquals("0334", set.exerciseId)
            assertEquals(12.5, requireNotNull(set.weightKg), 0.0)
            assertEquals(8, set.repetitions)
            assertFalse(set.isWarmup)
        }
    }

    @Test
    fun continuingPlanAppendsToSavedEntryAndKeepsTimeFromAddClick() {
        val date = LocalDate.now()
        val completedAt = date.atTime(19, 57, 15).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        var now = completedAt
        val plan = WorkoutPlan(7L, "练肩", listOf(PlannedExercise("哑铃侧平举", "0334")))
        val earlier = WorkoutSet(
            exercise = "哑铃侧平举",
            weightKg = 15.0,
            repetitions = 10,
            exerciseId = "0334",
            actionPosition = 0,
        )
        val draft = WorkoutDraft(
            entry = WorkoutEntry(42L, date, WorkoutKind.STRENGTH, plan.name, sets = listOf(earlier), planId = plan.id),
            plan = plan,
            accumulatedMillis = 60_000L,
        )
        var saved: WorkoutEntry? = null
        compose.setContent {
            MaterialTheme {
                WorkoutEditor(
                    date = date,
                    existing = null,
                    draft = draft,
                    onSave = { record, _ ->
                        saved = record
                        SaveWorkoutResult.SAVED
                    },
                    onClose = {},
                    wallClock = { now },
                )
            }
        }
        compose.onNodeWithText("复制上一组").performScrollTo().performClick()
        compose.runOnIdle { now += 10_000L }
        val repetitions = compose.onNodeWithTag("set-repetitions")
        repetitions.performTextClearance()
        repetitions.performTextInput("8")
        compose.onNodeWithTag("plan-confirm-set").performClick()
        compose.onNodeWithText("完成于 19:57:15").assertExists()

        compose.onNodeWithTag("plan-edit-set-1").performScrollTo().performClick()
        repetitions.performTextClearance()
        repetitions.performTextInput("9")
        compose.onNodeWithTag("plan-confirm-set").performClick()
        compose.onNodeWithTag("save-workout").performClick()
        compose.runOnIdle {
            val record = requireNotNull(saved)
            assertEquals(42L, record.id)
            assertEquals(7L, record.planId)
            assertEquals(60L, record.durationSeconds)
            assertEquals(earlier, record.sets.first())
            val added = record.sets.last()
            assertEquals(9, added.repetitions)
            assertEquals(completedAt, added.completedAtMillis)
        }
    }
}
