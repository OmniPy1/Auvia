package dev.auvia

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class PdfReaderTest {
    @Test fun readsOnlyTheSelectedPageAndRejectsOutOfRange() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("page-", ".pdf", context.cacheDir)
        try {
            val pdf = PdfDocument()
            try {
                listOf("FIRST PAGE", "HELLO WORLD").forEachIndexed { index, text ->
                    val page = pdf.startPage(PdfDocument.PageInfo.Builder(1024, 360, index + 1).create())
                    page.canvas.drawColor(Color.WHITE)
                    page.canvas.drawText(text, 66f, 210f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textSize = 108f
                        color = Color.BLACK
                        typeface = Typeface.DEFAULT_BOLD
                    })
                    pdf.finishPage(page)
                }
                file.outputStream().use { pdf.writeTo(it) }
            } finally { pdf.close() }
            fun read(page: Int) = readPdfPage(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), page)
            val content = read(2)
            assertEquals(2, content.pages)
            val text = content.text.uppercase()
            assertTrue(text, "HELLO" in text && "WORLD" in text && "FIRST" !in text)
            assertEquals(PdfPageText(2, ""), read(3))
        } finally {
            file.delete()
        }
    }
}
