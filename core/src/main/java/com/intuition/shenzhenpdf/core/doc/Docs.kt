package com.intuition.shenzhenpdf.core.doc

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** What kind of document a file is, which decides the viewer that opens it. */
enum class DocKind {
    PDF, MARKDOWN, TEXT, IMAGE, OTHER;

    companion object {
        private val text = setOf(
            "txt", "log", "csv", "tsv", "json", "xml", "yaml", "yml", "toml", "ini", "kt", "kts", "java", "c", "h",
            "cpp", "hpp", "rs", "go", "py", "js", "ts", "tsx", "jsx", "sh", "zsh", "swift", "m", "mm", "html", "css",
            "sql", "gradle", "properties", "tex",
        )
        private val image = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif")

        fun of(name: String, mime: String? = null): DocKind {
            val ext = name.substringAfterLast('.', "").lowercase()
            return when {
                ext == "pdf" || mime == "application/pdf" -> PDF
                ext in setOf("md", "markdown", "mdown", "mkd") || mime == "text/markdown" -> MARKDOWN
                ext in image || mime?.startsWith("image/") == true -> IMAGE
                ext in text || mime?.startsWith("text/") == true -> TEXT
                else -> OTHER
            }
        }
    }
}

/**
 * A document as the person knows it: where it came from and what it is called. [uri] is a `file:` or `content:`
 * URI; [path] is its real file path when the app can reach it (All files access, or a `file:` URI), else null.
 */
data class DocRef(
    val uri: Uri,
    val name: String,
    val kind: DocKind,
    val path: String? = null,
    val mime: String? = null,
) {
    /** Stable key for recents and per-document state: the real path when known, else the URI. */
    val key: String get() = path ?: uri.toString()
}

/**
 * A document open in a tab. [file] is a readable local file with the document's bytes: the original itself when
 * [DocRef.path] is set, otherwise a working copy the app keeps in its own storage (see [DocFiles]).
 * One `OpenDoc` per tab; the same document in two tabs shares the file but not the viewer state.
 */
class OpenDoc(
    /** Unique per tab, e.g. "t7". */
    val id: String,
    val ref: DocRef,
    val file: File,
) {
    /**
     * The tool mode the document is in: null (reading), or a [com.intuition.shenzhenpdf.core.feature.DocMode] id
     * such as "annotate" or "fill". The shell switches it; the mode's owner draws its toolbar and overlays.
     */
    val mode = MutableStateFlow<String?>(null)

    /** Bumped by whoever changes [file] on disk (annotations saved, version made) so viewers reload it. */
    val revision = MutableStateFlow(0)

    /** True while there are changes not yet written back to the original (see [DocFiles.commit]). */
    val dirty = MutableStateFlow(false)

    fun changed() { revision.value = revision.value + 1 }
}

/** A recently opened document, newest first in [Workspace.recents]. */
data class RecentDoc(
    val ref: DocRef,
    val openedAt: Long,
    /** Where the person was, as [com.intuition.shenzhenpdf.core.viewer.DocPosition.toResume]. */
    val resume: String? = null,
    /** A small picture of the first page, cached by the app; null until made. */
    val thumbnail: File? = null,
)

/**
 * How documents get from where they live to a file the viewers can read, and back. Implemented by `:app`;
 * reached through [com.intuition.shenzhenpdf.core.AppGraph.docFiles].
 */
interface DocFiles {
    /** Describes a URI (name, kind, real path when reachable). Runs I/O: call off the main thread. */
    suspend fun resolve(uri: Uri): DocRef

    /** A readable local file for [ref]: the original when its path is reachable, else a fresh working copy. */
    suspend fun localFile(ref: DocRef): File

    /** Whether changes can be written back to the original (a writable path, or a URI granted for writing). */
    suspend fun canWrite(ref: DocRef): Boolean

    /**
     * Writes [doc]'s working copy back to the original when they differ, then clears [OpenDoc.dirty].
     * Returns false when the original cannot be written (the caller then offers Save a copy).
     */
    suspend fun commit(doc: OpenDoc): Boolean

    /**
     * The folder where files that sit "beside" the document go (its comments file, its frozen versions): the
     * document's own folder when writable, else a folder in the app's storage kept for this document.
     */
    suspend fun besideDir(ref: DocRef): File
}
