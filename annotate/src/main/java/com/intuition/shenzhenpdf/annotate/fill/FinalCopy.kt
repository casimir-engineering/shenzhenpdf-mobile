package com.intuition.shenzhenpdf.annotate.fill

import android.content.Intent
import android.util.Log
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.core.content.FileProvider
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.PDFDocument
import com.intuition.shenzhenpdf.annotate.DocAnnotations
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.feature.ActionContext
import com.intuition.shenzhenpdf.core.feature.DocAction
import com.intuition.shenzhenpdf.core.feature.Order
import com.intuition.shenzhenpdf.pdf.PdfSessions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * "Save final copy": a copy of the PDF with its annotations and form fields made part of the pages, so they look
 * the same everywhere and can no longer be changed, named "<name> (signed).pdf". It goes beside the original when
 * that folder can be written (the person finds it there), else into the app's own storage, and is offered to share.
 */
object SaveFinalCopy : DocAction {
    override val id = "annotate.finalCopy"
    override val title = "Save final copy"
    override val icon = Icons.Rounded.TaskAlt
    override val order = Order.MIDDLE

    override fun isAvailable(doc: OpenDoc) = doc.ref.kind == DocKind.PDF

    override fun run(context: ActionContext, doc: OpenDoc) {
        context.launch {
            val out = try { make(doc) } catch (t: Throwable) {
                Log.e("FinalCopy", "final copy failed", t); null
            }
            withContext(Dispatchers.Main) {
                if (out == null) {
                    context.navigator.showMessage("Couldn't save the final copy.")
                    return@withContext
                }
                val (file, beside) = out
                val share = { share(context, file) }
                if (beside) context.navigator.showMessage("Saved ${file.name}", "Share", share)
                else context.navigator.showMessage("Share the final copy to keep it", "Share", share)
            }
        }
    }

    private fun share(context: ActionContext, out: File) {
        val uri = FileProvider.getUriForFile(context.activity, context.activity.packageName + ".files", out)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, out.name)
        if (context.activity !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.activity.startActivity(chooser)
    }

    /** Writes the final copy; returns it and whether it sits beside the original. */
    private suspend fun make(doc: OpenDoc): Pair<File, Boolean> = withContext(Dispatchers.IO) {
        // Everything drawn or typed so far is in the file first.
        DocAnnotations.of(doc).flush()
        val base = doc.ref.name.substringBeforeLast('.').ifBlank { "Document" }
        val work = File(AppGraph.context.cacheDir, "final").apply { mkdirs() }
        work.listFiles()?.forEach { it.delete() }
        val originalDir = doc.ref.path?.let { File(it).parentFile }
        val dir = runCatching { AppGraph.docFiles.besideDir(doc.ref) }.getOrNull() ?: work
        val beside = originalDir != null && dir.absolutePath == originalDir.absolutePath
        val tmp = File(work, "in.pdf")
        val out = File(if (beside) dir else work, "$base (signed).pdf")
        val session = PdfSessions.of(doc)
        if (session != null) session.use { doc.file.copyTo(tmp, overwrite = true) } else doc.file.copyTo(tmp, overwrite = true)
        val d = Document.openDocument(tmp.absolutePath)
        try {
            val pdf = d as? PDFDocument ?: error("not a PDF")
            pdf.bake(true, true)
            val part = File(out.parentFile, ".${out.name}.part")
            pdf.save(part.absolutePath, "garbage=compact,compress")
            if (!part.renameTo(out)) { part.copyTo(out, overwrite = true); part.delete() }
        } finally {
            d.destroy()
            tmp.delete()
        }
        out to beside
    }
}
