package com.intuition.shenzhenpdf.annotate

import com.artifex.mupdf.fitz.ColorSpace
import com.artifex.mupdf.fitz.DisplayList
import com.artifex.mupdf.fitz.DisplayListDevice
import com.artifex.mupdf.fitz.Image
import com.artifex.mupdf.fitz.Matrix
import com.artifex.mupdf.fitz.PDFAnnotation
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFObject
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.Path
import com.artifex.mupdf.fitz.Point
import com.artifex.mupdf.fitz.Quad
import com.artifex.mupdf.fitz.Rect
import java.util.Date
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Writes [Mark]s as standard PDF annotations and removes them again. Every function here runs on the document's
 * thread (inside `PdfSession.usePdf`). Annotations are found again by their /NM (unique name).
 */
internal object PdfWriter {
    fun newName(): String = "szpdf-" + UUID.randomUUID().toString()

    private fun rgb(c: Int) = floatArrayOf(((c shr 16) and 0xFF) / 255f, ((c shr 8) and 0xFF) / 255f, (c and 0xFF) / 255f)

    fun page(pdf: PDFDocument, index: Int): PDFPage = pdf.loadPage(index) as PDFPage

    /** Creates the annotation for [mark] on [page]; returns its /NM. */
    fun write(pdf: PDFDocument, index: Int, mark: Mark, author: String, name: String = newName()): String {
        val page = page(pdf, index)
        try {
            val a: PDFAnnotation = when (mark) {
                is Mark.Ink -> writeInk(page, mark)
                is Mark.Highlight -> page.createAnnotation(PDFAnnotation.TYPE_HIGHLIGHT).apply {
                    setColor(rgb(mark.color))
                    setOpacity(HIGHLIGHT_ALPHA)
                    setQuadPoints(mark.rects.map { r -> Quad(Rect(r[0], r[1], r[2], r[3])) }.toTypedArray())
                }
                is Mark.Shape -> writeShape(page, mark)
                is Mark.Text -> page.createAnnotation(PDFAnnotation.TYPE_FREE_TEXT).apply {
                    val lines = mark.text.lines()
                    val w = lines.maxOf { it.length.coerceAtLeast(1) } * mark.size * 0.56f + 4f
                    val h = lines.size * mark.size * 1.2f + 2f
                    setRect(Rect(mark.x, mark.y, mark.x + w, mark.y + h))
                    setDefaultAppearance("Helv", mark.size, rgb(mark.color))
                    setBorderWidth(0f)
                    setContents(mark.text)
                }
                is Mark.Picture -> page.createAnnotation(PDFAnnotation.TYPE_STAMP).apply {
                    setRect(Rect(mark.x0, mark.y0, mark.x1, mark.y1))
                    val img = Image(mark.png)
                    setStampImage(img)
                }
            }
            if (author.isNotEmpty()) a.setAuthor(author)
            a.setCreationDate(Date())
            a.setModificationDate(Date())
            a.getObject().put("NM", name)
            a.update()
            if (mark is Mark.Ink && mark.pressure) applyPressureAppearance(page, a, mark)
            page.update()
            return name
        } finally {
            page.destroy()
        }
    }

    private fun writeInk(page: PDFPage, m: Mark.Ink): PDFAnnotation =
        page.createAnnotation(PDFAnnotation.TYPE_INK).apply {
            setColor(rgb(m.color))
            setBorderWidth(m.width)
            if (m.opacity < 1f) setOpacity(m.opacity)
            setInkList(m.strokes.map { s -> s.map { Point(it.x, it.y) }.toTypedArray() }.toTypedArray())
        }

    private fun writeShape(page: PDFPage, m: Mark.Shape): PDFAnnotation {
        val c = rgb(m.color)
        return when (m.kind) {
            Tool.LINE, Tool.ARROW -> page.createAnnotation(PDFAnnotation.TYPE_LINE).apply {
                setLine(Point(m.x0, m.y0), Point(m.x1, m.y1))
                setColor(c)
                setBorderWidth(m.width)
                if (m.kind == Tool.ARROW) {
                    setLineEndingStyles(PDFAnnotation.LINE_ENDING_NONE, PDFAnnotation.LINE_ENDING_OPEN_ARROW)
                    setIntent(PDFAnnotation.IT_LINE_ARROW)
                }
            }
            else -> page.createAnnotation(
                if (m.kind == Tool.ELLIPSE) PDFAnnotation.TYPE_CIRCLE else PDFAnnotation.TYPE_SQUARE
            ).apply {
                val h = m.width / 2
                setRect(Rect(min(m.x0, m.x1) - h, min(m.y0, m.y1) - h, max(m.x0, m.x1) + h, max(m.y0, m.y1) + h))
                setColor(c)
                setBorderWidth(m.width)
            }
        }
    }

    /**
     * Replaces the ink's appearance with a filled outline whose width follows the pen pressure. The /InkList and
     * /BS width stay, so a reader that redraws ink from them shows the same stroke at an even width.
     */
    private fun applyPressureAppearance(page: PDFPage, a: PDFAnnotation, m: Mark.Ink) {
        val path = Path()
        var any = false
        for (s in m.strokes) {
            if (s.isEmpty()) continue
            any = true
            val r = s.map { m.width * pressureFactor(it.p) / 2f }
            for (i in s.indices) circle(path, s[i].x, s[i].y, r[i])
            for (i in 1 until s.size) quad(path, s[i - 1], r[i - 1], s[i], r[i])
        }
        if (!any) return
        var bounds = Rect.Empty()
        for (s in m.strokes) for (p in s) {
            val r = m.width * 1.4f
            val pr = Rect(p.x - r, p.y - r, p.x + r, p.y + r)
            bounds = if (bounds.isEmpty) pr else bounds.also { it.union(pr) }
        }
        // Readers stretch the appearance's box onto /Rect, so both must be the same rectangle. MuPDF does not let
        // ink set its Rect (it keeps the one from its own drawing): draw into a box that also covers that one, then
        // write the Rect to match it.
        runCatching { a.bounds }.getOrNull()?.let { if (!it.isEmpty) bounds.union(it) }
        val list = DisplayList(bounds)
        val dev = DisplayListDevice(list)
        dev.fillPath(path, false, Matrix.Identity(), ColorSpace.DeviceRGB, rgb(m.color), m.opacity, 0)
        dev.close()
        dev.destroy()
        a.setAppearance(list)
        // /Rect is in PDF space (origin bottom-left), the page rectangles here are MuPDF's (origin top-left).
        a.getObject().put("Rect", Rect(bounds).transform(Matrix.Inverted(page.transform)))
    }

    // A circle as four Béziers, drawn clockwise (screen coordinates) like every quad below, so the union fills.
    private fun circle(p: Path, x: Float, y: Float, r: Float) {
        val k = 0.5523f * r
        p.moveTo(x + r, y)
        p.curveTo(x + r, y + k, x + k, y + r, x, y + r)
        p.curveTo(x - k, y + r, x - r, y + k, x - r, y)
        p.curveTo(x - r, y - k, x - k, y - r, x, y - r)
        p.curveTo(x + k, y - r, x + r, y - k, x + r, y)
        p.closePath()
    }

    private fun quad(p: Path, a: InkPoint, ra: Float, b: InkPoint, rb: Float) {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = hypot(dx, dy)
        if (len < 0.01f) return
        val nx = -dy / len
        val ny = dx / len
        val pts = arrayOf(
            a.x + nx * ra to a.y + ny * ra, b.x + nx * rb to b.y + ny * rb,
            b.x - nx * rb to b.y - ny * rb, a.x - nx * ra to a.y - ny * ra,
        )
        // Same orientation as the circles: positive signed area in y-down coordinates.
        var area = 0f
        for (i in 0 until 4) {
            val (x0, y0) = pts[i]
            val (x1, y1) = pts[(i + 1) % 4]
            area += x0 * y1 - x1 * y0
        }
        val order = if (area > 0) listOf(0, 1, 2, 3) else listOf(3, 2, 1, 0)
        p.moveTo(pts[order[0]].first, pts[order[0]].second)
        for (i in 1 until 4) p.lineTo(pts[order[i]].first, pts[order[i]].second)
        p.closePath()
    }

    private fun nameOf(a: PDFAnnotation): String? =
        a.getObject().get("NM").takeIf { it.isString }?.asString()

    private fun find(page: PDFPage, name: String): PDFAnnotation? =
        page.annotations?.firstOrNull { nameOf(it) == name }

    /** A deleted annotation, kept so undo can put it back. */
    class Snapshot(val name: String, val type: Int, val dict: PDFObject, val mark: Mark?)

    /** Removes the annotations named [names]; returns what is needed to put them back. */
    fun delete(pdf: PDFDocument, index: Int, names: Collection<String>, known: Map<String, Mark>): List<Snapshot> {
        val page = page(pdf, index)
        try {
            val out = ArrayList<Snapshot>()
            for (n in names) {
                val a = find(page, n) ?: continue
                out += Snapshot(n, a.type, a.getObject(), known[n])
                page.deleteAnnotation(a)
            }
            page.update()
            return out
        } finally {
            page.destroy()
        }
    }

    /** Puts deleted annotations back: ours from their [Mark], others by copying their dictionary. */
    fun restore(pdf: PDFDocument, index: Int, snaps: List<Snapshot>, author: String) {
        for (s in snaps) {
            if (s.mark != null) { write(pdf, index, s.mark, author, s.name); continue }
            val page = page(pdf, index)
            try {
                val a = page.createAnnotation(s.type)
                val obj = a.getObject()
                val keys = ArrayList<String>()
                for (k in s.dict) if (k.isName) keys += k.asName()
                for (k in keys) if (k != "P" && k != "Popup" && k != "Parent") obj.put(k, s.dict.get(k))
                page.update()
            } finally {
                page.destroy()
            }
        }
    }

    /** Moves/resizes an annotation we placed (signatures, text). */
    fun setRect(pdf: PDFDocument, index: Int, name: String, r: FloatArray) {
        val page = page(pdf, index)
        try {
            val a = find(page, name) ?: return
            a.setRect(Rect(r[0], r[1], r[2], r[3]))
            a.update()
            page.update()
        } finally {
            page.destroy()
        }
    }

    /**
     * The /NM of erasable annotations under the point (x, y) within [tol] points. Form fields, links and comments
     * (annotations carrying a note) are left alone; an annotation without /NM gets one so undo can find it.
     */
    fun hit(pdf: PDFDocument, index: Int, x: Float, y: Float, tol: Float): List<String> {
        val page = page(pdf, index)
        try {
            val out = ArrayList<String>()
            for (a in page.annotations ?: return out) {
                if (!erasable(a)) continue
                if (!hits(a, x, y, tol)) continue
                val n = nameOf(a) ?: newName().also { a.getObject().put("NM", it) }
                out += n
            }
            return out
        } finally {
            page.destroy()
        }
    }

    /** Form fields, links and comments (annotations carrying a note) are never erased. */
    private fun erasable(a: PDFAnnotation): Boolean {
        val t = a.type
        if (t == PDFAnnotation.TYPE_WIDGET || t == PDFAnnotation.TYPE_LINK || t == PDFAnnotation.TYPE_POPUP ||
            t == PDFAnnotation.TYPE_TEXT) return false
        return t == PDFAnnotation.TYPE_FREE_TEXT || a.contents.isNullOrBlank()
    }

    /** The /NM of every annotation on the page the eraser could erase ("Clear page"). */
    fun erasable(pdf: PDFDocument, index: Int): List<String> {
        val page = page(pdf, index)
        try {
            return (page.annotations ?: return emptyList()).filter { erasable(it) }
                .map { a -> nameOf(a) ?: newName().also { a.getObject().put("NM", it) } }
        } finally {
            page.destroy()
        }
    }

    private fun hits(a: PDFAnnotation, x: Float, y: Float, tol: Float): Boolean {
        val b = a.bounds
        if (x < b.x0 - tol || x > b.x1 + tol || y < b.y0 - tol || y > b.y1 + tol) return false
        return when (a.type) {
            PDFAnnotation.TYPE_INK -> {
                val w = a.borderWidth / 2 + tol
                a.inkList.any { s ->
                    if (s.size == 1) hypot(s[0].x - x, s[0].y - y) <= w
                    else (1 until s.size).any { segDist(x, y, s[it - 1], s[it]) <= w }
                }
            }
            PDFAnnotation.TYPE_LINE -> {
                val l = a.line
                segDist(x, y, l[0], l[1]) <= a.borderWidth / 2 + tol
            }
            PDFAnnotation.TYPE_HIGHLIGHT, PDFAnnotation.TYPE_UNDERLINE, PDFAnnotation.TYPE_STRIKE_OUT,
            PDFAnnotation.TYPE_SQUIGGLY -> a.quadPoints.any { q ->
                val r = q.toRect(); x >= r.x0 - tol && x <= r.x1 + tol && y >= r.y0 - tol && y <= r.y1 + tol
            }
            PDFAnnotation.TYPE_SQUARE, PDFAnnotation.TYPE_CIRCLE -> {
                // The outline, unless the shape is filled.
                if (a.hasInteriorColor() && a.interiorColor.isNotEmpty()) true
                else {
                    val r = a.rect
                    val w = a.borderWidth + tol
                    !(x > r.x0 + w && x < r.x1 - w && y > r.y0 + w && y < r.y1 - w)
                }
            }
            else -> true
        }
    }

    private fun segDist(x: Float, y: Float, a: Point, b: Point): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val l2 = dx * dx + dy * dy
        if (l2 < 1e-6f) return hypot(x - a.x, y - a.y)
        val t = (((x - a.x) * dx + (y - a.y) * dy) / l2).coerceIn(0f, 1f)
        return hypot(x - (a.x + t * dx), y - (a.y + t * dy))
    }

    /**
     * For a highlighter stroke: the text under it, as one rectangle per line, when the stroke mostly runs over
     * text; null otherwise (the stroke is then kept as translucent ink).
     */
    fun textUnder(pdf: PDFDocument, index: Int, stroke: List<InkPoint>): List<FloatArray>? {
        if (stroke.size < 2) return null
        val page = page(pdf, index)
        try {
            val st = page.toStructuredText()
            val lines = st.blocks.flatMap { it.lines?.toList() ?: emptyList() }
            var onText = 0
            val spans = HashMap<Int, FloatArray>() // line index -> minX, maxX
            for (p in stroke) {
                val li = lines.indexOfFirst { l ->
                    val b = l.bbox; p.y >= b.y0 && p.y <= b.y1 && p.x >= b.x0 - 4 && p.x <= b.x1 + 4
                }
                if (li < 0) continue
                onText++
                val s = spans.getOrPut(li) { floatArrayOf(p.x, p.x) }
                s[0] = min(s[0], p.x); s[1] = max(s[1], p.x)
            }
            if (onText < stroke.size * 0.6f) return null
            val out = ArrayList<FloatArray>()
            for ((li, s) in spans) {
                val chars = lines[li].chars.filter { c ->
                    val r = c.quad.toRect(); r.x1 >= s[0] && r.x0 <= s[1]
                }
                if (chars.isEmpty()) continue
                var r = chars.first().quad.toRect()
                for (c in chars) r.union(c.quad.toRect())
                out += floatArrayOf(r.x0, r.y0, r.x1, r.y1)
            }
            st.destroy()
            return out.takeIf { it.isNotEmpty() }
        } finally {
            page.destroy()
        }
    }

    /**
     * The text line under (x, y): its baseline y and font size, for placing typed text on it; null when none.
     */
    fun lineAt(pdf: PDFDocument, index: Int, x: Float, y: Float): Pair<Float, Float>? {
        val page = page(pdf, index)
        try {
            val st = page.toStructuredText()
            val lines = st.blocks.flatMap { it.lines?.toList() ?: emptyList() }
            val l = lines.filter { it.bbox.y0 - 4 <= y && y <= it.bbox.y1 + 4 && it.chars.isNotEmpty() }
                .minByOrNull { l -> if (x < l.bbox.x0) l.bbox.x0 - x else if (x > l.bbox.x1) x - l.bbox.x1 else 0f }
                ?: return null
            if (abs(l.dir.y) > 0.1f) return null
            val c = l.chars.first()
            val size = (c.quad.toRect().let { it.y1 - it.y0 }).coerceIn(6f, 36f)
            st.destroy()
            return c.origin.y to size
        } finally {
            page.destroy()
        }
    }
}
