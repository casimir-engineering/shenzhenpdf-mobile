package com.intuition.shenzhenpdf.pdf

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.artifex.mupdf.fitz.Cookie
import com.artifex.mupdf.fitz.DisplayList
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.Link
import com.artifex.mupdf.fitz.Matrix
import com.artifex.mupdf.fitz.Point
import com.artifex.mupdf.fitz.StructuredText
import com.artifex.mupdf.fitz.android.AndroidDrawDevice
import com.intuition.shenzhenpdf.core.AppGraph
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Page pictures are drawn on these threads, off the document's own thread, from display lists. */
@OptIn(ExperimentalCoroutinesApi::class)
internal val renderDispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(2)

internal class PageLink(val rect: RectF, val uri: String, val external: Boolean, val page: Int, val y: Float)

/** A page's display list (refcounted: rendering threads hold it while the document thread may evict it). */
internal class PageInfo(val dl: DisplayList, val x0: Float, val y0: Float, val links: List<PageLink>) {
    private val refs = AtomicInteger(1)
    fun retain() { refs.incrementAndGet() }
    fun release() { if (refs.decrementAndGet() == 0) dl.destroy() }
}

internal data class TileKey(val page: Int, val gen: Int, val scaleBits: Int, val tx: Int, val ty: Int) {
    val isPreview get() = scaleBits == -1
}

internal class Tile(val key: TileKey, val bitmap: Bitmap, val pt: RectF) {
    val bytes get() = bitmap.allocationByteCount
}

/** One rendering job the view wants: [px] is the region in page pixels at [scale] (pixels per point). */
internal data class Need(val key: TileKey, val scale: Float, val px: Rect)

internal class SearchHit(val page: Int, val rects: List<RectF>)

/**
 * The viewer's MuPDF work: display lists and structured text (on the session's thread), page pictures (render
 * threads), and the bounded picture cache (main thread).
 */
internal class Engine(val session: PdfSession, private val scope: CoroutineScope) {
    // ---- document thread only ----
    private val infos = LinkedHashMap<Int, PageInfo>(16, 0.75f, true)
    private val texts = LinkedHashMap<Int, StructuredText>(8, 0.75f, true)

    // ---- main thread ----
    /** Links of pages seen so far (filled when a page's display list is made). */
    val links = HashMap<Int, List<PageLink>>()
    private val gens = HashMap<Int, Int>()
    private var allGen = 0
    /** Bumped when pictures arrive or pages change: drawing and scheduling read it. */
    var version by mutableIntStateOf(0)

    private val tiles = LinkedHashMap<TileKey, Tile>(64, 0.75f, true)
    private val byPage = HashMap<Int, MutableList<Tile>>()
    private var bytes = 0L
    private val budget: Long = run {
        val am = AppGraph.context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        (am.memoryClass.toLong() * 1024 * 1024 / 2).coerceIn(64L shl 20, 256L shl 20)
    }
    private val jobs = HashMap<TileKey, Job>()
    private val main = Handler(Looper.getMainLooper())
    @Volatile
    private var closed = false

    fun gen(page: Int) = allGen * 100_000 + (gens[page] ?: 0)

    // ---------------------------------------------------------------- document thread

    /** The display list of [page], retained for the caller: call [PageInfo.release] when done. */
    suspend fun pageInfo(page: Int): PageInfo {
        val info = session.use { d -> infoOnThread(d, page) }
        if (!links.containsKey(page)) withContext(Dispatchers.Main.immediate) { links[page] = info.links }
        return info
    }

    private fun infoOnThread(d: Document, page: Int): PageInfo {
        infos[page]?.let { it.retain(); return it }
        val p = d.loadPage(page)
        try {
            val b = p.bounds
            val dl = p.toDisplayList()
            val ls = p.links.orEmpty().mapNotNull { l -> linkOf(d, l, b.x0, b.y0) }
            val info = PageInfo(dl, b.x0, b.y0, ls)
            infos[page] = info
            while (infos.size > 12) {
                val e = infos.entries.iterator().next()
                infos.remove(e.key)
                e.value.release()
            }
            info.retain()
            return info
        } finally {
            p.destroy()
        }
    }

    private fun linkOf(d: Document, l: Link, x0: Float, y0: Float): PageLink? = runCatching {
        val r = l.bounds
        val rect = RectF(r.x0 - x0, r.y0 - y0, r.x1 - x0, r.y1 - y0)
        val uri = l.uri ?: return null
        if (l.isExternal) PageLink(rect, uri, true, -1, 0f)
        else {
            val dest = d.resolveLinkDestination(l)
            val pg = d.pageNumberFromLocation(dest)
            if (pg < 0) null else PageLink(rect, uri, false, pg, if (dest.hasY()) dest.y else 0f)
        }
    }.getOrNull()

    /** Structured text of [page] (document thread only). */
    fun textOnThread(d: Document, page: Int): StructuredText {
        texts[page]?.let { return it }
        val p = d.loadPage(page)
        val st = try { p.toStructuredText() } finally { p.destroy() }
        texts[page] = st
        while (texts.size > 8) {
            val e = texts.entries.iterator().next()
            texts.remove(e.key)
            e.value.destroy()
        }
        return st
    }

    /** Forgets what was made from [page] (or every page when -1): annotations changed or the file was reloaded. */
    fun invalidate(page: Int) {
        if (page < 0) { allGen++; gens.clear(); links.clear() } else { gens[page] = (gens[page] ?: 0) + 1; links.remove(page) }
        version++
        scope.launch {
            session.use {
                if (page < 0) {
                    infos.values.forEach { it.release() }; infos.clear()
                    texts.values.forEach { it.destroy() }; texts.clear()
                } else {
                    infos.remove(page)?.release()
                    texts.remove(page)?.destroy()
                }
            }
        }
    }

    // ---------------------------------------------------------------- rendering

    /** Draws [px] of [page] at [scale] pixels per point into a new bitmap. */
    suspend fun render(page: Int, scale: Float, px: Rect): Bitmap {
        val info = pageInfo(page)
        try {
            return withContext(renderDispatcher) {
                val bmp = Bitmap.createBitmap(px.width(), px.height(), Bitmap.Config.ARGB_8888)
                val cookie = Cookie()
                val done = AtomicBoolean(false)
                val h = coroutineContext[Job]?.invokeOnCompletion {
                    synchronized(done) { if (!done.get()) cookie.abort() }
                }
                try {
                    val dev = AndroidDrawDevice(bmp, px.left, px.top)
                    try {
                        info.dl.run(dev, Matrix(scale, 0f, 0f, scale, -info.x0 * scale, -info.y0 * scale), cookie)
                        dev.close()
                    } finally {
                        dev.destroy()
                    }
                } finally {
                    synchronized(done) { done.set(true); cookie.destroy() }
                    h?.dispose()
                }
                ensureActive()
                bmp.prepareToDraw()
                bmp
            }
        } finally {
            info.release()
        }
    }

    /** Pictures of [page] to draw, back to front. */
    fun tilesOf(page: Int): List<Tile> = byPage[page].orEmpty()

    /** Starts what [needs] lists (in that order) and stops work nobody needs any more. Main thread. */
    fun schedule(needs: List<Need>) {
        if (closed) return
        val wanted = HashSet<TileKey>(needs.size * 2)
        needs.forEach { wanted += it.key }
        val it = jobs.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (e.key !in wanted) { e.value.cancel(); it.remove() }
        }
        for (n in needs) {
            if (tiles[n.key] != null || jobs.containsKey(n.key)) continue
            val job = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    val bmp = render(n.key.page, n.scale, n.px)
                    val pt = RectF(n.px.left / n.scale, n.px.top / n.scale, n.px.right / n.scale, n.px.bottom / n.scale)
                    if (closed) bmp.recycle() else put(Tile(n.key, bmp, pt))
                } catch (_: Throwable) {
                } finally {
                    val me = coroutineContext[Job]
                    if (jobs[n.key] === me) jobs.remove(n.key)
                    if (!closed && jobs.keys.none { it.page == n.key.page }) trimStale(n.key.page)
                }
            }
            jobs[n.key] = job
            job.start()
        }
    }

    fun has(key: TileKey) = tiles[key] != null

    private fun put(t: Tile) {
        tiles.put(t.key, t)?.let { drop(it) }
        val list = byPage.getOrPut(t.key.page) { ArrayList() }
        list += t
        list.sortWith(compareBy({ !it.key.isPreview }, { it.key.gen }, { it.bitmap.width.toLong() * it.bitmap.height }))
        bytes += t.bytes
        while (bytes > budget && tiles.size > 1) {
            val e = tiles.entries.iterator().next()
            if (e.value === t) break
            tiles.remove(e.key)
            drop(e.value)
        }
        version++
    }

    private fun drop(t: Tile) {
        byPage[t.key.page]?.let { it.remove(t); if (it.isEmpty()) byPage.remove(t.key.page) }
        bytes -= t.bytes
        // The last frame may still be drawing it: recycle a moment later.
        main.postDelayed({ t.bitmap.recycle() }, 1500)
    }

    /** Drops pictures not drawn at the current generation, once replacements exist (keeps memory for new ones). */
    fun trimStale(page: Int) {
        val g = gen(page)
        val list = byPage[page] ?: return
        if (list.none { it.key.gen == g }) return
        list.filter { it.key.gen != g }.forEach { tiles.remove(it.key); drop(it) }
    }

    fun close() {
        closed = true
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        tiles.values.toList().forEach { drop(it) }
        tiles.clear()
        byPage.clear()
    }

    /** Frees the display lists and text kept on the document's thread (after [close], before the session closes). */
    suspend fun releaseNative() {
        session.use {
            infos.values.forEach { it.release() }; infos.clear()
            texts.values.forEach { it.destroy() }; texts.clear()
        }
    }

    // ---------------------------------------------------------------- needs

    companion object {
        const val TILE = 1024
        const val WHOLE_MAX = 4_200_000f

        fun previewWidth(viewW: Float) = (viewW / 3f).coerceIn(200f, 480f)

        /** What the view should have drawn now, most urgent first. */
        fun needs(vp: Viewport, engine: Engine): List<Need> {
            val l = vp.layout ?: return emptyList()
            if (l.n == 0) return emptyList()
            val vis = vp.visibleRange()
            val out = ArrayList<Need>()
            val pw = previewWidth(l.viewW)
            fun preview(i: Int) {
                val s = pw / l.widths[i]
                val px = Rect(0, 0, max(1, (l.widths[i] * s).roundToInt()), max(1, (l.heights[i] * s).roundToInt()))
                out += Need(TileKey(i, engine.gen(i), -1, 0, 0), s, px)
            }
            for (i in vis) preview(i)
            val r = RectF()
            val centerY = l.viewH / 2
            val tileNeeds = ArrayList<Pair<Float, Need>>()
            for (i in vis) {
                val s = l.baseScale(i) * vp.settledZoom
                val pwPx = l.widths[i] * s
                val phPx = l.heights[i] * s
                if (pwPx <= pw * 1.05f) continue
                val gen = engine.gen(i)
                val bits = s.toRawBits()
                if (pwPx * phPx <= WHOLE_MAX) {
                    tileNeeds += 0f to Need(TileKey(i, gen, bits, 0, 0), s, Rect(0, 0, ceil(pwPx).toInt(), ceil(phPx).toInt()))
                    continue
                }
                vp.pageRect(i, r)
                val ss = vp.screenScale(i)
                // Visible part of the page, in points, with a margin of half a screen.
                val mx = l.viewW / 2
                val my = l.viewH / 2
                val vx0 = ((max(r.left, -mx) - r.left) / ss).coerceAtLeast(0f)
                val vy0 = ((max(r.top, -my) - r.top) / ss).coerceAtLeast(0f)
                val vx1 = ((min(r.right, l.viewW + mx) - r.left) / ss).coerceAtMost(l.widths[i])
                val vy1 = ((min(r.bottom, l.viewH + my) - r.top) / ss).coerceAtMost(l.heights[i])
                if (vx1 <= vx0 || vy1 <= vy0) continue
                val tx0 = floor(vx0 * s / TILE).toInt()
                val tx1 = floor((vx1 * s - 1) / TILE).toInt()
                val ty0 = floor(vy0 * s / TILE).toInt()
                val ty1 = floor((vy1 * s - 1) / TILE).toInt()
                val maxW = ceil(pwPx).toInt()
                val maxH = ceil(phPx).toInt()
                for (ty in ty0..ty1) for (tx in tx0..tx1) {
                    val px = Rect(tx * TILE, ty * TILE, min(maxW, (tx + 1) * TILE), min(maxH, (ty + 1) * TILE))
                    if (px.width() <= 0 || px.height() <= 0) continue
                    val cy = r.top + (px.exactCenterY() / s) * ss
                    val onScreen = cy > -TILE && cy < l.viewH + TILE
                    tileNeeds += (if (onScreen) 0f else 1e6f) + kotlin.math.abs(cy - centerY) to
                        Need(TileKey(i, gen, bits, tx, ty), s, px)
                }
            }
            tileNeeds.sortBy { it.first }
            tileNeeds.forEach { out += it.second }
            if (!vis.isEmpty()) {
                for (i in (vis.last + 1)..min(l.n - 1, vis.last + 2)) preview(i)
                for (i in max(0, vis.first - 2) until vis.first) preview(i)
            }
            return out
        }
    }
}

/** Search helpers on the document thread. */
internal object TextOps {
    fun search(st: StructuredText, query: String, matchCase: Boolean): Array<Array<com.artifex.mupdf.fitz.Quad>> =
        st.search(query, if (matchCase) StructuredText.SEARCH_EXACT else StructuredText.SEARCH_IGNORE_CASE) ?: emptyArray()

    /** Lines of a hit merged into one rectangle each, in page points relative to the page's origin. */
    fun rects(quads: Array<com.artifex.mupdf.fitz.Quad>, x0: Float, y0: Float): List<RectF> =
        quads.map { q -> val r = q.toRect(); RectF(r.x0 - x0, r.y0 - y0, r.x1 - x0, r.y1 - y0) }

    /** Snippets around each occurrence of [query] in [text], in order (best effort to match MuPDF's hits). */
    fun contexts(text: String, query: String, matchCase: Boolean, count: Int): List<Triple<String, Int, Int>> {
        val flat = text.replace('\n', ' ').replace(Regex("\\s+"), " ")
        val q = query.trim().replace(Regex("\\s+"), " ")
        val out = ArrayList<Triple<String, Int, Int>>()
        var from = 0
        while (out.size < count) {
            val at = flat.indexOf(q, from, ignoreCase = !matchCase)
            if (at < 0) break
            var s = max(0, at - 40)
            var e = min(flat.length, at + q.length + 60)
            if (s > 0) { val sp = flat.indexOf(' ', s); if (sp in s until at) s = sp + 1 }
            if (e < flat.length) { val sp = flat.lastIndexOf(' ', e); if (sp > at + q.length) e = sp }
            val pre = if (s > 0) "…" else ""
            val post = if (e < flat.length) "…" else ""
            val ctx = pre + flat.substring(s, e) + post
            val ms = pre.length + (at - s)
            out += Triple(ctx, ms, ms + q.length)
            from = at + max(1, q.length)
        }
        while (out.size < count) out += Triple(q, 0, q.length)
        return out
    }

    fun point(x: Float, y: Float) = Point(x, y)
}
