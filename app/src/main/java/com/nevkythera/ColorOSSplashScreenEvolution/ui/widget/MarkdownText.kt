package com.Nevkythera.ColorOSSplashScreenEvolution.ui.widget

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.AppUiStyle
import com.Nevkythera.ColorOSSplashScreenEvolution.ui.theme.LocalAppUiStyle
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.theme.COUITheme

/**
 * 更新说明用的轻量 Markdown 富文本。
 *
 * 支持标题、段落换行、粗体、斜体、删除线、链接、行内代码、代码块、引用、
 * 有序/无序列表与分隔线。解析结果保持为 [AnnotatedString]，因此 COUI 与 M3E
 * 可以各自沿用原主题文本组件的颜色和字体，同时由 span 叠加 Markdown 语义样式。
 *
 * 不解析图片与表格：GitHub Release body 的更新说明以文字层级为主，图片/表格
 * 放进当前受限高度的滚动区会破坏更新页的排版节奏。
 */
@Composable
internal fun MarkdownText(
    markdown: String,
    color: Color,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 15.sp,
    lineHeight: TextUnit = 24.sp,
) {
    val isCoui = LocalAppUiStyle.current == AppUiStyle.COUI
    val uriHandler = LocalUriHandler.current
    val baseSp = if (fontSize == TextUnit.Unspecified) 15f else fontSize.value

    val linkColor = if (isCoui) {
        COUITheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.primary
    }
    val codeBackground = if (isCoui) {
        COUITheme.colorScheme.container8.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val quoteColor = if (isCoui) {
        COUITheme.colorScheme.labelSecondary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val bulletColor = if (isCoui) {
        COUITheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.primary
    }

    val config = MarkdownStyleConfig(
        headingStyles = listOf(
            SpanStyle(fontSize = (baseSp * 1.45f).sp, fontWeight = FontWeight.Bold),
            SpanStyle(fontSize = (baseSp * 1.30f).sp, fontWeight = FontWeight.Bold),
            SpanStyle(fontSize = (baseSp * 1.16f).sp, fontWeight = FontWeight.Bold),
            SpanStyle(fontSize = (baseSp * 1.08f).sp, fontWeight = FontWeight.Bold),
            SpanStyle(fontSize = baseSp.sp, fontWeight = FontWeight.Bold),
            SpanStyle(fontSize = baseSp.sp, fontWeight = FontWeight.SemiBold),
        ),
        linkStyle = SpanStyle(
            color = linkColor,
            textDecoration = TextDecoration.Underline,
        ),
        codeStyle = SpanStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = (baseSp * 0.92f).sp,
            background = codeBackground,
        ),
        quoteStyle = SpanStyle(color = quoteColor),
        bulletStyle = SpanStyle(color = bulletColor, fontWeight = FontWeight.SemiBold),
        onLinkClick = { url -> runCatching { uriHandler.openUri(url) } },
    )

    val annotated = remember(markdown, linkColor, quoteColor, codeBackground, bulletColor, fontSize) {
        buildMarkdownAnnotatedString(markdown, config)
    }

    if (isCoui) {
        CouiText(
            text = annotated,
            style = COUITheme.textStyles.bodyXL.copy(
                color = color,
                fontSize = fontSize,
                lineHeight = lineHeight,
            ),
            modifier = modifier,
        )
    } else {
        Text(
            text = annotated,
            style = MaterialTheme.typography.bodyMedium.copy(
                color = color,
                fontSize = fontSize,
                lineHeight = lineHeight,
            ),
            modifier = modifier,
        )
    }
}

private data class MarkdownStyleConfig(
    val headingStyles: List<SpanStyle>,
    val linkStyle: SpanStyle,
    val codeStyle: SpanStyle,
    val quoteStyle: SpanStyle,
    val bulletStyle: SpanStyle,
    val onLinkClick: (String) -> Unit,
)

private val MarkdownHeadingRegex = Regex("^(#{1,6})\\s+(.*)$")
private val MarkdownRuleRegex = Regex("^(?:\\*{3,}|-{3,}|_{3,})$")
private val MarkdownFenceRegex = Regex("^\\s*(`{3,}|~{3,}).*$")
private val MarkdownBulletRegex = Regex("^(\\s*)([-+*])\\s+(.*)$")
private val MarkdownOrderedRegex = Regex("^(\\s*)(\\d+[.)])\\s+(.*)$")
private val MarkdownQuoteRegex = Regex("^(\\s*)>\\s?(.*)$")
private val MarkdownEntityRegex = Regex(
    "&(?:(#\\d+)|(#x[0-9a-fA-F]+)|(amp|lt|gt|quot|apos|nbsp));"
)

private fun buildMarkdownAnnotatedString(
    input: String,
    config: MarkdownStyleConfig,
): AnnotatedString = buildAnnotatedString {
    val lines = input.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val paragraph = ArrayList<String>()

    fun flushParagraph() {
        if (paragraph.isEmpty()) return
        append(parseInlineMarkdown(paragraph.joinToString("\n"), config))
        append("\n\n")
        paragraph.clear()
    }

    var index = 0
    while (index < lines.size) {
        val raw = lines[index]
        val line = raw.trimEnd()
        val fenceMatch = MarkdownFenceRegex.matchEntire(line)

        when {
            line.isBlank() -> flushParagraph()

            fenceMatch != null -> {
                flushParagraph()
                val marker = fenceMatch.groupValues[1]
                index += 1
                val code = StringBuilder()
                while (index < lines.size && !isFenceClose(lines[index], marker)) {
                    code.append(lines[index]).append('\n')
                    index += 1
                }
                val start = length
                append(code.toString().trimEnd())
                addStyle(config.codeStyle, start, length)
                addStyle(codeParagraphStyle(), start, length)
                append("\n\n")
            }

            MarkdownHeadingRegex.matchEntire(line)?.let { match ->
                flushParagraph()
                val level = match.groupValues[1].length.coerceIn(1, config.headingStyles.size)
                val start = length
                appendInline(match.groupValues[2], config)
                if (length > start) {
                    addStyle(config.headingStyles[level - 1], start, length)
                }
                append("\n\n")
                true
            } == true -> Unit

            MarkdownRuleRegex.matches(line.trim()) -> {
                flushParagraph()
                val start = length
                append("────────")
                addStyle(config.quoteStyle, start, length)
                append("\n\n")
            }

            MarkdownBulletRegex.matchEntire(line)?.let { match ->
                appendListItem(
                    indent = match.groupValues[1],
                    marker = "•",
                    body = match.groupValues[3],
                    config = config,
                )
                true
            } == true -> Unit

            MarkdownOrderedRegex.matchEntire(line)?.let { match ->
                appendListItem(
                    indent = match.groupValues[1],
                    marker = match.groupValues[2],
                    body = match.groupValues[3],
                    config = config,
                )
                true
            } == true -> Unit

            MarkdownQuoteRegex.matchEntire(line)?.let { match ->
                flushParagraph()
                val start = length
                append("│ ")
                addStyle(config.quoteStyle, start, length)
                appendInline(match.groupValues[2], config)
                addStyle(config.quoteStyle, start, length)
                append('\n')
                addStyle(quoteParagraphStyle(), start, length)
                true
            } == true -> Unit

            else -> paragraph.add(line.decodeMarkdownEntities())
        }
        index += 1
    }

    flushParagraph()
}.trimTrailingNewlines()

private fun AnnotatedString.Builder.appendListItem(
    indent: String,
    marker: String,
    body: String,
    config: MarkdownStyleConfig,
) {
    val normalizedIndent = indent.replace("\t", "    ")
    val prefix = "$normalizedIndent$marker "
    val start = length
    append(prefix)
    addStyle(config.bulletStyle, start, length)
    appendInline(body, config)
    append('\n')
    addStyle(listParagraphStyle(prefix.length), start, length)
}

private fun AnnotatedString.Builder.appendInline(
    text: String,
    config: MarkdownStyleConfig,
) {
    append(parseInlineMarkdown(text.decodeMarkdownEntities(), config))
}

private fun parseInlineMarkdown(
    source: String,
    config: MarkdownStyleConfig,
): AnnotatedString = buildAnnotatedString {
    val builder = this
    var index = 0

    fun appendDelimited(marker: String, style: SpanStyle): Int {
        val close = indexOfUnescaped(source, marker, index + marker.length)
        if (close < 0) {
            builder.append(marker)
            return index + marker.length
        }
        val start = builder.length
        builder.append(
            parseInlineMarkdown(
                source.substring(index + marker.length, close),
                config,
            )
        )
        builder.addStyle(style, start, builder.length)
        return close + marker.length
    }

    while (index < source.length) {
        when {
            source[index] == '\\' && index + 1 < source.length -> {
                val escaped = source[index + 1]
                if (escaped in "\\`*_~[]()>#+-.") {
                    builder.append(escaped)
                    index += 2
                } else {
                    builder.append('\\')
                    index += 1
                }
            }

            source[index] == '`' -> {
                val close = indexOfUnescaped(source, "`", index + 1)
                if (close > index + 1) {
                    val start = builder.length
                    builder.append(source.substring(index + 1, close).decodeMarkdownEntities())
                    builder.addStyle(config.codeStyle, start, builder.length)
                    index = close + 1
                } else {
                    builder.append('`')
                    index += 1
                }
            }

            source.startsWith("![", index) || source[index] == '[' -> {
                val bracket = if (source.startsWith("![", index)) index + 1 else index
                val labelEnd = indexOfUnescaped(source, "]", bracket + 1)
                val hasUrl = labelEnd > bracket + 1 &&
                    labelEnd + 1 < source.length &&
                    source[labelEnd + 1] == '('
                val urlEnd = if (hasUrl) indexOfUnescaped(source, ")", labelEnd + 2) else -1
                if (urlEnd > labelEnd + 2) {
                    val label = source.substring(bracket + 1, labelEnd)
                    val url = source.substring(labelEnd + 2, urlEnd).trim()
                    val start = builder.length
                    if (url.isNotBlank()) {
                        builder.pushLink(
                            LinkAnnotation.Url(
                                url,
                                linkInteractionListener = LinkInteractionListener {
                                    config.onLinkClick(url)
                                },
                            )
                        )
                    }
                    builder.append(parseInlineMarkdown(label, config))
                    builder.addStyle(config.linkStyle, start, builder.length)
                    if (url.isNotBlank()) builder.pop()
                    index = urlEnd + 1
                } else {
                    builder.append(source[index])
                    index += 1
                }
            }

            source.startsWith("**", index) || source.startsWith("__", index) -> {
                val marker = source.substring(index, index + 2)
                index = appendDelimited(marker, SpanStyle(fontWeight = FontWeight.Bold))
            }

            source.startsWith("~~", index) -> {
                index = appendDelimited("~~", SpanStyle(textDecoration = TextDecoration.LineThrough))
            }

            source[index] == '*' || source[index] == '_' -> {
                index = appendDelimited(
                    source[index].toString(),
                    SpanStyle(fontStyle = FontStyle.Italic),
                )
            }

            else -> {
                builder.append(source[index])
                index += 1
            }
        }
    }
}

private fun indexOfUnescaped(
    source: String,
    marker: String,
    fromIndex: Int,
): Int {
    var index = fromIndex
    while (index <= source.length - marker.length) {
        if (source.startsWith(marker, index)) {
            var slashCount = 0
            var cursor = index - 1
            while (cursor >= 0 && source[cursor] == '\\') {
                slashCount += 1
                cursor -= 1
            }
            if (slashCount % 2 == 0) return index
        }
        index += 1
    }
    return -1
}

private fun isFenceClose(line: String, marker: String): Boolean {
    val trimmed = line.trimStart()
    val fenceChar = marker.first()
    return trimmed.length >= marker.length &&
        trimmed.takeWhile { it == fenceChar }.length >= marker.length
}

private fun listParagraphStyle(prefixLength: Int): ParagraphStyle = ParagraphStyle(
    textIndent = TextIndent(restLine = (prefixLength * 5).sp),
)

private fun quoteParagraphStyle(): ParagraphStyle = ParagraphStyle(
    textIndent = TextIndent(restLine = 12.sp),
)

private fun codeParagraphStyle(): ParagraphStyle = ParagraphStyle(
    textIndent = TextIndent(restLine = 0.sp),
)

private fun String.decodeMarkdownEntities(): String = replace(MarkdownEntityRegex) { match ->
    when {
        match.groupValues[1].isNotBlank() -> {
            match.groupValues[1].toIntOrNull()?.let { Char(it).toString() } ?: match.value
        }
        match.groupValues[2].isNotBlank() -> {
            match.groupValues[2].removePrefix("#x").toIntOrNull(16)
                ?.let { Char(it).toString() }
                ?: match.value
        }
        else -> when (match.groupValues[3].lowercase()) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos", "#39" -> "'"
            "nbsp" -> "\u00a0"
            else -> match.value
        }
    }
}

private fun AnnotatedString.trimTrailingNewlines(): AnnotatedString {
    var end = length
    while (end > 0 && text[end - 1] == '\n') end -= 1
    return if (end == length) this else subSequence(0, end)
}
