package com.personalfitness.app.assistant

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AssistantStorageTest {
    @Test
    fun encryptedSettingsAndChatSurviveReloadAndCanBeClearedSeparately() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val directory = Files.createTempDirectory(app.noBackupFilesDir.toPath(), "assistant-storage-test").toFile()
        val context = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = directory
        }
        val settings = AssistantSettings("test-key-should-never-be-plaintext", "ep-local-test")
        val messages = listOf(AssistantMessage(fromUser = true, text = "local-chat-test 内容 2026-12-01"))
        try {
            val storage = AssistantStorage(context)
            assertNull(storage.loadSettings())
            assertEquals(emptyList<AssistantMessage>(), storage.loadMessages())
            // A user can save the key before choosing a model, then reopen settings and choose it.
            val keyOnly = settings.copy(model = "")
            storage.saveSettings(keyOnly)
            assertEquals(keyOnly, AssistantStorage(context).loadSettings())

            storage.saveSettings(settings)
            storage.saveMessages(messages)

            val reopened = AssistantStorage(context)
            assertEquals(settings, reopened.loadSettings())
            assertEquals(messages, reopened.loadMessages())
            val files = directory.listFiles().orEmpty()
            assertEquals(2, files.size)
            for (file in files) {
                val bytes = file.readBytes().toString(Charsets.ISO_8859_1)
                assertFalse(bytes.contains(settings.apiKey))
                assertFalse(bytes.contains(settings.model))
                assertFalse(bytes.contains("local-chat-test"))
            }
            reopened.saveSettings(null)
            assertNull(AssistantStorage(context).loadSettings())
            assertEquals(messages, AssistantStorage(context).loadMessages())
            reopened.saveMessages(emptyList())
            assertEquals(emptyList<AssistantMessage>(), AssistantStorage(context).loadMessages())
        } finally {
            directory.listFiles()?.forEach { it.delete() }
            directory.delete()
        }
    }
}
