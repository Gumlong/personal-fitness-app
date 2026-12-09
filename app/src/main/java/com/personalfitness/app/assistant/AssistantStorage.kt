package com.personalfitness.app.assistant

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal class AssistantStorage(context: Context) {
    private val directory = context.applicationContext.noBackupFilesDir
    private val settingsFile = AtomicFile(File(directory, "assistant-settings-v1"))
    private val messagesFile = AtomicFile(File(directory, "assistant-chat-v1"))

    suspend fun loadSettings(): AssistantSettings? = access(
        "无法读取本机的模型设置，请重新保存 API Key 和模型 ID。",
    ) {
        readEncrypted(settingsFile)?.let {
            val json = JSONObject(it)
            AssistantSettings(apiKey = json.getString("apiKey"), model = json.getString("model"))
        }
    }

    suspend fun saveSettings(settings: AssistantSettings?) = access("未能保存模型设置，请重试。") {
        if (settings == null) {
            delete(settingsFile)
        } else {
            val json = JSONObject().put("apiKey", settings.apiKey).put("model", settings.model)
            writeEncrypted(settingsFile, json.toString())
        }
    }

    suspend fun loadMessages(): List<AssistantMessage> = access("无法读取本机的聊天记录。") {
        val messages = readEncrypted(messagesFile)?.let(::JSONArray) ?: return@access emptyList()
        List(messages.length()) { index ->
            val message = messages.getJSONObject(index)
            AssistantMessage(fromUser = message.getBoolean("fromUser"), text = message.getString("text"))
        }
    }

    suspend fun saveMessages(messages: List<AssistantMessage>) = access("聊天记录未能保存到本机，请重试。") {
        if (messages.isEmpty()) {
            delete(messagesFile)
        } else {
            val json = JSONArray()
            for (message in messages) {
                json.put(JSONObject().put("fromUser", message.fromUser).put("text", message.text))
            }
            writeEncrypted(messagesFile, json.toString())
        }
    }

    private suspend fun <T> access(errorMessage: String, operation: () -> T): T =
        withContext(Dispatchers.IO) {
            fileLock.withLock {
                try {
                    operation()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    throw AssistantFailure(errorMessage)
                }
            }
        }

    private fun readEncrypted(file: AtomicFile): String? {
        val encrypted = readFile(file) ?: return null
        check(encrypted.size > IV_BYTES + TAG_BITS / 8)
        val iv = encrypted.copyOfRange(0, IV_BYTES)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, encryptionKey(create = false), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(file.baseFile.name.toByteArray(Charsets.UTF_8))
        return String(cipher.doFinal(encrypted, IV_BYTES, encrypted.size - IV_BYTES), Charsets.UTF_8)
    }

    private fun writeEncrypted(file: AtomicFile, contents: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey(create = true))
        cipher.updateAAD(file.baseFile.name.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        check(iv.size == IV_BYTES)
        val encrypted = iv + cipher.doFinal(contents.toByteArray(Charsets.UTF_8))
        val stream = file.startWrite()
        try {
            stream.write(encrypted)
        } catch (failure: Exception) {
            file.failWrite(stream)
            throw failure
        }
        file.finishWrite(stream)
        // AtomicFile logs rename errors, so verify that the replacement is readable.
        check(readFile(file)?.contentEquals(encrypted) == true)
    }

    private fun delete(file: AtomicFile) {
        file.delete()
        check(readFile(file) == null)
    }

    private fun readFile(file: AtomicFile): ByteArray? =
        try {
            file.readFully()
        } catch (failure: FileNotFoundException) {
            if (file.baseFile.exists()) throw failure
            null
        }

    private fun encryptionKey(create: Boolean): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        val fileLock = Mutex()
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "personal-fitness-assistant-v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
