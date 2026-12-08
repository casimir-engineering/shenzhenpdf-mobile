package com.intuition.shenzhenpdf.pdf

import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.Outline
import com.artifex.mupdf.fitz.StructuredText
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.settings.CoreSettings
import com.intuition.shenzhenpdf.core.viewer.DocPosition
import com.intuition.shenzhenpdf.core.viewer.DocSelection
import com.intuition.shenzhenpdf.core.viewer.DocTarget
import com.intuition.shenzhenpdf.core.viewer.DocViewer
import com.intuition.shenzhenpdf.core.viewer.DocViewerFactory
import com.intuition.shenzhenpdf.core.viewer.OutlineItem
import com.intuition.shenzhenpdf.core.viewer.PasswordCapable
import com.intuition.shenzhenpdf.core.viewer.SearchProgress
import com.intuition.shenzhenpdf.core.viewer.SearchResult
import com.intuition.shenzhenpdf.core.viewer.ViewerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min

object PdfViewerFactory : DocViewerFactory {
    override val kinds = setOf(DocKind.PDF, DocKind.IMAGE)
    override fun create(doc: OpenDoc): DocViewer = PdfViewer(doc)
}

/** An outline entry with where it points. */
internal class OEntry(val title: String, val level: Int, val page: Int, val y: Float, val index: Int, val hasChildren: Boolean)

internal class SearchState(val hits: List<SearchHit> = emptyList(), val byPage: Map<Int, List<Int>> = emptyMap())

internal class Sel(val page: Int, val a: PointF, val b: PointF, val rects: List<RectF>, val text: String)

internal class PdfViewer(override val doc: OpenDoc) : DocViewer, PasswordCapable {
    val session = PdfSessions.open(doc)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val engine = Engine(session, scope)
    val viewport = Viewport()

    private val _state = MutableStateFlow<ViewerState>(ViewerState.Loading)
    override val state: StateFlow<ViewerState> = _state
    private val _position = MutableStateFlow(DocPosition())
    override val position: StateFlow<DocPosition> = _position
    private val _outline = MutableStateFlow<List<OutlineItem>>(emptyList())
    override val outline: StateFlow<List<OutlineItem>> = _outline
    private val _selection = MutableStateFlow<DocSelection?>(null)
    override val selection: StateFlow<DocSelection?> = _selection
    private val _pageCount = MutableStateFlow<Int?>(null)
    override val pageCount: StateFlow<Int?> = _pageCount

    @Volatile
    var outlineLoaded = false

    /** Outline with pages, for the panel and heading paths. */
    val entries = MutableStateFlow<List<OEntry>>(emptyList())

    // Compose state read while drawing.
    var sel by mutableStateOf<Sel?>(null)
    var search by mutableStateOf(SearchState())
    var currentHit by mutableStateOf(-1)
    var flash by mutableStateOf<Pair<Int, List<RectF>>?>(null)
    var night by mutableStateOf(false)
    var eink by mutableStateOf(false)
    var paged by mutableStateOf(false)

    // Layout inputs.
    private var widths = FloatArray(0)
    private var heights = FloatArray(0)
    private var viewW = 0f
    private var viewH = 0f
    var gapPx = 16f
    private var padTop = 0f
    private var padBottom = 0f
    private var pending: DocTarget? = null
    private var pendingHighlight = false

    private val thumbs = LruCache<Int, Bitmap>(120)

    init {
        live[doc.id] = this
        scope.launch { open() }
        scope.launch { doc.revision.drop(1).collect { session.reload() } }
        scope.launch {
            session.invalidated.collect { p ->
                engine.invalidate(p)
                if (p < 0) thumbs.evictAll() else thumbs.remove(p)
                if (p < 0 && _state.value == ViewerState.Ready) refreshSizes()
            }
        }
        scope.launch { AppGraph.settings.flow(PdfSettings.nightMode).collect { night = it } }
        scope.launch {
            AppGraph.settings.flow(CoreSettings.einkMode).collect {
                eink = it
                if (engine.underlineComments != it) { engine.underlineComments = it; engine.invalidate(-1); thumbs.evictAll() }
            }
        }
        scope.launch {
            PdfSettings.pageByPageFlow().collect { v ->
                if (v != paged) {
                    val a = viewport.layout?.let { viewport.anchor() }
                    paged = v
                    relayout(a?.copy(zoom = 1f, xFrac = 0.5f))
                }
            }
        }
        scope.launch {
            snapshotFlow { viewport.layout?.let { viewport.anchor() to viewport.currentPage() } }
                .filterNotNull()
                .conflate()
                .collect { (a, cur) ->
                    updatePosition(a, cur)
                    delay(120)
                }
        }
    }

    // ---------------------------------------------------------------- opening

    private suspend fun open() {
        try {
            session.use { }
            if (session.needsPassword) {
                _state.value = ViewerState.Failed("This document is locked", needsPassword = true)
                return
            }
            finishOpen()
        } catch (t: Throwable) {
            Log.w(TAG, "open ${doc.ref.name} failed", t)
            _state.value = ViewerState.Failed(CANT_OPEN)
        }
    }

    override suspend fun unlock(password: String): Boolean {
        val ok = session.unlock(password)
        if (ok) withContext(Dispatchers.Main.immediate) {
            try { finishOpen() } catch (t: Throwable) {
                _state.value = ViewerState.Failed(CANT_OPEN)
            }
        }
        return ok
    }

    private suspend fun finishOpen() {
        val n = session.pageCount.value
        if (n == 0) {
            _state.value = ViewerState.Failed("It has no pages.")
            return
        }
        val (w0, h0) = session.pageSize(0)
        widths = FloatArray(n) { w0 }
        heights = FloatArray(n) { h0 }
        _pageCount.value = n
        // The outline first: the app decides whether to offer the Outline panel when the document is ready.
        runCatching { loadOutline() }
        relayout(null)
        _state.value = ViewerState.Ready
        scope.launch { refreshSizes() }
    }

    /** Reads every page's real size in the background (the first page's size stands in until then). */
    private suspend fun refreshSizes() {
        val n = session.pageCount.value
        if (n == 0) return
        val w = FloatArray(n)
        val h = FloatArray(n)
        var i = 0
        while (i < n) {
            val end = min(n, i + 64)
            val from = i
            session.use { d ->
                for (k in from until end) {
                    val p = d.loadPage(k)
                    try { val b = p.bounds; w[k] = max(1f, b.x1 - b.x0); h[k] = max(1f, b.y1 - b.y0) } finally { p.destroy() }
                }
            }
            i = end
        }
        if (n != widths.size || !w.contentEquals(widths) || !h.contentEquals(heights)) {
            val a = viewport.layout?.let { viewport.anchor() }
            widths = w
            heights = h
            _pageCount.value = n
            relayout(a)
        }
    }

    private suspend fun loadOutline() {
        val list = session.use { d ->
            val out = ArrayList<OEntry>()
            fun walk(items: Array<Outline>?, level: Int) {
                items ?: return
                for (o in items) {
                    var page = -1
                    var y = 0f
                    runCatching {
                        val dest = d.resolveLinkDestination(o)
                        page = d.pageNumberFromLocation(dest)
                        if (dest.hasY() && !dest.y.isNaN()) y = dest.y
                    }
                    out += OEntry(o.title.orEmpty().trim(), level, page, y, out.size, !o.down.isNullOrEmpty())
                    walk(o.down, level + 1)
                }
            }
            runCatching { walk(d.loadOutline(), 0) }
            out
        }
        entries.value = list
        outlineLoaded = true
        _outline.value = list.map { e ->
            val hh = heights.getOrElse(e.page.coerceAtLeast(0)) { 1f }
            OutlineItem(e.title, e.level, DocTarget.Page(max(0, e.page), (e.y / hh).coerceIn(0f, 1f)), e.page.takeIf { it >= 0 })
        }
    }

    // ---------------------------------------------------------------- layout

    /** Called by the view when its size, density or the room kept for the reading bars is known or changes. */
    fun setViewSize(w: Float, h: Float, gap: Float, top: Float = gap, bottom: Float = gap) {
        if (w == viewW && h == viewH && gap == gapPx && top == padTop && bottom == padBottom) return
        val a = viewport.layout?.let { viewport.anchor() }
        val atTop = viewport.layout != null && viewport.scrollY <= 0.5f
        viewW = w
        viewH = h
        gapPx = gap
        padTop = top
        padBottom = bottom
        relayout(a)
        if (atTop && !paged) { viewport.scrollY = 0f; viewport.clamp() }
    }

    private fun relayout(anchor: Anchor?) {
        if (widths.isEmpty() || viewW <= 0f || viewH <= 0f) return
        val first = viewport.layout == null
        viewport.layout = PageLayout(widths, heights, viewW, viewH, paged, gapPx, padTop, padBottom)
        if (anchor != null) viewport.restore(anchor) else viewport.clamp()
        if (first) applyPending()
    }

    private fun applyPending() {
        val t = pending ?: return
        pending = null
        goTo(t, pendingHighlight)
    }

    private fun updatePosition(a: Anchor, cur: Int) {
        val n = widths.size
        val (hy, _) = headingAt(a.page, a.yFrac * heights.getOrElse(a.page) { 0f })
        _position.value = DocPosition(
            page = cur,
            pageCount = n,
            headingPath = hy,
            fraction = if (n == 0) 0f else ((a.page + a.yFrac.coerceIn(0f, 1f)) / n).coerceIn(0f, 1f),
            zoom = viewport.zoom,
            toResume = String.format(Locale.ROOT, "p=%d;y=%.4f;x=%.4f;z=%.3f", a.page, a.yFrac, a.xFrac, a.zoom),
        )
    }

    /** Heading path at ([page], [y] points), outermost first, and the index of the deepest entry. */
    fun headingAt(page: Int, y: Float): Pair<List<String>, Int> {
        val path = ArrayList<String>()
        var last = -1
        for (e in entries.value) {
            if (e.page < 0) continue
            if (e.page > page || (e.page == page && e.y > y + 2f)) break
            while (path.size > e.level) path.removeAt(path.size - 1)
            while (path.size < e.level) path += ""
            path += e.title
            last = e.index
        }
        return path.filter { it.isNotEmpty() } to last
    }

    // ---------------------------------------------------------------- navigation

    override fun goTo(target: DocTarget, highlight: Boolean) {
        if (viewport.layout == null || _state.value != ViewerState.Ready) {
            pending = target
            pendingHighlight = highlight
            return
        }
        when (target) {
            is DocTarget.Page -> {
                val p = target.index.coerceIn(0, widths.size - 1)
                if (paged) {
                    viewport.zoom = 1f; viewport.settledZoom = 1f
                    viewport.scrollX = viewport.slotScrollX(p)
                    viewport.scrollY = 0f
                    viewport.clamp()
                } else {
                    val x = viewport.scrollX
                    viewport.showPoint(p, widths[p] / 2, target.yFraction * heights[p], if (target.yFraction <= 0f) padTop else 0f)
                    viewport.scrollX = x
                    viewport.clamp()
                }
            }
            is DocTarget.Resume -> parseResume(target.token)?.let { viewport.restore(it) }
            is DocTarget.Heading -> {
                scope.launch {
                    if (entries.value.isEmpty()) loadOutline()
                    val e = findHeading(target.text)
                    if (e != null && e.page >= 0) {
                        showRegion(e.page, RectF(0f, e.y, widths[e.page], e.y + 1f), topThird = false)
                    } else goToQuote(target.text, 0, highlight)
                }
            }
            is DocTarget.Quote -> scope.launch { goToQuote(target.text, target.occurrence, highlight) }
            is DocTarget.Line -> {}
        }
    }

    private fun findHeading(text: String): OEntry? {
        val words = text.lowercase().split(Regex("\\W+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        fun matches(t: String): Boolean {
            var at = 0
            val low = t.lowercase()
            for (w in words) { val i = low.indexOf(w, at); if (i < 0) return false; at = i + w.length }
            return true
        }
        return entries.value.firstOrNull { it.title.equals(text.trim(), ignoreCase = true) }
            ?: entries.value.firstOrNull { matches(it.title) }
    }

    private suspend fun goToQuote(text: String, occurrence: Int, highlight: Boolean) {
        val q = text.trim().replace(Regex("\\s+"), " ")
        if (q.isEmpty()) return
        var left = occurrence
        val n = widths.size
        var p = 0
        while (p < n) {
            val end = min(n, p + 16)
            val from = p
            val hit = session.use { d ->
                for (i in from until end) {
                    val pg = d.loadPage(i)
                    val st = pg.toStructuredText()
                    try {
                        val plain = st.asText().orEmpty().replace(ws, " ")
                        if (!plain.contains(q, ignoreCase = true)) continue
                        val pt = PageText.of(st)
                        val hits = pt.find(q, false)
                        if (hits.size > left) return@use i to pt.rects(hits[left], hits[left] + q.length)
                        left -= hits.size
                    } finally { st.destroy(); pg.destroy() }
                }
                null
            }
            if (hit != null) {
                val (page, rects) = hit
                showRegion(page, union(rects), topThird = true)
                if (highlight) flashRects(page, rects)
                return
            }
            p = end
        }
    }

    private fun flashRects(page: Int, rects: List<RectF>) {
        flash = page to rects
        scope.launch { delay(2500); if (flash?.second === rects) flash = null }
    }

    /** Brings [r] (page points) into view: a third down the screen, or at the top. */
    fun showRegion(page: Int, r: RectF, topThird: Boolean) {
        val l = viewport.layout ?: return
        if (paged) {
            if (viewport.zoom <= 1.01f) {
                viewport.scrollX = viewport.slotScrollX(page)
                viewport.clamp()
                return
            }
        }
        val screenY = if (topThird) l.viewH / 3 else padTop
        // Destinations often point at a heading's baseline: leave room for the line above it.
        viewport.showPoint(page, r.centerX(), if (topThird) r.centerY() else max(0f, r.top - 28f), screenY)
        if (viewport.zoom <= 1.01f && !paged) viewport.scrollX = 0f.coerceAtMost(viewport.maxX())
    }

    private fun parseResume(token: String): Anchor? = runCatching {
        val m = token.split(';').associate { it.substringBefore('=') to it.substringAfter('=') }
        Anchor(m["p"]!!.toInt(), m["y"]?.toFloat() ?: 0f, m["x"]?.toFloat() ?: 0.5f, m["z"]?.toFloat() ?: 1f)
    }.getOrNull()

    // ---------------------------------------------------------------- search

    override fun search(query: String, matchCase: Boolean): Flow<SearchProgress> = flow {
        val q = query.trim().replace(Regex("\\s+"), " ")
        withContext(Dispatchers.Main.immediate) { search = SearchState(); currentHit = -1 }
        if (q.isEmpty()) { emit(SearchProgress(emptyList(), true)); return@flow }
        state.first { it == ViewerState.Ready }
        val n = session.pageCount.value
        val results = ArrayList<SearchResult>()
        val hits = ArrayList<SearchHit>()
        val byPage = HashMap<Int, MutableList<Int>>()
        var p = 0
        var chunk = 4
        val t0 = android.os.SystemClock.uptimeMillis()
        while (p < n) {
            val end = min(n, p + chunk)
            val from = p
            val found = session.use { d ->
                val out = ArrayList<Triple<Int, List<List<RectF>>, List<Triple<String, Int, Int>>>>()
                for (i in from until end) {
                    val pg = d.loadPage(i)
                    val st = pg.toStructuredText()
                    try {
                        // Plain text first (fast); character boxes only for pages that match.
                        val plain = st.asText().orEmpty().replace(ws, " ")
                        if (!plain.contains(q, ignoreCase = !matchCase)) continue
                        val pt = PageText.of(st)
                        val hs = pt.find(q, matchCase)
                        if (hs.isNotEmpty()) {
                            out += Triple(i, hs.map { pt.rects(it, it + q.length) }, hs.map { pt.context(it, it + q.length) })
                        }
                    } finally { st.destroy(); pg.destroy() }
                }
                out
            }
            if (found.isNotEmpty()) {
                for ((page, rectsList, ctxs) in found) {
                    rectsList.forEachIndexed { k, rects ->
                        val (ctx, s, e) = ctxs[k]
                        val y = rects.firstOrNull()?.top ?: 0f
                        val heading = headingAt(page, y).first.lastOrNull()
                        byPage.getOrPut(page) { ArrayList() } += hits.size
                        hits += SearchHit(page, rects)
                        results += SearchResult(ctx, s, e, page, heading)
                    }
                }
                if (results.size == hits.size && hits.size == found.sumOf { it.second.size })
                    Log.d(TAG, "first search results after ${android.os.SystemClock.uptimeMillis() - t0} ms")
                val snapshot = SearchState(hits.toList(), byPage.mapValues { it.value.toList() })
                withContext(Dispatchers.Main.immediate) { search = snapshot }
                emit(SearchProgress(results.toList(), false))
            }
            p = end
            chunk = min(16, chunk * 2)
        }
        Log.d(TAG, "search done: ${results.size} matches in $n pages, ${android.os.SystemClock.uptimeMillis() - t0} ms")
        emit(SearchProgress(results.toList(), true))
    }

    override fun showSearchResult(index: Int) {
        val h = search.hits.getOrNull(index) ?: return
        currentHit = index
        showRegion(h.page, union(h.rects), topThird = true)
    }

    override fun clearSearch() {
        search = SearchState()
        currentHit = -1
    }

    // ---------------------------------------------------------------- selection

    suspend fun selectWord(page: Int, x: Float, y: Float): Boolean {
        val s = session.use { d ->
            val st = engine.textOnThread(d, page)
            val q = st.snapSelection(TextOps.point(x, y), TextOps.point(x, y), StructuredText.SELECT_WORDS)
                ?: return@use null
            val r = q.toRect()
            if (r.isEmpty || r.x1 - r.x0 < 0.5f) return@use null
            if (!r.contains(x, y) && (x < r.x0 - 8 || x > r.x1 + 8 || y < r.y0 - 8 || y > r.y1 + 8)) return@use null
            val a = PointF(r.x0 + 0.05f, (r.y0 + r.y1) / 2)
            val b = PointF(r.x1 - 0.05f, (r.y0 + r.y1) / 2)
            selOnThread(st, page, a, b)
        } ?: return false
        if (s.text.isBlank()) return false
        applySel(s)
        return true
    }

    suspend fun selectRange(page: Int, a: PointF, b: PointF) {
        val s = session.use { d -> selOnThread(engine.textOnThread(d, page), page, a, b) }
        if (s.rects.isNotEmpty()) applySel(s)
    }

    private fun selOnThread(st: StructuredText, page: Int, a: PointF, b: PointF): Sel {
        val pa = TextOps.point(a.x, a.y)
        val pb = TextOps.point(b.x, b.y)
        val quads = st.highlight(pa, pb).orEmpty()
        val rects = mergeLines(quads.map { val r = it.toRect(); RectF(r.x0, r.y0, r.x1, r.y1) })
        val text = st.copy(pa, pb).orEmpty()
        return Sel(page, a, b, rects, text)
    }

    private fun applySel(s: Sel) {
        sel = s
        _selection.value = DocSelection(s.text, s.page, s.rects)
    }

    override fun clearSelection() {
        sel = null
        _selection.value = null
    }

    // ---------------------------------------------------------------- content

    override suspend fun text(page: Int?): String {
        state.first { it == ViewerState.Ready }
        val n = session.pageCount.value
        val pages = if (page == null) 0 until n else page..page
        val sb = StringBuilder()
        for (i in pages) {
            if (i !in 0 until n) continue
            val t = session.use { d ->
                val pg = d.loadPage(i)
                val st = pg.toStructuredText()
                try { st.asText() } finally { st.destroy(); pg.destroy() }
            }
            if (sb.isNotEmpty()) sb.append("\n\n")
            sb.append(t.trimEnd())
        }
        return sb.toString()
    }

    override suspend fun renderPage(page: Int, widthPx: Int): Bitmap? = runCatching {
        if (session.needsPassword) return null
        val n = session.use { it.countPages() }
        if (page !in 0 until n || widthPx <= 0) return null
        val (w, h) = session.pageSize(page)
        val s = widthPx / w
        engine.render(page, s, Rect(0, 0, widthPx, max(1, (h * s).toInt())))
    }.getOrNull()

    /** A small picture of [page] for the Pages panel (cached). */
    suspend fun thumbnail(page: Int, widthPx: Int): Bitmap? {
        thumbs.get(page)?.let { if (it.width == widthPx) return it }
        val b = renderPage(page, widthPx) ?: return null
        thumbs.put(page, b)
        return b
    }

    override fun close() {
        live.remove(doc.id)
        engine.close()
        thumbs.evictAll()
        scope.cancel()
        AppGraph.scope.launch {
            runCatching { if (!session.needsPassword) engine.releaseNative() }
            PdfSessions.close(doc)
        }
    }

    /** Set by the view while it is shown: zooms in steps around the centre of the pane. */
    var zoomStep: ((Int) -> Unit)? = null

    override fun zoomBy(step: Int) { zoomStep?.invoke(step) }

    @Composable
    override fun Content(modifier: Modifier) {
        PdfContent(this, modifier)
    }

    fun pageWidthPt(i: Int) = widths.getOrElse(i) { 1f }
    fun pageHeightPt(i: Int) = heights.getOrElse(i) { 1f }

    companion object {
        const val TAG = "PdfViewer"
        const val CANT_OPEN = "It may be damaged, or it isn't a PDF."
        private val ws = Regex("\\s+")
        /** Live viewers by tab id, for the side panels. */
        val live = ConcurrentHashMap<String, PdfViewer>()

        fun union(rects: List<RectF>): RectF {
            val u = RectF(rects.firstOrNull() ?: return RectF())
            rects.forEach { u.union(it) }
            return u
        }

        /** Merges quads on the same line into one rectangle per line. */
        fun mergeLines(rects: List<RectF>): List<RectF> {
            val out = ArrayList<RectF>()
            for (r in rects) {
                val last = out.lastOrNull()
                if (last != null && kotlin.math.abs(last.centerY() - r.centerY()) < min(last.height(), r.height()) * 0.5f &&
                    r.left <= last.right + max(last.height(), 4f)
                ) last.union(r) else out += RectF(r)
            }
            return out
        }
    }
}

