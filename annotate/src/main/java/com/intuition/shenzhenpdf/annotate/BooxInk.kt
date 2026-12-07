package com.intuition.shenzhenpdf.annotate

import android.graphics.Rect
import android.os.Build
import android.util.Log
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import com.onyx.android.sdk.data.note.TouchPoint
import com.onyx.android.sdk.pen.RawInputCallback
import com.onyx.android.sdk.pen.TouchHelper
import com.onyx.android.sdk.pen.data.TouchPointList
import kotlinx.coroutines.delay
import org.lsposed.hiddenapibypass.HiddenApiBypass
import kotlin.math.roundToInt

/** Where a page sits in the host view (pixels) and its scale (pixels per point), for mapping raw pen points. */
data class PageBox(val left: Float, val top: Float, val width: Float, val height: Float, val scale: Float)

/** Whether this is an Onyx (Boox) device, the only place the Onyx pen SDK is ever called. */
object Boox {
    val isOnyx: Boolean by lazy {
        Build.MANUFACTURER.equals("ONYX", true) || Build.BRAND.equals("ONYX", true) || Build.BRAND.equals("BOOX", true)
    }

    /** Set when the Onyx SDK failed here; the normal pen path is used from then on. */
    @Volatile var failed = false
}

/**
 * Boox raw drawing for Annotate's pen: the Onyx SDK draws the ink on the e-ink panel as the pen moves (far
 * faster than an app can), and hands us the finished stroke, which becomes the same ink annotation as anywhere
 * else. Only composed when [Boox.isOnyx]. Other tools (highlighter, shapes, eraser, text) use the normal path:
 * raw drawing is off while they are chosen.
 */
@Composable
internal fun BooxRawDrawing(st: DocAnnotations) {
    if (Boox.failed) return
    val view = LocalView.current
    val tool by st.tool.collectAsState()
    val color by st.penColor.collectAsState()
    val width by st.penWidth.collectAsState()
    val tray by st.trayOpen.collectAsState()
    val boxesVersion by st.pageBoxesVersion.collectAsState()

    val holder = remember(view) { BooxHolder(view, st) }
    DisposableEffect(holder) { onDispose { holder.close() } }

    LaunchedEffect(tool, color, width, boxesVersion, tray) {
        // Pages moved (scroll, zoom): stop, let them settle, then draw again within the new page rectangles.
        holder.enable(false)
        delay(250)
        // The tray floats over the pages: no raw drawing while it is open (it would draw under it).
        holder.configure(tool == Tool.PEN && !tray, color, width)
    }
}

private class BooxHolder(val view: View, val st: DocAnnotations) {
    private var helper: TouchHelper? = null
    private var strokeWidthPt = 2f

    private val callback = object : RawInputCallback() {
        override fun onBeginRawDrawing(b: Boolean, p: TouchPoint) { st.stylusSeen() }
        override fun onEndRawDrawing(b: Boolean, p: TouchPoint) { st.stylusSeen() }
        override fun onRawDrawingTouchPointMoveReceived(p: TouchPoint) {}
        override fun onRawDrawingTouchPointListReceived(list: TouchPointList) {
            val pts = list.points ?: return
            if (pts.isEmpty()) return
            view.post { addStroke(pts) }
        }
        override fun onBeginRawErasing(b: Boolean, p: TouchPoint) { st.stylusSeen() }
        override fun onEndRawErasing(b: Boolean, p: TouchPoint) {}
        override fun onRawErasingTouchPointMoveReceived(p: TouchPoint) {}
        override fun onRawErasingTouchPointListReceived(list: TouchPointList) {
            val pts = list.points ?: return
            view.post { erase(pts) }
        }
    }

    private fun pageAt(x: Float, y: Float): Pair<Int, PageBox>? =
        st.pageBoxes.entries.firstOrNull { (_, b) ->
            x >= b.left && x <= b.left + b.width && y >= b.top && y <= b.top + b.height
        }?.let { it.key to it.value }

    private fun addStroke(pts: List<TouchPoint>) {
        val (page, box) = pageAt(pts[0].x, pts[0].y) ?: return
        // Onyx reports raw pressure (0..4095) on some models and 0..1 on others.
        val norm = if (pts.maxOf { it.pressure } > 1.5f) 4095f else 1f
        val ink = pts.map { InkPoint((it.x - box.left) / box.scale, (it.y - box.top) / box.scale, (it.pressure / norm).coerceIn(0f, 1f)) }
        st.add(page, Mark.Ink(listOf(ink), st.penColor.value, strokeWidthPt))
    }

    private fun erase(pts: List<TouchPoint>) {
        val first = pts.firstOrNull() ?: return
        val (page, box) = pageAt(first.x, first.y) ?: return
        st.beginErase(page)
        var last: TouchPoint? = null
        for (p in pts) {
            val l = last
            if (l != null && kotlin.math.hypot(p.x - l.x, p.y - l.y) < 6f) continue
            last = p
            st.eraseAt(page, (p.x - box.left) / box.scale, (p.y - box.top) / box.scale, 6f / box.scale + 2f)
        }
        st.endErase()
    }

    fun configure(pen: Boolean, color: Int, widthPt: Float) {
        if (Boox.failed) return
        try {
            strokeWidthPt = widthPt
            val boxes = st.pageBoxes.values.toList()
            if (!pen || boxes.isEmpty()) { enable(false); return }
            val h = helper ?: run {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) HiddenApiBypass.addHiddenApiExemptions("")
                TouchHelper.create(view, callback).also { helper = it }
            }
            val vw = view.width; val vh = view.height
            val limits = boxes.mapNotNull { b ->
                val r = Rect(
                    b.left.roundToInt().coerceAtLeast(0), b.top.roundToInt().coerceAtLeast(0),
                    (b.left + b.width).roundToInt().coerceAtMost(vw), (b.top + b.height).roundToInt().coerceAtMost(vh),
                )
                r.takeIf { it.width() > 0 && it.height() > 0 }
            }
            if (limits.isEmpty()) { enable(false); return }
            val scale = boxes.first().scale
            h.setStrokeWidth(widthPt * scale)
            h.setStrokeColor(color)
            h.setStrokeStyle(TouchHelper.STROKE_STYLE_FOUNTAIN)
            h.setLimitRect(limits, st.excludeRects.toList())
            if (!h.isRawDrawingCreated) h.openRawDrawing()
            h.enableSideBtnErase(true)
            h.setRawDrawingEnabled(true)
        } catch (t: Throwable) {
            Log.e("BooxInk", "Onyx raw drawing unavailable, using the normal pen path", t)
            Boox.failed = true
            runCatching { helper?.closeRawDrawing() }
            helper = null
        }
    }

    fun enable(on: Boolean) {
        runCatching { helper?.setRawDrawingEnabled(on) }
    }

    fun close() {
        runCatching { helper?.setRawDrawingEnabled(false); helper?.closeRawDrawing() }
        helper = null
    }
}
