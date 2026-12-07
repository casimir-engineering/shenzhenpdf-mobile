package com.intuition.shenzhenpdf.review

import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.PDFDocument
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.doc.DocRef
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.review.DocVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId

/*
 * Versions as the desktop keeps them (apps/pdf/portable/mac/SPDFMacDocumentVersions.mm): the document's own file is
 * always the newest; each earlier version is a frozen copy beside it, "Report v1.md", "Report v2.md", with its own
 * "Report v1 - comments.md" for Markdown (a PDF's comments are inside it).
 */
object Versions {
    private val VERSION_STEM = Regex("^(.+) v([1-9][0-9]{0,5})$")

    private fun split(stem: String): Pair<String, Int>? =
        VERSION_STEM.matchEntire(stem)?.let { it.groupValues[1] to it.groupValues[2].toInt() }

    private fun iso(millis: Long) =
        MdCommentsFormat.exact(OffsetDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()))

    /** The folder the family lives in and the current file's name. */
    private suspend fun family(ref: DocRef): Pair<File, String> {
        val dir = AppGraph.docFiles.besideDir(ref)
        val name = ref.name
        val stem = MdCommentsFormat.stem(name)
        val ext = MdCommentsFormat.extension(name)
        val base = split(stem)?.first
        if (base != null) {
            val currentName = if (ext.isEmpty()) base else "$base.$ext"
            if (File(dir, currentName).exists()) return dir to currentName
        }
        return dir to name
    }

    /** The current file's bytes: the open document's own file when the document is the current one. */
    private fun currentFile(dir: File, currentName: String, ref: DocRef, own: File?): File {
        val beside = File(dir, currentName)
        return if (currentName == ref.name && own != null) own else beside
    }

    private fun frozen(dir: File, currentName: String): Map<Int, File> {
        val stem = MdCommentsFormat.stem(currentName)
        val ext = MdCommentsFormat.extension(currentName)
        val out = HashMap<Int, File>()
        for (f in dir.listFiles() ?: emptyArray()) {
            if (!MdCommentsFormat.extension(f.name).equals(ext, ignoreCase = true)) continue
            val (base, n) = split(MdCommentsFormat.stem(f.name)) ?: continue
            if (!base.equals(stem, ignoreCase = true)) continue
            out[n] = f
        }
        return out
    }

    private fun version(n: Int, file: File, current: Boolean, kind: DocKind) = DocVersion(
        number = n, name = "v$n", path = file.absolutePath,
        commentsPath = if (kind.usesSidecar()) File(file.parentFile, MdCommentsFormat.commentsFileName(file.name))
            .takeIf { it.exists() }?.absolutePath else null,
        date = iso(file.lastModified()), current = current,
    )

    suspend fun list(ref: DocRef, own: File? = null): List<DocVersion> = withContext(Dispatchers.IO) {
        val (dir, currentName) = family(ref)
        val frozen = frozen(dir, currentName)
        val out = frozen.keys.sorted().map { version(it, frozen[it]!!, false, ref.kind) }.toMutableList()
        val cur = currentFile(dir, currentName, ref, own ?: ref.path?.let(::File))
        if (cur.exists()) out += version((frozen.keys.maxOrNull() ?: 0) + 1, cur, true, ref.kind)
        out
    }

    /** "<name> vN" with the extension. */
    private fun versionName(currentName: String, n: Int): String {
        val stem = MdCommentsFormat.stem(currentName)
        val ext = MdCommentsFormat.extension(currentName)
        return if (ext.isEmpty()) "$stem v$n" else "$stem v$n.$ext"
    }

    /** The comments file text with its first line naming [documentName]. */
    private fun commentsTextNaming(text: String, documentName: String): String {
        val nl = text.indexOf('\n')
        val first = if (nl < 0) text else text.substring(0, nl + 1)
        if (!first.startsWith("# Comments on ")) return text
        return MdCommentsFormat.header(documentName) + "\n" + (if (nl < 0) "" else text.substring(nl + 1))
    }

    suspend fun create(doc: OpenDoc, carry: String): DocVersion {
        val ref = doc.ref
        require(ref.kind == DocKind.PDF || ref.kind.usesSidecar()) { "Only PDFs and text documents can have versions." }
        val (dir, currentName) = family(ref)
        val isOwn = currentName == ref.name
        val source = currentFile(dir, currentName, ref, doc.file)
        require(source.exists()) { "$currentName is no longer there." }
        val frozenVersion = withContext(Dispatchers.IO) {
            var n = (frozen(dir, currentName).keys.maxOrNull() ?: 0) + 1
            while (File(dir, versionName(currentName, n)).exists()) n++
            val dest = File(dir, versionName(currentName, n))
            source.copyTo(dest)
            dest.setLastModified(source.lastModified())
            if (ref.kind.usesSidecar()) {
                val comments = File(dir, MdCommentsFormat.commentsFileName(currentName))
                val text = if (comments.exists()) comments.readText() else ""
                if (text.isNotEmpty()) {
                    File(dir, MdCommentsFormat.commentsFileName(dest.name)).writeText(commentsTextNaming(text, dest.name))
                    writeCarried(comments, currentName, text, carry)
                }
            }
            version(n, dest, false, ref.kind)
        }
        if (ref.kind == DocKind.PDF && carry != "all") {
            if (isOwn) {
                Review.stripPdf(doc) { carry == "open" && !it.resolved }
            } else withContext(Dispatchers.IO) {
                stripPdfFile(source) { carry == "open" && !it.resolved }
            }
        }
        doc.changed()
        return frozenVersion
    }

    /** What [carry] keeps of the comments made on the version just frozen; the file goes when nothing is kept. */
    private fun writeCarried(file: File, currentName: String, text: String, carry: String) {
        val kept = if (carry == "none") emptyList() else
            MdCommentsFormat.read(text).filter { carry == "all" || !it.resolved }
        if (kept.isEmpty()) { file.delete(); return }
        if (carry == "all") return
        file.writeText(MdCommentsFormat.fileText(currentName, kept))
    }

    private fun stripPdfFile(file: File, keep: (PdfItem) -> Boolean) {
        val d = Document.openDocument(file.absolutePath) as? PDFDocument ?: return
        try {
            val doomed = PdfComments.load(d).filter { it.inReplyTo < 0 && !keep(it) }
            if (doomed.isEmpty()) return
            for (item in doomed.reversed()) PdfComments.delete(d, item)
            d.save(file.absolutePath, if (d.canBeSavedIncrementally()) "incremental" else "garbage=compact")
        } finally { d.destroy() }
    }

    /** How many comments a version has, and how many are open. */
    suspend fun commentCount(v: DocVersion, kind: DocKind): Pair<Int, Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (kind == DocKind.PDF) {
                val d = Document.openDocument(v.path) as? PDFDocument ?: return@runCatching 0 to 0
                try {
                    val tops = PdfComments.load(d).filter { it.inReplyTo < 0 }
                    tops.size to tops.count { !it.resolved }
                } finally { d.destroy() }
            } else {
                val f = File(File(v.path).parentFile, MdCommentsFormat.commentsFileName(File(v.path).name))
                if (!f.exists()) 0 to 0 else MdCommentsFormat.parse(f.readText()).let { c -> c.size to c.count { !it.resolved } }
            }
        }.getOrDefault(0 to 0)
    }
}
