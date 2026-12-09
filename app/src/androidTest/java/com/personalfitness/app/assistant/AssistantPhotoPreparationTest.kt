package com.personalfitness.app.assistant

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.personalfitness.app.ui.prepareAssistantPhoto
import java.io.ByteArrayInputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AssistantPhotoPreparationTest {
    @Test
    fun uploadKeepsItsLabelAndDropsOriginalMetadata() = runBlocking {
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val file = File.createTempFile("assistant-test-", ".jpg", cache)
        try {
            val original = Bitmap.createBitmap(1920, 1200, Bitmap.Config.ARGB_8888)
            try {
                file.outputStream().use { original.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            } finally {
                original.recycle()
            }
            ExifInterface(file.path).apply {
                setAttribute(ExifInterface.TAG_USER_COMMENT, "fixture metadata")
                saveAttributes()
            }

            val photo = prepareAssistantPhoto(file, "2026-11-02")
            val upload = photo.image.jpeg
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(upload, 0, upload.size, bounds)

            assertEquals("2026-11-02", photo.image.label)
            assertEquals("image/jpeg", bounds.outMimeType)
            assertTrue(bounds.outWidth in 400..1600)
            assertTrue(bounds.outHeight in 250..1000)
            val exif = ExifInterface(ByteArrayInputStream(upload))
            assertNull(exif.getAttribute(ExifInterface.TAG_USER_COMMENT))
            assertEquals("fixture metadata", ExifInterface(file.path).getAttribute(ExifInterface.TAG_USER_COMMENT))
        } finally {
            file.delete()
        }
    }
}
