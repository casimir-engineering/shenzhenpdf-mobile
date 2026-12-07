package com.intuition.shenzhenpdf.friends

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.WebView
import androidx.core.content.FileProvider
import app.shenzhen.friends.embed.SZFriends
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.DocKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom

/**
 * `window.shenzhenFriends` for the panel's page (friends/panel/bridge-android.ts): each call arrives with a number
 * and is answered with `window.__szf.done(number, ok, json)`; events go out with `window.__szf.event(json)`. What
 * each method does is what tauri-plugin-szfriends' commands do on a phone (tauri/src/commands.rs).
 */
@SuppressLint("SetJavaScriptEnabled")
class PanelBridge(private val web: WebView, val label: String) {
    private val context: Context get() = web.context

    @JavascriptInterface
    fun call(id: Int, method: String, args: String) {
        val a = runCatching { JSONObject(args) }.getOrDefault(JSONObject())
        AppGraph.scope.launch(Dispatchers.IO) {
            val answer = runCatching { run(method, a) }
            val (ok, value) = answer.fold({ true to it }, { false to (it.message ?: "failed") })
            val json = when (value) {
                null -> "null"
                is JSONObject, is JSONArray -> value.toString()
                is String -> JSONObject.quote(value)
                else -> value.toString()
            }
            withContext(Dispatchers.Main) {
                web.evaluateJavascript("window.__szf&&window.__szf.done($id,$ok,${JSONObject.quote(json)})", null)
            }
        }
    }

    fun event(event: JSONObject) {
        web.evaluateJavascript("window.__szf&&window.__szf.event(${JSONObject.quote(event.toString())})", null)
    }

    private suspend fun run(method: String, a: JSONObject): Any? = when (method) {
        "join" -> FriendsHost.join(label) { event(it) }
        "status" -> FriendsHost.status()
        "send" -> {
            val routed = FriendsHost.request(label, a.optString("kind"), a.optJSONObject("fields") ?: JSONObject())
            JSONObject().put("reply", routed.reply).also { o -> routed.snapshot?.let { o.put("snapshot", it) } }
        }
        "setEnabled" -> FriendsHost.status()
        "image" -> image(a.optString("kind"), a.optString("path"), a.optInt("width", -1), a.optInt("height", -1))
        "animal" -> Animals.animal(a.opt("set"), a.opt("index"))
        "animals" -> Animals.list()
        "chooseFiles" -> phoneCopies("pickFiles")
        "sharedFiles" -> phoneCopies("sharedFiles") ?: JSONArray()
        "classify" -> classify(a.optJSONArray("paths") ?: JSONArray())
        "stage" -> stage(a.optString("name"), Base64.decode(a.optString("data"), Base64.DEFAULT))
        "token" -> ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        "openFile" -> openFile(a.optString("path"))
        "attachDocument" -> attachDocument(a.optString("key"))
        "showFile" -> showFile(a.optString("path"))
        "openSettings" -> command("openUrl", JSONObject().put("url", "szfriends-settings:" + a.optString("target"))) != null
        "openURL" -> {
            val url = a.optString("url")
            val scheme = Uri.parse(url).scheme
            if (scheme == "https" || scheme == "http" || scheme == "mailto") command("openUrl", JSONObject().put("url", url)) != null
            else false
        }
        else -> throw IllegalArgumentException("No command named $method")
    }

    /** One of the Kotlin half's commands (FriendsPlugin), answered on whichever thread it answers. */
    private suspend fun command(name: String, args: JSONObject): String? {
        val done = kotlinx.coroutines.CompletableDeferred<String?>()
        withContext(Dispatchers.Main) { SZFriends.command(name, args) { resolved, _ -> done.complete(resolved) } }
        return done.await()
    }

    /** Attach files or files other apps shared: the system's picker copies each into a new staged folder. */
    private suspend fun phoneCopies(name: String): JSONArray? {
        val folder = FriendsHost.newOutgoingFolder()
        val answer = command(name, JSONObject().put("folder", folder.absolutePath))
        val copied = answer?.let { runCatching { JSONArray(it) }.getOrNull() ?: runCatching { JSONObject(it).optJSONArray("files") }.getOrNull() }
        val files = JSONArray()
        if (copied != null) for (i in 0 until copied.length()) {
            val path = copied.optJSONObject(i)?.optString("path") ?: continue
            val f = File(path)
            if (f.parentFile?.parentFile?.canonicalPath != folder.canonicalPath || !f.isFile) continue
            files.put(JSONObject().put("path", f.absolutePath).put("display_name", f.name))
            if (files.length() >= 100) break
        }
        if (files.length() == 0) {
            folder.deleteRecursively()
            return null
        }
        return files
    }

    private fun classify(paths: JSONArray): JSONArray {
        val out = JSONArray()
        for (i in 0 until minOf(paths.length(), 100)) {
            val f = File(paths.optString(i))
            out.put(when {
                !f.isAbsolute || !f.exists() -> "missing"
                java.nio.file.Files.isSymbolicLink(f.toPath()) -> "other"
                f.isFile -> "file"
                f.isDirectory -> "folder"
                else -> "other"
            })
        }
        return out
    }

    private fun stage(name: String, bytes: ByteArray): String {
        require(name.isNotEmpty() && !name.startsWith(".") && name.length <= 200 && name.none { it == '/' || it == '\\' || it == '\u0000' }) { "This file name can't be used." }
        require(bytes.size <= 250_000_000) { "Files over 250 MB can't be sent." }
        val file = File(FriendsHost.newOutgoingFolder(), name)
        file.writeBytes(bytes)
        return file.absolutePath
    }

    /** A preview or a friend's photo from Friends' own folder, as plugin's `image` (files.rs read_helper_image). */
    private fun image(kind: String, path: String, width: Int, height: Int): JSONObject? {
        val folder = when (kind) { "thumbnail" -> "thumbnails"; "picture" -> "pictures"; else -> return null }
        val f = File(path)
        if (!f.isAbsolute || f.parentFile?.name != folder || !f.canonicalPath.startsWith(FriendsHost.home.canonicalPath)) return null
        if (!f.isFile || f.length() > 256 * 1024) return null
        val bytes = f.readBytes()
        val size = Images.size(bytes) ?: return null
        if (kind == "thumbnail" && (size.type != "image/png" || size.width != width || size.height != height)) return null
        val largest = if (kind == "thumbnail") 192 else 1024
        if (size.width !in 1..largest || size.height !in 1..largest) return null
        return JSONObject().put("type", size.type).put("width", size.width).put("height", size.height)
            .put("data", Base64.encodeToString(bytes, Base64.NO_WRAP))
    }

    /** A document `#` offered (an open tab or a recent document), staged as a private copy for sending. */
    private suspend fun attachDocument(key: String): JSONObject {
        val ws = AppGraph.workspace
        val tab = ws.tabs.value.firstOrNull { it.ref.key == key }
        val file = if (tab != null) Friends.stage(tab) else {
            val recent = ws.recents.value.firstOrNull { it.ref.key == key }
                ?: throw IllegalStateException("That document is no longer in your recent documents.")
            runCatching { Friends.stage(recent.ref) }.getOrElse {
                throw IllegalStateException("${recent.ref.name} was moved or deleted after you opened it, so it can't be attached.")
            }
        }
        return JSONObject().put("path", file.absolutePath).put("display_name", file.name)
    }

    /**
     * Open on a received file: a PDF, Markdown, text or image opens in a tab here; anything else in the app that
     * opens it on this phone.
     */
    private suspend fun openFile(path: String): Boolean {
        if (!FriendsHost.wasOffered(path)) return false
        val name = if (path.startsWith("content://")) Uri.parse(path).lastPathSegment.orEmpty() else File(path).name
        val kind = DocKind.of(name)
        if (kind != DocKind.OTHER) {
            val uri = localUri(path)
            if (uri != null) {
                val opened = runCatching {
                    withContext(Dispatchers.Main) { AppGraph.workspace.open(uri) }
                }.onFailure { android.util.Log.w("SZPdf.Friends", "open $path", it) }.isSuccess
                if (opened) {
                    withContext(Dispatchers.Main) { onOpened?.invoke() }
                    return true
                }
            }
        }
        val uri = shareUri(path) ?: return false
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return withContext(Dispatchers.Main) {
            try { context.startActivity(intent); true } catch (_: ActivityNotFoundException) { false }
        }
    }

    /** Set by the page: a received document opened in a tab (the full screen then steps back to it). */
    var onOpened: (() -> Unit)? = null

    /** Share… on a received file (a phone's `files.share`): the system's share sheet, through the Kotlin half. */
    private suspend fun showFile(path: String): Boolean {
        if (!FriendsHost.wasOffered(path)) return false
        return command("share", JSONObject().put("path", path)) != null
    }

    /** What the workspace opens: the received file itself when this app can read it, else its MediaStore URI. */
    private fun localUri(path: String): Uri? = when {
        path.startsWith("content://") -> Uri.parse(path)
        File(path).canRead() -> Uri.fromFile(File(path))
        else -> mediaStoreUri(path)
    }

    /** Received files land in Downloads through MediaStore: their content URI, found by path. */
    private fun mediaStoreUri(path: String): Uri? = runCatching {
        val collection = android.provider.MediaStore.Files.getContentUri("external")
        context.contentResolver.query(
            collection, arrayOf(android.provider.BaseColumns._ID),
            "${android.provider.MediaStore.MediaColumns.DATA}=?", arrayOf(path), null,
        )?.use { c -> if (c.moveToFirst()) android.content.ContentUris.withAppendedId(collection, c.getLong(0)) else null }
    }.getOrNull()

    /** For another app: a content URI, as a copy shared through Friends' own provider when it is a plain file. */
    private fun shareUri(path: String): Uri? = when {
        path.startsWith("content://") -> Uri.parse(path)
        else -> mediaStoreUri(path) ?: runCatching {
            val src = File(path)
            val dir = File(context.cacheDir, "szfriends-share").apply { mkdirs() }
            val copy = File(dir, src.name).also { src.copyTo(it, overwrite = true) }
            FileProvider.getUriForFile(context, context.packageName + ".szfriends.share", copy)
        }.getOrNull()
    }
}

/** The animal set the core unpacks beside its files (FriendsAnimals/: manifest.json and svg/), as files.rs reads it. */
internal object Animals {
    private val dir get() = File(FriendsHost.home, "FriendsAnimals")
    @Volatile private var manifest: JSONObject? = null

    private fun manifest(): JSONObject? = manifest ?: runCatching {
        JSONObject(File(dir, "manifest.json").readText())
    }.getOrNull()?.also { manifest = it }

    fun animal(set: Any?, index: Any?): JSONObject? {
        val m = manifest() ?: return null
        if (m.opt("set")?.toString() != set?.toString() || index !is Number) return null
        val animals = m.optJSONArray("animals") ?: return null
        for (i in 0 until animals.length()) {
            val e = animals.optJSONObject(i) ?: continue
            if (e.optInt("index", -1) != index.toInt()) continue
            val svg = e.optString("svg")
            val name = svg.removePrefix("svg/").removeSuffix(".svg")
            if (!svg.startsWith("svg/") || name.isEmpty() || !name.all { it.isLetterOrDigit() || it in "._-" }) return null
            val file = File(dir, svg)
            if (!file.isFile || file.length() > 64 * 1024) return null
            return JSONObject().put("svg", file.readText()).put("color", e.optString("color")).put("name", e.optString("name"))
        }
        return null
    }

    fun svg(set: Int, index: Int): String? = animal(set, index)?.optString("svg")

    fun list(): JSONObject? {
        val m = manifest() ?: return null
        val out = JSONArray()
        val animals = m.optJSONArray("animals") ?: JSONArray()
        for (i in 0 until animals.length()) {
            val e = animals.optJSONObject(i) ?: continue
            out.put(JSONObject().put("index", e.opt("index")).put("name", e.optString("name")).put("color", e.optString("color")))
        }
        return JSONObject().put("set", m.opt("set")).put("animals", out)
    }
}

internal object Images {
    class Size(val type: String, val width: Int, val height: Int)

    fun size(b: ByteArray): Size? {
        fun u16(i: Int) = ((b[i].toInt() and 0xff) shl 8) or (b[i + 1].toInt() and 0xff)
        fun u32(i: Int) = (u16(i) shl 16) or u16(i + 2)
        if (b.size >= 24 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte() && b[2] == 'N'.code.toByte()) {
            return Size("image/png", u32(16), u32(20))
        }
        if (b.size < 4 || b[0] != 0xff.toByte() || b[1] != 0xd8.toByte()) return null
        var i = 2
        while (i + 9 < b.size) {
            if (b[i] != 0xff.toByte()) return null
            val marker = b[i + 1].toInt() and 0xff
            val length = u16(i + 2)
            if (marker in 0xc0..0xcf && marker != 0xc4 && marker != 0xc8 && marker != 0xcc) {
                return Size("image/jpeg", u16(i + 7), u16(i + 5))
            }
            i += 2 + length
        }
        return null
    }
}
