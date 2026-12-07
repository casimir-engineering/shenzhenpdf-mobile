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

    /** The password that unlocked the document, kept so [reload] can unlock it again. */
    @Volatile
    private var password: String? = null

    /** True while the document waits for its password ([unlock]); pages cannot be read until then. */
    @Volatile
    var needsPassword: Boolean = false
        private set

    /** Runs [block] on this document's thread with the open document (opening it on first use). */
    suspend fun <T> use(block: (Document) -> T): T = withContext(thread) { block(openOnThread()) }

    /** Tries [pw] on a password-protected document; true when it opens (or needed none). */
    suspend fun unlock(pw: String): Boolean = withContext(thread) {
        val d = openOnThread()
        if (!needsPassword) return@withContext true
        if (!d.authenticatePassword(pw)) return@withContext false
        password = pw
        needsPassword = false
        pageCount.value = d.countPages()
        true
    }

    /**
     * Bumped each time the document is (re)opened (after [save] or [reload]). Objects made from an earlier opening
     * (pages, display lists, structured text) must be dropped; read it inside [use].
     */
    @Volatile
    var openGeneration: Int = 0
        private set

    private fun openOnThread(): Document {
        document?.let { return it }
        val d = openFile()
        document = d
        openGeneration++
        needsPassword = d.needsPassword() && !(password?.let { d.authenticatePassword(it) } ?: false)
        if (!needsPassword) pageCount.value = d.countPages()
        return d
    }

    /** Opens [OpenDoc.file]: by name first, then by content (working copies without an extension, HEIC photos). */
    private fun openFile(): Document {
        val f = doc.file
        val first = runCatching { return Document.openDocument(f.absolutePath) }.exceptionOrNull()
        if (doc.ref.kind == com.intuition.shenzhenpdf.core.doc.DocKind.IMAGE) {
            // Formats MuPDF cannot read (HEIC...): decode with Android and hand MuPDF a JPEG.
            val bmp = runCatching {
                android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(f)) { dec, _, _ ->
                    dec.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }.getOrNull()
            if (bmp != null) {
                val out = java.io.ByteArrayOutputStream()
                bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, out)
                bmp.recycle()
                return Document.openDocument(out.toByteArray(), "image/jpeg")
            }
        }
        val magic = doc.ref.mime ?: if (doc.ref.kind == com.intuition.shenzhenpdf.core.doc.DocKind.PDF) "application/pdf" else null
        if (magic != null) runCatching { return Document.openDocument(f.readBytes(), magic) }
        throw first ?: IllegalStateException("cannot open ${f.name}")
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
            // compress: new streams (stamp images, ink appearances) are written deflated, not raw.
            if (pdf.canBeSavedIncrementally()) pdf.save(path, "incremental,compress")
            else {
                // Never rewrite the file MuPDF is reading from: write beside it, then replace it.
                val tmp = java.io.File("$path.saving")
                pdf.save(tmp.absolutePath, "garbage=compact,compress")
                if (!tmp.renameTo(doc.file)) { tmp.copyTo(doc.file, overwrite = true); tmp.delete() }
            }
        }
        // MuPDF saves an open document incrementally only once correctly: a second incremental save overwrites the
        // first one's objects. Reopen from the saved file (on next use) so every save appends after the last.
        withContext(thread) {
            document?.destroy()
            document = null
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
