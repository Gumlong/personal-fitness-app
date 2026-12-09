package com.personalfitness.app.assistant

import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class PreparedAssistantPhoto(val image: AssistantImage, val thumbnail: Bitmap)

internal data class AssistantDraft(
    val question: String = "",
    val summary: String? = null,
    val photos: List<PreparedAssistantPhoto> = emptyList(),
) {
    val hasAttachments: Boolean get() = summary != null || photos.isNotEmpty()
    val outgoingQuestion: String get() = question.trim().ifEmpty {
        when {
            photos.size == 2 -> "请按日期对比这两张体态照，说明可见变化和拍摄条件的影响。"
            photos.isNotEmpty() -> "请分析这张照片，并给出适合的健身或饮食建议。"
            summary != null -> "请复盘这段时间的训练。"
            else -> ""
        }
    }

    val attachmentLabels: List<String> get() = buildList {
        if (summary != null) add("训练摘要")
        photos.forEach { add(it.image.label) }
    }

    fun requestText(): String = buildString {
        append(outgoingQuestion)
        summary?.let {
            append("\n\n以下是用户确认发送的训练摘要。请根据记录复盘，指出数据缺口，并给出 1–2 条下一次可尝试的调整。\n\n")
            append(it)
        }
    }

    fun displayText(): String = (listOf(outgoingQuestion) + attachmentLabels).joinToString("\n")
}

internal data class AssistantState(
    val loading: Boolean = true,
    val hasStoredKey: Boolean = false,
    val model: String = "",
    val availableModels: List<AssistantModel> = emptyList(),
    val messages: List<AssistantMessage> = emptyList(),
    val draft: AssistantDraft = AssistantDraft(),
    val lastPhotos: List<PreparedAssistantPhoto> = emptyList(),
    val sending: Boolean = false,
    val settingsBusy: Boolean = false,
    val settingsNotice: String? = null,
    val error: String? = null,
) {
    val configured: Boolean get() = hasStoredKey && model.isNotBlank()
}

internal class AssistantSession(context: Context) {
    private val storage = AssistantStorage(context)
    private val gateway = AssistantGateway()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var settings: AssistantSettings? = null
    private var modelListGeneration = 0L
    private val mutableState = MutableStateFlow(AssistantState())
    val state = mutableState.asStateFlow()

    init {
        scope.launch {
            val openedSettings = runCatching { storage.loadSettings() }
            val openedMessages = runCatching { storage.loadMessages() }
            settings = openedSettings.getOrNull()
            mutableState.update {
                it.copy(
                    loading = false,
                    hasStoredKey = settings?.apiKey?.isNotBlank() == true,
                    model = settings?.model.orEmpty(),
                    messages = openedMessages.getOrDefault(emptyList()),
                    error = when {
                        openedSettings.isFailure -> "模型配置暂时无法读取，请重新设置。"
                        openedMessages.isFailure -> "本机聊天记录暂时无法读取。"
                        else -> null
                    },
                )
            }
        }
    }

    fun changeQuestion(text: String) {
        changeDraft { it.copy(question = text) }
    }

    fun attachSummary(summary: String) {
        changeDraft { it.copy(summary = summary) }
    }

    fun attachPhotos(photos: List<PreparedAssistantPhoto>) {
        if (photos.isEmpty()) return
        changeDraft { it.copy(photos = photos) }
    }

    fun clearAttachments() {
        changeDraft { it.copy(summary = null, photos = emptyList()) }
    }

    private fun changeDraft(update: (AssistantDraft) -> AssistantDraft) {
        mutableState.update {
            if (it.loading || it.sending) it else it.copy(draft = update(it.draft), error = null)
        }
    }

    fun resetSettingsNotice() {
        mutableState.update { it.copy(settingsNotice = null) }
    }

    fun resetModelList() {
        modelListGeneration++
        mutableState.update { it.copy(availableModels = emptyList(), settingsNotice = null) }
    }

    fun fetchModels(key: String) {
        if (!canEditSettings()) return
        val apiKey = resolveKey(key) ?: return
        val generation = ++modelListGeneration
        runSettingsAction("暂时无法获取模型列表，请重试或手动填写模型 ID。") {
            val models = try {
                gateway.listModels(apiKey)
            } catch (failure: AssistantFailure) {
                if (generation != modelListGeneration) return@runSettingsAction null
                throw failure
            }
            if (generation != modelListGeneration) return@runSettingsAction null
            mutableState.update { it.copy(availableModels = models) }
            if (models.isEmpty()) {
                "当前未找到图文模型，可手动填写模型 ID 或推理接入点 ID。"
            } else {
                "已获取 ${models.size} 个图文模型候选。选好后可测试连接。"
            }
        }
    }

    fun testSettings(model: String, key: String) {
        if (!canEditSettings()) return
        val apiKey = resolveKey(key) ?: return
        if (model.isBlank()) {
            mutableState.update { it.copy(settingsNotice = "请先选择模型或填写模型 ID。") }
            return
        }
        runSettingsAction("连接测试失败，请重试。") {
            gateway.testConnection(AssistantSettings(apiKey, model.trim()))
            "文字与图片连接测试通过。"
        }
    }

    fun saveSettings(model: String, key: String) {
        if (!canEditSettings()) return
        val apiKey = resolveKey(key) ?: return
        val candidate = AssistantSettings(apiKey, model.trim())
        runSettingsAction("未能保存模型设置，请重试。") {
            storage.saveSettings(candidate)
            settings = candidate
            mutableState.update {
                it.copy(hasStoredKey = true, model = candidate.model, error = null)
            }
            if (candidate.model.isBlank()) "API Key 已保存。请选择模型。" else "模型设置已保存。"
        }
    }

    private fun resolveKey(input: String): String? {
        val apiKey = input.trim().ifEmpty { settings?.apiKey.orEmpty() }
        if (apiKey.isNotBlank()) return apiKey
        mutableState.update { it.copy(settingsNotice = "请先填写火山方舟 API Key。") }
        return null
    }

    private fun runSettingsAction(fallback: String, action: suspend () -> String?) {
        mutableState.update { it.copy(settingsBusy = true, settingsNotice = null) }
        scope.launch {
            try {
                val notice = action()
                mutableState.update { it.copy(settingsNotice = notice) }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                mutableState.update {
                    it.copy(settingsNotice = failure.userMessage(fallback))
                }
            } finally {
                mutableState.update { it.copy(settingsBusy = false) }
            }
        }
    }

    fun clearSettings() {
        if (!canEditSettings()) return
        mutableState.update { it.copy(settingsBusy = true, settingsNotice = null) }
        scope.launch {
            try {
                storage.saveSettings(null)
                settings = null
                mutableState.update {
                    it.copy(
                        hasStoredKey = false,
                        model = "",
                        availableModels = emptyList(),
                        settingsNotice = "已清除模型设置。",
                        error = null,
                    )
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                mutableState.update { it.copy(settingsNotice = "未能清除模型配置，请重试。") }
            } finally {
                mutableState.update { it.copy(settingsBusy = false) }
            }
        }
    }

    private fun canEditSettings(): Boolean = with(mutableState.value) { !loading && !sending && !settingsBusy }

    fun send(draft: AssistantDraft, attachmentsApproved: Boolean = false) {
        val current = mutableState.value
        val connection = settings ?: return
        if (!current.configured || current.loading || current.sending || current.settingsBusy ||
            current.draft !== draft || draft.outgoingQuestion.isBlank() ||
            (draft.hasAttachments && !attachmentsApproved)
        ) return

        mutableState.update { it.copy(sending = true, error = null) }
        scope.launch {
            try {
                val reply = gateway.reply(
                    connection,
                    current.messages,
                    draft.requestText(),
                    draft.photos.map(PreparedAssistantPhoto::image),
                )
                val updatedMessages = current.messages + listOf(
                    AssistantMessage(fromUser = true, text = draft.displayText()),
                    AssistantMessage(fromUser = false, text = reply),
                )
                mutableState.update {
                    it.copy(
                        messages = updatedMessages,
                        draft = AssistantDraft(),
                        lastPhotos = draft.photos.ifEmpty { it.lastPhotos },
                    )
                }
                try {
                    storage.saveMessages(updatedMessages)
                } catch (failure: CancellationException) {
                    throw failure
                } catch (_: Exception) {
                    mutableState.update { it.copy(error = "本次回复已显示，但未能保存到本机历史。") }
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                mutableState.update { it.copy(error = failure.userMessage("请求失败，草稿已保留。可重新发送。")) }
            } finally {
                mutableState.update { it.copy(sending = false) }
            }
        }
    }

    private fun Exception.userMessage(fallback: String): String =
        if (this is AssistantFailure) message ?: fallback else fallback
}
