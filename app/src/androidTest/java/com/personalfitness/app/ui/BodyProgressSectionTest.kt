package com.personalfitness.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.personalfitness.app.data.ProgressSnapshot
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class BodyProgressSectionTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun recordsWeightConfirmsSameDayUpdateAndOpensAlbum() {
        val state = mutableStateOf(ProgressSnapshot())
        compose.setContent {
            FitnessTheme {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                    BodyProgressSection(
                        BodyProgressActions(
                            snapshot = state.value,
                            saveWeight = { record, previousDate, replace ->
                                val entries = state.value.weights
                                val occupied = entries.any { it.date == record.date && it.date != previousDate }
                                if (occupied && !replace) {
                                    false
                                } else {
                                    state.value = state.value.copy(
                                        weights = entries.filterNot { it.date == previousDate || it.date == record.date } + record,
                                    )
                                    true
                                }
                            },
                            deleteWeight = {},
                            saveGoal = {},
                            importPhotos = { _, _ -> 0 },
                            movePhoto = { _, _ -> },
                            deletePhoto = {},
                            photoFile = { error("No photos stored in this test") },
                        ),
                    )
                }
            }
        }

        enterWeight("72.5")
        compose.onNodeWithText("72.5 kg").performScrollTo().assertIsDisplayed()

        enterWeight("72.2")
        compose.onNodeWithText("更新当天的体重？").assertIsDisplayed()
        compose.onNodeWithText("更新").performClick()
        compose.onNodeWithText("72.2 kg").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(72.2, state.value.weights.single().weightKg, 0.001) }

        compose.onNodeWithTag("open-fitness-album").performScrollTo().performClick()
        compose.onNodeWithTag("import-fitness-photos").assertIsDisplayed()
    }

    private fun enterWeight(value: String) {
        compose.onNodeWithTag("add-weight").performScrollTo().performClick()
        compose.onNode(hasSetTextAction()).performTextInput(value)
        compose.onNodeWithText("保存").performClick()
    }
}
