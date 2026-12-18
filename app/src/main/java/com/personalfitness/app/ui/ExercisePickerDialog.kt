package com.personalfitness.app.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personalfitness.app.data.CatalogExercise
import com.personalfitness.app.data.ExerciseMedia
import com.personalfitness.app.data.PlannedExercise
import com.personalfitness.app.data.catalogBodyName
import com.personalfitness.app.data.catalogEquipmentName
import com.personalfitness.app.data.catalogTargetName
import com.personalfitness.app.data.readExerciseCatalog
import com.personalfitness.app.data.searchCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ExercisePickerDialog(
    onAdd: (List<PlannedExercise>) -> Unit,
    onDismiss: () -> Unit,
) {
    ExerciseSelectionDialog(onAdd = onAdd, onDismiss = onDismiss, singleSelection = false)
}

@Composable
internal fun ExerciseSelectionDialog(
    onAdd: (List<PlannedExercise>) -> Unit,
    onDismiss: () -> Unit,
    singleSelection: Boolean,
) {
    val context = LocalContext.current
    var retry by remember { mutableIntStateOf(0) }
    val catalogResult by produceState<Result<List<CatalogExercise>>?>(null, context, retry) {
        value = null
        value = try {
            Result.success(withContext(Dispatchers.IO) { readExerciseCatalog(context) })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        }
    }
    val mediaLibrary = LocalExerciseMediaLibrary.current
    val exerciseMedia = mediaLibrary?.media?.collectAsStateWithLifecycle()?.value.orEmpty()
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    var mediaMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var mediaImportFailed by rememberSaveable { mutableStateOf(false) }
    var hasMediaOnly by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf<String?>(null) }
    var equipment by rememberSaveable { mutableStateOf<String?>(null) }
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val resultsState = rememberLazyListState()
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var customEntry by rememberSaveable { mutableStateOf(false) }
    var customName by rememberSaveable { mutableStateOf("") }
    val catalog = catalogResult?.getOrNull().orEmpty()
    val indexedCatalog = remember(catalog) { catalog.associateBy { it.id } }
    val detail = detailId?.let(indexedCatalog::get)
    val pickMediaPack = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && mediaLibrary != null && !importing) {
            importing = true
            mediaMessage = null
            scope.launch {
                try {
                    val count = mediaLibrary.importZip(uri, indexedCatalog.keys)
                    mediaImportFailed = count == 0
                    mediaMessage = if (count == 0) "没有找到可匹配的动作素材。"
                    else "已导入 $count 个动作的素材。"
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    mediaImportFailed = true
                    mediaMessage = "导入失败，请检查 ZIP 文件后重试。"
                } finally {
                    importing = false
                }
            }
        }
    }
    val colors = MaterialTheme.colorScheme
    val matches = remember(catalog, query, body, equipment, target, hasMediaOnly, exerciseMedia) {
        val filtered = catalog.searchCatalog(query, body, equipment, target)
        if (hasMediaOnly) filtered.filter { it.id in exerciseMedia } else filtered
    }
    val bodies = remember(catalog) { catalog.map { it.body }.distinct().sorted() }
    val equipmentOptions = remember(catalog) { catalog.map { it.equipment }.distinct().sorted() }
    val targets = remember(catalog) { catalog.map { it.target }.distinct().sorted() }
    fun addSelection(id: String) {
        if (id in selected) return
        selected = if (singleSelection) arrayListOf(id) else ArrayList(selected + id)
    }
    fun back() {
        when {
            customEntry -> customEntry = false
            detailId != null -> detailId = null
            else -> onDismiss()
        }
    }
    Dialog(
        onDismissRequest = ::back,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BackHandler(enabled = customEntry || detailId != null, onBack = ::back)
        Surface(
            modifier = Modifier.widthIn(max = 620.dp).fillMaxWidth(0.96f).fillMaxHeight(0.94f),
            shape = MaterialTheme.shapes.extraLarge,
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Column(
                Modifier.padding(16.dp).imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        when {
                            customEntry -> "自建动作"
                            detailId != null -> "动作详情"
                            else -> "选择训练动作"
                        },
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    TextButton(onClick = ::back, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(if (customEntry || detailId != null) "返回" else "关闭")
                    }
                }
                if (customEntry) {
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it },
                        label = { Text("动作名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                    )
                    Button(
                        enabled = customName.isNotBlank(),
                        onClick = {
                            val custom = PlannedExercise(name = customName.trim())
                            onAdd(if (singleSelection) listOf(custom) else {
                                selected.mapNotNull { indexedCatalog[it]?.plannedExercise() } + custom
                            })
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.medium,
                    ) { Text("加入自建动作") }
                } else if (detailId != null) {
                    if (detail != null) {
                        ExerciseDetails(detail, exerciseMedia[detail.id], Modifier.weight(1f))
                        Button(
                            onClick = {
                                addSelection(detail.id)
                                detailId = null
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = MaterialTheme.shapes.medium,
                        ) { Text(if (detail.id in selected) "返回选择" else "选择这个动作") }
                    } else {
                        Text(if (catalogResult == null) "正在读取动作" else "暂时找不到这个动作")
                    }
                } else {
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("搜索动作、器械或肌群") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "搜索动作、器械或肌群" },
                        shape = MaterialTheme.shapes.medium,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = colors.surfaceContainerHigh,
                            unfocusedContainerColor = colors.surfaceContainerLow,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                    )
                    LazyColumn(
                        state = resultsState,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item {
                            Row(
                                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CatalogFilter(
                                    "训练部位", body, bodies, ::catalogBodyName,
                                    Modifier.weight(1f).fillMaxHeight(), "exercise-filter-body",
                                ) { body = it }
                                CatalogFilter(
                                    "训练器械", equipment, equipmentOptions, ::catalogEquipmentName,
                                    Modifier.weight(1f).fillMaxHeight(), "exercise-filter-equipment",
                                ) { equipment = it }
                                CatalogFilter(
                                    "目标肌群", target, targets, ::catalogTargetName,
                                    Modifier.weight(1f).fillMaxHeight(), "exercise-filter-target",
                                ) { target = it }
                            }
                            val filtersActive = body != null || equipment != null || target != null
                            if (catalogResult?.isSuccess == true) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        "${matches.size} 个匹配动作",
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.onSurfaceVariant,
                                    )
                                    if (filtersActive) {
                                        TextButton(
                                            onClick = {
                                                body = null
                                                equipment = null
                                                target = null
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp),
                                        ) { Text("清除筛选") }
                                    }
                                }
                            }
                        }
                        if (mediaLibrary != null && catalogResult?.isSuccess == true) {
                            item {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    FilterChip(
                                        selected = hasMediaOnly,
                                        enabled = exerciseMedia.isNotEmpty() || hasMediaOnly,
                                        onClick = { hasMediaOnly = !hasMediaOnly },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("exercise-media-filter"),
                                        label = { Text("有演示") },
                                    )
                                    TextButton(
                                        enabled = !importing,
                                        onClick = { pickMediaPack.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("exercise-media-import"),
                                    ) { Text(if (importing) "正在导入…" else "导入素材 ZIP") }
                                }
                                mediaMessage?.let {
                                    Text(
                                        it,
                                        color = if (mediaImportFailed) colors.error else colors.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                        when {
                            catalogResult == null -> item { Text("正在读取动作库…") }
                            catalogResult?.isFailure == true -> item {
                                Text("无法读取动作库")
                                TextButton(onClick = { retry++ }) { Text("重试") }
                            }
                            matches.isEmpty() -> item { Text("没有匹配的动作") }
                            else -> items(matches, key = CatalogExercise::id) { item ->
                                ExerciseResult(
                                    item = item,
                                    media = exerciseMedia[item.id],
                                    isSelected = item.id in selected,
                                    onDetails = { detailId = item.id },
                                    onToggle = {
                                        if (item.id in selected) {
                                            selected = ArrayList(selected - item.id)
                                        } else {
                                            addSelection(item.id)
                                        }
                                    },
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = colors.outlineVariant)
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = { customEntry = true },
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                        ) { Text("自建动作") }
                        Button(
                            onClick = { onAdd(selected.mapNotNull { indexedCatalog[it]?.plannedExercise() }) },
                            enabled = indexedCatalog.isNotEmpty() && selected.isNotEmpty(),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = MaterialTheme.shapes.medium,
                            contentPadding = PaddingValues(horizontal = 10.dp),
                        ) { Text("添加已选 · ${selected.size}") }
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogFilter(
    label: String,
    value: String?,
    options: List<String>,
    display: (String) -> String,
    modifier: Modifier,
    testTag: String,
    onSelect: (String?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val valueLabel = value?.let(display) ?: "全部"
    val active = value != null
    Box(modifier) {
        Surface(
            modifier = Modifier.fillMaxSize().heightIn(min = 64.dp).testTag(testTag).semantics {
                contentDescription = label
                stateDescription = valueLabel
            },
            onClick = { expanded = true },
            enabled = options.isNotEmpty(),
            shape = MaterialTheme.shapes.medium,
            color = if (active) colors.primaryContainer else colors.surfaceContainerLowest,
            contentColor = if (active) colors.onPrimaryContainer else colors.onSurface,
            border = BorderStroke(1.dp, if (active) colors.primary else colors.outlineVariant),
        ) {
            Column(
                Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        label,
                        Modifier.weight(1f),
                        color = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Text(if (expanded) "▴" else "▾", style = MaterialTheme.typography.labelSmall)
                }
                Text(
                    valueLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 300.dp),
        ) {
            val choices = listOf(null) + options
            choices.forEach { option ->
                val current = option == value
                DropdownMenuItem(
                    text = { Text(option?.let(display) ?: "全部$label") },
                    trailingIcon = if (current) ({ Text("✓", color = colors.primary) }) else null,
                    modifier = Modifier.semantics { selected = current },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun ExerciseResult(
    item: CatalogExercise,
    media: ExerciseMedia?,
    isSelected: Boolean,
    onDetails: () -> Unit,
    onToggle: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    val selectionModifier = Modifier.widthIn(min = 76.dp).heightIn(min = 48.dp)
        .testTag("exercise-choice-${item.id}").semantics {
            selected = isSelected
            contentDescription = if (isSelected) "取消选择${item.name}" else "选择${item.name}"
        }
    val buttonPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) colors.primaryContainer else colors.surface,
            contentColor = if (isSelected) colors.onPrimaryContainer else colors.onSurface,
        ),
        border = BorderStroke(1.dp, if (isSelected) colors.primary else colors.outlineVariant),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 13.dp, end = 10.dp, top = 12.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (media != null) {
                ExerciseMediaThumbnail(
                    media,
                    Modifier.size(54.dp).clickable(onClickLabel = "查看动作演示", onClick = onDetails),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "${catalogBodyName(item.body)} · ${catalogEquipmentName(item.equipment)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isSelected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                )
                TextButton(
                    onClick = onDetails,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("exercise-details-${item.id}"),
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.primary),
                    contentPadding = PaddingValues(end = 8.dp),
                ) { Text("查看详情", style = MaterialTheme.typography.labelLarge) }
            }
            if (isSelected) {
                Button(onClick = onToggle, modifier = selectionModifier, shape = shape, contentPadding = buttonPadding) {
                    Text("✓ 已选", maxLines = 1)
                }
            } else {
                OutlinedButton(
                    onClick = onToggle,
                    modifier = selectionModifier,
                    shape = shape,
                    contentPadding = buttonPadding,
                    border = BorderStroke(1.dp, colors.primary),
                ) { Text("＋ 选择", maxLines = 1) }
            }
        }
    }
}

@Composable
private fun ExerciseDetails(item: CatalogExercise, media: ExerciseMedia?, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            if (!item.name.equals(item.englishName, ignoreCase = true)) {
                Text(item.englishName, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = colors.primaryContainer,
            contentColor = colors.onPrimaryContainer,
        ) {
            Text(
                "${catalogBodyName(item.body)} · ${catalogEquipmentName(item.equipment)} · ${catalogTargetName(item.target)}",
                Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                style = MaterialTheme.typography.labelLarge,
            )
        }
        Text(
            "动作 ID · " + item.id,
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        if (media != null) {
            ExerciseMediaPreview(media, Modifier.fillMaxWidth())
        }
        Text(
            "动作步骤",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        item.steps.forEachIndexed { index, step ->
            if (index > 0) HorizontalDivider(color = colors.outlineVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = colors.surfaceContainerHigh,
                    contentColor = colors.onSurface,
                ) {
                    Text(
                        (index + 1).toString(),
                        Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Text(step, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
