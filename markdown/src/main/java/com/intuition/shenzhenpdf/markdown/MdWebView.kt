package com.intuition.shenzhenpdf.markdown

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Rect
import android.net.Uri
import android.view.ActionMode
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.net.URLConnection

internal const val ASSET_HOST = "appassets.androidplatform.net"
private const val PAGE_NAME = "__szpdf_viewer__.html"

/** The address the viewer page is loaded from: inside [folder], so relative images resolve beside the document. */
internal fun viewerUrl(folder: File): String {
    val enc = folder.absolutePath.split('/').filter { it.isNotEmpty() }.joinToString("/") { Uri.encode(it) }
    return "https://$ASSET_HOST/fs/$enc/$PAGE_NAME"
}

/** A file: path for a viewer-page URL that points into the file system, or null. */
internal fun fileOfUrl(url: String): File? {
    val uri = Uri.parse(url)
    if (uri.host != ASSET_HOST) return null
    val path = uri.path ?: return null
    if (!path.startsWith("/fs/")) return null
    return File(path.removePrefix("/fs"))
}

/**
 * The WebView the viewer draws in. Loads only the bundled page and assets plus files beside the document; every
 * other request is refused, so nothing goes to the network. Its own text-selection toolbar is replaced by ours.
 */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
internal class MdWebView(
    val wrapper: MutableContextWrapper,
    private val onActionMode: (ActionMode?) -> Unit,
) : WebView(wrapper) {

    var actionMode: ActionMode? = null
        private set

    init {
        settings.javaScriptEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.domStorageEnabled = false
        settings.setSupportZoom(false)
        settings.builtInZoomControls = false
        settings.displayZoomControls = false
        settings.textZoom = 100
        settings.mediaPlaybackRequiresUserGesture = true
        isVerticalScrollBarEnabled = true
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS

        val assets = WebViewAssetLoader.Builder()
            .setDomain(ASSET_HOST)
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .addPathHandler("/fs/", FsHandler(context))
            .build()
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
                assets.shouldInterceptRequest(request.url) ?: refused()

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                onNavigate?.invoke(request.url.toString())
                return true
            }

            override fun onPageFinished(view: WebView, url: String) {
                requestFocus()
                onLoaded?.invoke()
            }
        }
    }

    var onNavigate: ((String) -> Unit)? = null
    var onLoaded: (() -> Unit)? = null

    fun attachTo(context: Context) {
        wrapper.baseContext = context
    }

    // The volume keys move one screen while the document is open (DESIGN.md § 9).
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val dir = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> 1
            KeyEvent.KEYCODE_VOLUME_UP -> -1
            else -> return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN) evaluateJavascript("window.scrollBy(0, $dir * Math.round(window.innerHeight * 0.9))", null)
        return true
    }

    // Keep the selection handles but show our own menu instead of the system toolbar.
    override fun startActionMode(callback: ActionMode.Callback, type: Int): ActionMode? {
        val wrapped = object : ActionMode.Callback2() {
            override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                callback.onCreateActionMode(mode, menu); menu.clear(); return true
            }
            override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
                callback.onPrepareActionMode(mode, menu); menu.clear(); return true
            }
            override fun onActionItemClicked(mode: ActionMode, item: MenuItem) = false
            override fun onDestroyActionMode(mode: ActionMode) {
                callback.onDestroyActionMode(mode)
                if (actionMode === mode) { actionMode = null; onActionMode(null) }
            }
            override fun onGetContentRect(mode: ActionMode, view: View, outRect: Rect) {
                if (callback is ActionMode.Callback2) callback.onGetContentRect(mode, view, outRect)
                else super.onGetContentRect(mode, view, outRect)
            }
        }
        val mode = super.startActionMode(wrapped, type)
        actionMode = mode
        onActionMode(mode)
        return mode
    }

    override fun startActionMode(callback: ActionMode.Callback): ActionMode? =
        startActionMode(callback, ActionMode.TYPE_FLOATING)

    private fun refused() =
        WebResourceResponse("text/plain", "utf-8", 403, "Refused", emptyMap(), ByteArrayInputStream(ByteArray(0)))

    /** Serves the viewer page (at any folder, so relative paths work) and readable files such as images. */
    private class FsHandler(private val context: Context) : WebViewAssetLoader.PathHandler {
        override fun handle(path: String): WebResourceResponse? {
            if (path.endsWith(PAGE_NAME)) {
                return WebResourceResponse("text/html", "utf-8", context.assets.open("md/viewer.html"))
            }
            val file = File("/" + path.trimStart('/'))
            val ext = file.extension.lowercase()
            // Documents never bring their own scripts or pages into the viewer.
            if (ext in setOf("js", "mjs", "html", "htm", "xhtml")) return null
            if (!file.isFile || !file.canRead()) return null
            val mime = when (ext) {
                "svg" -> "image/svg+xml"
                "webp" -> "image/webp"
                "avif" -> "image/avif"
                else -> URLConnection.guessContentTypeFromName(file.name) ?: "application/octet-stream"
            }
            return try {
                WebResourceResponse(mime, null, FileInputStream(file))
            } catch (_: Exception) {
                null
            }
        }
    }
}
