package com.intuition.shenzhenpdf.annotate.fill

import android.util.Log
import androidx.compose.runtime.mutableStateMapOf
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.PDFWidget
import com.intuition.shenzhenpdf.annotate.DocAnnotations
import com.intuition.shenzhenpdf.annotate.InkPoint
import com.intuition.shenzhenpdf.annotate.Mark
import com.intuition.shenzhenpdf.annotate.PdfWriter
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.viewer.DocTarget
import com.intuition.shenzhenpdf.pdf.PdfSessions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.ConcurrentHashMap

enum class FillTool { TEXT, CHECK, DATE, SIGNATURE, INITIALS }

/** A form field (widget) on a page; [rect] in page points. */
data class Field(
    val page: Int,
    val index: Int,
    val name: String,
    /** What the person sees in the field bar: the field's tooltip, else its name made readable; null if none. */
    val label: String?,
    val type: Int,
    val rect: FloatArray,
    val value: String,
    val options: List<String>,
    val readOnly: Boolean,
    val multiline: Boolean,
) {
    val isText get() = type == PDFWidget.TYPE_TEXT
    val isToggle get() = type == PDFWidget.TYPE_CHECKBOX || type == PDFWidget.TYPE_RADIOBUTTON
    val isChoice get() = type == PDFWidget.TYPE_COMBOBOX || type == PDFWidget.TYPE_LISTBOX
    val isSignature get() = type == PDFWidget.TYPE_SIGNATURE
    val checked get() = isToggle && value.isNotEmpty() && value != "Off"
}

/** Something placed this session that can be moved (and, for pictures, resized). */
data class Placed(val page: Int, val name: String, val rect: FloatArray, val resizable: Boolean)

/** Fill & Sign's state for one open PDF. Changes go through the same queue as Annotate's (one undo history). */
class FillState(val doc: OpenDoc) {
    private val ann = DocAnnotations.of(doc)

    val tool = MutableStateFlow<FillTool?>(null)
    val fields = mutableStateMapOf<Int, List<Field>>()
    /** The text field being typed in. */
    val editing = MutableStateFlow<Field?>(null)
    /** The choice field whose list is open. */
    val choosing = MutableStateFlow<Field?>(null)
    val placed = mutableStateMapOf<Int, List<Placed>>()
    val selected = MutableStateFlow<Placed?>(null)
    /** Signature/initials pad to show, and where to put the result (page, x, y), or null to only save it. */
    val pad = MutableStateFlow<PadRequest?>(null)

    class PadRequest(
        val initials: Boolean, val page: Int?, val x: Float, val y: Float, val box: FloatArray? = null, val pageWidth: Float = 612f,
    )

    init {
        ann.onUndoRedo = { page -> refreshPlaced(page); loadFields(page) }
    }

    fun loadFields(page: Int) {
        val s = PdfSessions.of(doc) ?: return
        AppGraph.scope.launch {
            val list = s.usePdf { pdf -> readFields(pdf, page) } ?: emptyList()
            withContext(Dispatchers.Main) { fields[page] = list }
        }
    }

    private fun refreshPlaced(page: Int) {
        val s = PdfSessions.of(doc) ?: return
        AppGraph.scope.launch {
            val names = s.usePdf { pdf ->
                val p = pdf.loadPage(page) as PDFPage
                try {
                    p.annotations?.mapNotNull { a -> a.getObject().get("NM").takeIf { it.isString }?.asString() }?.toSet()
                } finally { p.destroy() }
            } ?: emptySet()
            withContext(Dispatchers.Main) {
                placed[page] = placed[page].orEmpty().filter { it.name in names }
                if (selected.value?.let { it.page == page && it.name !in names } == true) selected.value = null
            }
        }
    }

    // ---- form fields --------------------------------------------------------------------------------------------

    fun allFields(): List<Field> = fields.keys.sorted().flatMap { fields[it].orEmpty() }
        .filter { !it.readOnly && (it.isText || it.isChoice || it.isToggle) }

    /** The fields the field bar steps through (ones you type in or choose from), in page order. */
    fun typedFields(): List<Field> = fields.keys.sorted().flatMap { fields[it].orEmpty() }
        .filter { !it.readOnly && (it.isText || it.isChoice) }

    @Volatile private var allLoaded = false

    /** Reads the fields of every page (up to 300), so the field bar can count and step across pages. */
    fun loadAll() {
        if (allLoaded) return
        allLoaded = true
        val s = PdfSessions.of(doc) ?: return
        AppGraph.scope.launch {
            val all = s.usePdf { pdf -> (0 until minOf(pdf.countPages(), 300)).associateWith { readFields(pdf, it) } } ?: return@launch
            withContext(Dispatchers.Main) { for ((p, l) in all) if (p !in fields) fields[p] = l }
        }
    }

    fun startEditing(f: Field) {
        selected.value = null
        loadAll()
        editing.value = f
    }

    /** Writes [value] into a text field. */
    fun setText(f: Field, value: String) {
        if (value == f.value) return
        change(f) { w -> w.setTextValue(value) }
    }

    fun toggle(f: Field) = change(f) { w -> w.toggle() }

    fun choose(f: Field, value: String) = change(f) { w -> w.setChoiceValue(value) }

    private fun change(f: Field, block: (PDFWidget) -> Unit) {
        val page = f.page
        ann.enqueue {
            val s = PdfSessions.of(doc) ?: return@enqueue
            val list = s.usePdf { pdf ->
                val p = pdf.loadPage(page) as PDFPage
                try {
                    p.widgets?.getOrNull(f.index)?.let { w -> block(w); w.update() }
                    p.update()
                } finally { p.destroy() }
                readFields(pdf, page)
            }
            s.invalidate(page)
            if (list != null) withContext(Dispatchers.Main) { fields[page] = list }
        }
    }

    /** Moves to the next (or previous) fillable field, across pages. */
    fun step(from: Field, forward: Boolean) {
        val all = typedFields()
        val i = all.indexOfFirst { it.page == from.page && it.index == from.index }
        val next = all.getOrNull(if (forward) i + 1 else i - 1)
        editing.value = null
        if (next == null) return
        if (next.page != from.page) {
            AppGraph.workspace.viewer(doc)?.goTo(DocTarget.Page(next.page))
        }
        when {
            next.isText -> editing.value = next
            next.isChoice -> choosing.value = next
            else -> Unit
        }
    }

    // ---- placing ------------------------------------------------------------------------------------------------

    /** Places the current tool's item at (x, y) on [page]; true if something was placed (or asked for). */
    fun placeAt(page: Int, x: Float, y: Float, typed: String? = null, pageWidth: Float = 612f): Boolean {
        val t = tool.value ?: return false
        val s = PdfSessions.of(doc) ?: return false
        when (t) {
            FillTool.CHECK -> {
                AppGraph.scope.launch {
                    val size = s.usePdf { PdfWriter.lineAt(it, page, x, y) }?.second ?: 12f
                    val h = size * 0.9f
                    val pts = listOf(
                        InkPoint(x - h * 0.45f, y, 1f), InkPoint(x - h * 0.1f, y + h * 0.4f, 1f), InkPoint(x + h * 0.5f, y - h * 0.45f, 1f),
                    )
                    withContext(Dispatchers.Main) {
                        ann.add(page, Mark.Ink(listOf(pts), CHECK_COLOR, (size / 8f).coerceAtLeast(1.2f), pressure = false), keepLive = false)
                    }
                }
            }
            FillTool.TEXT, FillTool.DATE -> {
                val text = if (t == FillTool.DATE) DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date()) else typed
                if (text.isNullOrBlank()) return false
                AppGraph.scope.launch {
                    val line = s.usePdf { PdfWriter.lineAt(it, page, x, y) }
                    val size = line?.second?.coerceIn(8f, 18f) ?: 11f
                    // On a line of text, sit on its baseline (MuPDF puts the first baseline 0.8 × size down).
                    val top = if (line != null) line.first - 0.8f * size else y - 0.6f * size
                    val m = Mark.Text(text, x, top, size, TEXT_COLOR)
                    withContext(Dispatchers.Main) {
                        val name = ann.add(page, m, keepLive = false)
                        val lines = text.lines()
                        val w = lines.maxOf { it.length.coerceAtLeast(1) } * size * 0.56f + 4f
                        val h = lines.size * size * 1.2f + 2f
                        addPlaced(Placed(page, name, floatArrayOf(x, top, x + w, top + h), resizable = false))
                    }
                }
            }
            FillTool.SIGNATURE, FillTool.INITIALS -> {
                val initials = t == FillTool.INITIALS
                val png = Signatures.png(initials)
                if (png == null) { pad.value = PadRequest(initials, page, x, y, pageWidth = pageWidth); return true }
                placePicture(page, x, y, png, initials, pageWidth = pageWidth)
            }
        }
        return true
    }

    /** Places a signature (40 % of the page width) or initials (15 %) centred on (x, y), or fitted in [box]. */
    fun placePicture(page: Int, x: Float, y: Float, png: ByteArray, initials: Boolean, box: FloatArray? = null, pageWidth: Float = 612f) {
        val (iw, ih) = Signatures.size(png)
        val r = if (box != null) fit(iw, ih, box) else {
            val w = pageWidth * if (initials) 0.15f else 0.4f
            val h = w * ih / iw.coerceAtLeast(1)
            floatArrayOf(x - w / 2, y - h / 2, x + w / 2, y + h / 2)
        }
        val name = ann.add(page, Mark.Picture(png, r[0], r[1], r[2], r[3]), keepLive = false)
        addPlaced(Placed(page, name, r, resizable = true))
    }

    private fun fit(iw: Int, ih: Int, box: FloatArray): FloatArray {
        val bw = box[2] - box[0]; val bh = box[3] - box[1]
        val k = minOf(bw / iw, bh / ih)
        val w = iw * k; val h = ih * k
        val x0 = box[0] + (bw - w) / 2; val y0 = box[1] + (bh - h) / 2
        return floatArrayOf(x0, y0, x0 + w, y0 + h)
    }

    private fun addPlaced(p: Placed) {
        placed[p.page] = placed[p.page].orEmpty() + p
        selected.value = p
    }

    /** Removes something placed this session (its ✕ handle); undoable. */
    fun remove(p: Placed) {
        ann.delete(p.page, p.name)
        placed[p.page] = placed[p.page].orEmpty().filter { it.name != p.name }
        if (selected.value?.name == p.name) selected.value = null
    }

    fun move(p: Placed, to: FloatArray) {
        ann.move(p.page, p.name, p.rect, to)
        val moved = p.copy(rect = to)
        placed[p.page] = placed[p.page].orEmpty().map { if (it.name == p.name) moved else it }
        selected.value = moved
    }

    suspend fun leave() {
        editing.value = null
        choosing.value = null
        selected.value = null
        tool.value = null
        ann.flush()
    }

    companion object {
        val TEXT_COLOR = 0xFF111111.toInt()
        val CHECK_COLOR = 0xFF111111.toInt()

        private val map = ConcurrentHashMap<String, FillState>()
        fun of(doc: OpenDoc): FillState = map.getOrPut(doc.id) { FillState(doc) }

        /** Whether the PDF has form fields someone can fill. */
        suspend fun hasForm(doc: OpenDoc): Boolean {
            val s = PdfSessions.of(doc)
            return try {
                if (s != null) s.usePdf { anyField(it) } ?: false
                else withContext(Dispatchers.IO) {
                    val d = Document.openDocument(doc.file.absolutePath)
                    try { (d as? PDFDocument)?.let { anyField(it) } ?: false } finally { d.destroy() }
                }
            } catch (t: Throwable) {
                Log.w("Fill", "form check failed", t); false
            }
        }

        private fun anyField(pdf: PDFDocument): Boolean {
            if (!pdf.hasAcroForm()) return false
            for (i in 0 until minOf(pdf.countPages(), 50)) {
                val p = pdf.loadPage(i) as PDFPage
                try { if (!p.widgets.isNullOrEmpty()) return true } finally { p.destroy() }
            }
            return false
        }

        /** The field's tooltip (/TU, inherited), else its name made readable ("companyName[0]" → "Company name"). */
        private fun labelOf(w: PDFWidget): String? {
            runCatching {
                var o = w.getObject()
                repeat(8) {
                    val tu = o.get("TU")
                    if (tu.isString && tu.asString().isNotBlank()) return tu.asString().trim()
                    o = o.get("Parent")
                    if (o.isNull) return@runCatching
                }
            }
            return readable(runCatching { w.name }.getOrNull().orEmpty())
        }

        internal fun readable(raw: String): String? {
            var s = raw.substringAfterLast('.').replace(Regex("\\[\\d+]"), "")
            s = s.replace('_', ' ').replace('-', ' ').replace(Regex("([a-z])([A-Z])"), "$1 $2").trim().replace(Regex("\\s+"), " ")
            if (s.isEmpty()) return null
            // Names a form tool made up say nothing to the person.
            if (Regex("(?i)^(text|field|text ?field|check ?box|untitled|fill|combo ?box|list ?box|dropdown)\\s*\\d*$").matches(s)) return null
            val words = s.split(' ')
            return words.mapIndexed { i, w ->
                when {
                    w.length > 1 && w.all { it.isUpperCase() || it.isDigit() } -> w
                    i == 0 -> w.lowercase().replaceFirstChar { it.uppercase() }
                    else -> w.lowercase()
                }
            }.joinToString(" ")
        }

        internal fun readFields(pdf: PDFDocument, page: Int): List<Field> {
            val p = pdf.loadPage(page) as PDFPage
            try {
                return p.widgets.orEmpty().mapIndexed { i, w ->
                    val r = w.bounds
                    Field(
                        page = page, index = i,
                        name = runCatching { w.name }.getOrNull().orEmpty(),
                        label = labelOf(w),
                        type = w.fieldType,
                        rect = floatArrayOf(r.x0, r.y0, r.x1, r.y1),
                        value = runCatching { w.value }.getOrNull().orEmpty(),
                        options = if (w.isChoice) w.options?.toList().orEmpty() else emptyList(),
                        readOnly = w.isReadOnly,
                        multiline = w.isText && w.isMultiline,
                    )
                }.filter { it.type != PDFWidget.TYPE_BUTTON || it.isToggle }
            } finally {
                p.destroy()
            }
        }
    }
}
