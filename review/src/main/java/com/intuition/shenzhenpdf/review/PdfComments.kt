package com.intuition.shenzhenpdf.review

import android.graphics.RectF
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.PDFAnnotation
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFObject
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.Quad
import com.artifex.mupdf.fitz.Rect
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Date

/*
 * PDF comments as the desktop ShenzhenPDF reads and writes them (portable/core/shenzhen_pdf_core.c,
 * spdf_comment_review.h, spdf_comment_read.h; ids from SPDFMacAgentComments.mm): every annotation that is not a link,
 * popup, widget, screen, a hidden review state or something Fill & Sign / Annotate placed; replies point at the
 * comment with /IRT; resolved = the last hidden /StateModel /Review reply says /State /Completed.
 * Every function here runs on the document's MuPDF thread (PdfSession.usePdf).
 */
class PdfItem(
    val id: String,
    /** Index among all listed items (spdf_load_comments' numbering). */
    val index: Int,
    val page: Int,
    val type: String,
    val author: String,
    val text: String,
    /** Page points, origin top-left. */
    val bounds: RectF,
    val modified: Long,
    val resolved: Boolean,
    val objNum: Int,
    val inReplyTo: Int,
    val quote: String,
    val headingPath: List<String>,
    /** The words of the paragraph before and after [quote], as the desktop's comments file quotes them. */
    val contextBefore: String = "",
    val contextAfter: String = "",
)

object PdfComments {
    private val yellow = floatArrayOf(1.0f, 0.86f, 0.08f)
    /** DESIGN.md `commentPin` (#F5B83D). */
    private val commentAmber = floatArrayOf(0.961f, 0.722f, 0.239f)

    private class Raw(
        val page: Int, val annot: PDFAnnotation, val obj: PDFObject, val type: String, val author: String,
        val text: String, val bounds: Rect, val modified: Long, val resolved: Boolean, val objNum: Int, val irtNum: Int,
        val quads: List<Rect> = emptyList(),
    )

    private fun str(o: PDFObject?): String = if (o == null || o.isNull || !o.isString) "" else (o.asString() ?: "")

    private fun isReviewState(o: PDFObject): Boolean {
        val irt = o.get("IRT"); val sm = o.get("StateModel")
        return !irt.isNull && !sm.isNull
    }

    private fun isFillItem(o: PDFObject): Boolean {
        val nm = str(o.get("NM"))
        if (nm.startsWith("spdf-fill-") || nm.startsWith("spdf-annotate-")) return true
        val it = o.get("IT")
        return it.isName && it.asName() == "FreeTextTypeWriter"
    }

    private fun num(o: PDFObject?): Int = if (o != null && !o.isNull && o.isIndirect) o.asIndirect() else 0

    private fun popupFor(annots: PDFObject, parent: PDFObject): PDFObject? {
        val pn = num(parent)
        for (i in 0 until annots.size()) {
            val a = annots.get(i)
            val st = a.get("Subtype")
            if (!st.isName || st.asName() != "Popup") continue
            if (pn != 0 && num(a.get("Parent")) == pn) return a
        }
        return null
    }

    private fun isResolved(annots: PDFObject, commentNum: Int): Boolean {
        var resolved = false
        for (i in 0 until annots.size()) {
            val a = annots.get(i)
            if (!isReviewState(a)) continue
            val sm = a.get("StateModel")
            if (!sm.isName || sm.asName() != "Review") continue
            if (num(a.get("IRT")) != commentNum) continue
            val st = a.get("State")
            resolved = st.isName && st.asName() == "Completed"
        }
        return resolved
    }

    private fun typeName(t: Int): String = when (t) {
        PDFAnnotation.TYPE_TEXT -> "Text"; PDFAnnotation.TYPE_LINK -> "Link"; PDFAnnotation.TYPE_FREE_TEXT -> "FreeText"
        PDFAnnotation.TYPE_LINE -> "Line"; PDFAnnotation.TYPE_SQUARE -> "Square"; PDFAnnotation.TYPE_CIRCLE -> "Circle"
        PDFAnnotation.TYPE_POLYGON -> "Polygon"; PDFAnnotation.TYPE_POLY_LINE -> "PolyLine"
        PDFAnnotation.TYPE_HIGHLIGHT -> "Highlight"; PDFAnnotation.TYPE_UNDERLINE -> "Underline"
        PDFAnnotation.TYPE_SQUIGGLY -> "Squiggly"; PDFAnnotation.TYPE_STRIKE_OUT -> "StrikeOut"
        PDFAnnotation.TYPE_REDACT -> "Redact"; PDFAnnotation.TYPE_STAMP -> "Stamp"; PDFAnnotation.TYPE_CARET -> "Caret"
        PDFAnnotation.TYPE_INK -> "Ink"; PDFAnnotation.TYPE_POPUP -> "Popup"
        PDFAnnotation.TYPE_FILE_ATTACHMENT -> "FileAttachment"; PDFAnnotation.TYPE_SOUND -> "Sound"
        PDFAnnotation.TYPE_MOVIE -> "Movie"; PDFAnnotation.TYPE_WIDGET -> "Widget"; PDFAnnotation.TYPE_SCREEN -> "Screen"
        else -> "Annotation"
    }

    private fun union(a: Rect?, b: Rect): Rect =
        if (a == null) Rect(b) else Rect(minOf(a.x0, b.x0), minOf(a.y0, b.y0), maxOf(a.x1, b.x1), maxOf(a.y1, b.y1))

    private fun expand(r: Rect, d: Float) = Rect(r.x0 - d, r.y0 - d, r.x1 + d, r.y1 + d)

    private fun quadsOf(a: PDFAnnotation): List<Rect> = runCatching {
        if (a.hasQuadPoints()) (0 until a.quadPointCount).map { a.getQuadPoint(it).toRect() } else emptyList()
    }.getOrDefault(emptyList())

    private fun bounds(a: PDFAnnotation): Rect {
        runCatching {
            if (a.hasQuadPoints() && a.quadPointCount > 0) {
                var r: Rect? = null
                for (i in 0 until a.quadPointCount) r = union(r, a.getQuadPoint(i).toRect())
                if (r != null && !r.isEmpty) return r
            }
            if (a.hasInkList()) {
                var r: Rect? = null
                for (s in a.inkList) for (p in s) r = union(r, Rect(p.x, p.y, p.x, p.y))
                if (r != null) return expand(r, 2f)
            }
            if (a.hasVertices()) {
                var r: Rect? = null
                for (p in a.vertices) r = union(r, Rect(p.x, p.y, p.x, p.y))
                if (r != null) return expand(r, 2f)
            }
            if (a.hasLine()) {
                val l = a.line
                return expand(union(Rect(l[0].x, l[0].y, l[0].x, l[0].y), Rect(l[1].x, l[1].y, l[1].x, l[1].y)), 2f)
            }
        }
        return a.bounds
    }

    private fun annotsOf(page: PDFPage): PDFObject = page.getObject().get("Annots")

    private fun rawItems(pdf: PDFDocument): List<Raw> {
        val out = ArrayList<Raw>()
        val n = pdf.countPages()
        for (i in 0 until n) {
            val pageObj = pdf.findPage(i)
            val arr = pageObj.get("Annots")
            if (arr.isNull || arr.size() == 0) continue
            val page = pdf.loadPage(i) as PDFPage
            try {
                val annots = annotsOf(page)
                for (a in page.annotations ?: emptyArray()) {
                    val obj = a.getObject()
                    var popup: PDFObject? = obj.get("Popup").takeUnless { it.isNull }
                    if (popup == null) popup = popupFor(annots, obj)
                    var contents = a.contents ?: ""
                    if (contents.isEmpty()) contents = str(popup?.get("Contents"))
                    var author = str(obj.get("T"))
                    if (author.isEmpty()) author = str(popup?.get("T"))
                    val t = a.type
                    if (isReviewState(obj) || isFillItem(obj)) continue
                    val surfaces = t != PDFAnnotation.TYPE_LINK && t != PDFAnnotation.TYPE_POPUP &&
                        t != PDFAnnotation.TYPE_WIDGET && t != PDFAnnotation.TYPE_SCREEN
                    if (contents.isEmpty() && author.isEmpty() && !surfaces) continue
                    var when_ = runCatching { a.modificationDate?.time ?: 0L }.getOrDefault(0L)
                    if (when_ <= 0) when_ = runCatching { a.creationDate?.time ?: 0L }.getOrDefault(0L)
                    val objNum = num(obj)
                    out.add(Raw(i, a, obj, typeName(t), author, contents, bounds(a), if (when_ > 0) when_ / 1000 else 0,
                        isResolved(annots, objNum), objNum, num(obj.get("IRT")), quadsOf(a)))
                }
            } finally {
                page.destroy()
            }
        }
        return out
    }

    /** printf("%.0f"): round half to even, and "-0" for small negatives. */
    private fun f0(v: Float): String {
        val r = Math.rint(v.toDouble())
        return if (r == 0.0 && (1.0 / r) < 0 || (r == 0.0 && v < 0)) "-0" else r.toLong().toString()
    }

    private fun headingPaths(doc: Document): (Int) -> List<String> {
        data class O(val title: String, val level: Int, val page: Int)
        val flat = ArrayList<O>()
        fun walk(items: Array<com.artifex.mupdf.fitz.Outline>?, level: Int) {
            for (o in items ?: return) {
                val p = runCatching { doc.pageNumberFromLocation(doc.resolveLink(o)) }.getOrDefault(-1)
                flat.add(O(o.title ?: "", level, p))
                walk(o.down, level + 1)
            }
        }
        runCatching { walk(doc.loadOutline(), 0) }
        return { page ->
            val path = ArrayList<String>(); val levels = ArrayList<Int>()
            for (o in flat) {
                if (o.page > page || o.page < 0) continue
                while (levels.isNotEmpty() && levels.last() >= o.level) { levels.removeAt(levels.size - 1); path.removeAt(path.size - 1) }
                levels.add(o.level); path.add(o.title)
            }
            path
        }
    }

    private val QUOTED = setOf("Highlight", "Underline", "StrikeOut", "Squiggly")

    /**
     * The words under [areas], with the rest of their paragraph before and after them (cut as the desktop cuts the
     * context of a quote).
     */
    fun quoteWithContext(st: com.artifex.mupdf.fitz.StructuredText, areas: List<Rect>): Triple<String, String, String> {
        val quote = StringBuilder()
        var before: String? = null
        var after = ""
        for (b in st.blocks ?: emptyArray()) {
            val text = StringBuilder()   // the block's words, lines joined by a space
            var first = -1; var last = -1
            for (l in b.lines ?: emptyArray()) {
                if (text.isNotEmpty() && !text.last().isWhitespace()) text.append(' ')
                var any = false
                for (ch in l.chars ?: emptyArray()) {
                    val r = ch.quad.toRect()
                    val cx = (r.x0 + r.x1) / 2; val cy = (r.y0 + r.y1) / 2
                    if (areas.any { cx >= it.x0 && cx <= it.x1 && cy >= it.y0 && cy <= it.y1 }) {
                        if (first < 0) first = text.length
                        quote.appendCodePoint(ch.c); any = true
                        text.appendCodePoint(ch.c)
                        last = text.length
                    } else text.appendCodePoint(ch.c)
                }
                if (any) quote.append('\n')
            }
            if (first < 0) continue
            if (before == null) before = text.substring(0, first)
            after = text.substring(last)
        }
        if (before == null) return Triple("", "", "")
        val q = quote.toString().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        val (cb, ca) = MarkdownAnchors.context(before, after)
        return Triple(q, cb, ca)
    }

    private fun quoteOf(doc: Document, r: Raw, cache: MutableMap<Int, com.artifex.mupdf.fitz.StructuredText>): Triple<String, String, String> {
        if (r.type !in QUOTED) return Triple("", "", "")
        val st = cache.getOrPut(r.page) { val p = doc.loadPage(r.page); try { p.toStructuredText() } finally { p.destroy() } }
        return quoteWithContext(st, r.quads.ifEmpty { listOf(r.bounds) })
    }

    /** The words under [quads] (page points) on [page] with the passage around them, for the compose sheet. */
    fun quoteAt(doc: Document, page: Int, quads: List<RectF>): Triple<String, String, String> {
        val p = doc.loadPage(page)
        val st = try { p.toStructuredText() } finally { p.destroy() }
        return try { quoteWithContext(st, quads.map { Rect(it.left, it.top, it.right, it.bottom) }) } finally { st.destroy() }
    }

    /** Every listed item (comments and their replies), with desktop ids. */
    fun load(pdf: PDFDocument): List<PdfItem> {
        val raws = rawItems(pdf)
        val seen = HashMap<String, Int>()
        val byNum = HashMap<Int, Int>()
        raws.forEachIndexed { i, r -> if (r.objNum != 0) byNum.putIfAbsent(r.objNum, i) }
        val heading = headingPaths(pdf)
        val stCache = HashMap<Int, com.artifex.mupdf.fitz.StructuredText>()
        val out = raws.mapIndexed { i, r ->
            val key = "${r.page}\u001f${f0(r.bounds.x0)},${f0(r.bounds.y0)},${f0(r.bounds.x1)},${f0(r.bounds.y1)}" +
                "\u001f${r.author}\u001f${r.text}"
            val parent = if (r.irtNum != 0) byNum[r.irtNum]?.takeIf { it != i } ?: -1 else -1
            val q = if (parent < 0) quoteOf(pdf, r, stCache) else Triple("", "", "")
            PdfItem(
                id = unique(shortHash("p", key), seen), index = i, page = r.page, type = r.type, author = r.author,
                text = r.text, bounds = RectF(r.bounds.x0, r.bounds.y0, r.bounds.x1, r.bounds.y1),
                modified = r.modified, resolved = r.resolved, objNum = r.objNum, inReplyTo = parent,
                quote = q.first, contextBefore = q.second, contextAfter = q.third,
                headingPath = if (parent < 0) heading(r.page) else emptyList(),
            )
        }
        stCache.values.forEach { it.destroy() }
        return out
    }

    private fun now() = Date((System.currentTimeMillis() / 1000) * 1000)

    /** The current time as a PDF date string in UTC, as the desktop writes it ("D:20261207165254Z"). */
    private fun pdfNow(): String =
        java.text.SimpleDateFormat("'D:'yyyyMMddHHmmss'Z'", java.util.Locale.US)
            .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(now())

    /**
     * A highlight over [quads] (page points), with [text] as its note when given. A comment's words are tinted the
     * comment amber; a plain highlight takes the highlighter colour [argb] at 45 %.
     */
    fun addHighlight(pdf: PDFDocument, page: Int, quads: List<RectF>, text: String?, author: String, argb: Int? = null) {
        val p = pdf.loadPage(page) as PDFPage
        try {
            val a = p.createAnnotation(PDFAnnotation.TYPE_HIGHLIGHT)
            a.setQuadPoints(quads.filter { it.width() > 0 && it.height() > 0 }
                .map { Quad(it.left, it.top, it.right, it.top, it.left, it.bottom, it.right, it.bottom) }.toTypedArray())
            if (text.isNullOrEmpty() && argb != null) {
                a.setColor(floatArrayOf(((argb shr 16) and 0xFF) / 255f, ((argb shr 8) and 0xFF) / 255f, (argb and 0xFF) / 255f))
                a.setOpacity(0.45f)
            } else {
                a.setColor(commentAmber)
                a.setOpacity(0.38f)
            }
            if (!text.isNullOrEmpty()) a.setContents(text)
            if (author.isNotEmpty()) a.setAuthor(author)
            val d = now(); a.setCreationDate(d); a.setModificationDate(d)
            a.update()
        } finally { p.destroy() }
    }

    /** Changes a comment's text (its popup's too, as Acrobat keeps both). */
    fun setText(pdf: PDFDocument, item: PdfItem, text: String) = onComment(pdf, item) { page, obj ->
        val annot = page.annotations?.firstOrNull { num(it.getObject()) == item.objNum }
        if (annot != null) { annot.setContents(text); annot.setModificationDate(now()); annot.update() }
        else obj.put("Contents", text)
        val popup = obj.get("Popup")
        if (!popup.isNull && !popup.get("Contents").isNull) popup.put("Contents", text)
        page.update()
    }

    /** A note at the top left of [page], as `szpdf comment add --page`. */
    fun addNote(pdf: PDFDocument, page: Int, text: String, author: String) {
        val p = pdf.loadPage(page) as PDFPage
        try {
            val a = p.createAnnotation(PDFAnnotation.TYPE_TEXT)
            a.setRect(Rect(24f, 24f, 48f, 48f))
            a.setColor(yellow)
            a.setContents(text)
            if (author.isNotEmpty()) a.setAuthor(author)
            val d = now(); a.setCreationDate(d); a.setModificationDate(d)
            a.update()
        } finally { p.destroy() }
    }

    private inline fun <T> onComment(pdf: PDFDocument, item: PdfItem, block: (PDFPage, PDFObject) -> T): T {
        val p = pdf.loadPage(item.page) as PDFPage
        try {
            val target = p.annotations?.firstOrNull { num(it.getObject()) == item.objNum }
                ?: throw IllegalStateException("The comment is no longer in the document.")
            return block(p, target.getObject())
        } finally { p.destroy() }
    }

    /** A raw annotation added to the page's /Annots, as pdf_create_annot_raw makes it. */
    private fun rawAnnot(pdf: PDFDocument, page: PDFPage, fill: (PDFObject) -> Unit) {
        val dict = pdf.newDictionary()
        dict.put("Type", pdf.newName("Annot"))
        dict.put("Subtype", pdf.newName("Text"))
        fill(dict)
        // addObject gives back the dictionary itself here, not a reference to the new object; Annots must hold
        // the reference, or readers see a second, unnumbered copy.
        val added = pdf.addObject(dict)
        val ref = if (added.isIndirect) added else pdf.newIndirect(pdf.countObjects() - 1, 0).also {
            check(it.resolve().get("Contents").asString() == dict.get("Contents").asString()) { "The comment could not be saved." }
        }
        var annots = page.getObject().get("Annots")
        if (annots.isNull) {
            annots = pdf.newArray()
            page.getObject().put("Annots", annots)
            annots = page.getObject().get("Annots")
        }
        annots.push(ref)
    }

    /** A reply as Acrobat writes one (spdf_add_comment_reply). */
    fun reply(pdf: PDFDocument, item: PdfItem, text: String, author: String) = onComment(pdf, item) { page, obj ->
        rawAnnot(pdf, page) { d ->
            d.put("Rect", obj.get("Rect"))
            d.put("IRT", obj)
            d.put("RT", pdf.newName("R"))
            d.put("Name", pdf.newName("Comment"))
            d.put("F", 28)
            d.put("Open", false)
            if (author.isNotEmpty()) d.put("T", author)
            d.put("Contents", text)
            val now = pdfNow(); d.put("CreationDate", now); d.put("M", now)
        }
    }

    /** The hidden review state (spdf_set_comment_resolved); nothing when it already has that state. */
    fun setResolved(pdf: PDFDocument, item: PdfItem, resolved: Boolean, author: String) = onComment(pdf, item) { page, obj ->
        if (isResolved(annotsOf(page), num(obj)) == resolved) return@onComment
        val state = if (resolved) "Completed" else "None"
        rawAnnot(pdf, page) { d ->
            d.put("Rect", obj.get("Rect"))
            d.put("IRT", obj)
            d.put("StateModel", pdf.newName("Review"))
            d.put("State", pdf.newName(state))
            d.put("F", 30)
            if (author.isNotEmpty()) d.put("T", author)
            d.put("Contents", "$state set by ${author.ifEmpty { "ShenzhenPDF" }}")
            val now = pdfNow(); d.put("CreationDate", now); d.put("M", now)
        }
    }

    /** Removes the comment with its popups, replies and review states. */
    fun delete(pdf: PDFDocument, item: PdfItem) {
        val p = pdf.loadPage(item.page) as PDFPage
        try {
            val annots = annotsOf(p)
            val doomed = HashSet<Int>().apply { add(item.objNum) }
            // Replies to replies too.
            var grew = true
            while (grew) {
                grew = false
                for (i in 0 until annots.size()) {
                    val a = annots.get(i)
                    val n = num(a); if (n == 0 || n in doomed) continue
                    if (num(a.get("IRT")) in doomed || num(a.get("Parent")) in doomed) { doomed.add(n); grew = true }
                }
            }
            for (a in p.annotations ?: emptyArray()) if (num(a.getObject()) in doomed) p.deleteAnnotation(a)
            // Anything MuPDF does not list as an annotation (popups, hidden states) goes from the array directly.
            val left = annotsOf(p)
            for (i in left.size() - 1 downTo 0) if (num(left.get(i)) in doomed) left.delete(i)
            p.update()
        } finally { p.destroy() }
    }

    fun epochToIso(seconds: Long): String? = if (seconds <= 0) null else
        MdCommentsFormat.exact(OffsetDateTime.ofInstant(Instant.ofEpochSecond(seconds), ZoneId.systemDefault()))
}
