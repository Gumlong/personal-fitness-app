package com.personalfitness.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personalfitness.app.data.PlannedExercise
import com.personalfitness.app.data.WorkoutEntry
import com.personalfitness.app.data.WorkoutKind
import com.personalfitness.app.data.WorkoutPlan
import com.personalfitness.app.data.distinctPlanExercises
import com.personalfitness.app.data.planExerciseKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private data class PlanEditorState(
    val id: Long? = null,
    val name: String = "",
    val exercises: List<PlannedExercise> = emptyList(),
    val kind: WorkoutKind = WorkoutKind.STRENGTH,
)

private val planKinds = listOf(WorkoutKind.STRENGTH, WorkoutKind.CARDIO)

private val planEditorSaver = listSaver<PlanEditorState, String>(
    save = { state ->
        listOf(state.id?.toString().orEmpty(), state.name) + state.exercises.flatMap { item ->
            listOf(
                item.name,
                item.exerciseId.orEmpty(),
                item.targetSets.toString(),
                item.targetRepetitions.toString(),
                item.targetWeightKg?.toString().orEmpty(),
            )
        } + state.kind.name
    },
    restore = { values ->
        // Earlier versions saved the exercise fields without a trailing workout kind.
        val hasKind = (values.size - 2) % 5 == 1
        val kind = planKinds.firstOrNull { hasKind && it.name == values.last() } ?: WorkoutKind.STRENGTH
        val exerciseValues = values.subList(2, values.size - if (hasKind) 1 else 0)
        PlanEditorState(
            id = values[0].toLongOrNull(),
            name = values[1],
            exercises = exerciseValues.chunked(5).map { item ->
                PlannedExercise(
                    name = item[0],
                    exerciseId = item[1].ifEmpty { null },
                    targetSets = item[2].toInt(),
                    targetRepetitions = item[3].toInt(),
                    targetWeightKg = item[4].toDoubleOrNull(),
                )
            }.distinctPlanExercises(),
            kind = kind,
        )
    },
)

@Composable
internal fun FitnessProgressScreen(
    entries: List<WorkoutEntry>,
    plans: List<WorkoutPlan>,
    onSave: suspend (WorkoutPlan) -> Long,
    onDelete: suspend (Long) -> Unit,
    onEditingChanged: (Boolean) -> Unit = {},
    bodyProgress: BodyProgressActions? = null,
) {
    var editor by rememberSaveable(stateSaver = planEditorSaver) { mutableStateOf(PlanEditorState()) }
    var pickerFor by rememberSaveable { mutableStateOf<Int?>(null) }
    var targetIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val progressScroll = rememberLazyListState()
    val editorId = editor.id
    val planNames = remember(plans) { plans.associate { it.id to it.name } }
    val archivedCount = plans.count(WorkoutPlan::archived)
    val viewingArchive = showArchived && archivedCount > 0
    val visiblePlans = plans.filter { it.archived == viewingArchive }
    SideEffect { onEditingChanged(editorId != null) }
    fun back() {
        if (busy) return
        error = null
        editor = PlanEditorState()
    }
    fun updateExercise(index: Int, exercise: PlannedExercise) {
        editor = editor.copy(exercises = editor.exercises.toMutableList().apply { set(index, exercise) })
    }
    fun openPlan(plan: WorkoutPlan, copy: Boolean) {
        val exercises = plan.exercises.distinctPlanExercises()
        editor = PlanEditorState(
            id = if (copy) 0L else plan.id,
            name = if (copy) "${plan.name}（副本）" else plan.name,
            exercises = exercises,
            kind = plan.kind,
        )
        error = if (exercises.size < plan.exercises.size) "已合并重复动作，保留首次设置的目标。" else null
    }
    fun applySelectedExercises(index: Int, selected: List<PlannedExercise>) {
        val exercises = editor.exercises
        error = null
        if (index < 0) {
            val combined = (exercises + selected).distinctPlanExercises()
            if (combined.size < exercises.size + selected.size) error = "已跳过计划中已有的动作。"
            editor = editor.copy(exercises = combined)
        } else {
            val replacement = selected.firstOrNull() ?: return
            val current = exercises.getOrNull(index) ?: return
            val identity = replacement.planExerciseKey()
            when {
                exercises.withIndex().any { it.index != index && it.value.planExerciseKey() == identity } -> {
                    error = "该动作已在计划中。"
                }
                current.planExerciseKey() != identity -> updateExercise(index, replacement)
            }
        }
    }
    fun moveExercise(index: Int, to: Int) {
        if (to !in editor.exercises.indices) return
        val updated = editor.exercises.toMutableList().apply { add(to, removeAt(index)) }
        editor = editor.copy(exercises = updated)
    }
    fun persistPlan() {
        val id = editor.id ?: return
        if (busy) return
        val saved = WorkoutPlan(id, editor.name.trim(), editor.exercises, kind = editor.kind)
        if (saved.name.isEmpty() || saved.exercises.isEmpty()) {
            error = "请填写计划名称并添加至少一个动作。"
            return
        }
        busy = true
        error = null
        scope.launch {
            try {
                onSave(saved)
                editor = PlanEditorState()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "保存计划失败，请重试。"
            } finally {
                busy = false
            }
        }
    }
    fun setArchived(plan: WorkoutPlan) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                onSave(plan.copy(archived = !plan.archived))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "计划状态更新失败，请重试。"
            } finally {
                busy = false
            }
        }
    }
    BackHandler(enabled = editorId != null || busy, onBack = ::back)
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        Box(
            Modifier.fillMaxSize().padding(insets).imePadding().testTag("progress-page"),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier.widthIn(max = 620.dp).fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column {
                    if (editorId != null) {
                        TextButton(
                            onClick = ::back,
                            enabled = !busy,
                            modifier = Modifier.heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 0.dp),
                        ) { Text("返回") }
                    }
                    Text(
                        when (editorId) {
                            null -> "我的进度"
                            0L -> "新建训练计划"
                            else -> "编辑训练计划"
                        },
                        modifier = if (editorId == null) Modifier.padding(top = 14.dp) else Modifier,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (editorId != null) {
                        PlanKindSelector(
                            selected = editor.kind,
                            enabled = !busy,
                            onSelect = { kind -> editor = editor.copy(kind = kind) },
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (editorId == null) {
                    LazyColumn(
                        state = progressScroll,
                        modifier = Modifier.weight(1f).testTag("progress-list"),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item(key = "training-history") { TrainingHistorySection(entries, planNames) }
                        bodyProgress?.let { actions ->
                            item(key = "body-progress") { BodyProgressSection(actions) }
                        }
                        item(key = "plans-header") {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        "我的训练计划",
                                        modifier = Modifier.testTag("progress-plan-list"),
                                        style = MaterialTheme.typography.titleLarge,
                                    )
                                    if (visiblePlans.isNotEmpty()) {
                                        Text(
                                            "${visiblePlans.size} 个计划",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Button(
                                    onClick = { editor = PlanEditorState(id = 0L); error = null },
                                    enabled = !busy,
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) { Text("新建计划") }
                            }
                        }
                        if (archivedCount > 0) {
                            item {
                                TextButton(onClick = { showArchived = !viewingArchive }, enabled = !busy) {
                                    Text(if (viewingArchive) "查看使用中的计划" else "已归档 · $archivedCount")
                                }
                            }
                        }
                        if (visiblePlans.isEmpty()) {
                            item {
                                Card(
                                    Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.large,
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                    ),
                                ) {
                                    Text(
                                        "添加常用动作，保存后就能从日历按计划训练。",
                                        modifier = Modifier.padding(16.dp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        items(visiblePlans, key = WorkoutPlan::id) { plan ->
                            TrainingPlanCard(
                                plan = plan,
                                enabled = !busy,
                                onEdit = { openPlan(plan, copy = false) },
                                onCopy = { openPlan(plan, copy = true) },
                                onArchive = { setArchived(plan) },
                                onDelete = { deleting = plan.id },
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item {
                            OutlinedTextField(
                                value = editor.name,
                                onValueChange = { editor = editor.copy(name = it) },
                                modifier = Modifier.fillMaxWidth().testTag("plan-name"),
                                label = { Text("计划名称") },
                                enabled = !busy,
                                shape = MaterialTheme.shapes.medium,
                                singleLine = true,
                            )
                        }
                        item {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "动作清单 · ${editor.exercises.size} 个",
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                FilledTonalButton(
                                    onClick = { pickerFor = -1 },
                                    enabled = !busy,
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) { Text("添加动作") }
                            }
                        }
                        itemsIndexed(editor.exercises) { index, item ->
                            PlanExerciseCard(
                                exercise = item,
                                index = index,
                                count = editor.exercises.size,
                                kind = editor.kind,
                                onTarget = { targetIndex = index },
                                onReplace = { pickerFor = index },
                                onMove = { offset -> moveExercise(index, index + offset) },
                                onRemove = {
                                    editor = editor.copy(
                                        exercises = editor.exercises.toMutableList().apply { removeAt(index) },
                                    )
                                },
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Button(
                            onClick = ::persistPlan,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).heightIn(min = 48.dp),
                            enabled = !busy && editor.name.isNotBlank() && editor.exercises.isNotEmpty(),
                            shape = MaterialTheme.shapes.medium,
                        ) { Text(if (busy) "正在保存…" else "保存计划") }
                    }
                }
            }
        }
    }
    pickerFor?.let { index ->
        ExerciseSelectionDialog(
            singleSelection = index >= 0,
            onAdd = { items ->
                applySelectedExercises(index, items)
                pickerFor = null
            },
            onDismiss = { pickerFor = null },
        )
    }
    targetIndex?.let { index ->
        editor.exercises.getOrNull(index)?.let { exercise ->
            PlanTargetDialog(
                exercise = exercise,
                kind = editor.kind,
                onDismiss = { targetIndex = null },
                onSave = { updated ->
                    updateExercise(index, updated)
                    targetIndex = null
                },
            )
        }
    }
    deleting?.let { id ->
        AlertDialog(
            onDismissRequest = { if (!busy) deleting = null },
            title = { Text("删除训练计划？") },
            text = { Text(plans.firstOrNull { it.id == id }?.name.orEmpty()) },
            shape = MaterialTheme.shapes.extraLarge,
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            onDelete(id)
                            deleting = null
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            error = "删除计划失败，请重试。"
                            deleting = null
                        } finally {
                            busy = false
                        }
                    }
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { deleting = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun PlanKindSelector(
    selected: WorkoutKind,
    enabled: Boolean,
    onSelect: (WorkoutKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("计划类型", style = MaterialTheme.typography.titleMedium)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().testTag("plan-kind-selector")) {
            planKinds.forEachIndexed { index, kind ->
                SegmentedButton(
                    selected = selected == kind,
                    onClick = { onSelect(kind) },
                    enabled = enabled,
                    shape = SegmentedButtonDefaults.itemShape(index, planKinds.size),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = colors.primary,
                        activeContentColor = colors.onPrimary,
                        activeBorderColor = colors.primary,
                        inactiveContainerColor = colors.surface,
                        inactiveContentColor = colors.onSurface,
                        inactiveBorderColor = colors.outline,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("plan-kind-${kind.name}"),
                    label = { Text(workoutKindName(kind), style = MaterialTheme.typography.labelLarge) },
                )
            }
        }
    }
}

@Composable
private fun TrainingPlanCard(
    plan: WorkoutPlan,
    enabled: Boolean,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(start = 16.dp, top = 14.dp, end = 12.dp, bottom = 8.dp)) {
            Text(plan.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                "${workoutKindName(plan.kind)} · ${plan.exercises.size} 个动作",
                modifier = Modifier.padding(top = 3.dp),
                style = MaterialTheme.typography.labelLarge,
                color = colors.primary,
            )
            val exerciseNames = plan.exercises.take(3).joinToString(" · ") { it.name }
            if (exerciseNames.isNotEmpty()) {
                Text(
                    exerciseNames,
                    modifier = Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
            ) {
                Box {
                    TextButton(
                        onClick = { menuOpen = true },
                        enabled = enabled,
                        modifier = Modifier.heightIn(min = 48.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant),
                    ) { Text("更多") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("复制计划") }, onClick = { menuOpen = false; onCopy() })
                        DropdownMenuItem(
                            text = { Text(if (plan.archived) "恢复计划" else "归档计划") },
                            onClick = { menuOpen = false; onArchive() },
                        )
                        DropdownMenuItem(text = { Text("删除计划") }, onClick = { menuOpen = false; onDelete() })
                    }
                }
                if (!plan.archived) {
                    FilledTonalButton(
                        onClick = onEdit,
                        enabled = enabled,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("编辑") }
                }
            }
        }
    }
}

@Composable
private fun PlanExerciseCard(
    exercise: PlannedExercise,
    index: Int,
    count: Int,
    kind: WorkoutKind,
    onTarget: () -> Unit,
    onReplace: () -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Row(
            Modifier.padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
            ) {
                Text(
                    (index + 1).toString(),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(exercise.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                ExerciseMediaLink(exercise.exerciseId, exercise.name)
                val goal = if (kind == WorkoutKind.CARDIO) {
                    "目标 ${exercise.targetSets} 段"
                } else {
                    val weight = exercise.targetWeightKg?.let { " · ${weightText(it)} kg" }.orEmpty()
                    "${exercise.targetSets} 组 × ${exercise.targetRepetitions} 次$weight"
                }
                Text(goal, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            TextButton(
                onClick = onTarget,
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 5.dp),
            ) { Text("目标") }
            Box {
                TextButton(
                    onClick = { showMenu = true },
                    modifier = Modifier.heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 5.dp),
                ) { Text("更多") }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    DropdownMenuItem(text = { Text("替换动作") }, onClick = {
                        showMenu = false
                        onReplace()
                    })
                    DropdownMenuItem(text = { Text("上移") }, enabled = index > 0, onClick = {
                        showMenu = false
                        onMove(-1)
                    })
                    DropdownMenuItem(text = { Text("下移") }, enabled = index + 1 < count, onClick = {
                        showMenu = false
                        onMove(1)
                    })
                    DropdownMenuItem(text = { Text("移除动作") }, onClick = {
                        showMenu = false
                        onRemove()
                    })
                }
            }
        }
    }
}

@Composable
private fun PlanTargetDialog(
    exercise: PlannedExercise,
    kind: WorkoutKind,
    onDismiss: () -> Unit,
    onSave: (PlannedExercise) -> Unit,
) {
    var sets by rememberSaveable { mutableStateOf(exercise.targetSets.toString()) }
    var reps by rememberSaveable { mutableStateOf(exercise.targetRepetitions.toString()) }
    var weight by rememberSaveable { mutableStateOf(exercise.targetWeightKg?.let(::weightText).orEmpty()) }
    val validSets = sets.trim().toIntOrNull()?.takeIf { it > 0 }
    val validReps = reps.trim().toIntOrNull()?.takeIf { it > 0 }
    val validWeight = weight.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
    val cardio = kind == WorkoutKind.CARDIO
    val draft = validSets?.let { count ->
        when {
            cardio -> exercise.copy(targetSets = count)
            validReps != null && (weight.isBlank() || validWeight != null) -> {
                exercise.copy(targetSets = count, targetRepetitions = validReps, targetWeightKg = validWeight)
            }
            else -> null
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(exercise.name) },
        shape = MaterialTheme.shapes.extraLarge,
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = sets,
                        onValueChange = { sets = it },
                        modifier = Modifier.weight(1f),
                        label = { Text(if (cardio) "目标段数" else "目标组数", maxLines = 1) },
                        shape = MaterialTheme.shapes.medium,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    if (!cardio) {
                        OutlinedTextField(
                            value = reps,
                            onValueChange = { reps = it },
                            modifier = Modifier.weight(1f),
                            label = { Text("目标次数", maxLines = 1) },
                            shape = MaterialTheme.shapes.medium,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                    }
                }
                if (!cardio) {
                    OutlinedTextField(
                        value = weight,
                        onValueChange = { weight = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("参考重量 kg") },
                        shape = MaterialTheme.shapes.medium,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = draft != null,
                shape = MaterialTheme.shapes.medium,
                onClick = { draft?.let(onSave) },
            ) { Text("保存目标") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
