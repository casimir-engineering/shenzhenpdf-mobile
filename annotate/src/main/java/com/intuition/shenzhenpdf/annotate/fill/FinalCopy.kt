package com.intuition.shenzhenpdf.annotate.fill

import android.content.Intent
import android.util.Log
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.TaskAlt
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
 * the same everywhere and can no longer be changed, named "<name> (signed).pdf", offered in the share sheet.
 */
object SaveFinalCopy : DocAction {
    override val id = "annotate.finalCopy"
    override val title = "Save final copy"
    override val icon = Icons.Outlined.TaskAlt
    override val order = Order.MIDDLE

    override fun isAvailable(doc: OpenDoc) = doc.ref.kind == DocKind.PDF

    override fun run(context: ActionContext, doc: OpenDoc) {
        context.launch {
            val out = try { make(doc) } catch (t: Throwable) {
                Log.e("FinalCopy", "final copy failed", t); null
            }
            withContext(Dispatchers.Main) {
                if (out == null) {
                    context.navigator.showMessage("Couldn't make the final copy.")
                    return@withContext
                }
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
        }
    }

    private suspend fun make(doc: OpenDoc): File = withContext(Dispatchers.IO) {
        // Everything drawn or typed so far is in the file first.
        DocAnnotations.of(doc).flush()
        val base = doc.ref.name.substringBeforeLast('.').ifBlank { "Document" }
        val dir = File(AppGraph.context.cacheDir, "final").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val tmp = File(dir, "in.pdf")
        val out = File(dir, "$base (signed).pdf")
        val session = PdfSessions.of(doc)
        if (session != null) session.use { doc.file.copyTo(tmp, overwrite = true) } else doc.file.copyTo(tmp, overwrite = true)
        val d = Document.openDocument(tmp.absolutePath)
        try {
            val pdf = d as? PDFDocument ?: error("not a PDF")
            pdf.bake(true, true)
            pdf.save(out.absolutePath, "garbage=compact,compress")
        } finally {
            d.destroy()
            tmp.delete()
        }
        out
    }
}
