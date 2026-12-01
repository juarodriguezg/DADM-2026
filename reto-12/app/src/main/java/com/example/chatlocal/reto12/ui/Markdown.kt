package com.example.chatlocal.reto12.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

/*
 * Renderizador de Markdown pequeño y sin dependencias para las respuestas del modelo.
 * Cubre lo que suelen escribir los LLM: títulos, negrita, cursiva, código, listas,
 * citas, tablas, separadores y enlaces. Funciona con texto a medio llegar (streaming):
 * lo que aún no se cerró se muestra tal cual hasta que llega el resto.
 */

internal sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class ListItem(val marker: String, val indent: Int, val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Code(val code: String) : MdBlock
    data class Table(val rows: List<List<String>>) : MdBlock
    data object Rule : MdBlock
}

private val HEADING = Regex("""^(#{1,6})\s+(.*)$""")
private val BULLET = Regex("""^(\s*)[-*+•]\s+(.*)$""")
private val NUMBERED = Regex("""^(\s*)(\d{1,3})[.)]\s+(.*)$""")
private val RULE = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")
private val TABLE_SEPARATOR = Regex("""^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)*\|?\s*$""")

internal fun parseMarkdown(text: String): List<MdBlock> {
    val blocks = mutableListOf<MdBlock>()
    val paragraph = mutableListOf<String>()
    fun flush() {
        if (paragraph.isNotEmpty()) blocks += MdBlock.Paragraph(paragraph.joinToString("\n"))
        paragraph.clear()
    }

    val lines = text.lines()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        when {
            trimmed.startsWith("```") -> {
                flush()
                val code = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) code += lines[i++]
                blocks += MdBlock.Code(code.joinToString("\n"))
            }
            trimmed.isEmpty() -> flush()
            RULE.matches(line) -> { flush(); blocks += MdBlock.Rule }
            trimmed.startsWith("|") -> {
                flush()
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].trim().startsWith("|")) {
                    val row = lines[i].trim()
                    if (!TABLE_SEPARATOR.matches(row)) {
                        rows += row.trim('|').split("|").map { it.trim() }
                    }
                    i++
                }
                i--
                blocks += MdBlock.Table(rows)
            }
            else -> {
                val heading = HEADING.find(line)
                val bullet = BULLET.find(line)
                val numbered = NUMBERED.find(line)
                when {
                    heading != null -> {
                        flush()
                        blocks += MdBlock.Heading(heading.groupValues[1].length, heading.groupValues[2])
                    }
                    bullet != null -> {
                        flush()
                        blocks += MdBlock.ListItem("•", bullet.groupValues[1].length / 2, bullet.groupValues[2].trimEnd())
                    }
                    numbered != null -> {
                        flush()
                        blocks += MdBlock.ListItem(
                            "${numbered.groupValues[2]}.", numbered.groupValues[1].length / 2, numbered.groupValues[3].trimEnd(),
                        )
                    }
                    trimmed.startsWith(">") -> {
                        flush()
                        blocks += MdBlock.Quote(trimmed.trimStart('>').trim())
                    }
                    // Línea con sangría justo debajo de un punto: es parte de ese punto
                    paragraph.isEmpty() && line.startsWith("  ") && blocks.lastOrNull() is MdBlock.ListItem -> {
                        val item = blocks.removeAt(blocks.lastIndex) as MdBlock.ListItem
                        blocks += item.copy(text = item.text.trimEnd() + "\n" + trimmed)
                    }
                    else -> paragraph += trimmed
                }
            }
        }
        i++
    }
    flush()
    return blocks
}

/** Estilos en línea: **negrita**, *cursiva*, `código`, ~~tachado~~ y [enlaces](url). */
internal fun inlineMarkdown(text: String, codeBackground: Color, linkColor: Color): AnnotatedString =
    buildAnnotatedString { appendInline(text, codeBackground, linkColor) }

private fun AnnotatedString.Builder.appendInline(text: String, codeBg: Color, linkColor: Color) {
    var i = 0
    while (i < text.length) {
        val rest = text.substring(i)
        fun closing(marker: String, from: Int = i + marker.length) =
            text.indexOf(marker, from).takeIf { it > from }

        when {
            rest.startsWith("`") -> {
                val end = closing("`")
                if (end == null) { append('`'); i++; continue }
                withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)) {
                    append(text.substring(i + 1, end))
                }
                i = end + 1
            }
            rest.startsWith("**") || rest.startsWith("__") -> {
                val marker = rest.take(2)
                val end = closing(marker)
                if (end == null) { append(marker); i += 2; continue }
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    appendInline(text.substring(i + 2, end), codeBg, linkColor)
                }
                i = end + 2
            }
            rest.startsWith("~~") -> {
                val end = closing("~~")
                if (end == null) { append("~~"); i += 2; continue }
                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                    appendInline(text.substring(i + 2, end), codeBg, linkColor)
                }
                i = end + 2
            }
            // Cursiva con un solo *, pero no "2 * 3" (el * debe ir pegado al texto)
            rest.startsWith("*") && rest.length > 1 && !rest[1].isWhitespace() -> {
                val end = closing("*")
                if (end == null || text[end - 1].isWhitespace()) { append('*'); i++; continue }
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    appendInline(text.substring(i + 1, end), codeBg, linkColor)
                }
                i = end + 1
            }
            rest.startsWith("[") -> {
                val match = Regex("""^\[([^\]]+)]\((https?://[^)\s]+)\)""").find(rest)
                if (match == null) { append('['); i++; continue }
                val (label, url) = match.destructured
                withLink(
                    LinkAnnotation.Url(
                        url,
                        TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
                    )
                ) { append(label) }
                i += match.value.length
            }
            else -> {
                // Copia de una vez todo lo que no tiene marcas
                val next = rest.indexOfFirst { it in "`*_~[" }.let { if (it <= 0) 1 else it }
                append(rest.substring(0, next))
                i += next
            }
        }
    }
}

@Composable
fun MarkdownText(text: String, modifier: Modifier = Modifier) {
    val blocks = remember(text) { parseMarkdown(text) }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val codeBg = colors.surfaceContainerHighest
    val link = colors.primary
    fun inline(s: String) = inlineMarkdown(s, codeBg, link)

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> Text(
                    inline(block.text),
                    style = when (block.level) {
                        1 -> type.titleLarge
                        2 -> type.titleMedium
                        else -> type.titleSmall
                    },
                    modifier = Modifier.padding(top = 4.dp),
                )
                is MdBlock.Paragraph -> Text(inline(block.text), style = type.bodyLarge)
                is MdBlock.ListItem -> Row(Modifier.padding(start = (block.indent * 16).dp)) {
                    Text(
                        block.marker,
                        style = type.bodyLarge,
                        color = colors.primary,
                        modifier = Modifier.widthIn(min = 20.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(inline(block.text), style = type.bodyLarge, modifier = Modifier.weight(1f))
                }
                is MdBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
                    Box(Modifier.width(3.dp).fillMaxHeight().background(colors.outlineVariant, RoundedCornerShape(2.dp)))
                    Spacer(Modifier.width(10.dp))
                    Text(inline(block.text), style = type.bodyLarge, color = colors.onSurfaceVariant)
                }
                is MdBlock.Code -> Surface(
                    color = colors.surfaceContainerHigh,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        block.code,
                        style = type.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        softWrap = false,
                        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(12.dp),
                    )
                }
                is MdBlock.Table -> MarkdownTable(block.rows) { inline(it) }
                MdBlock.Rule -> HorizontalDivider(color = colors.outlineVariant)
            }
        }
    }
}

@Composable
private fun MarkdownTable(rows: List<List<String>>, inline: (String) -> AnnotatedString) {
    if (rows.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    val columns = rows.maxOf { it.size }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            rows.forEachIndexed { r, row ->
                if (r > 0) HorizontalDivider(color = colors.outlineVariant)
                Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    for (c in 0 until columns) {
                        Text(
                            inline(row.getOrElse(c) { "" }),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (r == 0) FontWeight.Bold else null,
                            modifier = Modifier.weight(1f).padding(end = 6.dp),
                        )
                    }
                }
            }
        }
    }
}
