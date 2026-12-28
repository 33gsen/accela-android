package com.tachibanalabs.accela.data.update

/** A run of text inside a release note. */
data class NoteSpan(val text: String, val bold: Boolean = false, val code: Boolean = false, val url: String? = null)

data class NoteBlock(val kind: Kind, val spans: List<NoteSpan>) {
    enum class Kind { HEADING, BULLET, PARAGRAPH }

    val text: String get() = spans.joinToString("") { it.text }
}

/** Notes laid out for reading: what belongs together, in the order it was written. */
sealed interface NotePart {
    data class Heading(val text: String) : NotePart
    data class Paragraph(val spans: List<NoteSpan>) : NotePart
    data class Items(val items: List<NoteItem>) : NotePart
}

/** One change. [title] is the bold start of its line ("**In-app updates.** ACCELA checks…"). */
data class NoteItem(val title: String?, val body: List<NoteSpan>)

/**
 * The small part of Markdown release notes use: headings, bullets, bold, code and links. Images,
 * HTML, tables and rules are dropped; links are only kept when they are HTTPS.
 */
object ReleaseNotes {
    private val HEADING = Regex("""^#{1,6}\s+(.*?)\s*#*$""")
    private val BULLET = Regex("""^(?:[-*+]|\d{1,3}[.)])\s+(?:\[[ xX]]\s+)?(.*)$""")
    private val RULE = Regex("""^(?:[-*_]\s*){3,}$""")
    private val HTML = Regex("""<!--.*?-->|</?[A-Za-z][^>]*>""", RegexOption.DOT_MATCHES_ALL)
    private val IMAGE = Regex("""!\[[^]]*]\([^)]*\)""")
    private val INLINE = Regex("""\*\*(.+?)\*\*|__(.+?)__|`([^`]+)`|\[([^]]+)]\(([^)\s]+)[^)]*\)""")

    fun parse(markdown: String, maxBlocks: Int = 80): List<NoteBlock> {
        val blocks = mutableListOf<NoteBlock>()
        val paragraph = StringBuilder()
        fun flush() {
            if (paragraph.isNotBlank()) blocks += NoteBlock(NoteBlock.Kind.PARAGRAPH, spans(paragraph.toString().trim()))
            paragraph.clear()
        }
        for (raw in markdown.replace(HTML, "").replace(IMAGE, "").lines()) {
            val line = raw.trim()
            val heading = HEADING.matchEntire(line)
            val bullet = BULLET.matchEntire(line)
            when {
                line.isEmpty() || RULE.matches(line) || line.startsWith("|") || line.startsWith("```") -> flush()
                heading != null -> {
                    flush()
                    blocks += NoteBlock(NoteBlock.Kind.HEADING, spans(heading.groupValues[1]))
                }
                bullet != null -> {
                    flush()
                    blocks += NoteBlock(NoteBlock.Kind.BULLET, spans(bullet.groupValues[1]))
                }
                else -> paragraph.append(if (paragraph.isEmpty()) "" else " ").append(line.removePrefix("> "))
            }
        }
        flush()
        return blocks.filter { it.text.isNotBlank() }.take(maxBlocks)
    }

    /** Groups bullets, and reads a line that is all bold as the heading it stands for. */
    fun story(blocks: List<NoteBlock>): List<NotePart> {
        val parts = mutableListOf<NotePart>()
        blocks.forEach { block ->
            when {
                block.kind == NoteBlock.Kind.BULLET -> {
                    val item = item(block.spans)
                    val last = parts.lastOrNull()
                    if (last is NotePart.Items) parts[parts.lastIndex] = NotePart.Items(last.items + item) else parts += NotePart.Items(listOf(item))
                }
                block.kind == NoteBlock.Kind.HEADING || block.spans.all { it.bold || it.text.isBlank() } ->
                    parts += NotePart.Heading(block.text.trim().trimEnd(':'))
                else -> parts += NotePart.Paragraph(block.spans)
            }
        }
        return parts
    }

    private fun item(spans: List<NoteSpan>): NoteItem {
        val first = spans.first()
        if (!first.bold) return NoteItem(null, spans)
        val rest = spans.drop(1)
        val body = rest.firstOrNull()?.let { listOf(it.copy(text = it.text.trimStart(' ', ':'))) + rest.drop(1) }.orEmpty()
        return NoteItem(first.text.trim().trimEnd('.', ':'), body.filter { it.text.isNotEmpty() })
    }

    private fun spans(text: String): List<NoteSpan> {
        val out = mutableListOf<NoteSpan>()
        var at = 0
        for (match in INLINE.findAll(text)) {
            if (match.range.first > at) out += NoteSpan(text.substring(at, match.range.first))
            val (bold, bold2, code, label, url) = match.destructured
            out += when {
                code.isNotEmpty() -> NoteSpan(code, code = true)
                label.isNotEmpty() -> NoteSpan(label.replace("**", ""), url = url.takeIf { it.startsWith("https://") })
                else -> NoteSpan(bold.ifEmpty { bold2 }, bold = true)
            }
            at = match.range.last + 1
        }
        if (at < text.length) out += NoteSpan(text.substring(at))
        return out
    }
}
