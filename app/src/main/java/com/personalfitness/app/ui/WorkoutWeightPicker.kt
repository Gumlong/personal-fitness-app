package com.personalfitness.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val commonWeights = listOf(
    "2.5", "5", "7.5", "10", "12.5", "15", "17.5", "20",
    "25", "30", "40", "50", "60", "80", "100",
)

private val setInputMinHeight = 56.dp

@Composable
internal fun WorkoutSetInputs(
    draft: SetDraft,
    enabled: Boolean,
    onChange: (SetDraft) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val labelStyle = MaterialTheme.typography.labelMedium
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "重量",
                Modifier.weight(1f).clearAndSetSemantics {},
                color = colors.onSurfaceVariant,
                style = labelStyle,
            )
            Text(
                "次数",
                Modifier.weight(1f).clearAndSetSemantics {},
                color = colors.onSurfaceVariant,
                style = labelStyle,
            )
        }
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            WorkoutWeightPicker(
                value = draft.weight,
                onValueChange = { onChange(draft.copy(weight = it)) },
                enabled = enabled,
                modifier = Modifier.weight(1f).fillMaxHeight().testTag("set-weight"),
            )
            OutlinedTextField(
                value = draft.repetitions,
                onValueChange = { onChange(draft.copy(repetitions = it)) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = setInputMinHeight)
                    .testTag("set-repetitions")
                    .semantics { contentDescription = "次数" },
                enabled = enabled,
                placeholder = { Text("输入次数", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = FontWeight.Medium,
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colors.surfaceContainerLowest,
                    unfocusedContainerColor = colors.surfaceContainerLowest,
                    disabledContainerColor = colors.surfaceContainerLowest,
                ),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        }
    }
}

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

    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = {
            customWeight = value
            showing = true
        },
        modifier = modifier.heightIn(min = setInputMinHeight).semantics {
            contentDescription = "重量"
            role = Role.Button
        },
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        color = colors.surfaceContainerLowest,
        border = BorderStroke(
            width = if (showing) 2.dp else 1.dp,
            color = when {
                !enabled -> colors.onSurface.copy(alpha = 0.12f)
                showing -> colors.primary
                else -> colors.outline
            },
        ),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val placeholder = value.isBlank()
            val color = when {
                !enabled -> colors.onSurface.copy(alpha = 0.38f)
                placeholder -> colors.onSurfaceVariant
                else -> colors.onSurface
            }
            Text(
                text = if (placeholder) "选重量" else "$value kg",
                modifier = Modifier.weight(1f),
                color = color,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = if (placeholder) FontWeight.Normal else FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "▾",
                Modifier.clearAndSetSemantics {},
                color = color,
                style = MaterialTheme.typography.labelMedium,
            )
        }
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
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = colors.surfaceContainerHigh,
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
                                modifier = Modifier.heightIn(min = 48.dp),
                                shape = MaterialTheme.shapes.medium,
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = colors.surfaceContainerLowest,
                                    selectedContainerColor = colors.primaryContainer,
                                    selectedLabelColor = colors.onPrimaryContainer,
                                ),
                                label = {
                                    Text(weight, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                                },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = customWeight,
                        onValueChange = { customWeight = it },
                        modifier = Modifier.fillMaxWidth().testTag("workout-custom-weight"),
                        label = { Text("自定义重量（kg）") },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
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
                Button(
                    enabled = parsedWeight != null,
                    onClick = { parsedWeight?.let { select(weightText(it)) } },
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = MaterialTheme.shapes.medium,
                ) { Text("使用自定义") }
            },
            dismissButton = { TextButton(onClick = { showing = false }) { Text("取消") } },
        )
    }
}
