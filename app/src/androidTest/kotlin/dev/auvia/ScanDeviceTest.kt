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
}
