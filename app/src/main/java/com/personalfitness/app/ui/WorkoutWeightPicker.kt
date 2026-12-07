package com.personalfitness.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val commonWeights = listOf(
    "2.5", "5", "7.5", "10", "12.5", "15", "17.5", "20",
    "25", "30", "40", "50", "60", "80", "100",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkoutWeightPicker(
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    var showing by rememberSaveable { mutableStateOf(false) }
    var customWeight by rememberSaveable { mutableStateOf("") }

    OutlinedButton(
        onClick = {
            customWeight = value
            showing = true
        },
        modifier = modifier.heightIn(min = 56.dp),
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 8.dp),
    ) {
        Text(
            text = if (value.isBlank()) "选重量" else "$value kg",
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }

    if (showing && enabled) {
        val selectedWeight = value.toDoubleOrNull()
        val parsedWeight = customWeight.trim().replace(',', '.').toDoubleOrNull()
            ?.takeIf { it.isFinite() && it >= 0 }
        val invalidWeight = customWeight.isNotBlank() && parsedWeight == null

        fun select(weight: String) {
            showing = false
            onValueChange(weight)
        }

        AlertDialog(
            onDismissRequest = { showing = false },
            title = { Text("选择重量") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("常用重量（kg）", style = MaterialTheme.typography.titleSmall)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        commonWeights.forEach { weight ->
                            FilterChip(
                                selected = selectedWeight == weight.toDouble(),
                                onClick = { select(weight) },
                                label = { Text(weight) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = customWeight,
                        onValueChange = { customWeight = it },
                        modifier = Modifier.fillMaxWidth().testTag("workout-custom-weight"),
                        label = { Text("自定义重量（kg）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = invalidWeight,
                        supportingText = if (invalidWeight) {
                            { Text("请输入大于或等于 0 的数值") }
                        } else {
                            null
                        },
                    )
                    TextButton(onClick = { select("") }) { Text("不记重量") }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = parsedWeight != null,
                    onClick = { parsedWeight?.let { select(weightText(it)) } },
                ) { Text("使用自定义") }
            },
            dismissButton = { TextButton(onClick = { showing = false }) { Text("取消") } },
        )
    }
}
