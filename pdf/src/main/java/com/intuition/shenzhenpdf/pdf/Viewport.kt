package com.intuition.shenzhenpdf.pdf

import android.graphics.RectF
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlin.math.max
import kotlin.math.min

internal const val MIN_ZOOM = 0.25f
internal const val MAX_ZOOM = 8f

/**
 * Where every page sits at zoom 1, in screen pixels ("content" space). Vertical: pages one under the other, each
 * fitted to the view's width, with [padTop] above the first and [padBottom] below the last (room for the reading
 * bars that overlay the pane). Paged: one slot per page, side by side, each page fitted inside its slot between
 * [padTop] and [padBottom].
 */
internal class PageLayout(
    val widths: FloatArray,
    val heights: FloatArray,
    val viewW: Float,
    val viewH: Float,
    val paged: Boolean,
    gap: Float,
    val padTop: Float = 0f,
    val padBottom: Float = 0f,
) {
    val n = widths.size
    val left = FloatArray(n)
    val top = FloatArray(n)
    val w = FloatArray(n)
    val h = FloatArray(n)
    val contentW: Float
    val contentH: Float

    init {
        if (!paged) {
            var y = padTop
            for (i in 0 until n) {
                w[i] = viewW
                h[i] = viewW * heights[i] / widths[i]
                left[i] = 0f
                top[i] = y
                y += h[i] + gap
            }
            contentW = viewW
            contentH = max(0f, y - gap + padBottom)
        } else {
            val m = gap
            val availH = max(1f, viewH - padTop - padBottom)
            for (i in 0 until n) {
                val s = min((viewW - 2 * m) / widths[i], (availH - 2 * m) / heights[i])
                w[i] = widths[i] * s
                h[i] = heights[i] * s
                left[i] = i * viewW + (viewW - w[i]) / 2
                top[i] = padTop + (availH - h[i]) / 2
            }
            contentW = n * viewW
            contentH = viewH
        }
    }

    /** Pixels per point at zoom 1. */
    fun baseScale(i: Int) = w[i] / widths[i]

    fun pageAtY(y: Float): Int {
        var lo = 0
        var hi = n - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (top[mid] <= y) lo = mid else hi = mid - 1
        }
        return lo
    }

    fun pageAtX(x: Float) = (x / viewW).toInt().coerceIn(0, n - 1)
}

/** Where a place in the document is, independent of the view's size: restores it after a resize or a reopen. */
internal data class Anchor(val page: Int, val yFrac: Float, val xFrac: Float, val zoom: Float)

/** Scroll and zoom of the document view. Compose state: drawing reads it, gestures write it. */
internal class Viewport {
    var layout by mutableStateOf<PageLayout?>(null)
    var zoom by mutableFloatStateOf(1f)
    /** The zoom tiles are drawn at; follows [zoom] once a pinch ends. */
    var settledZoom by mutableFloatStateOf(1f)
    var scrollX by mutableFloatStateOf(0f)
    var scrollY by mutableFloatStateOf(0f)

    val viewW get() = layout?.viewW ?: 0f
    val viewH get() = layout?.viewH ?: 0f

    /**
     * Height of the content on screen at [z]. Scrolling, the room kept above the first page and below the last (for
     * the reading bars) stays the same at every zoom; only the pages scale.
     */
    private fun heightAt(l: PageLayout, z: Float) =
        if (l.paged) l.contentH * z else (l.contentH - l.padTop - l.padBottom) * z + l.padTop + l.padBottom

    fun offX(z: Float = zoom) = layout?.let { max(0f, (it.viewW - it.contentW * z) / 2) } ?: 0f
    fun offY(z: Float = zoom) = layout?.let {
        (if (it.paged) 0f else it.padTop * (1 - z)) + max(0f, (it.viewH - heightAt(it, z)) / 2)
    } ?: 0f
    fun maxX() = layout?.let { max(0f, it.contentW * zoom - it.viewW) } ?: 0f
    fun maxY() = layout?.let { max(0f, heightAt(it, zoom) - it.viewH) } ?: 0f

    fun clamp() {
        scrollX = scrollX.coerceIn(0f, maxX())
        scrollY = scrollY.coerceIn(0f, maxY())
    }

    /** Scrolls by ([dx], [dy]) screen pixels; returns what was actually moved. */
    fun panBy(dx: Float, dy: Float): Offset {
        val ox = scrollX
        val oy = scrollY
        scrollX = (scrollX + dx).coerceIn(0f, maxX())
        scrollY = (scrollY + dy).coerceIn(0f, maxY())
        return Offset(scrollX - ox, scrollY - oy)
    }

    /** Sets the zoom keeping the content under [focus] (screen pixels) where it is. */
    fun zoomAt(z: Float, focus: Offset) {
        val z0 = zoom
        val cx = (focus.x - offX(z0) + scrollX) / z0
        val cy = (focus.y - offY(z0) + scrollY) / z0
        zoom = z.coerceIn(MIN_ZOOM, MAX_ZOOM)
        scrollX = cx * zoom + offX(zoom) - focus.x
        scrollY = cy * zoom + offY(zoom) - focus.y
        clamp()
    }

    fun toContent(screen: Offset) =
        Offset((screen.x - offX() + scrollX) / zoom, (screen.y - offY() + scrollY) / zoom)

    fun pageRect(i: Int, out: RectF = RectF()): RectF {
        val l = layout ?: return out.apply { setEmpty() }
        val ox = offX() - scrollX
        val oy = offY() - scrollY
        out.set(
            l.left[i] * zoom + ox, l.top[i] * zoom + oy,
            (l.left[i] + l.w[i]) * zoom + ox, (l.top[i] + l.h[i]) * zoom + oy,
        )
        return out
    }

    /** Screen pixels per point on page [i] now. */
    fun screenScale(i: Int) = layout?.let { it.baseScale(i) * zoom } ?: 1f

    fun visibleRange(): IntRange {
        val l = layout ?: return IntRange.EMPTY
        if (l.n == 0) return IntRange.EMPTY
        return if (!l.paged) {
            val y0 = (scrollY - offY()) / zoom
            val y1 = y0 + l.viewH / zoom
            l.pageAtY(y0)..l.pageAtY(y1)
        } else {
            val x0 = (scrollX - offX()) / zoom
            val x1 = x0 + l.viewW / zoom
            l.pageAtX(x0)..l.pageAtX(x1)
        }
    }

    /** The page the person is reading: the one under the middle of the view. */
    fun currentPage(): Int {
        val l = layout ?: return 0
        if (l.n == 0) return 0
        val c = toContent(Offset(l.viewW / 2, l.viewH * if (l.paged) 0.5f else 0.4f))
        return if (l.paged) l.pageAtX(c.x) else l.pageAtY(c.y)
    }

    fun anchor(): Anchor {
        val l = layout ?: return Anchor(0, 0f, 0.5f, zoom)
        if (l.n == 0) return Anchor(0, 0f, 0.5f, zoom)
        val c = toContent(Offset(0f, 0f))
        val center = toContent(Offset(l.viewW / 2, l.viewH / 2))
        return if (!l.paged) {
            val p = l.pageAtY(c.y)
            Anchor(p, ((c.y - l.top[p]) / l.h[p]).coerceIn(-0.1f, 1f), (center.x / l.contentW).coerceIn(0f, 1f), zoom)
        } else {
            val p = l.pageAtX(center.x)
            Anchor(p, ((center.y - l.top[p]) / l.h[p]).coerceIn(0f, 1f), ((center.x - p * l.viewW) / l.viewW).coerceIn(0f, 1f), zoom)
        }
    }

    fun restore(a: Anchor) {
        val l = layout ?: return
        if (l.n == 0) return
        val p = a.page.coerceIn(0, l.n - 1)
        zoom = a.zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        settledZoom = zoom
        if (!l.paged) {
            scrollY = (l.top[p] + a.yFrac * l.h[p]) * zoom + offY()
            scrollX = a.xFrac * l.contentW * zoom - l.viewW / 2 + offX()
        } else {
            scrollX = (p * l.viewW + a.xFrac * l.viewW) * zoom - l.viewW / 2 + offX()
            scrollY = (l.top[p] + a.yFrac * l.h[p]) * zoom - l.viewH / 2 + offY()
        }
        clamp()
    }

    /** Puts point ([x], [y]) of page [p], in points, at [screenY] from the top (vertical) or centred (paged). */
    fun showPoint(p: Int, x: Float, y: Float, screenY: Float) {
        val l = layout ?: return
        if (l.n == 0) return
        val s = l.baseScale(p)
        val cx = l.left[p] + x * s
        val cy = l.top[p] + y * s
        scrollY = cy * zoom + offY() - screenY
        scrollX = cx * zoom + offX() - l.viewW / 2
        if (l.paged && zoom <= 1.01f) {
            scrollX = (p * l.viewW) * zoom + offX()
            scrollY = 0f
        }
        clamp()
    }

    /** Scroll position that centres page [p]'s slot (paged mode). */
    fun slotScrollX(p: Int): Float {
        val l = layout ?: return 0f
        return ((p * l.viewW + l.viewW / 2) * zoom - l.viewW / 2 + offX()).coerceIn(0f, maxX())
    }
}
