package com.intuition.shenzhenpdf.markdown

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.FileObserver
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.feature.LocalNavigator
import com.intuition.shenzhenpdf.core.feature.Navigator
import com.intuition.shenzhenpdf.core.ui.LocalEink
import com.intuition.shenzhenpdf.core.ui.LocalPageChrome
import com.intuition.shenzhenpdf.core.ui.LocalSzPdf
import com.intuition.shenzhenpdf.core.ui.PageChrome
import com.intuition.shenzhenpdf.core.viewer.DocPosition
import com.intuition.shenzhenpdf.core.viewer.DocSelection
import com.intuition.shenzhenpdf.core.viewer.DocTarget
import com.intuition.shenzhenpdf.core.viewer.DocViewer
import com.intuition.shenzhenpdf.core.viewer.DocViewerFactory
import com.intuition.shenzhenpdf.core.viewer.OutlineItem
import com.intuition.shenzhenpdf.core.viewer.SearchProgress
import com.intuition.shenzhenpdf.core.viewer.SearchResult
import com.intuition.shenzhenpdf.core.viewer.ViewerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import kotlin.coroutines.resume

object MarkdownViewerFactory : DocViewerFactory {
    override val kinds = setOf(DocKind.MARKDOWN, DocKind.TEXT)
    override fun create(doc: OpenDoc): DocViewer = MarkdownViewer(doc)
}

/** Where the selection menu goes, in the viewer's pixels. */
internal data class SelectionAnchor(val rect: Rect)

/**
 * Markdown, plain text and code in a WebView with bundled renderers (see assets/md). One per tab.
 */
class MarkdownViewer(override val doc: OpenDoc) : DocViewer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val main = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow<ViewerState>(ViewerState.Loading)
    override val state: StateFlow<ViewerState> = _state.asStateFlow()
    private val _position = MutableStateFlow(DocPosition())
    override val position: StateFlow<DocPosition> = _position.asStateFlow()
    private val _outline = MutableStateFlow<List<OutlineItem>>(emptyList())
    override val outline: StateFlow<List<OutlineItem>> = _outline.asStateFlow()
    private val _selection = MutableStateFlow<DocSelection?>(null)
    override val selection: StateFlow<DocSelection?> = _selection.asStateFlow()
    override val pageCount: StateFlow<Int?> = MutableStateFlow(null)

    internal val anchor = MutableStateFlow<SelectionAnchor?>(null)

    private val isText = doc.ref.kind == DocKind.TEXT
    private val lang = doc.ref.name.substringAfterLast('.', "").lowercase().let { langAliases[it] ?: it }

    private var web: MdWebView? = null
    private var pageLoaded = false
    private var rendered = false
    private val pending = ArrayList<String>()
    @Volatile private var source: String? = null
    private var look: String? = null
    private var commentsJson: String? = null
    private var navigator: Navigator? = null
    private var chrome: PageChrome? = null

    /** Counts the person's scroll moves; the heading pill shows while it changes. */
    internal val scrollTick = MutableStateFlow(0)
    private var observer: FileObserver? = null
    private val fileChanged = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var watchJob: Job? = null

    init {
        scope.launch { loadSource(keepPlace = false) }
        startWatching()
    }

    // ---------- Content ----------

    @Composable
    override fun Content(modifier: Modifier) {
        val context = LocalContext.current
        navigator = runCatching { LocalNavigator.current }.getOrNull()
        val pageChrome = LocalPageChrome.current
        chrome = pageChrome
        val fontSize by remember { AppGraph.settings.flow(MarkdownSettings.textSize) }.collectAsState(MarkdownSettings.textSize.default)
        val cs = MaterialTheme.colorScheme
        val x = LocalSzPdf.current
        val eink = LocalEink.current
        val dark = cs.surface.luminance() < 0.5f
        val bg = cs.surface.toArgb()
        val fontScale = LocalDensity.current.fontScale
        val tablet = LocalConfiguration.current.screenWidthDp >= 600
        val topInset = pageChrome.topInset.value
        val bottomInset = pageChrome.bottomInset.value

        val theme = remember(cs, x, eink, fontSize, fontScale, tablet, topInset, bottomInset) {
            val colors = JSONObject()
                .put("bg", css(cs.surface)).put("text", css(cs.onSurface)).put("muted", css(cs.onSurfaceVariant))
                .put("link", css(cs.primary)).put("code-bg", css(cs.surfaceContainerLow)).put("rule", css(cs.outlineVariant))
                .put("search", css(x.searchMatch)).put("search-current", css(x.searchCurrent))
                .put("search-edge", css(x.searchCurrentEdge))
                .put("comment", css(x.commentPin.copy(alpha = x.commentTintAlpha))).put("comment-line", css(x.commentPin))
                .put("flash", css(if (eink) Color.Transparent else cs.primary.copy(alpha = 0.16f)))
                .put("sel", css(x.textSelection))
            JSONObject()
                .put("colors", colors).put("dark", dark).put("eink", eink)
                .put("fontPx", fontSize * fontScale)
                .put("padX", if (tablet) 40 else 20)
                .put("padTop", topInset + 16).put("padBottom", bottomInset + 48)
                .toString()
        }
        LaunchedEffect(theme, bg) {
            val script = "Viewer.setTheme(${JSONObject.quote(theme)})"
            look = script
            web?.setBackgroundColor(bg)
            if (pageLoaded) web?.evaluateJavascript(script, null)
        }
        LaunchedEffect(Unit) { observeComments() }
        DisposableEffect(Unit) {
            onDispose { anchor.value = null }
        }

        Box(modifier) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx -> obtainWebView(ctx).also { it.setBackgroundColor(bg) } },
                update = { it.attachTo(context) },
            )
            HeadingPill(this@MarkdownViewer, Modifier.align(Alignment.BottomCenter))
            SelectionMenu(this@MarkdownViewer)
        }
    }

    private fun obtainWebView(ctx: Context): MdWebView {
        web?.let { w ->
            (w.parent as? ViewGroup)?.removeView(w)
            w.attachTo(ctx)
            return w
        }
        if (AppGraph.isDebugBuild) WebView.setWebContentsDebuggingEnabled(true)
        val w = MdWebView(MutableContextWrapper(ctx)) { mode -> if (mode == null) hideMenu() }
        w.addJavascriptInterface(Bridge(), "SZNative")
        w.onLoaded = {
            pageLoaded = true
            look?.let { w.evaluateJavascript(it, null) }
            source?.let { pushRender(it, keep = false) }
        }
        w.onNavigate = { openLink(it) }
        web = w
        w.loadUrl(viewerUrl(folder()))
        return w
    }

    private fun folder(): File = doc.ref.path?.let { File(it).parentFile } ?: doc.file.parentFile ?: doc.file

    // ---------- Source and reloads ----------

    private suspend fun loadSource(keepPlace: Boolean) {
        val text = withContext(Dispatchers.IO) {
            runCatching { readText(doc.file) }.getOrElse {
                _state.value = ViewerState.Failed("")
                return@withContext null
            }
        } ?: return
        if (keepPlace && text == source) return
        source = text
        if (pageLoaded) pushRender(text, keepPlace)
    }

    private fun pushRender(text: String, keep: Boolean) {
        val kind = if (isText) "text" else "markdown"
        web?.evaluateJavascript(
            "Viewer.render(${JSONObject.quote(text)}, '$kind', ${JSONObject.quote(lang)}, $keep)", null,
        )
    }

    @OptIn(FlowPreview::class)
    private fun startWatching() {
        val dir = doc.file.parentFile ?: return
        val name = doc.file.name
        val mask = FileObserver.CLOSE_WRITE or FileObserver.MOVED_TO or FileObserver.CREATE or FileObserver.MODIFY
        observer = object : FileObserver(dir, mask) {
            override fun onEvent(event: Int, path: String?) {
                if (path == name) fileChanged.tryEmit(Unit)
            }
        }.also { it.startWatching() }
        watchJob = scope.launch {
            launch { fileChanged.debounce(250).collect { loadSource(keepPlace = true) } }
            launch { doc.revision.drop(1).collect { loadSource(keepPlace = true) } }
        }
    }

    // ---------- Comments ----------

    private suspend fun observeComments() {
        var review = AppGraph.review
        var waited = 0
        while (review == null && waited < 60) { delay(1000); waited++; review = AppGraph.review }
        review ?: return
        review.comments(doc).collect { list ->
            val arr = JSONArray()
            for (c in list) {
                if (c.resolved || !c.placed || c.quote.isBlank()) continue
                arr.put(JSONObject().put("id", c.id).put("quote", c.quote).put("line", c.line ?: 0))
            }
            val json = arr.toString()
            if (json != commentsJson) {
                commentsJson = json
                js("Viewer.setComments(${JSONObject.quote(json)})")
            }
        }
    }

    // ---------- JS plumbing ----------

    /** Runs [script] once the document is shown (queued until then). Main thread. */
    private fun js(script: String) {
        val w = web
        if (rendered && w != null) w.evaluateJavascript(script, null) else pending += script
    }

    private suspend fun eval(script: String): String? = withContext(Dispatchers.Main) {
        val w = web ?: return@withContext null
        if (!rendered) return@withContext null
        suspendCancellableCoroutine { cont ->
            w.evaluateJavascript(script) { raw ->
                val v = runCatching { JSONTokener(raw).nextValue() }.getOrNull()
                cont.resume(if (v == null || v == JSONObject.NULL) null else v.toString())
            }
        }
    }

    private inner class Bridge {
        @JavascriptInterface
        fun ready() = main.post {
            rendered = true
            if (_state.value !is ViewerState.Failed) _state.value = ViewerState.Ready
            val queued = pending.toList()
            pending.clear()
            queued.forEach { web?.evaluateJavascript(it, null) }
            commentsJson?.let { web?.evaluateJavascript("Viewer.setComments(${JSONObject.quote(it)})", null) }
        }.let { }

        @JavascriptInterface
        fun outline(json: String) {
            val arr = JSONArray(json)
            _outline.value = (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                OutlineItem(o.getString("title"), o.getInt("level"), DocTarget.Line(o.getInt("line")))
            }
        }

        @JavascriptInterface
        fun position(json: String) {
            val o = JSONObject(json)
            val path = o.getJSONArray("headingPath")
            _position.value = DocPosition(
                page = o.getInt("page"),
                headingPath = (0 until path.length()).map { path.getString(it) },
                fraction = o.getDouble("fraction").toFloat(),
                toResume = o.getString("resume"),
            )
        }

        @JavascriptInterface
        fun selection(json: String) {
            if (json.isEmpty()) {
                _selection.value = null
                anchor.value = null
                return
            }
            val o = JSONObject(json)
            val path = o.getJSONArray("headingPath")
            _selection.value = DocSelection(
                text = o.getString("text"),
                line = if (o.isNull("line")) null else o.getInt("line"),
                headingPath = (0 until path.length()).map { path.getString(it) },
                contextBefore = o.optString("before"),
                contextAfter = o.optString("after"),
            )
            val r = o.getJSONObject("rect")
            val w = web ?: return
            // Selection scrolled out of sight: keep it, hide the menu until it is back.
            if (r.getDouble("bottom") < 0 || r.getDouble("top") > o.getDouble("vh")) { anchor.value = null; return }
            val scale = w.width / o.getDouble("vw").coerceAtLeast(1.0)
            anchor.value = SelectionAnchor(
                Rect(
                    (r.getDouble("left") * scale).toInt(), (r.getDouble("top") * scale).toInt(),
                    (r.getDouble("right") * scale).toInt(), (r.getDouble("bottom") * scale).toInt(),
                ),
            )
        }

        @JavascriptInterface
        fun link(url: String) = main.post { openLink(url) }.let { }

        @JavascriptInterface
        fun commentTap(id: String) = main.post { navigator?.openPanel("comments") }.let { }

        @JavascriptInterface
        fun scrolled(dyCss: Double, atStart: Boolean, atEnd: Boolean) = main.post {
            val w = web ?: return@post
            val scale = w.resources.displayMetrics.density
            chrome?.scrolled((dyCss * scale).toFloat(), atStart, atEnd)
            scrollTick.value++
        }.let { }

        @JavascriptInterface
        fun tapped() = main.post {
            if (_selection.value == null && anchor.value == null) chrome?.tapped()
        }.let { }

        @JavascriptInterface
        fun log(msg: String) { Log.d("MarkdownViewer", msg) }
    }

    // ---------- Links ----------

    private fun openLink(url: String) {
        val nav = navigator
        val file = fileOfUrl(url)
        if (file != null) {
            if (!file.exists()) { nav?.showMessage("${file.name} isn't on this device."); return }
            val fragment = Uri.parse(url).fragment
            val kind = DocKind.of(file.name)
            if (kind == DocKind.OTHER) { nav?.showMessage("ShenzhenPDF can't open ${file.name}."); return }
            val target = fragment?.takeIf { it.isNotBlank() }?.let { DocTarget.Heading(it.replace('-', ' ')) }
            AppGraph.scope.launch(Dispatchers.Main) {
                runCatching { AppGraph.workspace.open(Uri.fromFile(file), target) }
                    .onFailure { nav?.showMessage("ShenzhenPDF can't open ${file.name}.") }
            }
            return
        }
        val uri = Uri.parse(url)
        if (uri.scheme?.lowercase() !in setOf("http", "https", "mailto", "tel", "geo")) return
        val ctx = web?.context ?: AppGraph.context
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).apply {
                if (ctx.findActivity() == null) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (_: ActivityNotFoundException) {
            nav?.showMessage("No app on this device can open this link.")
        }
    }

    // ---------- DocViewer ----------

    override fun goTo(target: DocTarget, highlight: Boolean) {
        val h = highlight
        val script = when (target) {
            is DocTarget.Line -> "Viewer.goToLine(${target.line}, $h)"
            is DocTarget.Heading -> "Viewer.goToHeading(${JSONObject.quote(target.text)}, $h)"
            is DocTarget.Quote -> "Viewer.goToQuote(${JSONObject.quote(target.text)}, ${target.occurrence}, $h, 0)"
            is DocTarget.Page -> "window.scrollTo(0, (${target.index} + ${target.yFraction}) * window.innerHeight)"
            is DocTarget.Resume -> "Viewer.resume(${JSONObject.quote(target.token)})"
        }
        runOnMain { js(script) }
    }

    override fun search(query: String, matchCase: Boolean): Flow<SearchProgress> = flow {
        if (query.isBlank()) { clearSearch(); emit(SearchProgress(emptyList(), true)); return@flow }
        val json = eval("Viewer.search(${JSONObject.quote(query)}, $matchCase)")
        val results = if (json != null) parseResults(json) else sourceSearch(query, matchCase)
        emit(SearchProgress(results, true))
    }

    private fun parseResults(json: String): List<SearchResult> {
        val arr = JSONArray(json)
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            SearchResult(
                context = o.getString("context"),
                matchStart = o.getInt("matchStart"),
                matchEnd = o.getInt("matchEnd"),
                heading = if (o.isNull("heading")) null else o.getString("heading"),
            )
        }
    }

    /** Before the page is shown: search the source text. */
    private suspend fun sourceSearch(query: String, matchCase: Boolean): List<SearchResult> {
        val src = source ?: withContext(Dispatchers.IO) { runCatching { readText(doc.file) }.getOrNull() } ?: return emptyList()
        val out = ArrayList<SearchResult>()
        var heading: String? = null
        for (line in src.lineSequence()) {
            if (!isText && line.startsWith("#")) heading = line.trimStart('#').trim()
            var from = 0
            while (out.size < 2000) {
                val i = line.indexOf(query, from, ignoreCase = !matchCase)
                if (i < 0) break
                val start = maxOf(0, i - 50)
                val ctx = line.substring(start, minOf(line.length, i + query.length + 70))
                out += SearchResult(ctx, i - start, i - start + query.length, heading = heading)
                from = i + query.length
            }
        }
        return out
    }

    override fun showSearchResult(index: Int) = runOnMain { js("Viewer.showSearchResult($index)") }

    override fun clearSearch() = runOnMain { if (rendered) js("Viewer.clearSearch()") }

    override fun clearSelection() = runOnMain {
        web?.actionMode?.finish()
        if (rendered) js("Viewer.clearSelection()")
        _selection.value = null
        anchor.value = null
    }

    /** Selects the section around the selection (or everything when there are no headings). */
    internal fun selectSection() = runOnMain { js("Viewer.selectSection()") }

    override fun zoomBy(step: Int) {
        AppGraph.scope.launch {
            val s = AppGraph.settings
            val v = if (step == 0) MarkdownSettings.textSize.default
            else (s.get(MarkdownSettings.textSize) + step).coerceIn(MarkdownSettings.MIN, MarkdownSettings.MAX)
            s.set(MarkdownSettings.textSize, v)
        }
    }

    internal fun hideMenu() {
        anchor.value = null
    }

    override suspend fun text(page: Int?): String {
        if (page != null) eval("Viewer.screenText($page)")?.let { return it }
        return source ?: withContext(Dispatchers.IO) { readText(doc.file) }
    }

    override suspend fun renderPage(page: Int, widthPx: Int): Bitmap? = withContext(Dispatchers.Main) {
        val w = web ?: return@withContext null
        if (!rendered || w.width == 0 || w.height == 0 || !w.isAttachedToWindow) return@withContext null
        val activity = w.context.findActivity() ?: return@withContext null
        val saved = w.scrollY
        val target = page * w.height
        val contentPx = (w.contentHeight * w.resources.displayMetrics.density).toInt()
        if (page > 0 && target >= contentPx) return@withContext null
        val moved = target != saved
        if (moved) { w.scrollTo(0, target); delay(220) }
        val loc = IntArray(2).also { w.getLocationInWindow(it) }
        // The window's pixels: leave out the phone's bars where they lie over the page.
        val dens = w.resources.displayMetrics.density
        val c = chrome?.takeIf { it.shown }
        val top = ((c?.topInset?.value ?: 0f) * dens).toInt().coerceIn(0, w.height / 2)
        val bottom = ((c?.bottomInset?.value ?: 0f) * dens).toInt().coerceIn(0, w.height / 2)
        val full = Bitmap.createBitmap(w.width, w.height - top - bottom, Bitmap.Config.ARGB_8888)
        val ok = suspendCancellableCoroutine { cont ->
            PixelCopy.request(
                activity.window, Rect(loc[0], loc[1] + top, loc[0] + w.width, loc[1] + w.height - bottom), full,
                { cont.resume(it == PixelCopy.SUCCESS) }, main,
            )
        }
        if (moved) w.scrollTo(0, saved)
        if (!ok) return@withContext null
        if (widthPx <= 0 || widthPx == full.width) full
        else Bitmap.createScaledBitmap(full, widthPx, (full.height.toLong() * widthPx / full.width).toInt().coerceAtLeast(1), true)
            .also { full.recycle() }
    }

    override fun close() {
        observer?.stopWatching()
        scope.cancel()
        runOnMain {
            web?.let { w ->
                (w.parent as? ViewGroup)?.removeView(w)
                w.destroy()
            }
            web = null
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    internal fun activityContext(): Context? = web?.context?.findActivity()

    companion object {
        private val langAliases = mapOf("h" to "c", "hpp" to "cpp", "mm" to "objectivec", "m" to "objectivec",
            "zsh" to "bash", "sh" to "bash", "yml" to "yaml", "toml" to "ini", "gradle" to "groovy",
            "kts" to "kotlin", "tex" to "latex", "txt" to "", "log" to "", "csv" to "", "tsv" to "")

        internal fun readText(file: File): String {
            val bytes = file.readBytes()
            val start = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) 3 else 0
            return String(bytes, start, bytes.size - start, Charsets.UTF_8)
        }

        /** A Compose colour as a CSS rgba(). */
        private fun css(c: Color): String {
            val a = c.toArgb()
            return "rgba(${(a shr 16) and 0xFF},${(a shr 8) and 0xFF},${a and 0xFF},${"%.3f".format(java.util.Locale.ROOT, c.alpha)})"
        }
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
