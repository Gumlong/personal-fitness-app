package com.personalfitness.app.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.personalfitness.app.data.PlannedExercise
import com.personalfitness.app.data.SaveWorkoutResult
import com.personalfitness.app.data.WorkoutDraft
import com.personalfitness.app.data.WorkoutEntry
import com.personalfitness.app.data.WorkoutKind
import com.personalfitness.app.data.WorkoutPlan
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FitnessMainPagesTest {
    @get:Rule
    val compose = createComposeRule()

    private val entries = mutableStateOf(emptyList<WorkoutEntry>())
    private val plans = mutableStateOf(emptyList<WorkoutPlan>())
    private val draft = mutableStateOf<WorkoutDraft?>(null)
    private val shoulderPlan = WorkoutPlan(1L, "练肩", listOf(PlannedExercise("哑铃侧平举", "0334")))

    @Test
    fun managesPlansInProgressAndStillRecordsFromTheCalendar() {
        showPages(listOf(shoulderPlan))
        val today = LocalDate.now()
        val date = if (today.dayOfMonth > 1) today.minusDays(1) else today

        compose.onNodeWithTag("tab-calendar").assertIsSelected()
        compose.onNodeWithTag("calendar-list").performScrollToNode(hasTestTag("calendar-day-$date"))
        compose.onNodeWithTag("calendar-day-$date").performClick()
        compose.onNodeWithTag("calendar-list").performScrollToNode(hasTestTag("add-workout"))
        compose.onNodeWithText("我的训练计划").assertDoesNotExist()

        compose.onNodeWithTag("tab-progress").performClick().assertIsSelected()
        compose.onNodeWithTag("progress-page").assertIsDisplayed()
        val progressList = compose.onNodeWithTag("progress-list")
        progressList.performScrollToNode(hasTestTag("progress-plan-list"))
        compose.onNodeWithTag("progress-plan-list").assertIsDisplayed()
        compose.onNodeWithText("新建计划").performClick()
        compose.onNodeWithText("新建训练计划").assertIsDisplayed()
        compose.onNodeWithTag("tab-progress").assertDoesNotExist()
        compose.onNodeWithText("返回", substring = false).performClick()

        progressList.performScrollToNode(hasText("编辑"))
        compose.onNodeWithText("编辑", substring = false).performClick()
        val planName = compose.onNodeWithTag("plan-name").performScrollTo()
        planName.performTextClearance()
        planName.performTextInput("肩部训练")
        compose.onNodeWithText("保存计划", substring = false).performClick()
        progressList.performScrollToNode(hasText("肩部训练"))
        compose.onNodeWithText("肩部训练", substring = false).assertIsDisplayed()

        compose.onNodeWithTag("tab-calendar").performClick().assertIsSelected()
        openCalendarRecordPicker()
        compose.onNodeWithText("快速打卡", substring = false).performClick()
        compose.onNodeWithTag("kind-CARDIO").performClick()
        compose.onNodeWithTag("workout-title").performScrollTo().performTextInput("跑步")
        compose.onNodeWithTag("save-workout").performClick()
        compose.runOnIdle {
            assertEquals(date, entries.value.single().date)
            assertEquals(WorkoutKind.CARDIO, entries.value.single().kind)
        }
        compose.onNodeWithTag("calendar-list").performScrollToNode(hasTestTag("record-1"))
        compose.onNodeWithTag("record-1").assertIsDisplayed()

        openCalendarRecordPicker()
        compose.onNodeWithTag("plan-start-1").performClick()
        compose.runOnIdle {
            assertEquals(date, draft.value?.entry?.date)
            assertEquals(shoulderPlan.copy(name = "肩部训练"), draft.value?.plan)
        }
    }

    @Test
    fun emptyPlanShortcutOpensProgress() {
        showPages(emptyList())
        openCalendarRecordPicker()
        compose.onNodeWithText("前往我的进度", substring = false).performClick()

        compose.onNodeWithTag("tab-progress").assertIsSelected()
        compose.onNodeWithTag("progress-list").performScrollToNode(hasTestTag("progress-plan-list"))
        compose.onNodeWithTag("progress-plan-list").assertIsDisplayed()
    }

    private fun showPages(initialPlans: List<WorkoutPlan>) {
        plans.value = initialPlans
        compose.setContent {
            FitnessTheme {
                FitnessMainPages(
                    entries = entries.value,
                    planActions = CalendarPlanActions(
                        plans = plans.value,
                        draft = draft.value,
                        startPlan = { date, plan ->
                            WorkoutDraft(
                                entry = WorkoutEntry(
                                    date = date,
                                    kind = WorkoutKind.STRENGTH,
                                    title = plan.name,
                                    planId = plan.id,
                                ),
                                plan = plan,
                            ).also { draft.value = it }
                        },
                        saveDraft = { draft.value = it },
                        deleteDraft = { draft.value = null },
                        finishDraft = { _, _ -> SaveWorkoutResult.SAVED },
                    ),
                    onSaveWorkout = { entry, _ ->
                        entries.value = entries.value + entry.copy(id = 1L)
                        SaveWorkoutResult.SAVED
                    },
                    onDeleteWorkout = {},
                    onSavePlan = { plan ->
                        plans.value = plans.value.map { if (it.id == plan.id) plan else it }
                        plan.id
                    },
                    onDeletePlan = {},
                )
            }
        }
    }

    private fun openCalendarRecordPicker() {
        compose.onNodeWithTag("calendar-list").performScrollToNode(hasTestTag("add-workout"))
        compose.onNodeWithTag("add-workout").performClick()
    }
}
