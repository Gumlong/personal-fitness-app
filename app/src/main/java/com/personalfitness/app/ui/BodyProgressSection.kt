package com.personalfitness.app.ui

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.personalfitness.app.data.FitnessPhoto
import com.personalfitness.app.data.ProgressSnapshot
import com.personalfitness.app.data.WeightRecord
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.abs

internal data class BodyProgressActions(
    val snapshot: ProgressSnapshot,
    val saveWeight: suspend (WeightRecord, LocalDate?, Boolean) -> Boolean,
    val deleteWeight: suspend (LocalDate) -> Unit,
    val saveGoal: suspend (Double?) -> Unit,
    val importPhotos: suspend (LocalDate, List<Uri>) -> Int,
    val movePhoto: suspend (Long, LocalDate) -> Unit,
    val deletePhoto: suspend (Long) -> Unit,
    val photoFile: (FitnessPhoto) -> File,
)

private enum class WeightRange(val label: String, val days: Long?) {
    RECENT("近 30 日", 30),
    LONGER("近 90 日", 90),
    ALL("全部", null),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BodyProgressSection(actions: BodyProgressActions) {
    val weights = remember(actions.snapshot.weights) { actions.snapshot.weights.sortedBy(WeightRecord::date) }
    val latest = weights.lastOrNull()
    val previous = weights.getOrNull(weights.lastIndex - 1)
    val target = actions.snapshot.targetWeightKg
    var range by rememberSaveable { mutableStateOf(WeightRange.RECENT) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var showAlbum by rememberSaveable { mutableStateOf(false) }
    var showGoal by rememberSaveable { mutableStateOf(false) }
    var showEditor by rememberSaveable { mutableStateOf(false) }
    var editEpochDay by rememberSaveable { mutableStateOf<Long?>(null) }
    val today = LocalDate.now()
    val points = remember(weights, range, today) {
        range.days?.let { days ->
            val cutoff = today.minusDays(days - 1)
            weights.filter { it.date >= cutoff }
        } ?: weights
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("body-progress")) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("体重趋势", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 10.dp))
            Button(
                onClick = {
                    editEpochDay = null
                    showEditor = true
                },
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.heightIn(min = 48.dp).testTag("add-weight"),
            ) { Text("记录体重") }
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (latest != null) {
                    val delta = previous?.let { latest.weightKg - it.weightKg }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "${bodyKg(latest.weightKg)} kg",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "最新记录 · ${bodyDate(latest.date)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (delta != null) {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                            ) {
                                Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                    Text("较上次", style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        "${if (delta > 0.00001) "+" else ""}${bodyKg(delta)} kg",
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        WeightRange.entries.forEach { option ->
                            FilterChip(
                                selected = range == option,
                                onClick = { range = option },
                                label = { Text(option.label) },
                            )
                        }
                    }
                    if (points.isEmpty()) {
                        Text("这段时间没有体重记录。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        WeightPlot(points)
                    }
                } else {
                    Text("还没有体重记录。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val goalStatus = target?.let { value ->
                        latest?.let { current ->
                            val difference = current.weightKg - value
                            when {
                                abs(difference) < 0.00001 -> "已达目标"
                                difference > 0 -> "高于目标 ${bodyKg(difference)} kg"
                                else -> "低于目标 ${bodyKg(-difference)} kg"
                            }
                        }
                    }
                    if (target != null) {
                        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("目标 ${bodyKg(target)} kg", style = MaterialTheme.typography.labelLarge)
                            if (goalStatus != null) {
                                Text(goalStatus, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    TextButton(onClick = { showGoal = true }) { Text(if (target == null) "设置目标" else "修改目标") }
                    if (weights.isNotEmpty()) {
                        TextButton(onClick = { showHistory = true }) { Text("查看全部") }
                    }
                }
            }
        }
        FilledTonalButton(
            onClick = { showAlbum = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("open-fitness-album"),
            shape = MaterialTheme.shapes.medium,
        ) {
            val count = actions.snapshot.photos.size
            Text(if (count == 0) "健身相册" else "健身相册 · $count 张")
        }
    }

    if (showHistory) {
        WeightHistoryDialog(
            weights = weights.asReversed(),
            onEdit = {
                editEpochDay = it.date.toEpochDay()
                showEditor = true
            },
            onDelete = actions.deleteWeight,
            onDismiss = { showHistory = false },
        )
    }
    if (showEditor) {
        WeightEditDialog(
            existing = weights.firstOrNull { it.date.toEpochDay() == editEpochDay },
            records = weights,
            save = actions.saveWeight,
            onDismiss = { showEditor = false },
        )
    }
    if (showGoal) {
        WeightGoalDialog(target, actions.saveGoal) { showGoal = false }
    }
    if (showAlbum) {
        FitnessAlbum(actions = actions, onDismiss = { showAlbum = false })
    }
}

@Composable
private fun WeightPlot(points: List<WeightRecord>) {
    val colors = MaterialTheme.colorScheme
    val first = points.first()
    val last = points.last()
    val minimum = points.minOf(WeightRecord::weightKg)
    val maximum = points.maxOf(WeightRecord::weightKg)
    val margin = ((maximum - minimum) * 0.15).coerceAtLeast(0.25)
    val low = minimum - margin
    val high = maximum + margin
    val span = last.date.toEpochDay() - first.date.toEpochDay()
    val description = "${points.size} 条体重记录，${bodyKg(first.weightKg)} 至 ${bodyKg(last.weightKg)} 公斤"

    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(
                Modifier.height(118.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End,
            ) {
                listOf(high, (high + low) / 2, low).forEach { tick ->
                    Text(bodyKg(tick), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                }
            }
            Canvas(
                Modifier.weight(1f).height(118.dp).semantics { contentDescription = description },
            ) {
                val inset = 6.dp.toPx()
                val plotHeight = (size.height - 2 * inset).coerceAtLeast(0f)
                val plotWidth = (size.width - 2 * inset).coerceAtLeast(0f)
                for (line in 0..2) {
                    val y = inset + line * plotHeight / 2
                    drawLine(colors.outlineVariant, Offset(0f, y), Offset(size.width, y))
                }
                val positions = points.map { point ->
                    val elapsed = point.date.toEpochDay() - first.date.toEpochDay()
                    val fraction = if (span == 0L) 0.5f else (elapsed.toDouble() / span).toFloat()
                    val y = ((high - point.weightKg) / (high - low)).toFloat()
                    Offset(inset + plotWidth * fraction, inset + plotHeight * y)
                }
                positions.zipWithNext().forEach { (from, to) ->
                    drawLine(colors.primary, from, to, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                }
                positions.forEachIndexed { index, point ->
                    drawCircle(colors.primary, radius = (if (index == positions.lastIndex) 4 else 2).dp.toPx(), center = point)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 32.dp),
            horizontalArrangement = if (span == 0L) Arrangement.Center else Arrangement.SpaceBetween,
        ) {
            Text(shortBodyDate(first.date), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            if (span != 0L) {
                Text(shortBodyDate(last.date), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeightHistoryDialog(
    weights: List<WeightRecord>,
    onEdit: (WeightRecord) -> Unit,
    onDelete: suspend (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    BodyProgressDialog("体重记录", onDismiss = { if (!busy) onDismiss() }) {
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (weights.isEmpty()) item { Text("还没有体重记录。") }
            items(weights, key = { it.date.toEpochDay() }) { row ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Text("${bodyKg(row.weightKg)} kg", style = MaterialTheme.typography.titleMedium)
                        Text(bodyDate(row.date), style = MaterialTheme.typography.bodySmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(enabled = !busy, onClick = { onEdit(row) }) { Text("编辑") }
                            TextButton(enabled = !busy, onClick = { deleting = row.date.toEpochDay() }) { Text("删除") }
                        }
                    }
                }
            }
        }
    }
    deleting?.let { day ->
        AlertDialog(
            onDismissRequest = { if (!busy) deleting = null },
            title = { Text("删除体重记录？") },
            text = { Text(bodyDate(LocalDate.ofEpochDay(day))) },
            dismissButton = { TextButton(enabled = !busy, onClick = { deleting = null }) { Text("取消") } },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            onDelete(LocalDate.ofEpochDay(day))
                            deleting = null
                            error = null
                        } catch (failure: CancellationException) {
                            throw failure
                        } catch (_: Exception) {
                            error = "删除失败，请重试。"
                            deleting = null
                        } finally {
                            busy = false
                        }
                    }
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
        )
    }
}

@Composable
private fun WeightEditDialog(
    existing: WeightRecord?,
    records: List<WeightRecord>,
    save: suspend (WeightRecord, LocalDate?, Boolean) -> Boolean,
    onDismiss: () -> Unit,
) {
    var value by rememberSaveable { mutableStateOf(existing?.let { bodyKg(it.weightKg) }.orEmpty()) }
    var epochDay by rememberSaveable { mutableStateOf((existing?.date ?: LocalDate.now()).toEpochDay()) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var confirmReplace by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val date = LocalDate.ofEpochDay(epochDay)
    val entered = parseBodyKg(value)
    val scope = rememberCoroutineScope()
    fun submit(replace: Boolean) {
        if (busy || entered == null) return
        busy = true
        error = null
        scope.launch {
            try {
                if (save(WeightRecord(date, entered), existing?.date, replace)) onDismiss()
                else confirmReplace = true
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                confirmReplace = false
                error = "保存体重失败，请重试。"
            } finally {
                busy = false
            }
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (existing == null) "记录体重" else "编辑体重") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(enabled = !busy, onClick = { pickingDate = true }) { Text("日期 · ${bodyDate(date)}") }
                BodyKgField(value, "体重（kg）", busy) { value = it }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("取消") } },
        confirmButton = {
            TextButton(enabled = !busy && entered != null, onClick = { submit(false) }) { Text("保存") }
        },
    )
    if (pickingDate) {
        BodyDatePicker(date, onSelect = { epochDay = it.toEpochDay(); pickingDate = false }) { pickingDate = false }
    }
    if (confirmReplace) {
        val recorded = records.firstOrNull { it.date == date }
        AlertDialog(
            onDismissRequest = { if (!busy) confirmReplace = false },
            title = { Text("更新当天的体重？") },
            text = {
                Text(recorded?.let { "${bodyDate(it.date)} 已记录 ${bodyKg(it.weightKg)} kg。" } ?: "当天已有记录。")
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { confirmReplace = false }) { Text("取消") } },
            confirmButton = { TextButton(enabled = !busy, onClick = { submit(true) }) { Text("更新") } },
        )
    }
}

@Composable
private fun WeightGoalDialog(target: Double?, save: suspend (Double?) -> Unit, onDismiss: () -> Unit) {
    var value by rememberSaveable { mutableStateOf(target?.let(::bodyKg).orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun submit(weight: Double?) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                save(weight)
                onDismiss()
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                error = "保存目标失败，请重试。"
            } finally {
                busy = false
            }
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("目标体重") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BodyKgField(value, "目标体重（kg）", busy) { value = it }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (target != null) {
                    TextButton(enabled = !busy, onClick = { submit(null) }) { Text("移除目标") }
                }
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("取消") } },
        confirmButton = {
            TextButton(enabled = !busy && parseBodyKg(value) != null, onClick = { submit(parseBodyKg(value)) }) {
                Text("保存")
            }
        },
    )
}

@Composable
private fun BodyKgField(value: String, label: String, busy: Boolean, onChange: (String) -> Unit) {
    val invalid = value.isNotBlank() && parseBodyKg(value) == null
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        isError = invalid,
        supportingText = if (invalid) ({ Text("请输入 0.01 到 1000 之间的重量。") }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        enabled = !busy,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun BodyProgressDialog(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(0.95f).fillMaxHeight(0.88f),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                Modifier.padding(16.dp).imePadding(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
                content()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BodyDatePicker(date: LocalDate, onSelect: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val todayMillis = LocalDate.now().toEpochDay() * MILLIS_PER_DAY
    val selectableDates = remember(todayMillis) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis <= todayMillis
        }
    }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = date.toEpochDay() * MILLIS_PER_DAY,
        selectableDates = selectableDates,
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
        confirmButton = {
            TextButton(
                enabled = state.selectedDateMillis != null,
                onClick = { state.selectedDateMillis?.let { onSelect(LocalDate.ofEpochDay(it / MILLIS_PER_DAY)) } },
            ) { Text("确定") }
        },
    ) {
        DatePicker(state)
    }
}

private const val MILLIS_PER_DAY = 86_400_000L
private val bodyDateFormatter = DateTimeFormatter.ofPattern("yyyy 年 M 月 d 日")
private val shortBodyDateFormatter = DateTimeFormatter.ofPattern("M/d")

internal fun bodyDate(date: LocalDate): String = date.format(bodyDateFormatter)
private fun shortBodyDate(date: LocalDate): String = date.format(shortBodyDateFormatter)
private fun parseBodyKg(value: String): Double? = value.trim().replace(',', '.').toDoubleOrNull()
    ?.takeIf { it.isFinite() && it in 0.01..1_000.0 }
private fun bodyKg(value: Double): String = value.toBigDecimal().setScale(2, java.math.RoundingMode.HALF_UP)
    .stripTrailingZeros().toPlainString()
