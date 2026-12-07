package com.intuition.shenzhenpdf.review

import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/*
 * The "<title> - comments.md" file, byte for byte as the desktop ShenzhenPDF writes it
 * (apps/pdf/portable/mac/SPDFMacMarkdownComments.mm) and with the same ids (SPDFMacAgentComments.mm):
 *
 *   # Comments on Report.md
 *
 *   ---
 *
 *   **Line 12** · ## Setup › ### Wiring
 *
 *   > The board needs **two pull-ups on SDA** before power-on.
 *
 *   **Raph** · 2026-11-01 15:20 · Resolved <!-- at: 2026-11-01T15:20:28+08:00 -->
 *
 *   Check the value.
 *
 *   - **Agent** · 2026-11-01 16:00 <!-- at: 2026-11-01T16:00:05+08:00 -->
 *
 *     Done: 4.7 kΩ on both.
 */

class MdReply(var author: String = "", var text: String = "", var date: OffsetDateTime? = null)

class MdComment(
    var author: String = "",
    var text: String = "",
    var date: OffsetDateTime? = null,
    var quote: String = "",
    /** Display form, outermost first: "## Setup". */
    var headingPath: List<String> = emptyList(),
    var line: Int = 0,
    var contextBefore: String = "",
    var contextAfter: String = "",
    var resolved: Boolean = false,
    var replies: List<MdReply> = emptyList(),
    /** Position in the document's text; null when its words are not found (listed under "Unplaced"). */
    var position: Int? = null,
) {
    val placed: Boolean get() = position != null
}

object MdCommentsFormat {
    private const val SEPARATOR = "---"
    private const val UNPLACED = "## Unplaced"
    private const val PATH_SEP = " › "
    private const val RESOLVED = " · Resolved"
    private const val EXACT_OPEN = "<!-- at: "
    private const val EXACT_CLOSE = " -->"

    private val minuteFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val exactFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX")

    fun commentsFileName(documentName: String): String {
        val title = stem(documentName)
        return "${title.ifEmpty { "Document" }} - comments.md"
    }

    /** The name without its extension, as NSString's stringByDeletingPathExtension. */
    fun stem(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot <= 0) name else name.substring(0, dot)
    }

    fun extension(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot <= 0) "" else name.substring(dot + 1)
    }

    fun isCommentsFile(name: String) = name.lowercase().endsWith(" - comments.md")

    fun now(): OffsetDateTime = OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS)

    private fun local(date: OffsetDateTime): OffsetDateTime =
        date.atZoneSameInstant(ZoneId.systemDefault()).toOffsetDateTime()

    fun exact(date: OffsetDateTime): String = exactFormat.format(local(date))

    private fun byline(author: String, date: OffsetDateTime, suffix: String): String {
        val when_ = minuteFormat.format(local(date))
        val exact = "$EXACT_OPEN${exact(date)}$EXACT_CLOSE"
        return if (author.isNotEmpty()) "**${escape(author)}** · $when_$suffix $exact" else "$when_$suffix $exact"
    }

    private fun takeExactTime(line: String): Pair<String, OffsetDateTime?> {
        if (!line.endsWith(EXACT_CLOSE)) return line to null
        val open = line.lastIndexOf(EXACT_OPEN)
        if (open < 0) return line to null
        val start = open + EXACT_OPEN.length
        val end = line.length - EXACT_CLOSE.length
        if (end < start) return line to null
        val date = runCatching { OffsetDateTime.parse(line.substring(start, end), DateTimeFormatter.ISO_OFFSET_DATE_TIME) }
            .getOrNull() ?: return line to null
        return line.substring(0, open).trim { it == ' ' || it == '\t' } to date
    }

    private fun parseMinute(text: String): OffsetDateTime? = runCatching {
        LocalDateTime.parse(text, minuteFormat).atZone(ZoneId.systemDefault()).toOffsetDateTime()
    }.getOrNull()

    private const val SPECIAL = "\\`*_[]<~"

    fun escape(text: String): String {
        val out = StringBuilder(text.length + 8)
        for (c in text) {
            if (c in SPECIAL) out.append('\\')
            out.append(c)
        }
        return out.toString()
    }

    private fun isPunct(c: Char) = c.code in 33..126 && !c.isLetterOrDigit()

    fun unescape(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && i + 1 < text.length && isPunct(text[i + 1])) {
                out.append(text[i + 1]); i += 2; continue
            }
            out.append(c); i++
        }
        return out.toString()
    }

    private fun trimmed(s: String) = s.trim()

    private fun bodyLineNeedsEscape(line: String): Boolean {
        val t = trimmed(line)
        if (parseReplyByline(line) != null) return true
        if (t.startsWith("#")) return true
        if (t.length < 3) return false
        for (mark in listOf("-", "*", "_")) {
            if (t.replace(mark, "").replace(" ", "").isEmpty()) return true
        }
        return false
    }

    /** Document order: placed by position, then the unplaced ones by line. Stable. */
    fun sorted(comments: List<MdComment>): List<MdComment> = comments.sortedWith(
        compareBy<MdComment>({ if (it.placed) 0 else 1 }, { if (it.placed) it.position!! else maxOf(0, it.line) })
    )

    private fun appendComment(out: StringBuilder, c: MdComment) {
        out.append(SEPARATOR).append("\n\n")
        var where = if (c.line > 0) "**Line ${c.line}**" else "**Line ?**"
        if (c.headingPath.isNotEmpty()) where += " · " + c.headingPath.joinToString(PATH_SEP) { escape(it) }
        out.append(where).append("\n\n")
        out.append("> ").append(escape(c.contextBefore)).append("**").append(escape(c.quote)).append("**")
            .append(escape(c.contextAfter)).append("\n\n")
        out.append(byline(trimmed(c.author), c.date ?: now(), if (c.resolved) RESOLVED else "")).append("\n\n")
        for (line in trimmed(c.text).split("\n")) {
            out.append(if (bodyLineNeedsEscape(line)) "\\" else "").append(line).append("\n")
        }
        out.append("\n")
        for (r in c.replies) {
            out.append("- ").append(byline(trimmed(r.author), r.date ?: now(), "")).append("\n\n")
            for (line in trimmed(r.text).split("\n")) {
                out.append(if (line.isNotEmpty()) "  " else "").append(if (bodyLineNeedsEscape(line)) "\\" else "")
                    .append(line).append("\n")
            }
            out.append("\n")
        }
    }

    fun header(documentName: String) = "# Comments on ${escape(documentName)}"

    fun fileText(documentName: String, comments: List<MdComment>): String {
        val out = StringBuilder(header(documentName)).append("\n\n")
        var unplacedStarted = false
        for (c in sorted(comments)) {
            if (!c.placed && !unplacedStarted) {
                unplacedStarted = true
                out.append(UNPLACED).append("\n\n")
                out.append("The passages these comments were on are no longer in ${escape(documentName)}.\n\n")
            }
            appendComment(out, c)
        }
        return out.toString()
    }

    private fun parseQuote(line: String, c: MdComment) {
        val marks = ArrayList<Int>()
        var i = 0
        while (i + 1 < line.length && marks.size < 2) {
            val ch = line[i]
            if (ch == '\\') { i += 2; continue }
            if (ch == '*' && line[i + 1] == '*') { marks.add(i); i += 2; continue }
            i++
        }
        if (marks.size < 2) { c.quote = unescape(line); return }
        val open = marks[0]; val close = marks[1]
        c.contextBefore = unescape(line.substring(0, open))
        c.quote = unescape(line.substring(open + 2, close))
        c.contextAfter = unescape(line.substring(close + 2))
    }

    private fun parseLocation(line: String, c: MdComment) {
        if (line.startsWith("**Line ")) {
            val digits = line.substring(7).takeWhile { it.isDigit() || it == '-' || it == '+' }
            digits.toIntOrNull()?.let { c.line = it }
        }
        val dot = line.indexOf("** · ")
        if (dot < 0) return
        val path = line.substring(dot + 5)
        c.headingPath = path.split(PATH_SEP).filter { trimmed(it).isNotEmpty() }.map { unescape(trimmed(it)) }
    }

    private class Byline(val author: String, val date: OffsetDateTime, val resolved: Boolean)

    private fun parseBylineText(input: String, allowResolved: Boolean): Byline? {
        var (line, exact) = takeExactTime(input)
        var resolved = false
        if (allowResolved && line.endsWith(RESOLVED)) { resolved = true; line = line.dropLast(RESOLVED.length) }
        var author = ""
        var date = line
        if (line.startsWith("**")) {
            val end = line.lastIndexOf("** · ")
            if (end < 2) return null
            author = unescape(line.substring(2, end))
            date = line.substring(end + 5)
        }
        val parsed = parseMinute(trimmed(date)) ?: return null
        return Byline(author, exact ?: parsed, resolved)
    }

    private fun parseReplyByline(line: String): MdReply? {
        if (!line.startsWith("- ")) return null
        val b = parseBylineText(trimmed(line.substring(2)), allowResolved = false) ?: return null
        return MdReply(b.author, "", b.date)
    }

    private fun unescapedBody(line: String): String =
        if (line.startsWith("\\") && line.length > 1 && bodyLineNeedsEscape(line.substring(1))) line.substring(1) else line

    private fun parseEntry(lines: List<String>): MdComment? {
        val c = MdComment()
        var i = 0
        while (i < lines.size && trimmed(lines[i]).isEmpty()) i++
        if (i < lines.size && lines[i].startsWith("**Line ")) parseLocation(lines[i++], c)
        while (i < lines.size && trimmed(lines[i]).isEmpty()) i++
        val quote = ArrayList<String>()
        while (i < lines.size && lines[i].startsWith(">")) { quote.add(trimmed(lines[i].substring(1))); i++ }
        if (quote.isNotEmpty()) parseQuote(quote.joinToString(" "), c)
        while (i < lines.size && trimmed(lines[i]).isEmpty()) i++
        if (i < lines.size) {
            parseBylineText(trimmed(lines[i]), allowResolved = true)?.let {
                c.author = it.author; c.date = it.date; c.resolved = it.resolved; i++
            }
        }
        val body = ArrayList<String>()
        val replies = ArrayList<MdReply>()
        var replyLines: MutableList<String>? = null
        fun finishReply() {
            if (replies.isNotEmpty() && replyLines != null) replies.last().text = trimmed(replyLines!!.joinToString("\n"))
        }
        while (i < lines.size) {
            val line = lines[i]
            val reply = parseReplyByline(line)
            if (reply != null) {
                finishReply()
                replies.add(reply)
                replyLines = ArrayList()
            } else if (replyLines != null) {
                replyLines!!.add(unescapedBody(if (line.startsWith("  ")) line.substring(2) else line))
            } else {
                body.add(unescapedBody(line))
            }
            i++
        }
        finishReply()
        c.replies = replies
        c.text = trimmed(body.joinToString("\n"))
        if (c.quote.isEmpty() && c.text.isEmpty()) return null
        return c
    }

    fun parse(text: String): List<MdComment> {
        val comments = ArrayList<MdComment>()
        var entry: MutableList<String>? = null
        fun finish() { entry?.let { e -> parseEntry(e)?.let { comments.add(it) } } }
        for (line in text.replace("\r\n", "\n").split("\n")) {
            val t = trimmed(line)
            if (t == SEPARATOR) {
                finish(); entry = ArrayList()
            } else if (t.startsWith("## ") || t.startsWith("# ")) {
                finish(); entry = null
            } else {
                entry?.add(line)
            }
        }
        finish()
        return comments
    }

    /**
     * The file's comments in file order; those above "## Unplaced" get stand-in positions in file order (as the
     * desktop's tool reads it) so writing back keeps them where they were until they are placed again.
     */
    fun read(text: String): List<MdComment> {
        val at = text.indexOf("\n## Unplaced\n")
        val placedText = if (at < 0) text else text.substring(0, at)
        val out = ArrayList<MdComment>()
        parse(placedText).forEachIndexed { i, c -> c.position = i; out.add(c) }
        if (at >= 0) out.addAll(parse(text.substring(at)))
        return out
    }

    /** "m" + 8 hex digits from author, minute, quote and the words before it (SPDFMacAgentMarkdownCommentID). */
    fun id(c: MdComment): String {
        val minute = c.date?.let { Math.floorDiv(it.toEpochSecond(), 60L).toString() } ?: ""
        return shortHash("m", listOf(c.author, minute, c.quote, c.contextBefore).joinToString("\u001f"))
    }

    fun ids(comments: List<MdComment>): List<String> {
        val seen = HashMap<String, Int>()
        return comments.map { unique(id(it), seen) }
    }
}

internal fun shortHash(prefix: String, text: String): String {
    val d = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
    return prefix + "%02x%02x%02x%02x".format(d[0], d[1], d[2], d[3])
}

internal fun unique(id: String, seen: MutableMap<String, Int>): String {
    val n = (seen[id] ?: 0) + 1
    seen[id] = n
    return if (n == 1) id else "$id-$n"
}
