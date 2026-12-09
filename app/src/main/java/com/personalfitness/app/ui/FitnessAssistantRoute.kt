package com.personalfitness.app.ui

import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personalfitness.app.assistant.AssistantDraft
import com.personalfitness.app.assistant.AssistantSession
import com.personalfitness.app.assistant.PreparedAssistantPhoto
import com.personalfitness.app.data.WorkoutEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class AssistantDialog { SETTINGS, REVIEW, SOURCE, SINGLE_PHOTO, COMPARE_PHOTOS }

@Composable
internal fun FitnessAssistantRoute(
    session: AssistantSession,
    entries: List<WorkoutEntry>,
    progress: BodyProgressActions?,
) {
    val state by session.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var dialog by rememberSaveable { mutableStateOf<AssistantDialog?>(null) }
    var preview by remember { mutableStateOf<AssistantDraft?>(null) }
    var preparing by remember { mutableStateOf(false) }
    var preparationError by remember { mutableStateOf<String?>(null) }

    fun preparePhotos(load: suspend () -> List<PreparedAssistantPhoto>) {
        if (preparing) return
        preparing = true
        preparationError = null
        scope.launch {
            try {
                session.attachPhotos(load())
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                preparationError = "照片读取失败。请重新选择照片。"
            } finally {
                preparing = false
            }
        }
    }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { preparePhotos { listOf(prepareAssistantPhoto(context, it)) } }
    }

    FitnessAssistantScreen(
        messages = state.messages,
        draft = state.draft.question,
        onDraftChange = {
            preparationError = null
            session.changeQuestion(it)
        },
        configured = state.configured,
        busy = state.sending || state.settingsBusy || preparing || state.loading,
        error = preparationError ?: state.error,
        onOpenSettings = {
            focus.clearFocus()
            session.resetModelList()
            dialog = AssistantDialog.SETTINGS
        },
        onReviewTraining = {
            focus.clearFocus()
            dialog = AssistantDialog.REVIEW
        },
        onComparePhotos = {
            focus.clearFocus()
            dialog = AssistantDialog.COMPARE_PHOTOS
        },
        onAttachPhoto = {
            focus.clearFocus()
            dialog = AssistantDialog.SOURCE
        },
        onSend = {
            focus.clearFocus()
            preparationError = null
            if (state.draft.hasAttachments) preview = state.draft else session.send(state.draft)
        },
        attachmentLabels = state.draft.attachmentLabels,
        onRemoveAttachments = session::clearAttachments,
        activeModel = state.model,
        busyLabel = when {
            preparing -> "正在准备照片…"
            state.loading -> "正在读取本机设置…"
            state.settingsBusy -> "正在处理模型设置…"
            else -> "豆包正在回复…"
        },
    )

    when (dialog) {
        AssistantDialog.SETTINGS -> {
            DisposableEffect(session) {
                onDispose { session.resetModelList() }
            }
            AssistantSettingsDialog(
                initialModel = state.model,
                hasStoredKey = state.hasStoredKey,
                models = state.availableModels,
                onFetchModels = session::fetchModels,
                onKeyChanged = session::resetModelList,
                busy = state.settingsBusy || state.loading,
                status = state.settingsNotice,
                onTest = session::testSettings,
                onSave = session::saveSettings,
                onClear = session::clearSettings,
                onInputChanged = session::resetSettingsNotice,
                onDismiss = {
                    dialog = null
                    view.postOnAnimation {
                        focus.clearFocus(force = true)
                        context.getSystemService(InputMethodManager::class.java)
                            ?.hideSoftInputFromWindow(view.windowToken, 0)
                    }
                },
            )
        }

        AssistantDialog.REVIEW -> AssistantTrainingReviewDialog(
            entries = entries,
            weights = progress?.snapshot?.weights.orEmpty(),
            onAttach = {
                session.attachSummary(it)
                preparationError = null
                dialog = null
            },
            onDismiss = { dialog = null },
        )

        AssistantDialog.SOURCE -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("选择照片来源") },
            text = {
                Column {
                    TextButton(onClick = {
                        dialog = null
                        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) { Text("系统相册") }
                    if (progress != null) {
                        TextButton(onClick = { dialog = AssistantDialog.SINGLE_PHOTO }) { Text("健身相册") }
                    }
                    if (state.lastPhotos.isNotEmpty()) {
                        TextButton(onClick = {
                            session.attachPhotos(state.lastPhotos)
                            dialog = null
                        }) { Text("引用上次发送的照片") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text("取消") } },
        )

        AssistantDialog.SINGLE_PHOTO, AssistantDialog.COMPARE_PHOTOS -> if (progress != null) {
            AssistantAlbumPicker(
                actions = progress,
                compare = dialog == AssistantDialog.COMPARE_PHOTOS,
                onSelect = { photos ->
                    dialog = null
                    preparePhotos {
                        photos.map { photo ->
                            prepareAssistantPhoto(progress.photoFile(photo), "体态照 · " + photo.date)
                        }
                    }
                },
                onDismiss = { dialog = null },
            )
        }

        null -> Unit
    }

    preview?.let { approvedDraft ->
        AssistantSendPreview(
            draft = approvedDraft,
            onCancel = { preview = null },
            onConfirm = {
                preview = null
                session.send(approvedDraft, attachmentsApproved = true)
            },
        )
    }
}

@Composable
private fun AssistantSendPreview(draft: AssistantDraft, onCancel: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        modifier = Modifier.testTag("assistant-send-preview"),
        onDismissRequest = onCancel,
        title = { Text("确认发送给豆包") },
        text = {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("本次内容和必要的近期聊天文字会发往火山方舟，数据处理适用其服务条款。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(draft.outgoingQuestion)
                AssistantPhotoPreviews(draft.photos)
                draft.summary?.let {
                    Text("训练摘要", style = MaterialTheme.typography.titleSmall)
                    Text(it, style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("取消") } },
        confirmButton = {
            Button(onClick = onConfirm, modifier = Modifier.testTag("assistant-confirm-send")) { Text("确认发送") }
        },
    )
}
