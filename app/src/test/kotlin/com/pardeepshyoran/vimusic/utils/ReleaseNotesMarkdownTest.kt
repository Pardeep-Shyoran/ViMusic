package com.pardeepshyoran.vimusic.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseNotesMarkdownTest {

    @Test
    fun `parses headings bullets ordered lists dividers quotes and code blocks`() {
        val md = """
            <!-- comment -->
            ## What's Changed
            - **Liquid Glass** UI with `SurfaceStyle`
              * Nested *italic* item
            1. First step
            ---
            > Important note
            ```
            ./gradlew assembleDebug
            ```
            See [Release notes](https://github.com/Pardeep-Shyoran/ViMusic/releases).
        """.trimIndent().replace("\n", "\r\n")

        val blocks = parseReleaseNotesMarkdown(md)

        assertEquals(
            MarkdownBlock.Heading(2, listOf(MarkdownInline.Text("What's Changed"))),
            blocks[0]
        )
        assertEquals(
            MarkdownBlock.ListItem(
                marker = "•",
                indentLevel = 0,
                spans = listOf(
                    MarkdownInline.Bold("Liquid Glass"),
                    MarkdownInline.Text(" UI with "),
                    MarkdownInline.Code("SurfaceStyle")
                )
            ),
            blocks[1]
        )
        assertEquals(
            MarkdownBlock.ListItem(
                marker = "•",
                indentLevel = 1,
                spans = listOf(
                    MarkdownInline.Text("Nested "),
                    MarkdownInline.Italic("italic"),
                    MarkdownInline.Text(" item")
                )
            ),
            blocks[2]
        )
        assertEquals(
            MarkdownBlock.ListItem(
                marker = "1.",
                indentLevel = 0,
                spans = listOf(MarkdownInline.Text("First step"))
            ),
            blocks[3]
        )
        assertEquals(MarkdownBlock.Divider, blocks[4])
        assertEquals(
            MarkdownBlock.BlockQuote(listOf(MarkdownInline.Text("Important note"))),
            blocks[5]
        )
        assertEquals(MarkdownBlock.CodeBlock("./gradlew assembleDebug"), blocks[6])
        assertEquals(
            MarkdownBlock.Paragraph(
                listOf(
                    MarkdownInline.Text("See "),
                    MarkdownInline.Link(
                        label = "Release notes",
                        url = "https://github.com/Pardeep-Shyoran/ViMusic/releases"
                    ),
                    MarkdownInline.Text(".")
                )
            ),
            blocks[7]
        )
    }

    @Test
    fun `rejects unsafe link schemes and preserves snake_case and unclosed markers`() {
        assertNull(sanitizeMarkdownUrl("javascript:alert(1)"))
        assertNull(sanitizeMarkdownUrl("http://example.com"))
        assertNull(sanitizeMarkdownUrl("https://user:pass@example.com"))

        val blocks = parseReleaseNotesMarkdown(
            "Click [bad](javascript:alert(1)) and keep snake_case_name and **unclosed"
        )
        assertEquals(1, blocks.size)
        val paragraph = blocks.single() as MarkdownBlock.Paragraph
        assertTrue(paragraph.spans.none { it is MarkdownInline.Link })
        assertTrue(paragraph.spans.none { it is MarkdownInline.Italic })
        assertTrue(paragraph.spans.none { it is MarkdownInline.Bold })
        assertEquals(
            "Click bad and keep snake_case_name and **unclosed",
            paragraph.spans.joinToString("") { (it as MarkdownInline.Text).text }
        )
    }

    @Test
    fun `parses bare github changelog url as clickable link`() {
        val blocks = parseReleaseNotesMarkdown(
            "**Full Changelog**: https://github.com/Pardeep-Shyoran/ViMusic/compare/v0.5.9...v0.6.0."
        )
        val paragraph = blocks.single() as MarkdownBlock.Paragraph
        assertEquals(
            listOf(
                MarkdownInline.Bold("Full Changelog"),
                MarkdownInline.Text(": "),
                MarkdownInline.Link(
                    label = "https://github.com/Pardeep-Shyoran/ViMusic/compare/v0.5.9...v0.6.0",
                    url = "https://github.com/Pardeep-Shyoran/ViMusic/compare/v0.5.9...v0.6.0"
                ),
                MarkdownInline.Text(".")
            ),
            paragraph.spans
        )
    }
}
