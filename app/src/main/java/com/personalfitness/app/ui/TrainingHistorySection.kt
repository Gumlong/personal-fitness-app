package com.personalfitness.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.personalfitness.app.data.TrainingHistoryPeriod
import com.personalfitness.app.data.WorkoutEntry
import com.personalfitness.app.data.WorkoutKind
import com.personalfitness.app.data.WorkoutSet
import com.personalfitness.app.data.cardioIntervalMetrics
import com.personalfitness.app.data.dateRange
import com.personalfitness.app.data.matchesExercise
import com.personalfitness.app.data.trainingDurationBreakdown
import com.personalfitness.app.data.trainingHistory
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private val shortWeekdays = listOf("一", "二", "三", "四", "五", "六", "日")

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TrainingHistorySection(entries: List<WorkoutEntry>, planNames: Map<Long, String>) {
    val today = LocalDate.now()
    var period by rememberSaveable { mutableStateOf(TrainingHistoryPeriod.WEEK) }
    var selectedDay by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    var customStart by rememberSaveable { mutableStateOf(today.minusDays(6).toEpochDay()) }
    var customEnd by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    var pickingDates by rememberSaveable { mutableStateOf(false) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    var recordId by rememberSaveable { mutableStateOf<Long?>(null) }
    var exerciseIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    val customRange = LocalDate.ofEpochDay(customStart)..LocalDate.ofEpochDay(customEnd)
    val range = period.dateRange(today, customRange)
    val records = remember(entries, range.start, range.endInclusive) { entries.trainingHistory(range) }
    val durationBreakdown = remember(records, planNames) { records.trainingDurationBreakdown(planNames) }
    val byDay = remember(records) { records.groupBy(WorkoutEntry::date) }
    val completedSets = remember(records) {
        records.filter { it.kind == WorkoutKind.STRENGTH }.sumOf { record -> record.sets.count { !it.isWarmup } }
    }
    val activeDay = LocalDate.ofEpochDay(selectedDay).coerceIn(range.start, range.endInclusive)
    val visibleRecords = if (period == TrainingHistoryPeriod.WEEK) byDay[activeDay].orEmpty() else records.take(3)
    val selectedRecord = remember(records, recordId) { records.firstOrNull { it.id == recordId } }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("training-history-section"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("训练记录", style = MaterialTheme.typography.titleLarge)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TrainingHistoryPeriod.entries.forEach { option ->
                FilterChip(
                    selected = period == option,
                    onClick = {
                        if (option == TrainingHistoryPeriod.CUSTOM) {
                            pickingDates = true
                        } else {
                            period = option
                        }
                    },
                    label = { Text(option.label) },
                )
            }
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "${range.start} 至 ${range.endInclusive}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HistoryMetric(records.size, "完训次数", Modifier.weight(1f))
                    HistoryMetric(byDay.size, "打卡天数", Modifier.weight(1f))
                    HistoryMetric(completedSets, "完成组数", Modifier.weight(1f))
                }
                if (period == TrainingHistoryPeriod.WEEK) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    WeekDayStrip(range.start, activeDay, byDay.keys) { selectedDay = it.toEpochDay() }
                }
            }
        }
        TrainingDurationChart(durationBreakdown)
        if (period == TrainingHistoryPeriod.WEEK) {
            Text(readableDate(activeDay), style = MaterialTheme.typography.titleSmall)
        } else if (records.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("最近训练", style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = { showAll = true }) { Text("查看全部") }
            }
        }
        if (visibleRecords.isEmpty()) {
            Text(
                if (period == TrainingHistoryPeriod.WEEK) "当天暂无训练记录" else "这段时间暂无训练记录",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            visibleRecords.forEach { record ->
                HistoryRecordCard(record) { recordId = record.id }
            }
        }
    }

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
    }
    if (showAll || selectedRecord != null) {
        val exercise = exerciseIndex?.let { selectedRecord?.sets?.getOrNull(it) }
        val matching = remember(entries, exercise) {
            if (exercise != null) {
                entries.filter { record -> record.sets.any { it.matchesExercise(exercise) } }
                    .sortedWith(compareByDescending(WorkoutEntry::date).thenByDescending(WorkoutEntry::id))
            } else {
                emptyList()
            }
        }
        val back: () -> Unit = {
            when {
                exerciseIndex != null -> exerciseIndex = null
                recordId != null -> recordId = null
                else -> showAll = false
            }
        }
        HistoryDialog(
            title = exercise?.let { "${it.exercise}历史" } ?: selectedRecord?.title ?: "全部训练记录",
            backLabel = if (exercise != null || (showAll && selectedRecord != null)) "返回" else "关闭",
            onBack = back,
        ) {
            when {
                exercise != null -> items(matching, key = WorkoutEntry::id) { item ->
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(readableDate(item.date), style = MaterialTheme.typography.titleSmall)
                        item.sets.filter { it.matchesExercise(exercise) }.forEachIndexed { index, set ->
                            HistorySetLine(index, set, item.date, item.kind)
                        }
                    }
                }
                selectedRecord != null -> item {
                    HistoryRecordDetails(selectedRecord) { exerciseIndex = it }
                }
                else -> items(records, key = WorkoutEntry::id) { item ->
                    HistoryRecordCard(item) { recordId = item.id }
                }
            }
        }
    }
}

@Composable
private fun HistoryMetric(value: Int, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(
            value.toString(),
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "'tnum'"),
            color = MaterialTheme.colorScheme.primary,
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WeekDayStrip(
    firstDay: LocalDate,
    selected: LocalDate,
    trainingDays: Set<LocalDate>,
    onSelect: (LocalDate) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(7) { index ->
            val day = firstDay.plusDays(index.toLong())
            val chosen = day == selected
            val colors = MaterialTheme.colorScheme
            val shape = MaterialTheme.shapes.small
            val description = readableDate(day) + if (day in trainingDays) "，有训练" else ""
            Surface(
                modifier = Modifier.weight(1f)
                    .clip(shape)
                    .selectable(chosen, role = Role.Tab, onClick = { onSelect(day) })
                    .semantics { contentDescription = description },
                shape = shape,
                color = if (chosen) colors.primaryContainer else colors.surfaceContainerLow,
                contentColor = if (chosen) colors.onPrimaryContainer else colors.onSurface,
            ) {
                Column(
                    modifier = Modifier.heightIn(min = 48.dp).padding(vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(shortWeekdays[index], style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                    Text(
                        day.dayOfMonth.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (!chosen && day in trainingDays) colors.primary else androidx.compose.material3.LocalContentColor.current,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryRecordCard(entry: WorkoutEntry, onClick: () -> Unit) {
    val countLabel = if (entry.kind == WorkoutKind.CARDIO) {
        entry.sets.count(WorkoutSet::isCardioInterval).takeIf { it > 0 }?.let { "$it 段" }
    } else {
        entry.sets.count { !it.isWarmup }.toString() + " 组"
    }
    val length = entry.durationSeconds?.let { seconds ->
        if (seconds < 60) "${seconds} 秒" else "${seconds / 60} 分 ${seconds % 60} 秒"
    }
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(entry.title, style = MaterialTheme.typography.titleSmall)
            Text(
                listOfNotNull(readableDate(entry.date), workoutKindName(entry.kind), countLabel, length).joinToString(" · "),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun HistoryRecordDetails(entry: WorkoutEntry, onExerciseClick: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(readableDate(entry.date), style = MaterialTheme.typography.titleSmall)
        if (entry.notes.isNotBlank()) Text(entry.notes, style = MaterialTheme.typography.bodyMedium)
        if (entry.sets.isEmpty()) {
            Text("暂无组次明细", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val groups = entry.sets.withIndex().groupBy { (_, set) -> set.exerciseId?.let { "id:$it" } ?: "name:${set.exercise}" }
        groups.values.forEach { group ->
            val first = group.first()
            TextButton(onClick = { onExerciseClick(first.index) }) { Text("${first.value.exercise}历史") }
            group.forEachIndexed { index, (_, set) -> HistorySetLine(index, set, entry.date, entry.kind) }
        }
    }
}

@Composable
private fun HistorySetLine(index: Int, set: WorkoutSet, date: LocalDate, kind: WorkoutKind) {
    if (kind == WorkoutKind.CARDIO) {
        Text(
            listOfNotNull(
                "第 " + (index + 1) + " 段",
                cardioIntervalMetrics(set),
                set.completedAtMillis?.let { readableSetTime(it, date) },
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
        )
        return
    }
    Text(
        listOfNotNull(
            "第 ${index + 1} 组",
            set.weightKg?.let { "${weightText(it)} kg" },
            "${set.repetitions} 次",
            set.completedAtMillis?.let { readableSetTime(it, date) },
            if (set.isWarmup) "不计入统计" else null,
        ).joinToString(" · "),
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun HistoryDialog(
    title: String,
    backLabel: String,
    onBack: () -> Unit,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(0.94f).fillMaxHeight(0.82f),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onBack) { Text(backLabel) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = content,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun HistoryDateRangeDialog(
    initial: ClosedRange<LocalDate>,
    onDismiss: () -> Unit,
    onSet: (LocalDate, LocalDate) -> Unit,
) {
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initial.start.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
        initialSelectedEndDateMillis = initial.endInclusive.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
    )
    val startDate = state.selectedStartDateMillis?.let { Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate() }
    val endDate = state.selectedEndDateMillis?.let { Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate() }
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { if (startDate != null && endDate != null) onSet(startDate, endDate) },
                enabled = startDate != null && endDate != null,
            ) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    ) {
        DateRangePicker(
            state = state,
            modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
            title = { Text("自定义时间段", Modifier.padding(start = 20.dp, top = 16.dp)) },
            headline = {
                Column(
                    modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (state.displayMode == DisplayMode.Input) {
                        Text("输入起止日期", style = MaterialTheme.typography.titleSmall)
                    } else {
                        for ((label, date) in listOf("开始日期" to startDate, "结束日期" to endDate)) {
                            FlowRow(
                                modifier = Modifier.semantics(mergeDescendants = true) {},
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    label,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    date?.toString() ?: "未选择",
                                    style = MaterialTheme.typography.titleSmall,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            },
        )
    }
}
