package io.github.chibisueru.telegramdrive.shared.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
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

/** The parts of a note, as Markdown has them. [line]: where it starts in the text (for ticking a box). */
sealed interface Block {
    val line: Int
    data class Heading(override val line: Int, val level: Int, val text: String) : Block
    data class Paragraph(override val line: Int, val text: String) : Block
    /** [checked]: a task (`- [ ]`), else null. [number]: an ordered list's number. */
    data class Item(override val line: Int, val depth: Int, val number: Int?, val checked: Boolean?, val text: String) : Block
    data class Quote(override val line: Int, val text: String) : Block
    data class Code(override val line: Int, val text: String) : Block
    data class Rule(override val line: Int) : Block
    data class Table(override val line: Int, val rows: List<List<String>>) : Block
}

/** A small Markdown reader: what notes use, not every corner of CommonMark. */
object Markdown {
    private val heading = Regex("""^(#{1,6})\s+(.*?)\s*#*\s*$""")
    private val item = Regex("""^(\s*)([-*+]|(\d+)[.)])\s+(\[( |x|X)]\s+)?(.*)$""")
    private val rule = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")
    private val fence = Regex("""^\s*(```|~~~)""")
    private val tableSep = Regex("""^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)*\|?\s*$""")

    fun parse(text: String): List<Block> {
        val lines = text.split('\n')
        val out = ArrayList<Block>()
        var i = 0
        val para = StringBuilder(); var paraLine = 0
        fun flush() { if (para.isNotEmpty()) { out += Block.Paragraph(paraLine, para.toString()); para.clear() } }
        while (i < lines.size) {
            val l = lines[i]
            when {
                fence.containsMatchIn(l) -> {
                    flush()
                    val mark = fence.find(l)!!.groupValues[1]
                    val start = i; val code = ArrayList<String>(); i++
                    while (i < lines.size && !lines[i].trimStart().startsWith(mark)) code += lines[i++]
                    out += Block.Code(start, code.joinToString("\n"))
                }
                l.isBlank() -> flush()
                heading.matches(l) -> { flush(); val m = heading.find(l)!!; out += Block.Heading(i, m.groupValues[1].length, m.groupValues[2]) }
                rule.matches(l) -> { flush(); out += Block.Rule(i) }
                item.matches(l) -> {
                    flush()
                    val m = item.find(l)!!
                    val depth = m.groupValues[1].replace("\t", "    ").length / 2
                    val box = m.groupValues[5].takeIf { m.groupValues[4].isNotEmpty() }
                    out += Block.Item(i, depth, m.groupValues[3].toIntOrNull(), box?.let { it.isNotBlank() }, m.groupValues[6])
                }
                l.trimStart().startsWith(">") -> {
                    flush()
                    val start = i; val q = ArrayList<String>()
                    while (i < lines.size && lines[i].trimStart().startsWith(">")) q += lines[i++].trimStart().removePrefix(">").removePrefix(" ")
                    out += Block.Quote(start, q.joinToString("\n")); continue
                }
                l.contains('|') && i + 1 < lines.size && tableSep.matches(lines[i + 1]) -> {
                    flush()
                    val start = i; val rows = ArrayList<List<String>>()
                    fun cells(s: String) = s.trim().removePrefix("|").removeSuffix("|").split('|').map { it.trim() }
                    rows += cells(l); i += 2
                    while (i < lines.size && lines[i].contains('|') && lines[i].isNotBlank()) rows += cells(lines[i++])
                    out += Block.Table(start, rows); continue
                }
                else -> { if (para.isEmpty()) paraLine = i else para.append('\n'); para.append(l.trim()) }
            }
            i++
        }
        flush()
        return out
    }

    /** The note's text with the box on [line] ticked or cleared. */
    fun toggle(text: String, line: Int): String {
        val lines = text.split('\n').toMutableList()
        val l = lines.getOrNull(line) ?: return text
        val m = Regex("""\[( |x|X)]""").find(l) ?: return text
        lines[line] = l.replaceRange(m.range, if (m.groupValues[1].isBlank()) "[x]" else "[ ]")
        return lines.joinToString("\n")
    }

    /** The first line, without Markdown marks: the note's title. */
    fun title(text: String): String = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
        ?.replace(Regex("""^#+\s*|^[-*+]\s+(\[.]\s+)?|^>\s*"""), "")?.replace(Regex("""[*_`~]"""), "")?.trim()?.take(100).orEmpty()

    // Inline: **bold**, *italic*, `code`, ~~gone~~, [links](url), bare https:// links.
    private val inline = Regex("""\*\*(.+?)\*\*|__(.+?)__|(?<![\w*])\*(?!\s)(.+?)(?<!\s)\*(?!\w)|(?<!\w)_(?!\s)(.+?)(?<!\s)_(?!\w)|`([^`]+)`|~~(.+?)~~|!?\[([^\]]*)]\(([^)\s]+)[^)]*\)|(https?://[^\s<>()]+[^\s<>().,;:!?'"])""")

    fun inline(text: String, code: Color, link: Color): AnnotatedString = buildAnnotatedString { appendInline(text, code, link) }

    private fun AnnotatedString.Builder.appendInline(text: String, code: Color, link: Color) {
        var at = 0
        for (m in inline.findAll(text)) {
            append(text.substring(at, m.range.first))
            val g = m.groupValues
            when {
                g[1].isNotEmpty() || g[2].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { appendInline(g[1].ifEmpty { g[2] }, code, link) }
                g[3].isNotEmpty() || g[4].isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendInline(g[3].ifEmpty { g[4] }, code, link) }
                g[5].isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = code)) { append(g[5]) }
                g[6].isNotEmpty() -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { appendInline(g[6], code, link) }
                g[8].isNotEmpty() -> {
                    val picture = m.value.startsWith("!")
                    val url = g[8]
                    if (picture || !(url.startsWith("http://") || url.startsWith("https://") || url.startsWith("mailto:"))) append(if (picture) "🖼 ${g[7].ifEmpty { url }}" else g[7].ifEmpty { url })
                    else withLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline)))) { append(g[7].ifEmpty { url }) }
                }
                g[9].isNotEmpty() -> withLink(LinkAnnotation.Url(g[9], TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline)))) { append(g[9]) }
            }
            at = m.range.last + 1
        }
        append(text.substring(at))
    }
}

/** A note shown the way it's meant to look. [onToggle]: a box was ticked (the line it's on); null for read only. */
@Composable
fun MarkdownView(text: String, modifier: Modifier = Modifier, onToggle: ((Int) -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    val codeBg = c.surfaceContainerHighest
    fun s(t: String) = Markdown.inline(t, codeBg, c.primary)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (b in Markdown.parse(text)) when (b) {
            is Block.Heading -> Text(s(b.text), style = when (b.level) {
                1 -> MaterialTheme.typography.headlineMedium; 2 -> MaterialTheme.typography.headlineSmall
                3 -> MaterialTheme.typography.titleLarge; else -> MaterialTheme.typography.titleMedium
            }, modifier = Modifier.padding(top = if (b.level <= 2) 8.dp else 4.dp))
            is Block.Paragraph -> Text(s(b.text), style = MaterialTheme.typography.bodyLarge)
            is Block.Item -> Row(Modifier.padding(start = (b.depth * 20).dp), verticalAlignment = if (b.checked != null) Alignment.CenterVertically else Alignment.Top) {
                when {
                    b.checked != null -> Checkbox(b.checked, onCheckedChange = onToggle?.let { t -> { _: Boolean -> t(b.line) } }, modifier = Modifier.size(36.dp))
                    b.number != null -> Text("${b.number}.", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(28.dp))
                    else -> Text("•", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(20.dp).padding(start = 4.dp))
                }
                Text(s(b.text), style = MaterialTheme.typography.bodyLarge, color = if (b.checked == true) c.onSurfaceVariant else Color.Unspecified,
                    textDecoration = if (b.checked == true) TextDecoration.LineThrough else null, modifier = Modifier.padding(start = 4.dp))
            }
            is Block.Quote -> Row(Modifier.padding(vertical = 2.dp)) {
                Box(Modifier.width(3.dp).padding(vertical = 2.dp).background(c.outlineVariant).size(3.dp, 20.dp))
                Text(s(b.text), style = MaterialTheme.typography.bodyLarge, fontStyle = FontStyle.Italic, color = c.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp))
            }
            is Block.Code -> Box(Modifier.fillMaxWidth().background(codeBg, RoundedCornerShape(12.dp)).horizontalScroll(rememberScrollState()).padding(12.dp)) {
                Text(b.text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
            }
            is Block.Rule -> HorizontalDivider(Modifier.padding(vertical = 8.dp))
            is Block.Table -> Column(Modifier.horizontalScroll(rememberScrollState()).border(1.dp, c.outlineVariant, RoundedCornerShape(8.dp))) {
                b.rows.forEachIndexed { r, row ->
                    Row(if (r == 0) Modifier.background(c.surfaceContainerHigh) else Modifier) {
                        row.forEach { cell -> Text(s(cell), style = MaterialTheme.typography.bodyMedium, fontWeight = if (r == 0) FontWeight.Bold else null,
                            modifier = Modifier.widthIn(min = 80.dp, max = 260.dp).padding(horizontal = 10.dp, vertical = 6.dp)) }
                    }
                    if (r < b.rows.lastIndex) HorizontalDivider()
                }
            }
        }
    }
}
