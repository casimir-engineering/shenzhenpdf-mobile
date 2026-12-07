package com.intuition.shenzhenpdf.review

/*
 * Finding a comment's words in a Markdown source, after the desktop's SPDFMacMarkdownCommentAnchors.mm: the source is
 * reduced to a "normal form" (markup characters dropped, link targets, tags, fences and front matter hidden,
 * whitespace collapsed) with a map back to source offsets; quotes are searched for in that form. The desktop also
 * renders the document and searches the rendered text; here the source's normal form stands in for both.
 */
class MarkdownAnchors(source: String) {
    private val lineStarts = ArrayList<Int>()
    private val headingLines = ArrayList<Int>()
    private val headingLevels = ArrayList<Int>()
    private val headingTitles = ArrayList<String>()
    private val normal: String
    private val map: IntArray

    init {
        val keep = BooleanArray(source.length) { true }
        val lines = source.split("\n")
        var offset = 0
        var fenced = false
        var frontMatter = source.startsWith("---\n")
        var previous: String? = null
        for ((index, line) in lines.withIndex()) {
            lineStarts.add(offset)
            val trimmed = line.trim(' ', '\t')
            val fence = trimmed.startsWith("```") || trimmed.startsWith("~~~")
            var hide = fence || frontMatter
            if (frontMatter && index > 0 && trimmed == "---") frontMatter = false
            if (fence) fenced = !fenced
            if (!hide && !fenced) {
                val h = ATX.find(line)
                if (h != null) {
                    addHeading(h.groupValues[1].length, h.groups[2]?.value ?: "", index + 1)
                } else if (!previous.isNullOrEmpty() && SETEXT.matches(line) && !previous.startsWith("#") &&
                    !previous.startsWith("- ") && !previous.startsWith("* ")
                ) {
                    addHeading(if (trimmed.startsWith("=")) 1 else 2, previous, index)
                    hide = true
                } else if (TABLE_RULE.matches(line)) {
                    hide = true
                }
                for (m in HIDDEN.findAll(line)) for (i in m.range) keep[offset + i] = false
            }
            if (hide) for (i in line.indices) keep[offset + i] = false
            previous = if (hide || fenced) null else trimmed
            offset += line.length + 1
        }
        val (n, m) = normalize(source, keep)
        normal = n; map = m
    }

    private fun addHeading(level: Int, title: String, line: Int) {
        val clean = cleanHeading(title)
        if (clean.isEmpty()) return
        headingLines.add(line); headingLevels.add(level); headingTitles.add("#".repeat(level) + " " + clean)
    }

    /** 1-based line of a source offset. */
    private fun lineFor(offset: Int): Int {
        var lo = 0; var hi = lineStarts.size
        while (lo < hi) { val mid = (lo + hi) / 2; if (lineStarts[mid] <= offset) lo = mid + 1 else hi = mid }
        return lo
    }

    fun headingPathAt(line: Int): List<String> {
        val path = ArrayList<String>()
        val levels = ArrayList<Int>()
        for (i in headingLines.indices) {
            if (headingLines[i] > line) break
            while (levels.isNotEmpty() && levels.last() >= headingLevels[i]) { levels.removeAt(levels.size - 1); path.removeAt(path.size - 1) }
            levels.add(headingLevels[i]); path.add(headingTitles[i])
        }
        return path
    }

    private fun occurrences(needle: String): List<Int> {
        if (needle.isEmpty()) return emptyList()
        val found = ArrayList<Int>()
        var at = normal.indexOf(needle)
        while (at >= 0) { found.add(at); at = normal.indexOf(needle, at + 1) }
        return found
    }

    /** A stand-in position for a comment whose words are not found: where its line starts. */
    fun positionForLine(line: Int): Int? {
        if (line < 1 || line > lineStarts.size) return null
        val start = lineStarts[line - 1]
        val i = map.indexOfFirst { it >= start }
        return if (i >= 0) i else normal.length
    }

    class Place(val position: Int, val line: Int, val headingPath: List<String>, val occurrence: Int)

    /** Where a new comment on [quote] goes; [nearLine] (the block's line from the viewer) picks among repeats. */
    fun anchor(quote: String, nearLine: Int?): Place? {
        val q = normalize(quote, null).first
        val occ = occurrences(q)
        if (occ.isEmpty()) return null
        var best = 0
        if (nearLine != null && nearLine > 0) {
            var bestScore = Long.MAX_VALUE
            for ((i, o) in occ.withIndex()) {
                val line = lineFor(map[o])
                // The selection's block starts at nearLine: the quote is at or after it.
                val score = if (line >= nearLine) (line - nearLine).toLong() else 100000L + (nearLine - line)
                if (score < bestScore) { bestScore = score; best = i }
            }
        }
        val line = lineFor(map[occ[best]])
        return Place(occ[best], line, headingPathAt(line), best)
    }

    /** Finds a stored comment's words again: same heading path first, then nearest to its line. */
    fun place(c: MdComment): Place? {
        val occ = occurrences(normalize(c.quote, null).first)
        if (occ.isEmpty()) return null
        var best = 0
        var bestScore = Long.MAX_VALUE
        for ((i, o) in occ.withIndex()) {
            val line = lineFor(map[o])
            var score = kotlin.math.abs((line - c.line).toLong())
            if (headingPathAt(line) != c.headingPath) score += 1000000
            if (score < bestScore) { bestScore = score; best = i }
        }
        val line = lineFor(map[occ[best]])
        return Place(occ[best], line, headingPathAt(line), best)
    }

    companion object {
        private val ATX = Regex("^ {0,3}(#{1,6})(?:[ \\t]+(.*?))?(?:[ \\t]+#+)?[ \\t]*$")
        private val HIDDEN = Regex("\\]\\([^)]*\\)|<[^>\\s][^>]*>")
        private val SETEXT = Regex("^ {0,3}(=+|-+)[ \\t]*$")
        private val TABLE_RULE = Regex("^[ \\t|:-]*-[ \\t|:-]*$")
        private val LINK = Regex("!?\\[([^\\]]*)\\]\\([^)]*\\)")

        private fun dropped(c: Char) = when (c) {
            '*', '_', '`', '~', '#', '>', '|', '-', '\\', '[', ']',
            '￼', '​', '•', '◦', '▪', '–', '—' -> true
            else -> false
        }

        fun space(c: Char) = c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == ' ' || c == ' ' || c == ' '

        fun normalize(text: String, keep: BooleanArray?): Pair<String, IntArray> {
            val out = StringBuilder(text.length)
            val map = ArrayList<Int>(text.length)
            var pendingSpace = false
            var spaceAt = 0
            for (i in text.indices) {
                if (keep != null && !keep[i]) continue
                val c = text[i]
                if (space(c)) {
                    if (!pendingSpace) spaceAt = i
                    pendingSpace = out.isNotEmpty()
                    continue
                }
                if (dropped(c)) continue
                if (pendingSpace) { out.append(' '); map.add(spaceAt); pendingSpace = false }
                out.append(c); map.add(i)
            }
            return out.toString() to map.toIntArray()
        }

        /** Whitespace runs to one space, ends trimmed (the desktop's Collapsed). */
        fun collapsed(text: String): String {
            val out = StringBuilder()
            var sp = false
            for (c in text) {
                if (c == '￼' || c == '​') continue
                if (space(c)) { sp = out.isNotEmpty(); continue }
                if (sp) out.append(' ')
                sp = false
                out.append(c)
            }
            return out.toString()
        }

        fun cleanHeading(title: String): String =
            LINK.replace(title, "$1").filter { it !in "*_`~" }.trim(' ', '\t')

        /** The context written around a quote: the block's words, cut to 160 characters with "…" (setContextOf). */
        fun context(rawBefore: String, rawAfter: String): Pair<String, String> {
            var before = collapsed(rawBefore.substringAfterLast('\n'))
            if (before.startsWith("• ")) before = before.substring(2)
            var after = collapsed(rawAfter.substringBefore('\n'))
            val limit = 160
            if (before.length > limit) {
                val cut = before.substring(before.length - limit)
                val sp = cut.indexOf(' ')
                before = "…" + if (sp >= 0) cut.substring(sp + 1) else cut
            }
            if (after.length > limit) {
                val cut = after.substring(0, limit)
                val sp = cut.lastIndexOf(' ')
                after = (if (sp >= 0) cut.substring(0, sp) else cut) + "…"
            }
            if (before.isNotEmpty() && rawBefore.isNotEmpty() && space(rawBefore.last())) before += " "
            if (after.isNotEmpty() && rawAfter.isNotEmpty() && space(rawAfter.first())) after = " $after"
            return before to after
        }
    }
}
