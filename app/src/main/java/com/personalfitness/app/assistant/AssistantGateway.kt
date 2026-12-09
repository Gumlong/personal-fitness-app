package com.personalfitness.app.assistant

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.SocketTimeoutException
import java.net.URL
import java.util.Base64
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLException
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal data class AssistantSettings(val apiKey: String, val model: String) {
    override fun toString(): String = "AssistantSettings(已隐藏)"
}

internal data class AssistantMessage(val fromUser: Boolean, val text: String)

internal data class AssistantImage(val jpeg: ByteArray, val label: String)

internal data class AssistantModel(val id: String, val name: String)

internal class AssistantFailure(message: String) : Exception(message)

internal class AssistantGateway {
    suspend fun listModels(apiKey: String): List<AssistantModel> =
        request(apiKey = apiKey, parseResponse = ::parseAssistantModels)

    suspend fun reply(
        settings: AssistantSettings,
        history: List<AssistantMessage>,
        text: String,
        images: List<AssistantImage>,
    ): String {
        val model = settings.model.trim()
        if (model.isEmpty()) throw AssistantFailure("请填写豆包视觉模型 ID 或推理接入点 ID。")
        if (text.isBlank() && images.isEmpty()) throw AssistantFailure("请输入消息或选择图片。")
        if (images.size > 2) throw AssistantFailure("每次最多发送两张图片。")
        if (images.any { it.jpeg.isEmpty() || it.jpeg.size >= MAX_IMAGE_BYTES }) {
            throw AssistantFailure("图片为空或超过大小限制，请重新选择图片。")
        }
        return request(
            apiKey = settings.apiKey,
            hasImages = images.isNotEmpty(),
            buildBody = {
                buildAssistantRequest(model, history, text, images).toString().toByteArray(Charsets.UTF_8)
            },
            parseResponse = { parseAssistantAnswer(it, hasImages = images.isNotEmpty()) },
        )
    }

    private suspend fun <T : Any> request(
        apiKey: String,
        buildBody: (() -> ByteArray)? = null,
        hasImages: Boolean = false,
        parseResponse: (String) -> T,
    ): T {
        val key = apiKey.trim()
        if (key.isEmpty() || key.any { it !in '!'..'~' }) {
            throw AssistantFailure("请在模型设置中填写有效的火山方舟 API Key。")
        }
        val listingModels = buildBody == null
        return try {
            withTimeoutOrNull(if (listingModels) 25_000L else RESPONSE_TIMEOUT_MILLIS) {
                suspendCancellableCoroutine { continuation ->
                    Dispatchers.IO.dispatch(continuation.context, Runnable {
                        if (!continuation.isActive) return@Runnable
                        continuation.resumeWith(runCatching {
                            val body = buildBody?.invoke()
                            val url = if (listingModels) MODELS_URL else RESPONSES_URL
                            val connection = URL(url).openConnection() as HttpsURLConnection
                            continuation.invokeOnCancellation {
                                Dispatchers.IO.dispatch(EmptyCoroutineContext, Runnable {
                                    connection.disconnect()
                                })
                            }
                            try {
                                continuation.context.ensureActive()
                                connection.requestMethod = if (listingModels) "GET" else "POST"
                                connection.instanceFollowRedirects = false
                                connection.connectTimeout = 10_000
                                connection.readTimeout = if (listingModels) 15_000 else 75_000
                                connection.useCaches = false
                                connection.setRequestProperty("Authorization", "Bearer $key")
                                connection.setRequestProperty("Accept", "application/json")
                                connection.setRequestProperty("X-Fornax-Trace", "false")
                                if (body != null) {
                                    connection.doOutput = true
                                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                                    connection.setFixedLengthStreamingMode(body.size)
                                    connection.outputStream.use { it.write(body) }
                                }
                                continuation.context.ensureActive()

                                val status = connection.responseCode
                                if (status !in 200..299) {
                                    val error = runCatching {
                                        connection.errorStream?.use { JSONObject(it.readUtf8(16_384)) }
                                    }.getOrNull()?.optJSONObject("error")
                                    throw providerFailure(status, error, hasImages, listingModels)
                                }
                                val limit = if (listingModels) MODEL_LIST_MAX_BYTES else 1_048_576
                                val response = connection.inputStream.use { it.readUtf8(limit) }
                                parseResponse(response)
                            } finally {
                                connection.disconnect()
                            }
                        })
                    })
                }
            } ?: throw AssistantFailure(TIMEOUT_MESSAGE)
        } catch (_: SocketTimeoutException) {
            throw AssistantFailure(TIMEOUT_MESSAGE)
        } catch (_: SSLException) {
            throw AssistantFailure("无法与火山方舟建立安全连接，请检查网络后重试。")
        } catch (_: IOException) {
            throw AssistantFailure("无法连接火山方舟，请检查网络后重试。")
        } catch (_: SecurityException) {
            throw AssistantFailure("App 无法访问网络，请检查设备的联网权限后重试。")
        } catch (_: JSONException) {
            throw AssistantFailure("火山方舟返回了无法读取的数据，请稍后重试。")
        }
    }

    suspend fun testConnection(settings: AssistantSettings) {
        val number = Random.nextInt(100_000, 1_000_000).toString()
        val image = withContext(Dispatchers.Default) {
            AssistantImage(makeTestJpeg(number), "内置测试图片")
        }
        val answer = reply(
            settings = settings,
            history = emptyList(),
            text = "这是连接测试。请识别图片中的六位数字，并回复该数字。",
            images = listOf(image),
        )
        if (SIX_DIGITS.findAll(answer).none { it.value == number }) {
            throw AssistantFailure("模型未能识别内置测试图片，请确认支持图片输入后重试。")
        }
    }
}

internal fun buildAssistantRequest(
    model: String,
    history: List<AssistantMessage>,
    text: String,
    images: List<AssistantImage>,
): JSONObject {
    val input = JSONArray().put(message("system", FITNESS_INSTRUCTIONS))
    for (entry in history.takeLast(HISTORY_MESSAGES)) {
        val role = if (entry.fromUser) "user" else "assistant"
        val recentText = entry.text.take(HISTORY_MESSAGE_LENGTH).trimEnd { it.isHighSurrogate() }
        if (recentText.isNotBlank()) input.put(message(role, recentText))
    }

    val content = JSONArray()
    if (text.isNotBlank()) content.put(inputText(text))
    for (image in images) {
        if (image.label.isNotBlank()) content.put(inputText(image.label))
        val encoded = Base64.getEncoder().encodeToString(image.jpeg)
        content.put(
            JSONObject()
                .put("type", "input_image")
                .put("image_url", "data:image/jpeg;base64,$encoded"),
        )
    }
    input.put(message("user", content))
    return JSONObject()
        .put("model", model)
        .put("input", input)
        .put("stream", false)
        .put("store", false)
        .put("max_output_tokens", 8_192)
}

internal fun parseAssistantAnswer(body: String, hasImages: Boolean = false): String {
    val response = JSONObject(body)
    response.optJSONObject("error")?.let { throw providerFailure(0, it, hasImages) }
    when (response.optString("status")) {
        "completed" -> Unit
        "incomplete" -> throw AssistantFailure("火山方舟未完成回复，请缩短消息或减少附件后重试。")
        else -> throw AssistantFailure("火山方舟未能完成回复，请稍后重试。")
    }
    val output = response.optJSONArray("output")
    val segments = buildList {
        for (index in 0 until (output?.length() ?: 0)) {
            val item = output?.optJSONObject(index) ?: continue
            if (item.optString("type") != "message" || item.optString("role") != "assistant") continue
            val content = item.optJSONArray("content") ?: continue
            for (partIndex in 0 until content.length()) {
                val part = content.optJSONObject(partIndex) ?: continue
                if (part.optString("type") == "output_text") {
                    val text = part.opt("text") as? String
                    if (!text.isNullOrBlank()) add(text)
                }
            }
        }
    }
    return segments.joinToString("\n").trim().ifEmpty {
        throw AssistantFailure("火山方舟未返回可用的文字回复，请稍后重试。")
    }
}

internal fun parseAssistantModels(body: String): List<AssistantModel> {
    val response = JSONObject(body)
    response.optJSONObject("error")?.let {
        throw providerFailure(0, it, hasImages = false, listingModels = true)
    }
    val data = response.optJSONArray("data")
        ?: throw AssistantFailure("火山方舟返回了无法读取的模型列表，请稍后重试。")
    val candidates = buildList {
        for (index in 0 until data.length()) {
            val entry = data.optJSONObject(index) ?: continue
            val id = (entry.opt("id") as? String)?.trim().orEmpty()
            if (id.isEmpty()) continue
            val name = (entry.opt("name") as? String)?.trim().orEmpty().ifEmpty { id }
            if (!id.startsWith("doubao", ignoreCase = true) && !name.startsWith("doubao", ignoreCase = true)) {
                continue
            }
            val status = (entry.opt("status") as? String)?.trim().orEmpty()
            if (status.isNotEmpty() && status != "Published" && status != "Retiring") continue
            val modalities = entry.optJSONObject("modalities") ?: continue
            val input = modalities.optJSONArray("input_modalities") ?: continue
            val output = modalities.optJSONArray("output_modalities") ?: continue
            if (!input.containsModality("text") || !input.containsModality("image") ||
                !output.containsModality("text") || entry.responsesExplicitlyDisabled()
            ) continue
            add(entry.optLong("created", 0L) to AssistantModel(id, name))
        }
    }
    return candidates.sortedByDescending { it.first }.map { it.second }.distinctBy { it.id }
}

private fun JSONArray.containsModality(modality: String): Boolean =
    (0 until length()).any { optString(it).equals(modality, ignoreCase = true) }

private fun JSONObject.responsesExplicitlyDisabled(): Boolean {
    val support = optJSONObject("api_supported") ?: return false
    // The Models API example omits API availability, so unknown entries remain candidates.
    return support.keys().asSequence().filterIsInstance<String>().any { key ->
        if (!RESPONSE_API_NAME.matches(key.filter(Char::isLetterOrDigit))) return@any false
        val value = support.opt(key)
        if (value is JSONObject) {
            listOf("enabled", "supported", "status").any { isDisabledCapability(value.opt(it)) }
        } else {
            isDisabledCapability(value)
        }
    }
}

private fun isDisabledCapability(value: Any?): Boolean =
    value == false || value is String &&
        (value.equals("false", true) || value.equals("disabled", true) || value.equals("unsupported", true))

private fun providerFailure(
    status: Int,
    error: JSONObject?,
    hasImages: Boolean,
    listingModels: Boolean = false,
): AssistantFailure {
    val code = error?.optString("code").orEmpty()
    val message = when {
        status == 401 || code == "AuthenticationError" ->
            "火山方舟鉴权失败，请检查模型设置中的 API Key。"
        code == "OperationDenied.ServiceOverdue" || code == "AccountOverdueError" ->
            "火山方舟账户欠费或计费服务未开通，请在控制台检查账户余额和计费设置。"
        status == 408 || status == 504 -> TIMEOUT_MESSAGE
        code == "ServerOverloaded" || status in 300..399 || status in 500..599 ->
            "火山方舟服务暂不可用，请稍后重试。"
        status == 402 || status == 429 || code.contains("Quota", ignoreCase = true) ||
            code.contains("RateLimit", ignoreCase = true) || code == "SetLimitExceeded" ->
            "火山方舟请求频率或额度受限，请稍后重试或在控制台检查额度。"
        listingModels && (status == 403 || status == 404) ->
            "无法获取模型列表，请检查 API Key 所属项目及权限，或手动填写模型 ID。"
        status == 403 || status == 404 || code == "ModelNotOpen" || code == "OperationDenied.ServiceNotOpen" ->
            "无法访问配置的模型，请检查模型 ID、接入点权限和开通状态。"
        code.contains("SensitiveContent") || code == "ContentSecurityDetectionError" ->
            "火山方舟未通过内容检查，请调整文字或图片后重试。"
        status == 413 || code == "OutofContextError" ->
            "消息或图片超出模型限制，请减少内容后重试。"
        hasImages && (status == 400 || status == 422 || code.startsWith("InvalidImageURL")) ->
            "火山方舟未接受图文请求。请确认模型支持图片输入，或更换图片后重试。"
        listingModels -> "火山方舟未能返回模型列表，请稍后重试。"
        else -> "火山方舟未能处理本次请求，请检查模型设置后重试。"
    }
    return AssistantFailure(message)
}

private fun InputStream.readUtf8(limit: Int): String {
    val result = ByteArrayOutputStream()
    val buffer = ByteArray(8_192)
    var read = read(buffer)
    while (read != -1) {
        if (result.size() + read > limit) throw AssistantFailure("火山方舟返回的数据过大，请重试。")
        result.write(buffer, 0, read)
        read = read(buffer)
    }
    return String(result.toByteArray(), Charsets.UTF_8)
}

private fun message(role: String, content: Any): JSONObject =
    JSONObject().put("role", role).put("content", content)

private fun inputText(text: String): JSONObject =
    JSONObject().put("type", "input_text").put("text", text)

private fun makeTestJpeg(number: String): ByteArray {
    val bitmap = Bitmap.createBitmap(320, 160, Bitmap.Config.ARGB_8888)
    try {
        bitmap.eraseColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textAlign = Paint.Align.CENTER
            textSize = 64f
        }
        Canvas(bitmap).drawText(number, bitmap.width / 2f, 102f, paint)
        val jpeg = ByteArrayOutputStream()
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, jpeg)) {
            throw AssistantFailure("无法生成内置测试图片，请重试。")
        }
        return jpeg.toByteArray()
    } finally {
        bitmap.recycle()
    }
}

private const val RESPONSES_URL = "https://ark.cn-beijing.volces.com/api/v3/responses"
private const val MODELS_URL = "https://ark.cn-beijing.volces.com/api/v3/models"
private const val RESPONSE_TIMEOUT_MILLIS = 90_000L
private const val TIMEOUT_MESSAGE = "等待火山方舟回复超时，请重试。"
private const val MODEL_LIST_MAX_BYTES = 4_194_304
private const val MAX_IMAGE_BYTES = 10_000_000
private const val HISTORY_MESSAGES = 8
private const val HISTORY_MESSAGE_LENGTH = 2_000
private val SIX_DIGITS = Regex("(?<![0-9])[0-9]{6}(?![0-9])")
private val RESPONSE_API_NAME = Regex("responses?(api)?", RegexOption.IGNORE_CASE)
private val FITNESS_INSTRUCTIONS = """
    你是中文个人健身助手，给出简洁、可执行的一般性建议。区分用户提供的记录、画面观察与推测。
    餐食的热量和营养用估算区间并说明假设，信息不足时询问份量和烹饪方式。
    静态照片只描述可见信息，不能判断连续动作、精确体脂或诊断伤病。
    对照有日期的体态照片时，按日期说明可见差异和角度、站姿、光线的影响，必要时建议补拍。
    遇到疼痛、受伤或其他健康问题，避免诊断并建议由专业人员评估。
""".trimIndent()
