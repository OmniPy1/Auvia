package dev.auvia

import java.io.InterruptedIOException
import java.util.concurrent.CancellationException

internal const val PDF_BATCH_SIZE = 8

internal fun validPdfRange(first: Int, last: Int) =
    first > 0 && last >= first && last - first < PDF_BATCH_SIZE

internal data class PdfReviewPage(val number: Int, val text: String, val include: Boolean = true)

internal data class PdfReview(val total: Int, val pages: List<PdfReviewPage>, val omissions: List<String>)

internal fun pdfDraft(fileName: String, pages: List<PdfReviewPage>): String =
    pages.filter { it.include && it.text.isNotBlank() }.joinToString("\n\n") {
        DocumentExcerpt("page ${it.number}", it.text).cite(fileName)
    }

internal fun reviewPdfRange(total: Int, first: Int, last: Int, read: (Int) -> String): PdfReview {
    require(total > 0 && validPdfRange(first, last))
    val pages = mutableListOf<PdfReviewPage>()
    val omitted = mutableListOf<String>()
    if (last > total) omitted += "The PDF ends on page $total. Later pages were skipped."
    for (number in first..minOf(last, total)) {
        if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
        try {
            val text = read(number).trim()
            when {
                text.isEmpty() -> omitted += "Page $number · no Latin text recognized."
                text.length > 32000 -> omitted += "Page $number · exceeds 32,000 characters."
                else -> pages += PdfReviewPage(number, text)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: InterruptedException) {
            throw e
        } catch (e: InterruptedIOException) {
            throw e
        } catch (_: Exception) {
            omitted += "Page $number · could not read or recognize text."
        }
    }
    return PdfReview(total, pages, omitted)
}
