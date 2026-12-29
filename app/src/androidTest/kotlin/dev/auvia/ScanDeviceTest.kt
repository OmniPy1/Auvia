package dev.auvia

import android.graphics.*
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import org.junit.Test
import org.junit.Assert.*

class ScanDeviceTest {
    @Test fun bundledRecognizerReadsSyntheticText() {
        val source = Bitmap.createBitmap(1024, 360, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(source)
        canvas.drawColor(Color.WHITE)
        canvas.drawText("HELLO WORLD", 66f, 210f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 108f
            color = Color.BLACK
            typeface = Typeface.DEFAULT_BOLD
        })
        val encoded = ByteArrayOutputStream()
        assertTrue(source.compress(Bitmap.CompressFormat.PNG,100,encoded))
        val text = recognizeImage(encoded.toByteArray()).uppercase()
        assertTrue(text, "HELLO" in text && "WORLD" in text)
    }

    @Test fun captureIsPrivateAndDiscardRemovesTheFile() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as android.app.Application
        val session = ScanSession(app)
        val uri = session.createCapture()
        val file = requireNotNull(session.capture)
        try {
            assertEquals("content", uri.scheme)
            assertEquals(app.packageName + ".capture", uri.authority)
            assertEquals("scans",file.parentFile?.name)
            assertTrue(file.exists())
        } finally {
            session.discard()
        }
        assertFalse(file.exists())
    }

    @Test fun selectedImageContainsOnlyRetainedPixels() {
        val source = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(source)
        canvas.drawColor(Color.RED)
        canvas.drawRect(100f, 0f, 200f, 100f, Paint().apply { color = Color.BLUE })
        val original = ByteArrayOutputStream().also {
            assertTrue(source.compress(Bitmap.CompressFormat.JPEG, 95, it))
        }.toByteArray()
        val encoded = croppedPhoto(original, PhotoRegion(left = .625f))
        val selected = requireNotNull(BitmapFactory.decodeByteArray(encoded, 0, encoded.size))
        try {
            assertEquals(75, selected.width)
            assertEquals(100, selected.height)
            // JPEG compression can shift channels; every retained pixel must still be blue.
            for (y in 0 until selected.height) for (x in 0 until selected.width) {
                val color = selected.getPixel(x, y)
                assertTrue(Color.blue(color) > 220 && Color.red(color) < 40)
            }
        } finally {
            source.recycle()
            selected.recycle()
        }
    }
}
