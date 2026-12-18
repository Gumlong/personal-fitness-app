package com.personalfitness.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import com.personalfitness.app.data.PlannedExercise
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ExercisePickerDialogTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun returningFromDetailsKeepsTheSameExerciseAndScrollOffset() {
        compose.setContent {
            MaterialTheme {
                ExercisePickerDialog(onAdd = {}, onDismiss = {})
            }
        }

        val details = compose.onAllNodesWithText("查看详情")
        compose.waitUntil(timeoutMillis = 10_000) {
            details.fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(hasScrollToIndexAction())
            .performScrollToIndex(15)
            .performSemanticsAction(SemanticsActions.ScrollBy) { scroll -> scroll(0f, 37f) }

        val visible = details.fetchSemanticsNodes().filter { it.boundsInRoot.height > 0f }
        val before = visible[visible.size / 2]
        val top = before.boundsInRoot.top
        val button = compose.onNodeWithTag(before.config[SemanticsProperties.TestTag])
        button.performClick()
        compose.onNodeWithText("动作详情").assertIsDisplayed()
        compose.onNodeWithText("返回").performClick()
        button.assertIsDisplayed()
        assertEquals(top, button.fetchSemanticsNode().boundsInRoot.top, 1f)
    }

    @Test
    fun filterAndDetailsKeepTheSelectionAvailableForConfirmation() {
        var added = emptyList<PlannedExercise>()
        compose.setContent {
            MaterialTheme {
                ExercisePickerDialog(onAdd = { added = it }, onDismiss = {})
            }
        }

        val choice = "exercise-choice-0334"
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithTag(choice).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("exercise-filter-body").performClick()
        compose.onNodeWithText("肩部").performClick()
        compose.onNodeWithText("清除筛选").assertIsDisplayed()

        compose.onNodeWithTag(choice).assertIsNotSelected().performClick()
        compose.onNodeWithTag(choice).assertIsSelected()
        compose.onNodeWithTag("exercise-details-0334").performClick()
        compose.onNodeWithText("动作详情").assertIsDisplayed()
        compose.onNodeWithText("返回").performClick()

        compose.onNodeWithText("清除筛选").performClick()
        compose.onNodeWithTag(choice).assertIsSelected()
        compose.onNodeWithText("添加已选 · 1").performClick()
        compose.runOnIdle {
            assertEquals(listOf("0334"), added.map(PlannedExercise::exerciseId))
        }
    }
}
