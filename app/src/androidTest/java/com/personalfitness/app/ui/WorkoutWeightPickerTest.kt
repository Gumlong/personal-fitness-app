package com.personalfitness.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.junit.Test

class WorkoutWeightPickerTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun choosesPresetWithOneTapAndClosesDialog() {
        showPicker(initialWeight = "")

        compose.onNodeWithTag("weight-picker").performClick()
        compose.onNodeWithText("12.5").performScrollTo().performClick()

        compose.onNodeWithTag("weight-picker").assertTextEquals("12.5 kg")
        compose.onNodeWithText("选择重量").assertDoesNotExist()
    }

    @Test
    fun editsAndClearsExistingCustomWeight() {
        showPicker(initialWeight = "8.75")

        val picker = compose.onNodeWithTag("weight-picker")
        picker.assertTextEquals("8.75 kg").performClick()
        val custom = compose.onNodeWithTag("workout-custom-weight").performScrollTo()
        custom.performTextClearance()
        custom.performTextInput("9.25")
        compose.onNodeWithText("使用自定义").performClick()
        picker.assertTextEquals("9.25 kg").performClick()
        compose.onNodeWithText("不记重量").performScrollTo().performClick()

        picker.assertTextEquals("选重量")
    }

    private fun showPicker(initialWeight: String) {
        compose.setContent {
            MaterialTheme {
                var value by remember { mutableStateOf(initialWeight) }
                WorkoutWeightPicker(
                    value = value,
                    onValueChange = { value = it },
                    enabled = true,
                    modifier = Modifier.testTag("weight-picker"),
                )
            }
        }
    }
}
