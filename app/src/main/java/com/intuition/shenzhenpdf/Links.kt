package com.intuition.shenzhenpdf

import android.net.Uri
import android.util.Log
import android.view.KeyEvent
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.viewer.DocTarget
import com.intuition.shenzhenpdf.docs.AppDocFiles
import com.intuition.shenzhenpdf.ui.ShellState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder

/**
 * `szpdf://open?url=<address>[&page=N][&heading=…][&pane=other]`: downloads a web address to the app's storage
 * (or takes a file path / file: / content: address as it is), then opens it there.
 * `shenzhenpdf://<feature>/<name>?…` (notification taps): the feature's screen "<feature>/<name>" if it has one,
 * else its panel.
 */
object Links {
    fun handle(state: ShellState, uri: Uri) {
        when {
            uri.scheme == "szpdf" && uri.host == "open" -> open(state, uri)
            uri.scheme == "shenzhenpdf" -> {
                val feature = uri.host ?: return
                val name = uri.pathSegments.firstOrNull()
                val route = if (name != null) "$feature/$name" else feature
                if (AppGraph.features.screens().any { it.route == route }) state.openScreen(route, uri.toString())
                else state.openPanel(feature)
            }
        }
    }

    private fun open(state: ShellState, link: Uri) {
        val address = link.getQueryParameter("url") ?: link.getQueryParameter("path") ?: return
        val target = link.getQueryParameter("page")?.toIntOrNull()?.let { DocTarget.Page((it - 1).coerceAtLeast(0)) }
            ?: link.getQueryParameter("heading")?.let { DocTarget.Heading(it) }
        val other = link.getQueryParameter("pane") == "other"
        state.scope.launch {
            val uri = try {
                when {
                    address.startsWith("http://") || address.startsWith("https://") -> {
                        state.showMessage("Downloading…")
                        Uri.fromFile(download(address)).also { state.snackbar.currentSnackbarData?.dismiss() }
                    }
                    address.startsWith("/") -> Uri.fromFile(File(address))
                    else -> Uri.parse(address)
                }
            } catch (t: Throwable) {
                Log.w("Links", "download failed: $address", t)
                state.showMessage("This document couldn't be downloaded.")
                return@launch
            }
            state.open(uri, target, inOtherPane = other)
        }
    }

    private suspend fun download(address: String): File = withContext(Dispatchers.IO) {
        var url = URL(address)
        var conn: HttpURLConnection
        var hops = 0
        while (true) {
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000; readTimeout = 30_000; instanceFollowRedirects = true
            }
            val code = conn.responseCode
            if (code in 300..399 && hops++ < 5) {
                url = URL(url, conn.getHeaderField("Location")); conn.disconnect(); continue
            }
            if (code !in 200..299) throw java.io.IOException("HTTP $code")
            break
        }
        val fromHeader = conn.getHeaderField("Content-Disposition")?.let {
            Regex("filename\\*?=(?:UTF-8'')?\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1)
        }?.let { URLDecoder.decode(it, "UTF-8") }
        var name = AppDocFiles.safeName(fromHeader ?: url.path.substringAfterLast('/').ifBlank { "document" })
        if (!name.contains('.') && conn.contentType?.contains("pdf") == true) name += ".pdf"
        val dir = File(AppGraph.context.filesDir, "downloads/" + AppDocFiles.hash(address)).also { it.mkdirs() }
        val out = File(dir, name)
        val tmp = File(dir, "$name.part")
        conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
        conn.disconnect()
        tmp.renameTo(out)
        out
    }
}

/** Keyboard shortcuts: Ctrl+F search, Ctrl+T open, Ctrl+W close tab, Ctrl+Tab next tab, Esc. */
object Shortcuts {
    fun handle(state: ShellState, e: KeyEvent): Boolean {
        val ws = state.ws
        if (e.isCtrlPressed) {
            when (e.keyCode) {
                KeyEvent.KEYCODE_F -> { state.openSearch(); return ws.active.value != null }
                KeyEvent.KEYCODE_T, KeyEvent.KEYCODE_O -> { state.openPicker(); return true }
                KeyEvent.KEYCODE_W -> { ws.active.value?.let { state.closeTab(it) }; return true }
                KeyEvent.KEYCODE_TAB -> {
                    val tabs = ws.tabs.value
                    if (tabs.isEmpty()) return true
                    val i = tabs.indexOfFirst { it.id == ws.active.value?.id }
                    val n = if (e.isShiftPressed) (if (i <= 0) tabs.size - 1 else i - 1) else (i + 1) % tabs.size
                    ws.show(tabs[n])
                    return true
                }
                KeyEvent.KEYCODE_COMMA -> { state.openSettings(); return true }
                KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_NUMPAD_ADD -> return zoom(state, +1)
                KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> return zoom(state, -1)
                KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> return zoom(state, 0)
            }
        }
        if (e.keyCode == KeyEvent.KEYCODE_F9 && state.wide) { state.leftOpen = !state.leftOpen; return true }
        if (e.keyCode == KeyEvent.KEYCODE_ESCAPE) {
            val something = state.pages.isNotEmpty() || state.sheetPanel != null || state.searchOpen ||
                ws.active.value?.mode?.value != null
            if (something) { state.back(); return true }
        }
        return false
    }

    private fun zoom(state: ShellState, step: Int): Boolean {
        val doc = state.ws.active.value ?: return false
        state.ws.viewer(doc)?.zoomBy(step) ?: return false
        return true
    }
}
