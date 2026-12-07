package com.intuition.shenzhenpdf.docs

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.Log
import android.util.LruCache
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.android.AndroidDrawDevice
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.doc.DocRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/**
 * First-page pictures of recent documents (cached in `files/thumbs/`) and their text (for search everywhere),
 * read straight from the files with MuPDF, or from the open tab's viewer when there is one.
 */
object DocPreviews {
    private const val WIDTH = 360
    private val gate = Semaphore(2)
    private val texts = object : LruCache<String, String>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: String) = value.length
    }

    private fun files() = AppGraph.docFiles as AppDocFiles

    /** A readable local file for [ref] without copying anything: its path, or an existing working copy. */
    fun readable(ref: DocRef): File? =
        ref.path?.let(::File)?.takeIf { it.canRead() } ?: files().workingCopyOf(ref).takeIf { it.isFile }

    fun thumbFile(ref: DocRef) = File(File(AppGraph.context.filesDir, "thumbs"), AppDocFiles.hash(ref.key) + ".png")

    /** The cached first-page picture of [ref], made if missing or older than the document. */
    suspend fun thumbnail(ref: DocRef): File? = withContext(Dispatchers.IO) {
        val src = readable(ref)
        val out = thumbFile(ref)
        if (out.isFile && (src == null || out.lastModified() >= src.lastModified())) return@withContext out
        src ?: return@withContext null
        gate.withPermit {
            val bmp = try { render(ref, src) } catch (t: Throwable) { Log.w("DocPreviews", "thumbnail ${ref.name}", t); null }
                ?: return@withPermit null
            out.parentFile?.mkdirs()
            val tmp = File(out.parentFile, out.name + ".tmp")
            tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
            bmp.recycle()
            tmp.renameTo(out)
            out
        }
    }

    private suspend fun render(ref: DocRef, src: File): Bitmap? {
        // An open tab draws it best (annotations, Markdown as rendered).
        AppGraph.workspace.tabs.value.firstOrNull { it.ref.key == ref.key }?.let { doc ->
            AppGraph.workspace.viewer(doc)?.let { v -> runCatching { v.renderPage(0, WIDTH) }.getOrNull()?.let { return it } }
        }
        return when (ref.kind) {
            DocKind.PDF, DocKind.IMAGE -> {
                val d = Document.openDocument(src.absolutePath)
                try {
                    if (d.needsPassword() || d.countPages() == 0) return null
                    val p = d.loadPage(0)
                    try { AndroidDrawDevice.drawPageFitWidth(p, WIDTH) } finally { p.destroy() }
                } finally { d.destroy() }
            }
            DocKind.MARKDOWN, DocKind.TEXT -> textPicture(src.bufferedReader().use { r -> r.lineSequence().take(40).toList() }, ref.kind == DocKind.MARKDOWN)
            DocKind.OTHER -> null
        }
    }

    /** The first lines of a text file on a white page. */
    private fun textPicture(lines: List<String>, markdown: Boolean): Bitmap {
        val w = WIDTH
        val h = (WIDTH * 1.3f).toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(android.graphics.Color.WHITE)
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF333333.toInt(); textSize = 14f }
        val head = Paint(body).apply { color = 0xFF111111.toInt(); typeface = Typeface.DEFAULT_BOLD }
        var y = 28f
        for (raw in lines) {
            if (y > h - 12) break
            val isHead = markdown && raw.startsWith("#")
            val text = if (markdown) raw.trimStart('#', ' ') else raw
            val p = if (isHead) head.apply { textSize = if (raw.startsWith("# ")) 22f else 17f } else body
            if (text.isBlank()) { y += 10f; continue }
            // Wrap by width.
            var rest = text
            while (rest.isNotEmpty() && y <= h - 12) {
                val n = p.breakText(rest, true, (w - 40).toFloat(), null).coerceAtLeast(1)
                c.drawText(rest, 0, n, 20f, y, p)
                rest = rest.substring(n)
                y += p.textSize * 1.35f
            }
            if (isHead) y += 4f
        }
        return bmp
    }

    /** The whole text of [ref] (cached), or null when it can't be read. */
    suspend fun text(ref: DocRef): String? = withContext(Dispatchers.IO) {
        val src = readable(ref) ?: return@withContext null
        val key = ref.key + "@" + src.lastModified()
        texts.get(key)?.let { return@withContext it }
        // PDFs are read here (page breaks marked with \u000C, for page numbers); other kinds as their viewer shows them.
        val open = if (ref.kind == DocKind.PDF) null else AppGraph.workspace.tabs.value.firstOrNull { it.ref.key == ref.key }
        val t = (open?.let { AppGraph.workspace.viewer(it) }?.let { v -> runCatching { v.text(null) }.getOrNull() })
            ?: gate.withPermit { runCatching { readText(ref, src) }.getOrNull() }
            ?: return@withContext null
        texts.put(key, t)
        t
    }

    private fun readText(ref: DocRef, src: File): String? = when (ref.kind) {
        DocKind.PDF -> {
            val d = Document.openDocument(src.absolutePath)
            try {
                if (d.needsPassword()) null
                else buildString {
                    for (i in 0 until d.countPages()) {
                        val p = d.loadPage(i)
                        try {
                            val st = p.toStructuredText()
                            append(st.asText()); append('\u000C')
                            st.destroy()
                        } finally { p.destroy() }
                        if (length > 4_000_000) break
                    }
                }
            } finally { d.destroy() }
        }
        DocKind.MARKDOWN, DocKind.TEXT -> if (src.length() < 8_000_000) src.readText() else null
        else -> null
    }
}
