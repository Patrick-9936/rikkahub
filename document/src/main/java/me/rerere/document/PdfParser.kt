package me.rerere.document

import me.rerere.document.pdf.PdfFile
import me.rerere.document.pdf.PdfTextExtractor
import java.io.File

// Each page allocates a native fitz Page and StructuredText that only finalize() releases;
// without an explicit destroy() call these pile up as native memory for as long as this pass
// runs. MAX_PAGES also bounds a pathological or malicious PDF: a page-by-page prompt dump has
// no use past a few hundred pages anyway, since no LLM context window holds that much text.
private const val MAX_PAGES = 300

object PdfParser {
    fun parserPdf(file: File): String {
        val pdf = PdfFile(file.readBytes())
        val extractor = PdfTextExtractor(pdf)
        val pages = pdf.pages()
        if (pages.isEmpty()) throw IllegalStateException("No pages found in PDF")
        val result = StringBuilder()
        pages.forEachIndexed { i, page ->
            result.append("---")
            result.append("Page ${i + 1}:\n")
            val text = try {
                extractor.extract(page)
            } catch (e: Exception) {
                "[Failed to extract text from this page: ${e.message}]"
            }
            result.append(text)
            result.appendLine()
        }
    }
}
