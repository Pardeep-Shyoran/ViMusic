package com.pardeepshyoran.vimusic.ui.components.themed

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.pardeepshyoran.vimusic.ui.styling.LocalAppearance
import com.pardeepshyoran.vimusic.utils.MarkdownBlock
import com.pardeepshyoran.vimusic.utils.MarkdownInline
import com.pardeepshyoran.vimusic.utils.bold
import com.pardeepshyoran.vimusic.utils.color
import com.pardeepshyoran.vimusic.utils.medium
import com.pardeepshyoran.vimusic.utils.parseReleaseNotesMarkdown
import com.pardeepshyoran.vimusic.utils.secondary
import com.pardeepshyoran.vimusic.utils.semiBold

@Composable
fun MarkdownText(
    markdown: String,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val (colorPalette, typography) = LocalAppearance.current
    val blocks = remember(markdown) { parseReleaseNotesMarkdown(markdown) }
    val codeBackground = if (colorPalette.isDark) {
        Color.White.copy(alpha = 0.08f)
    } else {
        Color.Black.copy(alpha = 0.06f)
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val headingStyle = when (block.level) {
                        1 -> typography.s.bold
                        2 -> typography.xs.bold
                        else -> typography.xs.semiBold
                    }.color(colorPalette.text)

                    BasicText(
                        text = buildMarkdownAnnotatedString(
                            spans = block.spans,
                            primaryColor = colorPalette.text,
                            accentColor = colorPalette.accent,
                            codeBackground = codeBackground,
                            onLinkClick = onLinkClick
                        ),
                        style = headingStyle,
                        modifier = Modifier.padding(top = if (block.level <= 2) 4.dp else 2.dp)
                    )
                }

                is MarkdownBlock.ListItem -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (block.indentLevel * 14).dp)
                    ) {
                        BasicText(
                            text = block.marker,
                            style = typography.xs.semiBold.color(colorPalette.accent),
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        BasicText(
                            text = buildMarkdownAnnotatedString(
                                spans = block.spans,
                                primaryColor = colorPalette.text,
                                accentColor = colorPalette.accent,
                                codeBackground = codeBackground,
                                onLinkClick = onLinkClick
                            ),
                            style = typography.xs.secondary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MarkdownBlock.BlockQuote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .clip(RoundedCornerShape(4.dp))
                            .background(codeBackground.copy(alpha = codeBackground.alpha * 0.6f))
                            .padding(end = 8.dp, top = 6.dp, bottom = 6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(end = 10.dp)
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(colorPalette.accent.copy(alpha = 0.7f))
                        )
                        BasicText(
                            text = buildMarkdownAnnotatedString(
                                spans = block.spans,
                                primaryColor = colorPalette.text,
                                accentColor = colorPalette.accent,
                                codeBackground = codeBackground,
                                onLinkClick = onLinkClick
                            ),
                            style = typography.xs.medium.secondary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MarkdownBlock.CodeBlock -> {
                    BasicText(
                        text = block.code,
                        style = typography.xxs.color(colorPalette.text).copy(
                            fontFamily = FontFamily.Monospace
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(codeBackground)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }

                MarkdownBlock.Divider -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .height(1.dp)
                            .background(colorPalette.textDisabled.copy(alpha = 0.35f))
                    )
                }

                is MarkdownBlock.Paragraph -> {
                    BasicText(
                        text = buildMarkdownAnnotatedString(
                            spans = block.spans,
                            primaryColor = colorPalette.text,
                            accentColor = colorPalette.accent,
                            codeBackground = codeBackground,
                            onLinkClick = onLinkClick
                        ),
                        style = typography.xs.secondary
                    )
                }
            }
        }
    }
}

private fun buildMarkdownAnnotatedString(
    spans: List<MarkdownInline>,
    primaryColor: Color,
    accentColor: Color,
    codeBackground: Color,
    onLinkClick: (String) -> Unit
): AnnotatedString = buildAnnotatedString {
    spans.forEach { span ->
        when (span) {
            is MarkdownInline.Text -> append(span.text)

            is MarkdownInline.Bold -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = primaryColor))
                append(span.text)
                pop()
            }

            is MarkdownInline.Italic -> {
                pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                append(span.text)
                pop()
            }

            is MarkdownInline.BoldItalic -> {
                pushStyle(
                    SpanStyle(
                        fontWeight = FontWeight.SemiBold,
                        fontStyle = FontStyle.Italic,
                        color = primaryColor
                    )
                )
                append(span.text)
                pop()
            }

            is MarkdownInline.Code -> {
                pushStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        color = primaryColor,
                        background = codeBackground
                    )
                )
                append(" ${span.text} ")
                pop()
            }

            is MarkdownInline.Link -> {
                pushLink(
                    LinkAnnotation.Url(
                        url = span.url,
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = accentColor,
                                textDecoration = TextDecoration.Underline
                            )
                        ),
                        linkInteractionListener = { _ -> onLinkClick(span.url) }
                    )
                )
                append(span.label)
                pop()
            }
        }
    }
}
