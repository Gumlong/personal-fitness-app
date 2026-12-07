package com.personalfitness.app.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.personalfitness.app.data.SaveWorkoutResult
import com.personalfitness.app.data.WorkoutEntry
import com.personalfitness.app.data.WorkoutKind
import com.personalfitness.app.data.WorkoutSet
import com.personalfitness.app.timer.WorkoutTimer
import com.personalfitness.app.timer.stopwatchText
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class SetDraft(
    val fieldId: Int,
    val exercise: String = "",
    val weight: String = "",
    val repetitions: String = "",
)

private val setDraftSaver = listSaver<List<SetDraft>, String>(
    save = { rows ->
        rows.flatMap { set -> listOf(set.fieldId.toString(), set.exercise, set.weight, set.repetitions) }
    },
    restore = { values ->
        values.chunked(4).map { (fieldId, exercise, weight, repetitions) ->
            SetDraft(fieldId.toInt(), exercise, weight, repetitions)
        }
    },
)

private val workoutTimerSaver = listSaver<WorkoutTimer, Long>(
    save = { listOf(it.accumulatedMillis, it.startedAtMillis ?: -1L) },
    restore = { (accumulated, startedAt) ->
        WorkoutTimer(accumulated, startedAt.takeIf { it >= 0L })
    },
)

@Composable
internal fun WorkoutEditor(
    date: LocalDate,
    existing: WorkoutEntry?,
    onSave: suspend (WorkoutEntry, Boolean) -> SaveWorkoutResult,
    onClose: () -> Unit,
    clock: () -> Long = SystemClock::elapsedRealtime,
    preferManualTime: Boolean = existing != null || date.isBefore(LocalDate.now()),
) {
    var kind by rememberSaveable { mutableStateOf(existing?.kind?.name ?: WorkoutKind.STRENGTH.name) }
    var title by rememberSaveable { mutableStateOf(existing?.title.orEmpty()) }
    var manualTime by rememberSaveable { mutableStateOf(preferManualTime) }
    var durationMinutes by rememberSaveable {
        mutableStateOf(existing?.durationSeconds?.div(60L)?.takeIf { it > 0L }?.toString().orEmpty())
    }
    var durationSeconds by rememberSaveable {
        mutableStateOf(existing?.durationSeconds?.rem(60L)?.takeIf { it > 0L }?.toString().orEmpty())
    }
    var timer by rememberSaveable(stateSaver = workoutTimerSaver) { mutableStateOf(WorkoutTimer()) }
    var notes by rememberSaveable { mutableStateOf(existing?.notes.orEmpty()) }
    var sets by rememberSaveable(stateSaver = setDraftSaver) {
        mutableStateOf(existing?.sets.orEmpty().mapIndexed { index, set ->
            SetDraft(index, set.exercise, set.weightKg?.let(::weightText).orEmpty(), set.repetitions.toString())
        })
    }
    var nextFieldId by rememberSaveable { mutableIntStateOf(sets.size) }
    var saving by remember { mutableStateOf(false) }
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var restReplacement by remember { mutableStateOf<WorkoutEntry?>(null) }
    val scope = rememberCoroutineScope()
    val selectedKind = WorkoutKind.valueOf(kind)
    val isRest = selectedKind == WorkoutKind.REST
    val isStrength = selectedKind == WorkoutKind.STRENGTH

    fun closeEditor() {
        if (saving) return
        if (timer.isRunning || timer.accumulatedMillis > 0L) confirmLeave = true else onClose()
    }

    fun switchTimeMode() {
        if (!manualTime) {
            val now = clock()
            timer = timer.pause(now)
            val elapsed = timer.elapsedSeconds(now)
            if (elapsed > 0L) {
                durationMinutes = (elapsed / 60L).takeIf { it > 0L }?.toString().orEmpty()
                durationSeconds = (elapsed % 60L).takeIf { it > 0L }?.toString().orEmpty()
            }
        }
        manualTime = !manualTime
        error = null
    }

    fun submit(record: WorkoutEntry, replaceRest: Boolean = false) {
        if (saving) return
        saving = true
        error = null
        scope.launch {
            try {
                when (onSave(record, replaceRest)) {
                    SaveWorkoutResult.SAVED -> onClose()
                    SaveWorkoutResult.CONFIRM_REPLACE_REST -> restReplacement = record
                    SaveWorkoutResult.REST_CONFLICT -> error = "这一天已有训练记录，无法同时标记为休息。"
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "保存失败，请重试。已填写的内容还在。"
            } finally {
                saving = false
            }
        }
    }

    fun saveForm() {
        val name = if (isRest) "休息" else title.trim()
        if (name.isEmpty()) {
            error = if (isStrength) "请填写训练部位。" else "请填写有氧项目。"
            return
        }
        val enteredDuration = if (!isRest && manualTime &&
            (durationMinutes.isNotBlank() || durationSeconds.isNotBlank())
        ) {
            val minutes = durationMinutes.trim().ifEmpty { "0" }.toLongOrNull()
            val seconds = durationSeconds.trim().ifEmpty { "0" }.toIntOrNull()
            if (minutes == null || seconds == null || seconds !in 0..59 ||
                minutes !in 0L..((Long.MAX_VALUE - seconds) / 60L) || (minutes == 0L && seconds == 0)
            ) {
                error = "请填写有效的时长，秒数应为 0 到 59。"
                return
            }
            minutes * 60L + seconds
        } else {
            null
        }
        val completedSets = mutableListOf<WorkoutSet>()
        if (isStrength) {
            sets.forEachIndexed { index, set ->
                val exercise = set.exercise.trim()
                val repetitions = set.repetitions.trim().toIntOrNull()
                val weight = set.weight.trim().replace(',', '.').toDoubleOrNull()
                if (exercise.isEmpty() || repetitions == null || repetitions <= 0 ||
                    (set.weight.isNotBlank() && (weight == null || weight < 0 || !weight.isFinite()))
                ) {
                    error = "第 ${index + 1} 组需要动作名称和有效次数，重量可留空。"
                    return
                }
                completedSets += WorkoutSet(exercise, weight, repetitions)
            }
        }
        val savedDuration = if (!isRest && !manualTime) {
            val now = clock()
            timer = timer.pause(now)
            timer.elapsedSeconds(now).takeIf { it > 0L }
        } else {
            enteredDuration
        }
        submit(
            WorkoutEntry(
                id = existing?.id ?: 0L,
                date = date,
                kind = selectedKind,
                title = name,
                durationSeconds = savedDuration,
                notes = notes.trim(),
                sets = completedSets,
            )
        )
    }

    BackHandler(onBack = ::closeEditor)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
    ) { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets).imePadding(),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(enabled = !saving, onClick = ::closeEditor) { Text("返回日历") }
                Text(
                    if (existing == null) "记录训练" else "编辑训练",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(readableDate(date), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(
                Modifier.weight(1f).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("记录类型", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WorkoutKind.entries.forEach { type ->
                        FilterChip(
                            selected = selectedKind == type,
                            onClick = {
                                if (type == WorkoutKind.REST) timer = timer.pause(clock())
                                kind = type.name
                                error = null
                            },
                            modifier = Modifier.testTag("kind-${type.name}"),
                            enabled = !saving,
                            label = { Text(workoutKindName(type)) },
                        )
                    }
                }
                if (!isRest) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("训练时长", style = MaterialTheme.typography.titleSmall)
                        TextButton(
                            onClick = ::switchTimeMode,
                            modifier = Modifier.testTag("workout-duration-mode"),
                            enabled = !saving,
                        ) { Text(if (manualTime) "使用计时器" else "手动补录") }
                    }
                    if (manualTime) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = durationMinutes,
                                onValueChange = { durationMinutes = it; error = null },
                                modifier = Modifier.weight(1f).testTag("workout-duration"),
                                enabled = !saving,
                                label = { Text("分钟") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                            OutlinedTextField(
                                value = durationSeconds,
                                onValueChange = { durationSeconds = it; error = null },
                                modifier = Modifier.weight(1f),
                                enabled = !saving,
                                label = { Text("秒") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                        }
                    } else {
                        WorkoutTimerPanel(
                            timer = timer,
                            clock = clock,
                            enabled = !saving,
                            onToggle = {
                                val now = clock()
                                timer = if (timer.isRunning) timer.pause(now) else timer.start(now)
                            },
                            onReset = { timer = WorkoutTimer() },
                        )
                    }
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it; error = null },
                        modifier = Modifier.fillMaxWidth().testTag("workout-title"),
                        enabled = !saving,
                        label = { Text(if (isStrength) "训练部位" else "有氧项目") },
                        placeholder = { Text(if (isStrength) "例如 胸部" else "例如 跑步") },
                        singleLine = true,
                    )
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !saving,
                    label = { Text("备注（可选）") },
                    minLines = 2,
                    maxLines = 4,
                )
                if (isStrength) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("实际组次（可选）", style = MaterialTheme.typography.titleSmall)
                        TextButton(
                            enabled = !saving,
                            onClick = {
                                sets = sets + SetDraft(nextFieldId, sets.lastOrNull()?.exercise.orEmpty())
                                nextFieldId++
                            },
                        ) { Text("添加一组") }
                    }
                    sets.forEachIndexed { index, draft ->
                        key(draft.fieldId) {
                            SetFields(
                                index = index,
                                draft = draft,
                                enabled = !saving,
                                onChange = { updated ->
                                    sets = sets.map { if (it.fieldId == updated.fieldId) updated else it }
                                    error = null
                                },
                                onRemove = {
                                    sets = sets.filterNot { it.fieldId == draft.fieldId }
                                    error = null
                                },
                            )
                        }
                    }
                }
            }
            HorizontalDivider()
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                error?.let {
                    Text(
                        it,
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Button(
                    enabled = !saving,
                    onClick = ::saveForm,
                    modifier = Modifier.fillMaxWidth().testTag("save-workout"),
                ) { Text(if (saving) "正在保存…" else "保存记录") }
            }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("放弃这次记录？") },
            text = { Text("离开后，这次计时和未保存的内容会清除。") },
            confirmButton = { TextButton(onClick = onClose) { Text("放弃") } },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("继续记录") } },
        )
    }

    restReplacement?.let { record ->
        AlertDialog(
            onDismissRequest = { restReplacement = null },
            title = { Text("替换休息标记？") },
            text = { Text("这一天标记了休息。保存这次训练会移除当天的休息标记。") },
            confirmButton = {
                TextButton(onClick = {
                    restReplacement = null
                    submit(record, replaceRest = true)
                }) { Text("替换并保存") }
            },
            dismissButton = { TextButton(onClick = { restReplacement = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun WorkoutTimerPanel(
    timer: WorkoutTimer,
    clock: () -> Long,
    enabled: Boolean,
    onToggle: () -> Unit,
    onReset: () -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember(timer, clock) { mutableLongStateOf(clock()) }
    LaunchedEffect(timer, clock, lifecycle) {
        if (!timer.isRunning) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = clock()
                val milliseconds = timer.elapsedMillis(now)
                delay(1000L - milliseconds % 1000L)
            }
        }
    }

    val hasElapsed = timer.accumulatedMillis > 0L
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stopwatchText(timer.elapsedSeconds(now)),
                modifier = Modifier.testTag("workout-timer-value"),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.headlineLarge,
                fontFamily = FontFamily.Monospace,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onToggle,
                    modifier = Modifier.testTag("workout-timer-toggle"),
                    enabled = enabled,
                ) {
                    Text(when {
                        timer.isRunning -> "暂停计时"
                        hasElapsed -> "继续计时"
                        else -> "开始计时"
                    })
                }
                if (timer.isRunning || hasElapsed) {
                    TextButton(onClick = onReset, enabled = enabled) { Text("清零") }
                }
            }
            WorkoutTimerNotificationStatus(timer)
        }
    }
}

@Composable
private fun SetFields(
    index: Int,
    draft: SetDraft,
    enabled: Boolean,
    onChange: (SetDraft) -> Unit,
    onRemove: () -> Unit,
) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("第 ${index + 1} 组", style = MaterialTheme.typography.labelLarge)
                TextButton(enabled = enabled, onClick = onRemove) { Text("移除") }
            }
            OutlinedTextField(
                value = draft.exercise,
                onValueChange = { onChange(draft.copy(exercise = it)) },
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled,
                label = { Text("动作") },
                singleLine = true,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WorkoutWeightPicker(
                    value = draft.weight,
                    onValueChange = { onChange(draft.copy(weight = it)) },
                    modifier = Modifier.weight(1f),
                    enabled = enabled,
                )
                OutlinedTextField(
                    value = draft.repetitions,
                    onValueChange = { onChange(draft.copy(repetitions = it)) },
                    modifier = Modifier.weight(1f),
                    enabled = enabled,
                    label = { Text("次数") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        }
    }
}
