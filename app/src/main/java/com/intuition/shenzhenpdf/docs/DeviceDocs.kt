package com.intuition.shenzhenpdf.docs

import android.content.Context
import android.provider.MediaStore
import android.util.Log
import com.intuition.shenzhenpdf.core.doc.DocKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File

/** A PDF or Markdown file found on the device. */
data class DeviceDoc(
    val path: String,
    val name: String,
    val kind: DocKind,
    /** Folder relative to the storage root, e.g. "Download/WeiXin/". */
    val folder: String,
    val size: Long,
    /** Milliseconds. */
    val modified: Long,
) {
    val inDownloads: Boolean get() = folder.startsWith("Download", ignoreCase = true)
    val fromWeChat: Boolean get() = folder.contains("weixin", true) || folder.contains("wechat", true) || folder.contains("tencent", true)
}

/**
 * Every PDF and Markdown file MediaStore knows about (fast: one query). Needs All files access on Android 11+:
 * without it MediaStore only lists the app's own documents.
 */
class DeviceDocs(private val context: Context) {
    private val _all = MutableStateFlow<List<DeviceDoc>?>(null)
    /** Null until first loaded. Downloads and WeChat first, then newest first. */
    val all: StateFlow<List<DeviceDoc>?> = _all

    suspend fun refresh() = withContext(Dispatchers.IO) {
        val out = ArrayList<DeviceDoc>()
        val uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val proj = arrayOf(
            MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.MediaColumns.MIME_TYPE,
        )
        val sel = "${MediaStore.MediaColumns.MIME_TYPE} = ? OR ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? OR " +
            "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? OR ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("application/pdf", "%.pdf", "%.md", "%.markdown")
        try {
            context.contentResolver.query(uri, proj, sel, args, "${MediaStore.MediaColumns.DATE_MODIFIED} DESC")?.use { c ->
                while (c.moveToNext()) {
                    val path = c.getString(0) ?: continue
                    val name = c.getString(1) ?: File(path).name
                    val kind = DocKind.of(name, c.getString(5))
                    if (kind != DocKind.PDF && kind != DocKind.MARKDOWN) continue
                    out += DeviceDoc(path, name, kind, c.getString(2) ?: "", c.getLong(3), c.getLong(4) * 1000)
                }
            }
        } catch (t: Throwable) {
            Log.w("DeviceDocs", "MediaStore query failed", t)
        }
        // MediaStore doesn't always list documents other apps wrote (seen on Android 15 even with All files
        // access): walk the storage too, and merge.
        val known = out.mapTo(HashSet()) { it.path }
        if (android.os.Environment.isExternalStorageManager()) walk(android.os.Environment.getExternalStorageDirectory(), known, out)
        // Comments files sit beside their document; they are opened from it, not listed.
        out.removeAll { it.name.endsWith(" - comments.md") }
        _all.value = out.sortedWith(compareByDescending<DeviceDoc> { it.inDownloads || it.fromWeChat }.thenByDescending { it.modified })
    }

    private fun walk(root: File, known: Set<String>, out: MutableList<DeviceDoc>) {
        val rootPath = root.absolutePath
        val stack = ArrayDeque<Pair<File, Int>>()
        stack.add(root to 0)
        var seen = 0
        while (stack.isNotEmpty() && seen < 50_000) {
            val (dir, depth) = stack.removeLast()
            val list = dir.listFiles() ?: continue
            for (f in list) {
                seen++
                val n = f.name
                if (n.startsWith(".")) continue
                if (f.isDirectory) {
                    val rel = f.absolutePath.removePrefix(rootPath).trimStart('/')
                    // App-private folders, except WeChat's downloads.
                    if (rel == "Android/data" || rel == "Android/obb") {
                        val wx = File(f, "com.tencent.mm/MicroMsg/Download")
                        if (rel == "Android/data" && wx.isDirectory) stack.add(wx to depth + 1)
                        continue
                    }
                    if (depth < 8) stack.add(f to depth + 1)
                    continue
                }
                val kind = DocKind.of(n)
                if (kind != DocKind.PDF && kind != DocKind.MARKDOWN) continue
                if (f.absolutePath in known) continue
                val folder = f.parentFile!!.absolutePath.removePrefix(rootPath).trimStart('/').let { if (it.isEmpty()) "" else "$it/" }
                out += DeviceDoc(f.absolutePath, n, kind, folder, f.length(), f.lastModified())
            }
        }
    }
}
