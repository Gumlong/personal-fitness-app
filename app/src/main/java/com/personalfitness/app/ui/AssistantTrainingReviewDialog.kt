package com.personalfitness.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.personalfitness.app.assistant.buildAssistantTrainingSummary
import com.personalfitness.app.data.TrainingHistoryPeriod
import com.personalfitness.app.data.WeightRecord
import com.personalfitness.app.data.WorkoutEntry
import com.personalfitness.app.data.dateRange
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AssistantTrainingReviewDialog(
    entries: List<WorkoutEntry>,
    weights: List<WeightRecord>,
    onAttach: (summary: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val today = LocalDate.now()
    var period by rememberSaveable { mutableStateOf(TrainingHistoryPeriod.WEEK) }
    var customStart by rememberSaveable { mutableStateOf(today.minusDays(6).toEpochDay()) }
    var customEnd by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    var pickingDates by rememberSaveable { mutableStateOf(false) }
    var includeWeights by rememberSaveable { mutableStateOf(false) }
    val customRange = LocalDate.ofEpochDay(customStart)..LocalDate.ofEpochDay(customEnd)
    val range = period.dateRange(today, customRange)

    if (pickingDates) {
        HistoryDateRangeDialog(
            initial = if (period == TrainingHistoryPeriod.CUSTOM) customRange else range.start..minOf(today, range.endInclusive),
            onDismiss = { pickingDates = false },
            onSet = { start, end ->
                customStart = start.toEpochDay()
                customEnd = end.toEpochDay()
                period = TrainingHistoryPeriod.CUSTOM
                pickingDates = false
            },
        )
        return
    }

    val summary = remember(entries, weights, range.start, range.endInclusive, includeWeights) {
        buildAssistantTrainingSummary(entries, weights, range, includeWeights)
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(0.94f).testTag("assistant-training-review"),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "复盘最近训练",
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                )
                Column(
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TrainingHistoryPeriod.entries.forEach { option ->
                            FilterChip(
                                selected = period == option,
                                onClick = {
                                    if (option == TrainingHistoryPeriod.CUSTOM) pickingDates = true else period = option
                                },
                                label = { Text(option.label) },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .testTag("assistant-training-weights")
                            .toggleable(value = includeWeights, role = Role.Checkbox, onValueChange = { includeWeights = it }),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = includeWeights, onCheckedChange = null)
                        Text("附带所选区间的体重趋势", style = MaterialTheme.typography.bodyMedium)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        summary ?: "${range.start} 至 ${range.endInclusive}\n" +
                            if (includeWeights) "所选区间暂无完训或体重记录" else "所选区间暂无完训记录",
                        modifier = Modifier.fillMaxWidth().testTag("assistant-training-summary-preview"),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (summary != null) {
                    Text(
                        "摘要将添加到本次消息，发送前可确认发往火山方舟的内容。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    TextButton(onClick = onDismiss) { Text("取消") }
                    Button(
                        onClick = { summary?.let(onAttach) },
                        enabled = summary != null,
                        modifier = Modifier.testTag("assistant-training-attach"),
                    ) { Text("添加到消息") }
                }
            }
        }
    }
}
