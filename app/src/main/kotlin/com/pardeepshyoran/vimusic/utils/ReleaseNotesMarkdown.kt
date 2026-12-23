package com.pardeepshyoran.vimusic.utils

import java.net.URI

sealed interface MarkdownBlock {
    data class Heading(val level: Int, val spans: List<MarkdownInline>) : MarkdownBlock
    data class ListItem(
        val marker: String,
        val indentLevel: Int,
        val spans: List<MarkdownInline>
    ) : MarkdownBlock
    data class BlockQuote(val spans: List<MarkdownInline>) : MarkdownBlock
    data class CodeBlock(val code: String) : MarkdownBlock
    data object Divider : MarkdownBlock
    data class Paragraph(val spans: List<MarkdownInline>) : MarkdownBlock
}

sealed interface MarkdownInline {
    data class Text(val text: String) : MarkdownInline
    data class Bold(val text: String) : MarkdownInline
    data class Italic(val text: String) : MarkdownInline
    data class BoldItalic(val text: String) : MarkdownInline
    data class Code(val text: String) : MarkdownInline
    data class Link(val label: String, val url: String) : MarkdownInline
}

private val HTML_COMMENT_REGEX = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
private val HEADING_REGEX = Regex("^(#{1,6})\\s+(.*?)(?:\\s+#+)?\\s*$")
private val HORIZONTAL_RULE_REGEX = Regex("^\\s*(?:(-\\s*){3,}|(\\*\\s*){3,}|(_\\s*){3,})$")
private val UNORDERED_LIST_REGEX = Regex("^(\\s*)[*+-]\\s+(.+)$")
private val ORDERED_LIST_REGEX = Regex("^(\\s*)(\\d+[.)])\\s+(.+)$")
private val BLOCK_QUOTE_REGEX = Regex("^\\s*>\\s?(.*)$")
private val FENCE_REGEX = Regex("^\\s*```.*$")

internal fun sanitizeMarkdownUrl(rawUrl: String): String? {
    val trimmed = rawUrl.trim().takeIf { it.isNotEmpty() } ?: return null
    val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return null
    if (!parsed.scheme.equals("https", ignoreCase = true)) return null
    if (parsed.rawUserInfo != null) return null
    if (parsed.host.isNullOrBlank()) return null
    return parsed.toASCIIString()
}

fun parseReleaseNotesMarkdown(rawMarkdown: String): List<MarkdownBlock> {
    val normalized = rawMarkdown
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .replace(HTML_COMMENT_REGEX, "")

    val lines = normalized.split('\n')
    val blocks = mutableListOf<MarkdownBlock>()
    var index = 0

    while (index < lines.size) {
        val line = lines[index]
        val trimmed = line.trim()

        if (trimmed.isEmpty()) {
            index++
            continue
        }

        if (FENCE_REGEX.matches(line)) {
            val codeLines = mutableListOf<String>()
            index++
            while (index < lines.size && !FENCE_REGEX.matches(lines[index])) {
                codeLines.add(lines[index])
                index++
            }
            if (index < lines.size) index++ // skip closing fence
            blocks.add(MarkdownBlock.CodeBlock(codeLines.joinToString("\n")))
            continue
        }

        if (HORIZONTAL_RULE_REGEX.matches(line)) {
            blocks.add(MarkdownBlock.Divider)
            index++
            continue
        }

        HEADING_REGEX.matchEntire(trimmed)?.let { match ->
            val level = match.groupValues[1].length
            val text = match.groupValues[2].trim()
            if (text.isNotEmpty()) {
                blocks.add(MarkdownBlock.Heading(level, parseInlineMarkdown(text)))
            }
            index++
            continue
        }

        UNORDERED_LIST_REGEX.matchEntire(line)?.let { match ->
            val indentLevel = (match.groupValues[1].replace("\t", "  ").length / 2).coerceAtMost(3)
            val text = match.groupValues[2].trim()
            blocks.add(MarkdownBlock.ListItem("•", indentLevel, parseInlineMarkdown(text)))
            index++
            continue
        }

        ORDERED_LIST_REGEX.matchEntire(line)?.let { match ->
            val indentLevel = (match.groupValues[1].replace("\t", "  ").length / 2).coerceAtMost(3)
            val marker = match.groupValues[2]
            val text = match.groupValues[3].trim()
            blocks.add(MarkdownBlock.ListItem(marker, indentLevel, parseInlineMarkdown(text)))
            index++
            continue
        }

        BLOCK_QUOTE_REGEX.matchEntire(line)?.let { firstMatch ->
            val quoteLines = mutableListOf(firstMatch.groupValues[1].trim())
            index++
            while (index < lines.size) {
                val nextMatch = BLOCK_QUOTE_REGEX.matchEntire(lines[index]) ?: break
                quoteLines.add(nextMatch.groupValues[1].trim())
                index++
            }
            val quoteText = quoteLines.filter { it.isNotEmpty() }.joinToString(" ")
            if (quoteText.isNotEmpty()) {
                blocks.add(MarkdownBlock.BlockQuote(parseInlineMarkdown(quoteText)))
            }
            continue
        }

        val paragraphLines = mutableListOf(trimmed)
        index++
        while (index < lines.size) {
            val next = lines[index]
            val nextTrimmed = next.trim()
            if (nextTrimmed.isEmpty() ||
                FENCE_REGEX.matches(next) ||
                HORIZONTAL_RULE_REGEX.matches(next) ||
                HEADING_REGEX.matches(nextTrimmed) ||
                UNORDERED_LIST_REGEX.matches(next) ||
                ORDERED_LIST_REGEX.matches(next) ||
                BLOCK_QUOTE_REGEX.matches(next)
            ) {
                break
            }
            paragraphLines.add(nextTrimmed)
            index++
        }
        blocks.add(MarkdownBlock.Paragraph(parseInlineMarkdown(paragraphLines.joinToString("\n"))))
    }

    return blocks
}

internal fun parseInlineMarkdown(input: String): List<MarkdownInline> {
    val result = mutableListOf<MarkdownInline>()
    val buffer = StringBuilder()

    fun flushText() {
        if (buffer.isNotEmpty()) {
            result.add(MarkdownInline.Text(buffer.toString()))
            buffer.clear()
        }
    }

    var i = 0
    val len = input.length
    while (i < len) {
        val c = input[i]

        // Inline code: `...`
        if (c == '`') {
            val close = input.indexOf('`', i + 1)
            if (close > i + 1) {
                flushText()
                result.add(MarkdownInline.Code(input.substring(i + 1, close)))
                i = close + 1
                continue
            }
        }

        // Markdown link: [label](url)
        if (c == '[') {
            val closeBracket = input.indexOf(']', i + 1)
            if (closeBracket > i + 1 && closeBracket + 1 < len && input[closeBracket + 1] == '(') {
                var depth = 0
                var closeParen = -1
                for (pos in closeBracket + 2 until len) {
                    when (input[pos]) {
                        '(' -> depth++
                        ')' -> {
                            if (depth == 0) {
                                closeParen = pos
                                break
                            }
                            depth--
                        }
                    }
                }
                if (closeParen > closeBracket + 2) {
                    val label = input.substring(i + 1, closeBracket)
                    val rawUrl = input.substring(closeBracket + 2, closeParen)
                    val safeUrl = sanitizeMarkdownUrl(rawUrl)
                    flushText()
                    if (safeUrl != null) {
                        result.add(MarkdownInline.Link(label, safeUrl))
                    } else {
                        result.add(MarkdownInline.Text(label))
                    }
                    i = closeParen + 1
                    continue
                }
            }
        }

        // Bold+italic: ***...***
        if (input.startsWith("***", i)) {
            val close = input.indexOf("***", i + 3)
            if (close > i + 3) {
                flushText()
                result.add(MarkdownInline.BoldItalic(input.substring(i + 3, close)))
                i = close + 3
                continue
            }
        }

        // Bold: **...** or __...__
        if (input.startsWith("**", i)) {
            val close = input.indexOf("**", i + 2)
            if (close > i + 2) {
                flushText()
                result.add(MarkdownInline.Bold(input.substring(i + 2, close)))
                i = close + 2
                continue
            }
        }
        if (input.startsWith("__", i) && (i == 0 || !input[i - 1].isLetterOrDigit())) {
            val close = input.indexOf("__", i + 2)
            if (close > i + 2 && (close + 2 >= len || !input[close + 2].isLetterOrDigit())) {
                flushText()
                result.add(MarkdownInline.Bold(input.substring(i + 2, close)))
                i = close + 2
                continue
            }
        }

        // Italic: *...* or word-bounded _..._
        if (c == '*' && i + 1 < len && !input[i + 1].isWhitespace()) {
            val close = input.indexOf('*', i + 1)
            if (close > i + 1 && !input[close - 1].isWhitespace()) {
                flushText()
                result.add(MarkdownInline.Italic(input.substring(i + 1, close)))
                i = close + 1
                continue
            }
        }
        if (c == '_' &&
            (i == 0 || !input[i - 1].isLetterOrDigit()) &&
            i + 1 < len && !input[i + 1].isWhitespace()
        ) {
            val close = input.indexOf('_', i + 1)
            if (close > i + 1 &&
                !input[close - 1].isWhitespace() &&
                (close + 1 >= len || !input[close + 1].isLetterOrDigit())
            ) {
                flushText()
                result.add(MarkdownInline.Italic(input.substring(i + 1, close)))
                i = close + 1
                continue
            }
        }

        // Bare HTTPS autolink (e.g., GitHub "Full Changelog: https://...")
        if (input.startsWith("https://", i) && (i == 0 || input[i - 1].isWhitespace() || input[i - 1] == '(')) {
            var end = i
            while (end < len && !input[end].isWhitespace()) {
                end++
            }
            var trimmedEnd = end
            while (trimmedEnd > i && input[trimmedEnd - 1] in ".,;:!?)") {
                trimmedEnd--
            }
            val rawUrl = input.substring(i, trimmedEnd)
            val safeUrl = sanitizeMarkdownUrl(rawUrl)
            if (safeUrl != null) {
                flushText()
                result.add(MarkdownInline.Link(rawUrl, safeUrl))
                i = trimmedEnd
                continue
            }
        }

        buffer.append(c)
        i++
    }

    flushText()
    return result
}
