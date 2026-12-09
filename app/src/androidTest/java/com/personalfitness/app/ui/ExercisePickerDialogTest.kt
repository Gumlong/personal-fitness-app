package com.personalfitness.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.personalfitness.app.data.PlannedExercise
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ExercisePickerDialogTest {
    @get:Rule
    val compose = createComposeRule()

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
