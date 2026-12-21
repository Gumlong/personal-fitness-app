package com.personalfitness.app.ui

import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.personalfitness.app.data.PlannedExercise
import com.personalfitness.app.data.SaveWorkoutResult
import com.personalfitness.app.data.WorkoutDraft
import com.personalfitness.app.data.WorkoutEntry
import com.personalfitness.app.data.WorkoutKind
import com.personalfitness.app.data.WorkoutPlan
import com.personalfitness.app.data.WorkoutSet
import com.personalfitness.app.data.appendingMissingExercises
import com.personalfitness.app.data.legacySpeedText
import com.personalfitness.app.data.planExerciseKey
import com.personalfitness.app.data.speedText
import com.personalfitness.app.timer.WorkoutTimer
import com.personalfitness.app.timer.stopwatchText
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class SetDraft(
    val fieldId: Int,
    val exercise: String = "",
    val weight: String = "",
    val repetitions: String = "",
    val exerciseId: String? = null,
    val isWarmup: Boolean = false,
    val actionPosition: Int? = null,
    val completedAtMillis: Long? = null,
    val incline: String = "",
    val speed: String = "",
    val originalPaceSecondsPerKm: Int? = null,
    val isCardioInterval: Boolean = false,
) {
    val parsedIncline: Double?
        get() = incline.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..100.0 }

    val parsedSpeed: Double?
        get() = speed.trim().replace(',', '.').replace('，', '.')
            .takeIf { value -> value.all { it in '0'..'9' || it == '.' } }
            ?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }

    fun toWorkoutSet(): WorkoutSet? {
        val name = exercise.trim()
        if (name.isEmpty()) return null
        if (isCardioInterval) {
            val inclinePercent = parsedIncline
            val speedKmh = parsedSpeed
            if (incline.isNotBlank() && inclinePercent == null) return null
            if (speed.isNotBlank() && speedKmh == null) return null
            if (inclinePercent == null && speedKmh == null) return null
            // Changing a note or incline must not replace a precise old pace with rounded speed.
            val keptPace = originalPaceSecondsPerKm?.takeIf { it > 0 && speedKmh == legacySpeedText(it).toDouble() }
            return WorkoutSet(
                exercise = name,
                weightKg = null,
                repetitions = 0,
                exerciseId = exerciseId,
                isWarmup = isWarmup,
                actionPosition = actionPosition,
                completedAtMillis = completedAtMillis,
                inclinePercent = inclinePercent,
                paceSecondsPerKm = keptPace,
                speedKmh = if (keptPace == null) speedKmh else null,
            )
        }
        val reps = repetitions.trim().toIntOrNull() ?: return null
        val kilos = weight.trim().replace(',', '.').toDoubleOrNull()
        if (reps <= 0) return null
        if (weight.isNotBlank() && (kilos == null || !kilos.isFinite() || kilos < 0)) return null
        return WorkoutSet(name, kilos, reps, exerciseId, isWarmup, actionPosition, completedAtMillis)
    }

    companion object {
        fun fromSet(id: Int, set: WorkoutSet) = SetDraft(
            fieldId = id,
            exercise = set.exercise,
            weight = set.weightKg?.let(::weightText).orEmpty(),
            repetitions = set.repetitions.toString(),
            exerciseId = set.exerciseId,
            isWarmup = set.isWarmup,
            actionPosition = set.actionPosition,
            completedAtMillis = set.completedAtMillis,
            incline = set.inclinePercent?.let(::weightText).orEmpty(),
            speed = set.speedText().orEmpty(),
            originalPaceSecondsPerKm = set.paceSecondsPerKm,
            isCardioInterval = set.isCardioInterval,
        )
    }
}

// Before v5, saved editor rows stored minutes:seconds instead of km/h at index 9.
private fun savedPaceSeconds(text: String): Int? {
    val parts = text.trim().replace('：', ':').split(':')
    if (parts.size != 2 || parts[1].length != 2) return null
    val minutes = parts[0].toIntOrNull()?.takeIf { it >= 0 } ?: return null
    val seconds = parts[1].toIntOrNull()?.takeIf { it in 0..59 } ?: return null
    return (minutes * 60L + seconds).takeIf { it in 1L..Int.MAX_VALUE.toLong() }?.toInt()
}

internal val setDraftSaver = listSaver<List<SetDraft>, String>(
    save = { rows ->
        listOf("v5") + rows.flatMap { set ->
            listOf(
                set.fieldId.toString(), set.exercise, set.weight, set.repetitions,
                set.exerciseId.orEmpty(), set.isWarmup.toString(), set.actionPosition?.toString().orEmpty(),
                set.completedAtMillis?.toString().orEmpty(),
                set.incline, set.speed, set.isCardioInterval.toString(),
                set.originalPaceSecondsPerKm?.toString().orEmpty(),
            )
        }
    },
    restore = { values ->
        val version = values.firstOrNull()
        val (headerSize, rowSize) = when (version) {
            "v5" -> 1 to 12
            "v4" -> 1 to 11
            "v3" -> 1 to 8
            "v2" -> 1 to 7
            else -> 0 to 4
        }
        values.drop(headerSize).chunked(rowSize).mapNotNull { row ->
            val id = row.firstOrNull()?.toIntOrNull()
            if (id == null || row.size != rowSize) return@mapNotNull null
            val oldFormat = version == "v4"
            val pace = if (oldFormat) savedPaceSeconds(row[9]) else row.getOrNull(11)?.toIntOrNull()
            SetDraft(
                fieldId = id,
                exercise = row[1],
                weight = row[2],
                repetitions = row[3],
                exerciseId = row.getOrNull(4)?.ifEmpty { null },
                isWarmup = row.getOrNull(5).toBoolean(),
                actionPosition = row.getOrNull(6)?.toIntOrNull(),
                completedAtMillis = row.getOrNull(7)?.toLongOrNull(),
                incline = row.getOrNull(8).orEmpty(),
                speed = if (oldFormat) pace?.let(::legacySpeedText).orEmpty() else row.getOrNull(9).orEmpty(),
                originalPaceSecondsPerKm = pace,
                isCardioInterval = row.getOrNull(10).toBoolean(),
            )
        }
    },
)

internal data class EditorAction(val position: Int, val exercise: PlannedExercise)

private val editorActionsSaver = listSaver<List<EditorAction>, String>(
    save = { actions ->
        actions.flatMap { (position, exercise) ->
            listOf(
                position.toString(), exercise.name, exercise.exerciseId.orEmpty(), exercise.targetSets.toString(),
                exercise.targetRepetitions.toString(), exercise.targetWeightKg?.toString().orEmpty(),
            )
        }
    },
    restore = { values ->
        values.chunked(6).map { row ->
            EditorAction(
                row[0].toInt(),
                PlannedExercise(row[1], row[2].ifEmpty { null }, row[3].toInt(), row[4].toInt(), row[5].toDoubleOrNull()),
            )
        }
    },
)

private val workoutTimerSaver = listSaver<WorkoutTimer, Long>(
    save = { listOf(it.accumulatedMillis, it.startedAtMillis ?: -1L) },
    restore = { (accumulated, startedAt) ->
        WorkoutTimer(accumulated, startedAt.takeIf { it >= 0L })
    },
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkoutEditor(
    date: LocalDate,
    existing: WorkoutEntry?,
    onSave: suspend (WorkoutEntry, Boolean) -> SaveWorkoutResult,
    onClose: () -> Unit,
    clock: () -> Long = SystemClock::elapsedRealtime,
    preferManualTime: Boolean = existing != null || date.isBefore(LocalDate.now()),
    plan: WorkoutPlan? = null,
    draft: WorkoutDraft? = null,
    onDraftChange: suspend (WorkoutDraft) -> Unit = {},
    onDiscardDraft: suspend () -> Unit = {},
    wallClock: () -> Long = System::currentTimeMillis,
    onAddPlanExercises: (suspend (List<PlannedExercise>) -> Unit)? = null,
) {
    val initial = existing ?: draft?.entry
    val initialPlan = draft?.plan ?: plan
    val recordId = initial?.id ?: 0L
    val recordPlanId = initial?.planId ?: initialPlan?.id?.takeIf { it > 0L }
    val keepsDraft = initialPlan != null && existing == null
    val structured = initialPlan != null || existing?.sets?.any { it.actionPosition != null } == true
    val context = LocalContext.current.applicationContext
    val bootCount = remember(context) {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1).takeIf { it >= 0 }
    }
    var kind by rememberSaveable { mutableStateOf((initial?.kind ?: initialPlan?.kind ?: WorkoutKind.STRENGTH).name) }
    var title by rememberSaveable { mutableStateOf(initial?.title ?: initialPlan?.name.orEmpty()) }
    var manualTime by rememberSaveable {
        mutableStateOf(
            if (draft == null) preferManualTime else
                initial?.durationSeconds != null ||
                    (preferManualTime && draft.startedAtMillis == null && draft.accumulatedMillis == 0L),
        )
    }
    var durationMinutes by rememberSaveable {
        mutableStateOf(initial?.durationSeconds?.div(60L)?.takeIf { it > 0L }?.toString().orEmpty())
    }
    var durationSeconds by rememberSaveable {
        mutableStateOf(initial?.durationSeconds?.rem(60L)?.takeIf { it > 0L }?.toString().orEmpty())
    }
    var timer by rememberSaveable(stateSaver = workoutTimerSaver) {
        val start = draft?.startedAtMillis?.takeIf { bootCount != null && draft.bootCount == bootCount && it <= clock() }
        mutableStateOf(WorkoutTimer(draft?.accumulatedMillis ?: 0L, start))
    }
    var notes by rememberSaveable { mutableStateOf(initial?.notes.orEmpty()) }
    var sets by rememberSaveable(stateSaver = setDraftSaver) {
        mutableStateOf(initial?.sets.orEmpty().mapIndexed { index, set -> SetDraft.fromSet(index, set) })
    }
    var actions by rememberSaveable(stateSaver = editorActionsSaver) {
        mutableStateOf(initialPlan?.exercises?.mapIndexed(::EditorAction) ?: initial?.sets.orEmpty()
            .mapNotNull { set ->
                set.actionPosition?.let { position -> EditorAction(position, PlannedExercise(set.exercise, set.exerciseId)) }
            }.distinctBy(EditorAction::position).sortedBy(EditorAction::position))
    }
    var activePosition by rememberSaveable {
        mutableIntStateOf(draft?.entry?.sets?.lastOrNull()?.actionPosition ?: actions.firstOrNull()?.position ?: 0)
    }
    var setInDialog by rememberSaveable(stateSaver = setDraftSaver) { mutableStateOf(emptyList<SetDraft>()) }
    var pickAction by rememberSaveable { mutableStateOf(false) }
    var actionRetry by remember { mutableStateOf(emptyList<PlannedExercise>()) }
    var nextFieldId by rememberSaveable { mutableIntStateOf(sets.size) }
    var saving by remember { mutableStateOf(false) }
    var closed by remember { mutableStateOf(false) }
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var restReplacement by remember { mutableStateOf<WorkoutEntry?>(null) }
    val scope = rememberCoroutineScope()
    val draftMutex = remember { Mutex() }
    val persistDraft by rememberUpdatedState(onDraftChange)
    val selectedKind = WorkoutKind.valueOf(kind)
    val isRest = selectedKind == WorkoutKind.REST
    val isStrength = selectedKind == WorkoutKind.STRENGTH
    val isCardio = selectedKind == WorkoutKind.CARDIO
    val hasExistingCardioSets = isCardio && initial?.kind == WorkoutKind.CARDIO

    fun appendActions(exercises: List<PlannedExercise>) {
        val current = actions.map(EditorAction::exercise)
        val added = current.appendingMissingExercises(exercises).drop(current.size)
        if (added.isEmpty()) return
        val firstPosition = (actions.maxOfOrNull(EditorAction::position) ?: -1) + 1
        actions = actions + added.mapIndexed { index, exercise -> EditorAction(firstPosition + index, exercise) }
    }

    LaunchedEffect(initialPlan?.exercises) {
        appendActions(initialPlan?.exercises.orEmpty())
    }

    fun addChosenActions(chosen: List<PlannedExercise>) {
        if (saving) return
        pickAction = false
        actionRetry = emptyList()
        val firstKey = chosen.firstOrNull()?.planExerciseKey() ?: return
        val updatePlan = onAddPlanExercises

        fun showChosenActions() {
            appendActions(chosen)
            actions.firstOrNull { it.exercise.planExerciseKey() == firstKey }?.let { activePosition = it.position }
        }

        if (updatePlan == null) {
            showChosenActions()
            return
        }
        saving = true
        error = null
        scope.launch {
            try {
                draftMutex.withLock {
                    updatePlan(chosen)
                    showChosenActions()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                actionRetry = chosen
            } finally {
                saving = false
            }
        }
    }

    fun parseManualDuration(): Long? {
        if (durationMinutes.isBlank() && durationSeconds.isBlank()) return null
        val minutes = durationMinutes.trim().ifEmpty { "0" }.toLongOrNull() ?: return null
        val seconds = durationSeconds.trim().ifEmpty { "0" }.toIntOrNull() ?: return null
        if (seconds !in 0..59 || minutes !in 0L..((Long.MAX_VALUE - seconds) / 60L)) return null
        return (minutes * 60L + seconds).takeIf { it > 0L }
    }

    fun snapshot(): WorkoutDraft? {
        if (!keepsDraft) return null
        val snapshotPlan = requireNotNull(initialPlan).copy(exercises = actions.map(EditorAction::exercise))
        return WorkoutDraft(
            entry = WorkoutEntry(
                id = recordId,
                date = date,
                kind = selectedKind,
                title = title.trim().ifEmpty { snapshotPlan.name },
                durationSeconds = if (manualTime) parseManualDuration() else null,
                notes = notes,
                sets = sets.mapNotNull(SetDraft::toWorkoutSet),
                planId = recordPlanId,
            ),
            plan = snapshotPlan,
            accumulatedMillis = timer.accumulatedMillis,
            startedAtMillis = timer.startedAtMillis,
            bootCount = bootCount,
        )
    }

    val pendingDraft = snapshot()
    LaunchedEffect(pendingDraft, saving, closed) {
        if (pendingDraft == null || saving || closed) return@LaunchedEffect
        try {
            draftMutex.withLock {
                if (!saving && !closed) snapshot()?.let { persistDraft(it) }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = "暂时无法保留训练草稿，可以重试或保存训练记录。"
        }
    }

    fun closeEditor() {
        if (saving) return
        if (keepsDraft || timer.isRunning || timer.accumulatedMillis > 0L) confirmLeave = true else onClose()
    }

    fun keepDraftAndClose() {
        if (saving) return
        timer = timer.pause(clock())
        val savedDraft = snapshot() ?: return
        saving = true
        confirmLeave = false
        scope.launch {
            try {
                draftMutex.withLock { persistDraft(savedDraft) }
                closed = true
                onClose()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "保留草稿失败，请重试。"
            } finally {
                saving = false
            }
        }
    }

    fun discardDraft() {
        if (saving) return
        saving = true
        confirmDiscard = false
        scope.launch {
            try {
                draftMutex.withLock { onDiscardDraft() }
                closed = true
                onClose()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "删除草稿失败，请重试。"
            } finally {
                saving = false
            }
        }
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
                val result = draftMutex.withLock { onSave(record, replaceRest) }
                when (result) {
                    SaveWorkoutResult.SAVED -> {
                        closed = true
                        onClose()
                    }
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
            val entered = parseManualDuration()
            if (entered == null) {
                error = "请填写有效的时长，秒数应为 0 到 59。"
                return
            }
            entered
        } else {
            null
        }
        val completedSets = mutableListOf<WorkoutSet>()
        if (isStrength || (isCardio && structured) || hasExistingCardioSets) {
            sets.forEachIndexed { index, set ->
                val completed = set.toWorkoutSet()
                if (completed == null) {
                    error = if (set.isCardioInterval) {
                        "第 ${index + 1} 段需要动作名称和有效的坡度或速度。"
                    } else {
                        "第 ${index + 1} 组需要动作名称和有效次数，重量可留空。"
                    }
                    return
                }
                completedSets += completed
            }
        }
        if (keepsDraft && completedSets.isEmpty()) {
            error = if (isCardio) "请先记录至少一段有氧训练，或返回日历保留草稿。"
            else "请先记录至少一组训练，或返回日历保留草稿。"
            return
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
                id = recordId,
                date = date,
                kind = selectedKind,
                title = name,
                durationSeconds = savedDuration,
                notes = notes.trim(),
                sets = completedSets,
                planId = recordPlanId.takeIf { !isRest },
            )
        )
    }

    BackHandler(onBack = ::closeEditor)
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    Scaffold(
        containerColor = colors.background,
    ) { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets).imePadding(),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 8.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        enabled = !saving,
                        onClick = ::closeEditor,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("返回日历") }
                    Text(
                        readableDate(date),
                        modifier = Modifier.weight(1f),
                        style = typography.labelLarge,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.End,
                    )
                }
                Text(
                    if (existing == null) "记录训练" else "编辑训练",
                    style = typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            Column(
                Modifier.weight(1f).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (!structured) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("记录类型", style = typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            WorkoutKind.entries.forEach { type ->
                                FilterChip(
                                    selected = selectedKind == type,
                                    onClick = {
                                        if (type == WorkoutKind.REST) timer = timer.pause(clock())
                                        kind = type.name
                                        error = null
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("kind-${type.name}"),
                                    enabled = !saving,
                                    shape = MaterialTheme.shapes.medium,
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colors.primaryContainer,
                                        selectedLabelColor = colors.onPrimaryContainer,
                                    ),
                                    label = { Text(workoutKindName(type)) },
                                )
                            }
                        }
                    }
                }
                if (!isRest) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it; error = null },
                        modifier = Modifier.fillMaxWidth().testTag("workout-title"),
                        enabled = !saving,
                        shape = MaterialTheme.shapes.medium,
                        label = {
                            Text(when {
                                structured -> "训练名称"
                                isStrength -> "训练部位"
                                else -> "有氧项目"
                            })
                        },
                        placeholder = { Text(if (isStrength) "例如 胸部" else "例如 跑步") },
                        singleLine = true,
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.extraLarge,
                        color = if (manualTime) colors.surfaceContainerLow else colors.primaryContainer,
                        contentColor = if (manualTime) colors.onSurface else colors.onPrimaryContainer,
                        border = if (manualTime) BorderStroke(1.dp, colors.outlineVariant) else null,
                    ) {
                        Column(
                            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("训练时长", Modifier.weight(1f), style = typography.titleSmall)
                                TextButton(
                                    onClick = ::switchTimeMode,
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("workout-duration-mode"),
                                    enabled = !saving,
                                ) { Text(if (manualTime) "使用计时器" else "手动补录") }
                            }
                            if (manualTime) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    OutlinedTextField(
                                        value = durationMinutes,
                                        onValueChange = { durationMinutes = it; error = null },
                                        modifier = Modifier.weight(1f).testTag("workout-duration"),
                                        enabled = !saving,
                                        shape = MaterialTheme.shapes.medium,
                                        label = { Text("分钟") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    )
                                    OutlinedTextField(
                                        value = durationSeconds,
                                        onValueChange = { durationSeconds = it; error = null },
                                        modifier = Modifier.weight(1f),
                                        enabled = !saving,
                                        shape = MaterialTheme.shapes.medium,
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
                        }
                    }
                }
                if (!isRest && structured) {
                    PlannedSetsSection(
                        date = date,
                        actions = actions,
                        activePosition = activePosition,
                        sets = sets,
                        enabled = !saving,
                        showTargets = keepsDraft,
                        cardioWorkout = isCardio,
                        onSelect = { activePosition = it },
                        onPickAction = { pickAction = true },
                        onAdd = { action, copy ->
                            val byCopy = if (copy) {
                                sets.lastOrNull { it.actionPosition == action.position && it.isCardioInterval == isCardio }
                            } else null
                            setInDialog = listOf(
                                SetDraft(
                                    fieldId = nextFieldId,
                                    exercise = action.exercise.name,
                                    weight = if (isCardio) "" else
                                        byCopy?.weight ?: action.exercise.targetWeightKg?.let(::weightText).orEmpty(),
                                    repetitions = byCopy?.repetitions.orEmpty(),
                                    exerciseId = action.exercise.exerciseId,
                                    actionPosition = action.position,
                                    completedAtMillis = wallClock(),
                                    incline = byCopy?.incline.orEmpty(),
                                    speed = byCopy?.speed.orEmpty(),
                                    isCardioInterval = isCardio,
                                )
                            )
                        },
                        onEdit = { row ->
                            setInDialog = listOf(row.copy(isCardioInterval = row.isCardioInterval || isCardio))
                        },
                    )
                } else if (isStrength) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("实际组次（可选）", Modifier.weight(1f), style = typography.titleMedium)
                        TextButton(
                            modifier = Modifier.heightIn(min = 48.dp),
                            enabled = !saving,
                            onClick = {
                                sets = sets + SetDraft(
                                    fieldId = nextFieldId,
                                    exercise = sets.lastOrNull()?.exercise.orEmpty(),
                                    completedAtMillis = wallClock(),
                                )
                                nextFieldId++
                            },
                        ) { Text("添加一组") }
                    }
                    sets.forEachIndexed { index, draft ->
                        key(draft.fieldId) {
                            SetFields(
                                index = index,
                                date = date,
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
                if (hasExistingCardioSets) {
                    val ungrouped = sets.filter { it.actionPosition == null }
                    if (ungrouped.isNotEmpty()) {
                        Text("已记录的有氧训练", style = typography.titleMedium)
                        ungrouped.forEachIndexed { index, row ->
                            CompletedSetRow(index, row, date, enabled = !saving, cardioAction = true, showExercise = true) {
                                setInDialog = listOf(row.copy(isCardioInterval = true))
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !saving,
                    shape = MaterialTheme.shapes.medium,
                    label = { Text("备注（可选）") },
                    minLines = 2,
                    maxLines = 4,
                )
            }
            HorizontalDivider(color = colors.outlineVariant)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = colors.surfaceContainerLowest,
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    error?.let { message ->
                        Surface(
                            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                            shape = MaterialTheme.shapes.medium,
                            color = colors.errorContainer,
                            contentColor = colors.onErrorContainer,
                        ) {
                            Text(message, Modifier.padding(12.dp), style = typography.bodySmall)
                        }
                    }
                    Button(
                        enabled = !saving,
                        onClick = ::saveForm,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("save-workout"),
                        shape = MaterialTheme.shapes.medium,
                    ) { Text(if (saving) "正在保存…" else "保存记录") }
                }
            }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(if (keepsDraft) "返回日历？" else "放弃这次记录？") },
            text = {
                if (keepsDraft) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("确认过的训练记录会保留为草稿，返回时暂停计时。")
                        TextButton(onClick = {
                            confirmLeave = false
                            confirmDiscard = true
                        }) { Text("放弃本次训练", color = MaterialTheme.colorScheme.error) }
                    }
                } else {
                    Text("离开后，这次计时和未保存的内容会清除。")
                }
            },
            confirmButton = {
                TextButton(onClick = if (keepsDraft) ::keepDraftAndClose else onClose) {
                    Text(if (keepsDraft) "保留草稿并返回" else "放弃")
                }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("继续记录") } },
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("删除本次训练草稿？") },
            text = { Text(if (recordId == 0L) "草稿中的训练记录和时长将被清除。" else "已保存的训练记录会保留。") },
            confirmButton = { TextButton(onClick = ::discardDraft) { Text("删除草稿") } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("取消") } },
        )
    }

    if (pickAction) {
        ExercisePickerDialog(
            onAdd = ::addChosenActions,
            onDismiss = { pickAction = false },
        )
    }

    if (actionRetry.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { actionRetry = emptyList() },
            title = { Text("未能将动作加入训练计划") },
            text = { Text("已保留所选动作，可以重试。") },
            confirmButton = { TextButton(onClick = { addChosenActions(actionRetry) }) { Text("重试") } },
            dismissButton = { TextButton(onClick = { actionRetry = emptyList() }) { Text("取消") } },
        )
    }

    setInDialog.singleOrNull()?.let { draftSet ->
        val previous = sets.firstOrNull { it.fieldId == draftSet.fieldId }
        PlannedSetDialog(
            draft = draftSet,
            legacySet = previous?.takeIf { draftSet.isCardioInterval && !it.isCardioInterval },
            onChange = { setInDialog = listOf(it) },
            onDismiss = { setInDialog = emptyList() },
            onConfirm = {
                sets = if (previous == null) {
                    nextFieldId++
                    sets + draftSet
                } else {
                    sets.map { if (it.fieldId == draftSet.fieldId) draftSet else it }
                }
                error = null
                setInDialog = emptyList()
            },
            onRemove = if (previous == null) null else {
                {
                    sets = sets.filterNot { it.fieldId == draftSet.fieldId }
                    error = null
                    setInDialog = emptyList()
                }
            },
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

@OptIn(ExperimentalLayoutApi::class)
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
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stopwatchText(timer.elapsedSeconds(now)),
            modifier = Modifier.testTag("workout-timer-value"),
            color = colors.onPrimaryContainer,
            style = MaterialTheme.typography.displaySmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onToggle,
                modifier = Modifier.heightIn(min = 48.dp).testTag("workout-timer-toggle"),
                enabled = enabled,
                shape = MaterialTheme.shapes.medium,
            ) {
                Text(when {
                    timer.isRunning -> "暂停计时"
                    hasElapsed -> "继续计时"
                    else -> "开始计时"
                })
            }
            if (timer.isRunning || hasElapsed) {
                TextButton(
                    onClick = onReset,
                    enabled = enabled,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("清零") }
            }
        }
        WorkoutTimerNotificationStatus(timer)
    }
}

@Composable
private fun SetFields(
    index: Int,
    date: LocalDate,
    draft: SetDraft,
    enabled: Boolean,
    onChange: (SetDraft) -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLowest,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("第 ${index + 1} 组", style = MaterialTheme.typography.titleSmall)
                    draft.completedAtMillis?.let { time ->
                        Text(
                            "完成于 ${readableSetTime(time, date)}",
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                TextButton(
                    enabled = enabled,
                    onClick = onRemove,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("移除") }
            }
            OutlinedTextField(
                value = draft.exercise,
                onValueChange = { onChange(draft.copy(exercise = it)) },
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled,
                shape = MaterialTheme.shapes.medium,
                label = { Text("动作") },
                singleLine = true,
            )
            WorkoutSetInputs(draft = draft, enabled = enabled, onChange = onChange)
        }
    }
}
