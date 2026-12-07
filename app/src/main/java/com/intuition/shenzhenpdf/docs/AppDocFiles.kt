package com.intuition.shenzhenpdf.docs

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment
import android.os.Process
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import com.intuition.shenzhenpdf.core.doc.DocFiles
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.doc.DocRef
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Where documents live and how the viewers get at them.
 *
 * - A `file:` URI, or a `content:` URI whose real path we can reach (All files access), opens in place.
 * - Any other `content:` URI is copied to `files/work/<hash>/<name>` (the working copy); [commit] writes it back
 *   with `openOutputStream(uri, "wt")` when the URI allows writing.
 * - Files that sit "beside" a document (comments, versions) go in its folder when writable, else
 *   `files/beside/<hash>/`.
 */
class AppDocFiles(private val context: Context) : DocFiles {
    private val workRoot = File(context.filesDir, "work")
    private val besideRoot = File(context.filesDir, "beside")

    override suspend fun resolve(uri: Uri): DocRef = withContext(Dispatchers.IO) {
        when (uri.scheme) {
            "file" -> {
                val f = File(uri.path ?: "")
                DocRef(Uri.fromFile(f), f.name, DocKind.of(f.name), path = f.absolutePath)
            }
            else -> {
                val cr = context.contentResolver
                var name: String? = null
                runCatching {
                    cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) name = c.getString(0)
                    }
                }
                val mime = runCatching { cr.getType(uri) }.getOrNull()
                val display = name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Document"
                val path = realPath(uri)
                DocRef(uri, path?.let { File(it).name } ?: display, DocKind.of(display, mime), path = path, mime = mime)
            }
        }
    }

    /** The file system path behind a content URI, when the app can read it there (All files access). */
    private fun realPath(uri: Uri): String? {
        if (!hasAllFilesAccess()) return null
        val candidates = mutableListOf<String>()
        runCatching {
            if (DocumentsContract.isDocumentUri(context, uri)) {
                val id = DocumentsContract.getDocumentId(uri)
                when (uri.authority) {
                    "com.android.externalstorage.documents" -> {
                        val (vol, rel) = id.split(':', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
                        if (vol.equals("primary", true)) candidates += "${Environment.getExternalStorageDirectory()}/$rel"
                        else candidates += "/storage/$vol/$rel"
                    }
                    "com.android.providers.downloads.documents" ->
                        if (id.startsWith("raw:")) candidates += id.removePrefix("raw:")
                }
            }
        }
        runCatching {
            context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.let { candidates += it }
            }
        }
        // Some file managers hand out content://<authority>/<root>/storage/emulated/0/... URIs.
        uri.path?.let { p -> Regex("/storage/.+").find(p)?.value?.let { candidates += it } }
        return candidates.firstOrNull { File(it).let { f -> f.isFile && f.canRead() } }
    }

    fun hasAllFilesAccess(): Boolean = Environment.isExternalStorageManager()

    fun workingCopyOf(ref: DocRef): File = File(File(workRoot, hash(ref.uri.toString())), safeName(ref.name))

    override suspend fun localFile(ref: DocRef): File = withContext(Dispatchers.IO) {
        ref.path?.let { p -> File(p).takeIf { it.canRead() }?.let { return@withContext it } }
        val copy = workingCopyOf(ref)
        copy.parentFile?.mkdirs()
        try {
            val tmp = File(copy.parentFile, copy.name + ".part")
            context.contentResolver.openInputStream(ref.uri)!!.use { input ->
                tmp.outputStream().use { input.copyTo(it) }
            }
            if (!tmp.renameTo(copy)) { tmp.copyTo(copy, overwrite = true); tmp.delete() }
        } catch (t: Throwable) {
            // The source is gone or no longer readable (e.g. after a restart): keep using the last copy.
            if (!copy.isFile) throw t
            Log.w("DocFiles", "reading ${ref.uri} failed, using the working copy", t)
        }
        copy
    }

    override suspend fun canWrite(ref: DocRef): Boolean = withContext(Dispatchers.IO) {
        ref.path?.let { return@withContext File(it).canWrite() }
        if (ref.uri.scheme != "content") return@withContext false
        val granted = context.checkUriPermission(
            ref.uri, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        ) == PackageManager.PERMISSION_GRANTED
        val persisted = context.contentResolver.persistedUriPermissions.any { it.uri == ref.uri && it.isWritePermission }
        if (!granted && !persisted) return@withContext false
        // A document provider says whether its document can be written.
        if (DocumentsContract.isDocumentUri(context, ref.uri)) {
            runCatching {
                context.contentResolver.query(ref.uri, arrayOf(DocumentsContract.Document.COLUMN_FLAGS), null, null, null)?.use { c ->
                    if (c.moveToFirst()) return@withContext (c.getInt(0) and DocumentsContract.Document.FLAG_SUPPORTS_WRITE) != 0
                }
            }
        }
        true
    }

    override suspend fun commit(doc: OpenDoc): Boolean = withContext(Dispatchers.IO) {
        val ref = doc.ref
        if (ref.path != null && File(ref.path!!).absolutePath == doc.file.absolutePath) {
            doc.dirty.value = false
            return@withContext true
        }
        if (!canWrite(ref)) return@withContext false
        try {
            context.contentResolver.openOutputStream(ref.uri, "wt")!!.use { out ->
                doc.file.inputStream().use { it.copyTo(out) }
            }
            doc.dirty.value = false
            true
        } catch (t: Throwable) {
            Log.w("DocFiles", "writing back ${ref.uri} failed", t)
            false
        }
    }

    override suspend fun besideDir(ref: DocRef): File = withContext(Dispatchers.IO) {
        ref.path?.let { p -> File(p).parentFile?.takeIf { it.canWrite() }?.let { return@withContext it } }
        File(besideRoot, hash(ref.key)).also { it.mkdirs() }
    }

    companion object {
        fun hash(s: String): String =
            MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).take(8).joinToString("") { "%02x".format(it) }

        fun safeName(name: String): String = name.replace('/', '_').ifBlank { "document" }
    }
}
