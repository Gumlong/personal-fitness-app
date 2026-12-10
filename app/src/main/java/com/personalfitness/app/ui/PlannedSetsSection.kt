package com.personalfitness.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val setTimeFormat = DateTimeFormatter.ofPattern("HH:mm:ss")
private val setDateTimeFormat = DateTimeFormatter.ofPattern("M月d日 HH:mm:ss")

internal fun readableSetTime(completedAtMillis: Long, date: LocalDate): String {
    val time = Instant.ofEpochMilli(completedAtMillis).atZone(ZoneId.systemDefault())
    return time.format(if (time.toLocalDate() == date) setTimeFormat else setDateTimeFormat)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlannedSetsSection(
    date: LocalDate,
    actions: List<EditorAction>,
    activePosition: Int,
    sets: List<SetDraft>,
    enabled: Boolean,
    showTargets: Boolean,
    onSelect: (Int) -> Unit,
    onPickAction: () -> Unit,
    onAdd: (EditorAction, Boolean) -> Unit,
    onEdit: (SetDraft) -> Unit,
) {
    val current = actions.firstOrNull { it.position == activePosition }
    val activeSets = sets.filter { it.actionPosition == activePosition }
    val countedSets = sets.count { !it.isWarmup }
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val shapes = MaterialTheme.shapes
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("训练动作", style = typography.titleMedium)
            Text("已记 $countedSets 组", color = colors.onSurfaceVariant, style = typography.labelMedium)
        }
        OutlinedButton(
            enabled = enabled,
            onClick = onPickAction,
            modifier = Modifier.heightIn(min = 48.dp),
            shape = shapes.medium,
        ) { Text("添加动作") }
    }
    if (actions.size > 1) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            actions.forEachIndexed { index, action ->
                FilterChip(
                    selected = action.position == activePosition,
                    enabled = enabled,
                    onClick = { onSelect(action.position) },
                    modifier = Modifier.widthIn(max = 220.dp).heightIn(min = 48.dp),
                    shape = shapes.medium,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.primaryContainer,
                        selectedLabelColor = colors.onPrimaryContainer,
                    ),
                    label = {
                        Text("${index + 1}. ${action.exercise.name}", maxLines = 2, overflow = TextOverflow.Ellipsis)
                    },
                )
            }
        }
    }
    if (current == null) return
    val next = actions.getOrNull(actions.indexOf(current) + 1)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shapes.extraLarge,
        color = colors.surfaceContainerLowest,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(current.exercise.name, style = typography.titleLarge, fontWeight = FontWeight.SemiBold)
                if (showTargets) {
                    val targetWeight = current.exercise.targetWeightKg?.let { " · ${weightText(it)} kg" }.orEmpty()
                    Text(
                        "计划 ${current.exercise.targetSets} 组 × ${current.exercise.targetRepetitions} 次$targetWeight",
                        color = colors.onSurfaceVariant,
                        style = typography.bodySmall,
                    )
                }
            }
            ExerciseMediaLink(current.exercise.exerciseId, current.exercise.name)
            if (activeSets.isEmpty()) {
                Text("这个动作还没有组次", color = colors.onSurfaceVariant, style = typography.bodyMedium)
            }
            activeSets.forEachIndexed { index, set ->
                CompletedSetRow(index, set, date, enabled) { onEdit(set) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = enabled,
                    onClick = { onAdd(current, false) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("plan-add-set"),
                    shape = shapes.medium,
                ) { Text("记录一组") }
                if (activeSets.isNotEmpty()) {
                    TextButton(
                        enabled = enabled,
                        onClick = { onAdd(current, true) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("复制上一组") }
                }
                if (next != null) {
                    TextButton(
                        enabled = enabled,
                        onClick = { onSelect(next.position) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("下一动作") }
                }
            }
        }
    }
}

@Composable
private fun CompletedSetRow(
    index: Int,
    set: SetDraft,
    date: LocalDate,
    enabled: Boolean,
    onEdit: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val weight = set.weight.takeIf(String::isNotBlank)?.let { "$it kg" } ?: "未记重量"
    val exclusion = if (set.isWarmup) " · 不计入统计" else ""
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = colors.surfaceContainerLow,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("第 ${index + 1} 组$exclusion", color = colors.onSurfaceVariant, style = typography.labelMedium)
                Text(
                    "$weight · ${set.repetitions} 次",
                    style = typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                )
                set.completedAtMillis?.let { time ->
                    Text(
                        "完成于 ${readableSetTime(time, date)}",
                        color = colors.onSurfaceVariant,
                        style = typography.labelMedium,
                    )
                }
            }
            TextButton(
                enabled = enabled,
                onClick = onEdit,
                modifier = Modifier.heightIn(min = 48.dp).testTag("plan-edit-set-${set.fieldId}"),
            ) { Text("编辑") }
        }
    }
}

@Composable
internal fun PlannedSetDialog(
    draft: SetDraft,
    onChange: (SetDraft) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(draft.exercise) },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WorkoutSetInputs(draft = draft, enabled = true, onChange = onChange)
                onRemove?.let {
                    TextButton(onClick = it) { Text("移除这一组", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = draft.toWorkoutSet() != null,
                onClick = onConfirm,
                modifier = Modifier.heightIn(min = 48.dp).testTag("plan-confirm-set"),
                shape = MaterialTheme.shapes.medium,
            ) { Text("确认组次") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
