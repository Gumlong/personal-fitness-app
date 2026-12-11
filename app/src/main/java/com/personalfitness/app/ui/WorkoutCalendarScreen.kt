package com.personalfitness.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personalfitness.app.data.PlannedExercise
import com.personalfitness.app.data.SaveWorkoutResult
import com.personalfitness.app.data.WorkoutDraft
import com.personalfitness.app.data.WorkoutEntry
import com.personalfitness.app.data.WorkoutKind
import com.personalfitness.app.data.WorkoutPlan
import com.personalfitness.app.data.WorkoutSet
import com.personalfitness.app.data.calendarDays
import com.personalfitness.app.data.cardioIntervalMetrics
import com.personalfitness.app.data.monthSummary
import com.personalfitness.app.data.withCurrentPlan
import com.personalfitness.app.data.withMatchedActions
import com.personalfitness.app.data.workingWeightSummaries
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val weekdays = listOf("一", "二", "三", "四", "五", "六", "日")

internal data class CalendarPlanActions(
    val plans: List<WorkoutPlan>,
    val draft: WorkoutDraft?,
    val startPlan: suspend (LocalDate, WorkoutPlan) -> WorkoutDraft,
    val saveDraft: suspend (WorkoutDraft) -> Unit,
    val deleteDraft: suspend () -> Unit,
    val finishDraft: suspend (WorkoutEntry, Boolean) -> SaveWorkoutResult,
    val addPlanExercises: suspend (Long, List<PlannedExercise>) -> Unit = { _, _ -> },
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkoutCalendarScreen(
    entries: List<WorkoutEntry>,
    onSave: suspend (WorkoutEntry, Boolean) -> SaveWorkoutResult,
    onDelete: suspend (Long) -> Unit,
    today: LocalDate = LocalDate.now(),
    planActions: CalendarPlanActions? = null,
    onOpenProgress: () -> Unit = {},
    onEditingChanged: (Boolean) -> Unit = {},
) {
    var selectedEpochDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var editorId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editorPlanId by rememberSaveable { mutableStateOf<Long?>(null) }
    var openedDraft by remember { mutableStateOf<WorkoutDraft?>(null) }
    var choosingWorkout by rememberSaveable { mutableStateOf(false) }
    var startingPlan by remember { mutableStateOf(false) }
    var draftError by remember { mutableStateOf<String?>(null) }
    var deleteCandidate by remember { mutableStateOf<WorkoutEntry?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var deletionError by remember { mutableStateOf<String?>(null) }
    val scroll = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val selectedDate = LocalDate.ofEpochDay(selectedEpochDay)
    val month = YearMonth.from(selectedDate)
    val plans = planActions?.plans.orEmpty()
    val activePlans = remember(plans) { plans.filterNot(WorkoutPlan::archived) }
    val planNames = remember(plans) { plans.associate { it.id to it.name } }
    val byDate = remember(entries, planNames) {
        entries.map { entry -> entry.withCurrentPlanTitle(planNames) }.groupBy(WorkoutEntry::date)
    }
    val summary = remember(entries, month) { monthSummary(entries, month) }
    val dayEntries = byDate[selectedDate].orEmpty()

    fun closeEditor() {
        editorId = null
        editorPlanId = null
        openedDraft = null
    }

    fun resumeWorkout(draft: WorkoutDraft) {
        openedDraft = draft
        selectedEpochDay = draft.entry.date.toEpochDay()
        editorPlanId = draft.plan.id
        choosingWorkout = false
        editorId = 0L
    }

    fun openQuickEntry() {
        choosingWorkout = false
        editorId = 0L
    }

    val editingId = editorId
    SideEffect { onEditingChanged(editingId != null) }
    if (editingId != null) {
        val existing = entries.firstOrNull { it.id == editingId }?.withCurrentPlanTitle(planNames)
        val currentPlanId = editorPlanId
        val isPlanned = currentPlanId != null && planActions != null && editingId == 0L
        fun isCurrentDraft(draft: WorkoutDraft): Boolean =
            isPlanned && draft.plan.id == currentPlanId && draft.entry.date == selectedDate

        val startResult = openedDraft?.takeIf(::isCurrentDraft)
        val observedDraft = planActions?.draft?.takeIf {
            isCurrentDraft(it) && (startResult == null || startResult.entry.id == it.entry.id)
        }
        val draftTemplate = if (isPlanned) plans.firstOrNull { it.id == currentPlanId } else null
        val activeDraft = (observedDraft ?: startResult)?.let { draft ->
            draftTemplate?.let { template ->
                val updated = draft.withCurrentPlan(template)
                updated.copy(entry = updated.entry.copy(title = template.name))
            } ?: draft
        }
        val completedTemplate = existing?.takeIf { it.date == today }?.planId?.let { planId ->
            activePlans.firstOrNull { it.id == planId }
        }
        val completedEdit = if (existing != null && completedTemplate != null) {
            completedTemplate.copy(kind = existing.kind).withMatchedActions(existing.sets)
        } else null
        val selectedPlan = activeDraft?.plan ?: completedEdit?.first ?: draftTemplate
        val linkedTemplate = completedTemplate ?: draftTemplate?.takeUnless(WorkoutPlan::archived)
        val addPlanExercises: (suspend (List<PlannedExercise>) -> Unit)? = linkedTemplate?.let { template ->
            { exercises -> requireNotNull(planActions).addPlanExercises(template.id, exercises) }
        }
        if (editingId == 0L || existing != null) {
            key(selectedEpochDay, editingId, editorPlanId) {
                WorkoutEditor(
                    date = selectedDate,
                    existing = if (completedEdit != null) existing?.copy(sets = completedEdit.second) else existing,
                    onSave = if (isPlanned) planActions.finishDraft else onSave,
                    onClose = ::closeEditor,
                    preferManualTime = existing != null || selectedDate.isBefore(today),
                    plan = selectedPlan,
                    draft = activeDraft,
                    onDraftChange = { draft -> planActions?.saveDraft?.invoke(draft) },
                    onDiscardDraft = { planActions?.deleteDraft?.invoke() },
                    onAddPlanExercises = addPlanExercises,
                )
            }
        } else {
            Scaffold { insets ->
                Column(
                    Modifier.fillMaxSize().padding(insets).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("正在读取训练记录")
                    TextButton(onClick = ::closeEditor) { Text("返回日历") }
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
        Column(
            Modifier.fillMaxSize().padding(insets),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "训练日历",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                FilledTonalButton(
                    onClick = {
                        select(today)
                        scope.launch { scroll.scrollToItem(0) }
                    },
                    shape = MaterialTheme.shapes.medium,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) { Text("回到今天") }
            }
            LazyColumn(
                state = scroll,
                modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth().weight(1f).testTag("calendar-list"),
                contentPadding = PaddingValues(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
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
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "本月统计",
                            Modifier.padding(horizontal = 4.dp),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                DayCount(
                                    "训练", summary.trainingDays,
                                    Modifier.weight(1f).testTag("stat-total"),
                                    MaterialTheme.colorScheme.onPrimaryContainer,
                                    MaterialTheme.colorScheme.primaryContainer,
                                    MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                DayCount("力量", summary.strengthDays, Modifier.weight(1f), workoutColors(WorkoutKind.STRENGTH).ink)
                                DayCount("有氧", summary.cardioDays, Modifier.weight(1f), workoutColors(WorkoutKind.CARDIO).ink)
                                DayCount("休息", summary.restDays, Modifier.weight(1f), workoutColors(WorkoutKind.REST).ink)
                            }
                        }
                    }
                }
                planActions?.draft?.let { draft ->
                    item {
                        Card(
                            Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        planNames[draft.plan.id] ?: draft.entry.title.ifBlank { draft.plan.name },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text("进行中 · ${readableDate(draft.entry.date)}", style = MaterialTheme.typography.bodySmall)
                                }
                                TextButton(
                                    onClick = { resumeWorkout(draft) },
                                    modifier = Modifier.testTag("resume-workout"),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                ) { Text("继续训练") }
                            }
                        }
                    }
                }
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            readableDate(selectedDate),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Button(
                            onClick = { if (planActions == null) openQuickEntry() else choosingWorkout = true },
                            modifier = Modifier.testTag("add-workout"),
                            enabled = !selectedDate.isAfter(today),
                            shape = MaterialTheme.shapes.medium,
                        ) { Text("记录训练") }
                        deletionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        draftError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    }
                }
                if (dayEntries.isEmpty()) {
                    item {
                        Surface(
                            Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Text(
                                if (selectedDate.isAfter(today)) "到了这一天，就可以记录训练"
                                else "这一天还没有记录",
                                Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
                items(dayEntries, key = WorkoutEntry::id) { entry ->
                    val continuation = planActions?.draft?.takeIf { it.entry.id == entry.id }
                    RecordCard(
                        entry = entry,
                        onEdit = {
                            if (continuation != null) resumeWorkout(continuation) else editorId = entry.id
                        },
                        onDelete = {
                            if (continuation != null) {
                                deletionError = "这条训练正在续记，请先完成或放弃续记。"
                            } else {
                                deletionError = null
                                deleteCandidate = entry
                            }
                        },
                    )
                }
            }
        }
    }

    if (choosingWorkout && planActions != null) {
        AlertDialog(
            onDismissRequest = { if (!startingPlan) choosingWorkout = false },
            title = { Text("记录训练") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(readableDate(selectedDate), style = MaterialTheme.typography.bodySmall)
                    val draft = planActions.draft
                    when {
                        draft != null -> {
                            OutlinedButton(onClick = { resumeWorkout(draft) }, modifier = Modifier.fillMaxWidth()) {
                                Text("继续 ${planNames[draft.plan.id] ?: draft.entry.title.ifBlank { draft.plan.name }}")
                            }
                        }
                        activePlans.isEmpty() -> {
                            Text("创建计划后，可以按动作逐组记录。")
                            TextButton(onClick = {
                                choosingWorkout = false
                                onOpenProgress()
                            }) { Text("前往我的进度") }
                        }
                        else -> {
                            Text("选择训练计划", style = MaterialTheme.typography.titleSmall)
                            LazyColumn(Modifier.heightIn(max = 230.dp)) {
                                items(activePlans, key = WorkoutPlan::id) { plan ->
                                    OutlinedButton(
                                        onClick = {
                                            startingPlan = true
                                            draftError = null
                                            scope.launch {
                                                try {
                                                    resumeWorkout(planActions.startPlan(selectedDate, plan))
                                                } catch (cancelled: CancellationException) {
                                                    throw cancelled
                                                } catch (_: Exception) {
                                                    draftError = "无法开始训练，请重试。"
                                                } finally {
                                                    startingPlan = false
                                                }
                                            }
                                        },
                                        enabled = !startingPlan,
                                        modifier = Modifier.fillMaxWidth().testTag("plan-start-${plan.id}"),
                                    ) {
                                        val recorded = dayEntries.firstOrNull { it.planId == plan.id }
                                        if (recorded == null) {
                                            Text("${plan.name} · ${workoutKindName(plan.kind)} · ${plan.exercises.size} 个动作")
                                        } else {
                                            Text("继续记录 ${plan.name}")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    draftError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = ::openQuickEntry, enabled = !startingPlan) { Text("快速打卡") }
            },
            dismissButton = {
                TextButton(onClick = { choosingWorkout = false }, enabled = !startingPlan) { Text("取消") }
            },
        )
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
    val colors = MaterialTheme.colorScheme
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.outlinedCardColors(containerColor = colors.surface),
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(
            Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${month.year} 年 ${month.monthValue} 月",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                FilledTonalIconButton(
                    onClick = onPrevious,
                    modifier = Modifier.semantics { contentDescription = "上一个月" },
                    shape = MaterialTheme.shapes.small,
                ) { Text("‹", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleLarge) }
                FilledTonalIconButton(
                    onClick = onNext,
                    modifier = Modifier.semantics { contentDescription = "下一个月" },
                    shape = MaterialTheme.shapes.small,
                ) { Text("›", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleLarge) }
            }
            HorizontalDivider(color = colors.outlineVariant)
            Row(
                Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                weekdays.forEach { weekday ->
                    Text(
                        weekday,
                        Modifier.weight(1f),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val cellWidth = (maxWidth.value - 12f) / 7f
                val titleCharacters = ((cellWidth - 4f) / (10f * fontScale)).toInt().coerceAtLeast(1)
                Column(
                    Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    days.chunked(7).forEach { week ->
                        val largestLabelCount = week.maxOf { day ->
                            entriesByDate[day].orEmpty().distinctBy { it.kind to it.title }.size
                        }
                        val rowHeight = when {
                            largestLabelCount > 2 -> 84.dp
                            largestLabelCount == 2 -> 70.dp
                            else -> 54.dp
                        } * fontScale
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
                                    titleCharacters = titleCharacters,
                                    onClick = { onSelect(day) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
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
    titleCharacters: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = MaterialTheme.shapes.small
    val colors = MaterialTheme.colorScheme
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val compactNumber = titleCharacters < 2
    val numberStyle = if (compactNumber) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge
    val background = when {
        selected -> colors.primaryContainer
        today -> colors.surfaceContainerHigh
        inMonth -> colors.surfaceContainerLow
        else -> Color.Transparent
    }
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
            .then(
                when {
                    selected -> Modifier.border(1.dp, colors.primary, shape)
                    today -> Modifier.border(1.dp, colors.outline, shape)
                    else -> Modifier
                },
            )
            .selectable(selected = selected, onClick = onClick, role = Role.Button)
            .testTag("calendar-day-$day")
            .semantics { contentDescription = description }
            .padding(horizontal = 1.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Box(
            Modifier.height(26.dp * fontScale),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                day.dayOfMonth.toString(),
                modifier = if (selected) {
                    Modifier.background(colors.primary, RoundedCornerShape(6.dp))
                        .padding(horizontal = if (compactNumber) 2.dp else 5.dp, vertical = 1.dp)
                } else Modifier,
                color = when {
                    selected -> colors.onPrimary
                    today && !selected -> colors.primary
                    !inMonth -> colors.onSurfaceVariant
                    else -> textColor
                },
                style = numberStyle.copy(fontFeatureSettings = "'tnum'"),
                fontWeight = if (selected || today) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
        }
        tags.forEach { record ->
            val palette = workoutColors(record.kind)
            Text(
                compactCalendarTitle(record, titleCharacters),
                Modifier.fillMaxWidth()
                    .background(palette.fill, RoundedCornerShape(4.dp))
                    .padding(horizontal = 1.dp, vertical = 1.dp),
                color = palette.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 13.sp),
                textAlign = TextAlign.Center,
            )
        }
        if (tags.size < labels.size) {
            Text(
                "+${labels.size - tags.size}",
                color = textColor,
                maxLines = 1,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 13.sp),
            )
        }
    }
}

private fun compactCalendarTitle(record: WorkoutEntry, visibleCharacters: Int): String {
    val title = record.title
    if (title.codePointCount(0, title.length) <= visibleCharacters) return title
    if (visibleCharacters == 1) return workoutKindName(record.kind).take(1)
    val end = title.offsetByCodePoints(0, visibleCharacters - 1)
    return "${title.substring(0, end)}…"
}

@Composable
private fun DayCount(
    label: String,
    days: Int,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    fill: Color = Color.Transparent,
    caption: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val unitSize = MaterialTheme.typography.labelMedium.fontSize
    Column(
        modifier.background(fill, MaterialTheme.shapes.medium).padding(horizontal = 2.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            buildAnnotatedString {
                append(days.toString())
                withStyle(SpanStyle(fontSize = unitSize)) {
                    append(" 天")
                }
            },
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "'tnum'"),
            fontWeight = FontWeight.Bold,
            color = tint,
            textAlign = TextAlign.Center,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = caption,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun RecordCard(entry: WorkoutEntry, onEdit: () -> Unit, onDelete: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val palette = workoutColors(entry.kind)
    var showSetDetails by rememberSaveable { mutableStateOf(false) }
    val cardio = entry.kind == WorkoutKind.CARDIO
    val intervals = remember(cardio, entry.sets) { if (cardio) entry.sets.filter(WorkoutSet::isCardioInterval) else emptyList() }
    val workingSets = remember(cardio, entry.sets) { if (cardio) emptyList() else entry.sets.workingWeightSummaries() }
    OutlinedCard(
        Modifier.fillMaxWidth().testTag("record-${entry.id}"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.outlinedCardColors(containerColor = colors.surface),
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    entry.title,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (entry.title != workoutKindName(entry.kind)) {
                    Text(
                        workoutKindName(entry.kind),
                        Modifier.background(palette.fill, MaterialTheme.shapes.small)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        color = palette.ink,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                }
            }
            entry.durationSeconds?.let { duration ->
                Text(
                    readableDuration(duration),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "'tnum'"),
                )
            }
            if (entry.sets.isNotEmpty()) {
                if (!cardio || intervals.isNotEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().background(colors.surfaceContainerLow, MaterialTheme.shapes.medium)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val completion = if (cardio) "完成 ${intervals.size} 段" else "完成 ${workingSets.sumOf { it.sets }} 组"
                        Text(completion, style = MaterialTheme.typography.labelLarge)
                        workingSets.forEach { summary ->
                            val weight = summary.weightKg?.let { "${weightText(it)} kg" } ?: "未填重量"
                            Text(
                                "${summary.exercise} · $weight · ${summary.sets} 组 · 共 ${summary.repetitions} 次",
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "'tnum'"),
                            )
                        }
                    }
                }
                TextButton(
                    onClick = { showSetDetails = !showSetDetails },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                ) {
                    val label = when {
                        !cardio -> "组次明细"
                        intervals.isNotEmpty() -> "分段明细"
                        else -> "训练明细"
                    }
                    Text((if (showSetDetails) "收起" else "查看") + label)
                }
                if (showSetDetails) {
                    var intervalIndex = 0
                    entry.sets.forEach { set ->
                        val text = if (cardio && set.isCardioInterval) {
                            val timestamp = set.completedAtMillis?.let { " · ${readableSetTime(it, entry.date)}" }.orEmpty()
                            "第 ${++intervalIndex} 段 · ${set.exercise} · ${cardioIntervalMetrics(set)}$timestamp"
                        } else {
                            formatSet(set, entry.date)
                        }
                        Text(
                            text,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "'tnum'"),
                        )
                    }
                }
            }
            if (entry.notes.isNotBlank()) {
                Text(
                    entry.notes,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            HorizontalDivider(color = colors.outlineVariant)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
            ) {
                TextButton(
                    onClick = onEdit,
                    modifier = Modifier.semantics { contentDescription = "编辑${entry.title}记录" },
                ) { Text("编辑") }
                TextButton(
                    onClick = onDelete,
                    modifier = Modifier.semantics { contentDescription = "删除${entry.title}记录" },
                ) { Text("删除", color = colors.onSurfaceVariant) }
            }
        }
    }
}

private fun WorkoutEntry.withCurrentPlanTitle(planNames: Map<Long, String>): WorkoutEntry {
    val name = planId?.let(planNames::get)
    return if (name != null && name != title) copy(title = name) else this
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

private fun formatSet(set: WorkoutSet, date: LocalDate): String {
    val weight = set.weightKg?.let { "${weightText(it)} kg × " }.orEmpty()
    val excluded = if (set.isWarmup) " · 不计入统计" else ""
    val timestamp = set.completedAtMillis?.let { " · ${readableSetTime(it, date)}" }.orEmpty()
    return "${set.exercise} · $weight${set.repetitions} 次$excluded$timestamp"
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
