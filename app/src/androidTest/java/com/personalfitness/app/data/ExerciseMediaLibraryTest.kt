package com.personalfitness.app.data

import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.Base64
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.Q)
class ExerciseMediaLibraryTest {
    @Test
    fun importsAttributedWrappedPackAndPreservesItAfterPartialOrFailedImport() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val directory = Files.createTempDirectory(app.noBackupFilesDir.toPath(), "exercise-media-test").toFile()
        val context = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = directory
        }
        val knownIds = setOf("9997", "9998")
        val library = ExerciseMediaLibrary(context)
        try {
            val original = zipped(
                "dataset/images/9997-AbC.jpg" to previewJpeg(),
                "dataset/videos/9997-AbC.gif" to ONE_PIXEL_GIF,
                "dataset/data/exercises.json" to """
                    [{"id":"9997","image":"images/9997-AbC.jpg","gif_url":"videos/9997-AbC.gif",
                    "attribution":"© Gym visual — https://gymvisual.com/"}]
                """.trimIndent().toByteArray(),
            )
            withDocument(app, original) { assertEquals(1, library.importZip(it, knownIds)) }
            val first = requireNotNull(library.media.value["9997"])
            assertNotNull(first.preview)
            assertNotNull(first.animation)
            assertEquals("© Gym visual — https://gymvisual.com/", first.credit)

            val partial = zipped(
                "images/9998.jpg" to previewJpeg(),
                "videos/9998.gif" to "Invalid GIF".toByteArray(),
                "images/9999.jpg" to previewJpeg(),
            )
            withDocument(app, partial) { assertEquals(1, library.importZip(it, knownIds)) }
            assertEquals(first, library.media.value["9997"])
            assertEquals("本机导入", library.media.value["9998"]?.credit)
            assertEquals(null, library.media.value["9998"]?.animation)
            assertEquals(null, library.media.value["9999"])

            val afterPartial = library.media.value
            withDocument(app, "Broken ZIP".toByteArray()) {
                val failure = runCatching { library.importZip(it, knownIds) }.exceptionOrNull()
                assertTrue(failure is IOException)
            }
            assertEquals(afterPartial, library.media.value)

            val reopened = ExerciseMediaLibrary(context)
            val reloaded = withTimeout(5_000) { reopened.media.first { "9998" in it } }
            assertEquals(first, reloaded["9997"])
            assertEquals(afterPartial["9998"], reloaded["9998"])
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun previewJpeg(): ByteArray {
        val bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        return try {
            ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }

    private fun zipped(vararg entries: Pair<String, ByteArray>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((path, file) in entries) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(file)
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    private suspend fun withDocument(context: Context, content: ByteArray, use: suspend (Uri) -> Unit) {
        val documents = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "fitness-media-test-${UUID.randomUUID()}.zip")
            put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = requireNotNull(documents.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
        try {
            requireNotNull(documents.openOutputStream(uri)).use { it.write(content) }
            use(uri)
        } finally {
            documents.delete(uri, null, null)
        }
    }

    private companion object {
        val ONE_PIXEL_GIF = Base64.getDecoder().decode("R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7")
    }
}
