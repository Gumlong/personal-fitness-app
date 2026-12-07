package com.personalfitness.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.personalfitness.app.data.SaveWorkoutResult
import com.personalfitness.app.data.WorkoutEntry
import com.personalfitness.app.data.WorkoutKind
import com.personalfitness.app.data.WorkoutSet
import com.personalfitness.app.data.calendarDays
import com.personalfitness.app.data.monthSummary
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val weekdays = listOf("一", "二", "三", "四", "五", "六", "日")

@Composable
fun WorkoutCalendarScreen(
    entries: List<WorkoutEntry>,
    onSave: suspend (WorkoutEntry, Boolean) -> SaveWorkoutResult,
    onDelete: suspend (Long) -> Unit,
    today: LocalDate = LocalDate.now(),
) {
    var selectedEpochDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var editorId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleteCandidate by remember { mutableStateOf<WorkoutEntry?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var deletionError by remember { mutableStateOf<String?>(null) }
    val scroll = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val selectedDate = LocalDate.ofEpochDay(selectedEpochDay)
    val month = YearMonth.from(selectedDate)
    val byDate = remember(entries) { entries.groupBy(WorkoutEntry::date) }
    val summary = remember(entries, month) { monthSummary(entries, month) }
    val dayEntries = byDate[selectedDate].orEmpty()

    val editingId = editorId
    if (editingId != null) {
        val existing = entries.firstOrNull { it.id == editingId }
        if (editingId == 0L || existing != null) {
            WorkoutEditor(
                date = selectedDate,
                existing = existing,
                onSave = onSave,
                onClose = { editorId = null },
                preferManualTime = existing != null || selectedDate.isBefore(today),
            )
        } else {
            Scaffold { insets ->
                Column(
                    Modifier.fillMaxSize().padding(insets).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("正在读取训练记录")
                    TextButton(onClick = { editorId = null }) { Text("返回日历") }
                }
            }
        }
        return
    }

    fun select(date: LocalDate) {
        deletionError = null
        selectedEpochDay = date.toEpochDay()
    }

    fun moveMonth(offset: Long) {
        val target = month.plusMonths(offset)
        select(target.atDay(selectedDate.dayOfMonth.coerceAtMost(target.lengthOfMonth())))
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        Column(Modifier.fillMaxSize().padding(insets)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "训练日历",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                )
                TextButton(onClick = {
                    select(today)
                    scope.launch { scroll.scrollToItem(0) }
                }) { Text("回到今天") }
            }
            LazyColumn(
                state = scroll,
                modifier = Modifier.fillMaxSize().testTag("calendar-list"),
                contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    MonthCalendar(
                        month = month,
                        selectedDate = selectedDate,
                        today = today,
                        entriesByDate = byDate,
                        onPrevious = { moveMonth(-1) },
                        onNext = { moveMonth(1) },
                        onSelect = ::select,
                    )
                }
                item {
                    Text("本月统计", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            DayCount("训练", summary.trainingDays, Modifier.weight(1f).testTag("stat-total"))
                            DayCount("力量", summary.strengthDays, Modifier.weight(1f), workoutColors(WorkoutKind.STRENGTH).ink)
                            DayCount("有氧", summary.cardioDays, Modifier.weight(1f), workoutColors(WorkoutKind.CARDIO).ink)
                            DayCount("休息", summary.restDays, Modifier.weight(1f), workoutColors(WorkoutKind.REST).ink)
                        }
                    }
                }
                item {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            readableDate(selectedDate),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Button(
                            onClick = { editorId = 0L },
                            modifier = Modifier.testTag("add-workout"),
                            enabled = !selectedDate.isAfter(today),
                        ) { Text("记录训练") }
                    }
                    deletionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
                if (dayEntries.isEmpty()) {
                    item {
                        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                            Text(
                                if (selectedDate.isAfter(today)) "到了这一天，就可以记录训练"
                                else "这一天还没有记录",
                                Modifier.padding(16.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
                items(dayEntries, key = WorkoutEntry::id) { entry ->
                    RecordCard(
                        entry = entry,
                        onEdit = { editorId = entry.id },
                        onDelete = {
                            deletionError = null
                            deleteCandidate = entry
                        },
                    )
                }
            }
        }
    }

    deleteCandidate?.let { entry ->
        AlertDialog(
            onDismissRequest = { if (!deleting) deleteCandidate = null },
            title = { Text("删除这条记录？") },
            text = { Text(entry.title) },
            confirmButton = {
                TextButton(
                    enabled = !deleting,
                    onClick = {
                        deleting = true
                        scope.launch {
                            try {
                                onDelete(entry.id)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                deletionError = "删除失败，请重试。"
                            } finally {
                                deleting = false
                                deleteCandidate = null
                            }
                        }
                    },
                ) { Text(if (deleting) "正在删除…" else "删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(enabled = !deleting, onClick = { deleteCandidate = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun MonthCalendar(
    month: YearMonth,
    selectedDate: LocalDate,
    today: LocalDate,
    entriesByDate: Map<LocalDate, List<WorkoutEntry>>,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSelect: (LocalDate) -> Unit,
) {
    val days = remember(month) { calendarDays(month) }
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onPrevious,
                    modifier = Modifier.semantics { contentDescription = "上一个月" },
                ) { Text("‹", style = MaterialTheme.typography.headlineSmall) }
                Text(
                    "${month.year} 年 ${month.monthValue} 月",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                TextButton(
                    onClick = onNext,
                    modifier = Modifier.semantics { contentDescription = "下一个月" },
                ) { Text("›", style = MaterialTheme.typography.headlineSmall) }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                weekdays.forEach { weekday ->
                    Text(
                        weekday,
                        Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            days.chunked(7).forEach { week ->
                val hasOverflow = week.any { day ->
                    entriesByDate[day].orEmpty().distinctBy { it.kind to it.title }.size > 2
                }
                val rowHeight = (if (hasOverflow) 77.dp else 64.dp) * fontScale
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    week.forEach { day ->
                        CalendarDay(
                            day = day,
                            inMonth = YearMonth.from(day) == month,
                            selected = day == selectedDate,
                            today = day == today,
                            entries = entriesByDate[day].orEmpty(),
                            height = rowHeight,
                            onClick = { onSelect(day) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
            }
        }
    }
}

@Composable
private fun CalendarDay(
    day: LocalDate,
    inMonth: Boolean,
    selected: Boolean,
    today: Boolean,
    entries: List<WorkoutEntry>,
    height: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    val colors = MaterialTheme.colorScheme
    val background = if (selected) colors.primaryContainer else Color.Transparent
    val textColor = if (selected) colors.onPrimaryContainer else colors.onSurface
    val labels = entries.distinctBy { it.kind to it.title }
    val tags = labels.take(2)
    val description = buildString {
        append(readableDate(day))
        if (today) append("，今天")
        labels.forEach { append("，${it.title}") }
    }
    Column(
        modifier.height(height)
            .clip(shape)
            .background(background)
            .then(if (selected) Modifier.border(1.dp, colors.primary, shape) else Modifier)
            .selectable(selected = selected, onClick = onClick, role = Role.Button)
            .testTag("calendar-day-$day")
            .semantics { contentDescription = description }
            .padding(horizontal = 1.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Box(
            Modifier.height(20.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                day.dayOfMonth.toString(),
                color = when {
                    today && !selected -> colors.primary
                    !inMonth && !selected -> colors.onSurfaceVariant.copy(alpha = .64f)
                    else -> textColor
                },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected || today) FontWeight.Bold else FontWeight.Normal,
            )
        }
        tags.forEach { record ->
            val palette = workoutColors(record.kind)
            Text(
                record.title,
                Modifier.fillMaxWidth()
                    .background(palette.fill, RoundedCornerShape(4.dp))
                    .padding(horizontal = 1.dp),
                color = palette.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
            )
        }
        if (tags.size < labels.size) {
            Text(
                "+${labels.size - tags.size}",
                color = textColor,
                maxLines = 1,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@Composable
private fun DayCount(
    label: String,
    days: Int,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "$days 天",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = tint,
        )
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun RecordCard(entry: WorkoutEntry, onEdit: () -> Unit, onDelete: () -> Unit) {
    val palette = workoutColors(entry.kind)
    Card(Modifier.fillMaxWidth().testTag("record-${entry.id}"), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    workoutKindName(entry.kind),
                    Modifier.background(palette.fill, RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 3.dp),
                    color = palette.ink,
                    style = MaterialTheme.typography.labelMedium,
                )
                if (entry.title != workoutKindName(entry.kind)) {
                    Text(
                        entry.title,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            entry.durationSeconds?.let { duration ->
                Text(readableDuration(duration), style = MaterialTheme.typography.bodyMedium)
            }
            entry.sets.forEach { set ->
                Text(formatSet(set), style = MaterialTheme.typography.bodyMedium)
            }
            if (entry.notes.isNotBlank()) {
                Text(
                    entry.notes,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = onEdit,
                    modifier = Modifier.semantics { contentDescription = "编辑${entry.title}记录" },
                ) { Text("编辑") }
                TextButton(
                    onClick = onDelete,
                    modifier = Modifier.semantics { contentDescription = "删除${entry.title}记录" },
                ) { Text("删除") }
            }
        }
    }
}

internal fun readableDate(day: LocalDate): String =
    "${day.monthValue} 月 ${day.dayOfMonth} 日 · 周${weekdays[day.dayOfWeek.value - 1]}"

internal fun workoutKindName(kind: WorkoutKind): String = when (kind) {
    WorkoutKind.STRENGTH -> "力量"
    WorkoutKind.CARDIO -> "有氧"
    WorkoutKind.REST -> "休息"
}

internal fun weightText(weightKg: Double): String = weightKg.toBigDecimal().stripTrailingZeros().toPlainString()

private fun readableDuration(durationSeconds: Long): String {
    val minutes = durationSeconds / 60L
    val seconds = durationSeconds % 60L
    return when {
        minutes == 0L -> "$seconds 秒"
        seconds == 0L -> "$minutes 分钟"
        else -> "$minutes 分 $seconds 秒"
    }
}

private fun formatSet(set: WorkoutSet): String {
    val weight = set.weightKg?.let { "${weightText(it)} kg × " }.orEmpty()
    return "${set.exercise} · $weight${set.repetitions} 次"
}

private data class WorkoutColors(val fill: Color, val ink: Color)

@Composable
private fun workoutColors(kind: WorkoutKind): WorkoutColors {
    val light = MaterialTheme.colorScheme.surface.luminance() > .5f
    return if (light) {
        when (kind) {
            WorkoutKind.STRENGTH -> WorkoutColors(Color(0xFFD8E9FF), Color(0xFF204E92))
            WorkoutKind.CARDIO -> WorkoutColors(Color(0xFFD6F0E5), Color(0xFF176647))
            WorkoutKind.REST -> WorkoutColors(Color(0xFFE4E7EE), Color(0xFF4B5364))
        }
    } else {
        when (kind) {
            WorkoutKind.STRENGTH -> WorkoutColors(Color(0xFF243E65), Color(0xFFB9D6FF))
            WorkoutKind.CARDIO -> WorkoutColors(Color(0xFF174737), Color(0xFFB1ECD1))
            WorkoutKind.REST -> WorkoutColors(Color(0xFF353C4C), Color(0xFFD3D8E4))
        }
    }
}
