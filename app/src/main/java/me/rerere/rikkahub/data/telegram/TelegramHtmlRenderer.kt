package me.rerere.rikkahub.data.telegram

import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import me.rerere.bettertext.markdown.MarkdownBlock
import me.rerere.bettertext.markdown.MarkdownInline
import me.rerere.bettertext.markdown.TableCell
import me.rerere.bettertext.markdown.parseMarkdown

/**
 * Конвертирует markdown, который выдаёт модель, в тот крошечный HTML, который понимает
 * Bot API Telegram (`parse_mode=HTML`). Всё, что вне разрешённого набора тегов,
 * разворачивается в текст — результат безопасно передавать в sendMessage/editMessageText.
 *
 * Разрешённые Telegram теги (см. https://core.telegram.org/bots/api#html-style):
 *   <b> <i> <u> <s> <a href="…"> <code> <pre> <blockquote> <tg-spoiler>
 *
 * Заголовки рендерятся жирным с переводом строки, списки — «- item» / «1. item»,
 * таблицы сплющиваются в строки «cell | cell», картинки — в «[image: alt]».
 *
 * Разбор идёт общим парсером приложения (`me.rerere.bettertext.markdown`), поэтому HTML совпадает
 * с тем, что видно в чате, и не тянет вторую markdown-библиотеку.
 */
object TelegramHtmlRenderer {

    fun render(markdown: String): String {
        if (markdown.isBlank()) return ""
        val document = runCatching { parseMarkdown(markdown) }.getOrElse {
            // Парсер не должен ронять отправку сообщения — деградируем в экранированный текст.
            return escape(markdown)
        }
        val out = StringBuilder()
        renderBlocks(document.blocks, out)
        return out.toString()
            // Схлопываем серии пустых строк, иначе тяжёлый markdown визуально рвёт пузырь.
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    private fun renderBlocks(blocks: List<MarkdownBlock>, out: StringBuilder) {
        for (block in blocks) renderBlock(block, out)
    }

    private fun renderBlock(block: MarkdownBlock, out: StringBuilder) {
        when (block) {
            is MarkdownBlock.Paragraph -> {
                renderInlines(block.content, out)
                out.append("\n\n")
            }

            is MarkdownBlock.Heading -> {
                out.append("<b>")
                renderInlines(block.content, out)
                out.append("</b>\n\n")
            }

            is MarkdownBlock.CodeBlock -> {
                val lang = block.language?.trim()?.takeIf { it.isNotEmpty() }
                if (lang != null) {
                    out.append("<pre><code class=\"language-").append(escape(lang)).append("\">")
                    out.append(escape(block.code.trimEnd('\n')))
                    out.append("</code></pre>\n\n")
                } else {
                    out.append("<pre>").append(escape(block.code.trimEnd('\n'))).append("</pre>\n\n")
                }
            }

            is MarkdownBlock.Quote -> {
                out.append("<blockquote>")
                val inner = StringBuilder()
                renderBlocks(block.children, inner)
                out.append(inner.toString().trim())
                out.append("</blockquote>\n\n")
            }

            is MarkdownBlock.ListBlock -> {
                block.items.forEachIndexed { index, item ->
                    out.append(if (block.ordered) "${block.start + index}. " else "- ")
                    if (item.checked != null) out.append(if (item.checked == true) "☑ " else "☐ ")
                    val inner = StringBuilder()
                    renderBlocks(item.children, inner)
                    out.append(inner.toString().trim())
                    out.append('\n')
                }
                out.append('\n')
            }

            is MarkdownBlock.Table -> {
                out.append(escape(joinCells(block.header))).append('\n')
                block.rows.forEach { row ->
                    out.append(escape(joinCells(row))).append('\n')
                }
                out.append('\n')
            }

            is MarkdownBlock.Divider -> out.append("———\n\n")

            is MarkdownBlock.Details -> {
                val summary = StringBuilder()
                renderInlines(block.summary, summary)
                if (summary.isNotEmpty()) out.append("<b>").append(summary).append("</b>\n")
                renderBlocks(block.children, out)
            }

            is MarkdownBlock.Container -> renderBlocks(block.children, out)
        }
    }

    private fun joinCells(cells: List<TableCell>): String =
        cells.joinToString(" | ") { cell ->
            val sb = StringBuilder()
            renderInlines(cell.content, sb)
            // Внутри ячейки не должно остаться HTML-разметки — Telegram не понимает таблицы.
            sb.toString().replace(Regex("<[^>]+>"), "")
        }

    private fun renderInlines(nodes: List<MarkdownInline>, out: StringBuilder) {
        for (node in nodes) renderInline(node, out)
    }

    private fun renderInline(node: MarkdownInline, out: StringBuilder) {
        when (node) {
            is MarkdownInline.Text -> out.append(escape(node.text))

            is MarkdownInline.Code -> out.append("<code>").append(escape(node.code)).append("</code>")

            is MarkdownInline.Styled -> {
                val style = node.style
                val bold = (style.fontWeight ?: FontWeight.Normal).weight >= FontWeight.SemiBold.weight
                val italic = style.fontStyle == FontStyle.Italic
                val strike = style.textDecoration?.contains(TextDecoration.LineThrough) == true
                val underline = style.textDecoration?.contains(TextDecoration.Underline) == true

                if (bold) out.append("<b>")
                if (italic) out.append("<i>")
                if (strike) out.append("<s>")
                if (underline) out.append("<u>")
                renderInlines(node.children, out)
                if (underline) out.append("</u>")
                if (strike) out.append("</s>")
                if (italic) out.append("</i>")
                if (bold) out.append("</b>")
            }

            is MarkdownInline.Link -> {
                out.append("<a href=\"").append(escape(node.destination)).append("\">")
                renderInlines(node.children, out)
                out.append("</a>")
            }

            is MarkdownInline.Image -> {
                val alt = node.alt.orEmpty().ifBlank { node.url }
                out.append("[image: ").append(escape(alt)).append("]")
            }

            is MarkdownInline.Math -> {
                out.append("<code>").append(escape(node.formula)).append("</code>")
            }
        }
    }

    /** Убирает HTML-теги, оставляя текст. Используется для превью и служебных сообщений. */
    fun stripHtml(html: String): String {
        if (html.isBlank()) return html
        return runCatching { org.jsoup.Jsoup.parse(html).text() }.getOrElse { html }
    }

    /** Экранирование под HTML Telegram: служебные символы и кавычки. */
    fun escape(text: String): String = buildString(text.length) {
        for (c in text) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                else -> append(c)
            }
        }
    }
}
