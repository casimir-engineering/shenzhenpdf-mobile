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
import com.artifex.mupdf.fitz.ColorSpace
import com.artifex.mupdf.fitz.Cookie
import com.artifex.mupdf.fitz.DisplayListDevice
import com.artifex.mupdf.fitz.PDFAnnotation
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.Path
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

    /**
     * E-ink (DESIGN.md § 25): commented words get a black underline in place of the amber tint. Set from the main
     * thread; the viewer invalidates every page when it changes.
     */
    @Volatile
    var underlineComments = false

    // ---------------------------------------------------------------- document thread

    /** The display list of [page], retained for the caller: call [PageInfo.release] when done. */
    suspend fun pageInfo(page: Int): PageInfo {
        val info = session.use { d -> infoOnThread(d, page) }
        if (!links.containsKey(page)) withContext(Dispatchers.Main.immediate) { links[page] = info.links }
        return info
    }

    private var cacheGen = -1

    /** Drops what was made from an earlier opening of the document (it was saved or reloaded since). */
    private fun checkGen() {
        if (cacheGen == session.openGeneration) return
        cacheGen = session.openGeneration
        infos.values.forEach { it.release() }; infos.clear()
        texts.values.forEach { it.destroy() }; texts.clear()
    }

    private fun infoOnThread(d: Document, page: Int): PageInfo {
        checkGen()
        infos[page]?.let { it.retain(); return it }
        val p = d.loadPage(page)
        try {
            val b = p.bounds
            val dl = (if (underlineComments) underlined(p, b) else null) ?: p.toDisplayList()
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

    /** The page with each comment's highlight drawn as a black underline; null when the page has no comment. */
    private fun underlined(p: com.artifex.mupdf.fitz.Page, b: com.artifex.mupdf.fitz.Rect): DisplayList? {
        val annots = (p as? PDFPage)?.annotations.orEmpty()
        val comments = annots.filter {
            runCatching { it.type == PDFAnnotation.TYPE_HIGHLIGHT && !it.contents.isNullOrEmpty() &&
                it.flags and PDFAnnotation.IS_HIDDEN == 0 }.getOrDefault(false)
        }
        if (comments.isEmpty()) return null
        val dl = DisplayList(b)
        val dev = DisplayListDevice(dl)
        try {
            val m = Matrix()
            p.runPageContents(dev, m, null)
            for (a in annots) if (a !in comments) a.run(dev, m, null)
            p.runPageWidgets(dev, m, null)
            val path = Path()
            for (a in comments) for (i in 0 until a.quadPointCount) {
                val r = a.getQuadPoint(i).toRect()
                val t = ((r.y1 - r.y0) * 0.08f).coerceIn(1f, 2f)
                path.moveTo(r.x0, r.y1 - t); path.lineTo(r.x1, r.y1 - t); path.lineTo(r.x1, r.y1); path.lineTo(r.x0, r.y1)
                path.closePath()
            }
            dev.fillPath(path, false, m, ColorSpace.DeviceGray, floatArrayOf(0f), 1f, 0)
            dev.close()
        } finally {
            dev.destroy()
        }
        return dl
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
        checkGen()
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

    /**
     * Pictures of [page] to draw, back to front: the quick preview, then pictures at other zooms (sharpest last), then
     * the ones at the zoom the view asks for now, so a leftover picture at a lower zoom never covers a sharp one.
     */
    fun tilesOf(page: Int): List<Tile> {
        val list = byPage[page] ?: return emptyList()
        val bits = wantedScale[page] ?: return list
        if (list.none { it.key.scaleBits == bits }) return list
        return list.filter { it.key.scaleBits != bits } + list.filter { it.key.scaleBits == bits }
    }

    /** The scale (raw bits) of the sharp pictures each page wants now. */
    private val wantedScale = HashMap<Int, Int>()
    private var wanted: Set<TileKey> = emptySet()

    /** Starts what [needs] lists (in that order) and stops work nobody needs any more. Main thread. */
    fun schedule(needs: List<Need>) {
        if (closed) return
        // Keep what is asked for within the memory budget (needs come most urgent first): beyond it, pictures
        // would push each other out and be drawn again forever.
        val take = ArrayList<Need>(needs.size)
        var sum = 0L
        for (n in needs) {
            val b = n.px.width().toLong() * n.px.height() * 4
            if (!n.key.isPreview && sum + b > budget * 3 / 4) continue
            sum += b
            take += n
        }
        val wanted = HashSet<TileKey>(take.size * 2)
        take.forEach { wanted += it.key }
        this.wanted = wanted
        wantedScale.clear()
        take.forEach { if (!it.key.isPreview) wantedScale[it.key.page] = it.key.scaleBits }
        val it = jobs.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (e.key !in wanted) { e.value.cancel(); it.remove() }
        }
        for (n in take) {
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

    private val createdAt = android.os.SystemClock.uptimeMillis()
    private var firstShown = false

    private fun put(t: Tile) {
        if (!firstShown) {
            firstShown = true
            android.util.Log.d("PdfViewer", "first page picture after ${android.os.SystemClock.uptimeMillis() - createdAt} ms")
        }
        tiles.put(t.key, t)?.let { drop(it) }
        val list = byPage.getOrPut(t.key.page) { ArrayList() }
        list += t
        list.sortWith(compareBy({ !it.key.isPreview }, { it.key.gen }, { Float.fromBits(it.key.scaleBits) }))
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

    /**
     * Once the page's wanted pictures are all drawn: drops pictures of an earlier generation, and sharp pictures at
     * another zoom (the quick preview stays), which keeps memory for the ones in view.
     */
    fun trimStale(page: Int) {
        val g = gen(page)
        val list = byPage[page] ?: return
        if (list.none { it.key.gen == g }) return
        val bits = wantedScale[page]
        val done = bits != null && wanted.none { it.page == page && !tiles.containsKey(it) }
        list.filter { it.key.gen != g || (done && !it.key.isPreview && it.key.scaleBits != bits && it.key !in wanted) }
            .forEach { tiles.remove(it.key); drop(it) }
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
            val centerX = l.viewW / 2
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
                    val cx = r.left + (px.exactCenterX() / s) * ss
                    val cy = r.top + (px.exactCenterY() / s) * ss
                    val onScreen = cx > -TILE / 2 && cx < l.viewW + TILE / 2 && cy > -TILE / 2 && cy < l.viewH + TILE / 2
                    tileNeeds += (if (onScreen) 0f else 1e6f) + kotlin.math.hypot(cx - centerX, cy - centerY) to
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

/** A page's text with a box per character (page points), for search. Built on the document thread. */
internal class PageText(val text: String, private val boxes: Array<RectF?>, private val lines: IntArray) {
    /** Start indices of [q] (already whitespace-collapsed) in [text]. */
    fun find(q: String, matchCase: Boolean): List<Int> {
        if (q.isEmpty()) return emptyList()
        val out = ArrayList<Int>()
        var from = 0
        while (true) {
            val at = text.indexOf(q, from, ignoreCase = !matchCase)
            if (at < 0) break
            out += at
            from = at + q.length
        }
        return out
    }

    /** One rectangle per line for characters [start, end). */
    fun rects(start: Int, end: Int): List<RectF> {
        val out = ArrayList<RectF>()
        var line = -1
        for (i in start until min(end, boxes.size)) {
            val b = boxes[i] ?: continue
            if (lines[i] != line || out.isEmpty()) { out += RectF(b); line = lines[i] } else out.last().union(b)
        }
        return out
    }

    /** Text around [start, end) for a result list, and where the match sits in it. */
    fun context(start: Int, end: Int): Triple<String, Int, Int> {
        var s = max(0, start - 40)
        var e = min(text.length, end + 60)
        if (s > 0) { val sp = text.indexOf(' ', s); if (sp in s until start) s = sp + 1 }
        if (e < text.length) { val sp = text.lastIndexOf(' ', e); if (sp > end) e = sp }
        val pre = if (s > 0) "…" else ""
        val post = if (e < text.length) "…" else ""
        val ms = pre.length + (start - s)
        return Triple(pre + text.substring(s, e) + post, ms, ms + (end - start))
    }

    companion object {
        /**
         * Reads [st] into one string: lines joined by a space, runs of white space collapsed. (MuPDF 1.28's own
         * StructuredText.search aborts in its JNI layer, so search is done here.)
         */
        fun of(st: StructuredText): PageText {
            val sb = StringBuilder()
            val boxes = ArrayList<RectF?>()
            val lines = ArrayList<Int>()
            var line = 0
            for (b in st.blocks.orEmpty()) {
                for (l in b.lines.orEmpty()) {
                    for (c in l.chars.orEmpty()) {
                        val ws = Character.isWhitespace(c.c) || Character.isSpaceChar(c.c)
                        if (ws) {
                            if (sb.isNotEmpty() && sb.last() != ' ') { sb.append(' '); boxes += null; lines += line }
                            continue
                        }
                        val r = c.quad.toRect()
                        val box = RectF(r.x0, r.y0, r.x1, r.y1)
                        for (ch in Character.toChars(c.c)) { sb.append(ch); boxes += box; lines += line }
                    }
                    if (sb.isNotEmpty() && sb.last() != ' ') { sb.append(' '); boxes += null; lines += line }
                    line++
                }
            }
            return PageText(sb.toString(), boxes.toTypedArray(), lines.toIntArray())
        }

        fun normalize(q: String) = q.trim().replace(Regex("\\s+"), " ")
    }
}

internal object TextOps {
    fun point(x: Float, y: Float) = Point(x, y)
}
