package com.intuition.shenzhenpdf.pdf

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.PDFDocument
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/*
 * :pdf's public API, used by :annotate, :review and :agents. Keep these signatures; add to them freely.
 */

/**
 * One open PDF (or image, which MuPDF opens as a one-page document). MuPDF objects are not thread-safe: every call
 * on [Document] and the objects it hands out goes through [use], which runs on this document's own thread.
 */
class PdfSession internal constructor(val doc: OpenDoc) {
    @OptIn(ExperimentalCoroutinesApi::class)
    private val thread: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)

    @Volatile
    private var document: Document? = null

    /** Page count once open, else 0. */
    val pageCount = MutableStateFlow(0)

    /** Pages whose pictures must be redrawn (annotations changed); -1 means every page. The viewer listens. */
    private val _invalidated = MutableSharedFlow<Int>(extraBufferCapacity = 64)
    val invalidated: SharedFlow<Int> = _invalidated

    /** Runs [block] on this document's thread with the open document (opening it on first use). */
    suspend fun <T> use(block: (Document) -> T): T = withContext(thread) {
        val d = document ?: Document.openDocument(doc.file.absolutePath).also {
            document = it
            pageCount.value = it.countPages()
        }
        block(d)
    }

    /** [use] for PDF-only work (annotations, forms); null for images and other formats. */
    suspend fun <T> usePdf(block: (PDFDocument) -> T): T? = use { d -> (d as? PDFDocument)?.let(block) }

    /** Page size in points (1/72 inch), 0-based [page]. */
    suspend fun pageSize(page: Int): Pair<Float, Float> = use { d ->
        val p = d.loadPage(page)
        try { p.bounds.let { (it.x1 - it.x0) to (it.y1 - it.y0) } } finally { p.destroy() }
    }

    /** Asks the viewer to redraw [page] (or every page) after its annotations changed. */
    fun invalidate(page: Int = -1) { _invalidated.tryEmit(page) }

    /**
     * Saves the document to [OpenDoc.file] (incrementally when possible), marks it dirty and asks the app to write
     * it back to the original. Call after changing annotations or form fields.
     */
    suspend fun save() {
        usePdf { pdf ->
            val path = doc.file.absolutePath
            val opts = if (pdf.canBeSavedIncrementally()) "incremental" else "garbage=compact"
            pdf.save(path, opts)
        }
        doc.dirty.value = true
        com.intuition.shenzhenpdf.core.AppGraph.docFiles.commit(doc)
    }

    /** Re-reads the file from disk (another program or a version change rewrote it). */
    suspend fun reload() {
        withContext(thread) {
            document?.destroy()
            document = null
        }
        use { }
        invalidate()
    }

    internal suspend fun close() = withContext(thread) {
        document?.destroy()
        document = null
    }
}

/** The sessions of open PDF tabs. */
object PdfSessions {
    private val map = ConcurrentHashMap<String, PdfSession>()

    /** The session of [doc] if it is an open PDF/image tab, else null. */
    fun of(doc: OpenDoc): PdfSession? = map[doc.id]

    /** Used by the PDF viewer when it is created. */
    fun open(doc: OpenDoc): PdfSession = map.getOrPut(doc.id) { PdfSession(doc) }

    /** Used by the PDF viewer when its tab closes. */
    suspend fun close(doc: OpenDoc) {
        map.remove(doc.id)?.close()
    }
}

/**
 * Something drawn over each visible PDF page, sized exactly to the page on screen (`:annotate` draws ink there,
 * `:review` its comment pins). Overlays are stacked by [order], above the page picture and below the selection.
 *
 * Touch: an overlay that handles a pointer consumes its changes; the viewer's scroll, zoom and selection gestures
 * ignore consumed changes. So Annotate can take the stylus while a finger still scrolls.
 */
class PageOverlay(
    val id: String,
    val order: Int,
    val content: @Composable PageOverlayScope.() -> Unit,
)

interface PageOverlayScope {
    val doc: OpenDoc
    val session: PdfSession
    /** 0-based. */
    val pageIndex: Int
    /** Page size in points. */
    val pageWidth: Float
    val pageHeight: Float
    /** Screen pixels per point at the current zoom. */
    val scale: Float

    /** Page point (origin top-left, as MuPDF) to a position inside the overlay, in pixels. */
    fun pageToView(x: Float, y: Float): Offset = Offset(x * scale, y * scale)
    fun viewToPage(o: Offset): Offset = Offset(o.x / scale, o.y / scale)
}

object PdfOverlays {
    private val _all = MutableStateFlow<List<PageOverlay>>(emptyList())
    val all: StateFlow<List<PageOverlay>> = _all

    fun register(overlay: PageOverlay) {
        _all.value = (_all.value.filter { it.id != overlay.id } + overlay).sortedBy { it.order }
    }
}
