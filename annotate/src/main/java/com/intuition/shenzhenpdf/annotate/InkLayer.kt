package com.intuition.shenzhenpdf.annotate

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import com.intuition.shenzhenpdf.pdf.PageOverlayScope
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

internal fun PointerInputChange.isPen() = type == PointerType.Stylus || type == PointerType.Eraser

/** Annotate mode's layer over one page: draws what is being drawn and turns pen input into annotations. */
@Composable
internal fun PageOverlayScope.InkLayer() {
    val st = remember(doc.id) { DocAnnotations.of(doc) }
    val tool by st.tool.collectAsState()
    val penColor by st.penColor.collectAsState()
    val hlColor by st.highlightColor.collectAsState()
    val penWidth by st.penWidth.collectAsState()
    val hlWidth by st.highlightWidth.collectAsState()
    // Read inside the gesture loop, not a key of it: the first stylus touch flips it, mid-stroke.
    val withFinger by rememberUpdatedState(FingerMode.draws.collectAsState(false).value)
    val slop = LocalViewConfiguration.current.touchSlop
    val page = pageIndex

    // What is being drawn right now, in page points.
    val current = remember { mutableStateListOf<InkPoint>() }
    var currentTool by remember { mutableStateOf<Tool?>(null) }
    var eraserAt by remember { mutableStateOf<Offset?>(null) }
    var textAt by remember { mutableStateOf<Offset?>(null) }

    DisposableEffect(page) { onDispose { st.setPageBox(page, null) } }

    Canvas(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { c ->
                val o = c.positionInRoot()
                st.setPageBox(page, PageBox(o.x, o.y, c.size.width.toFloat(), c.size.height.toFloat(), scale))
            }
            .pointerInput(tool, scale, page) {
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent()
                        if (ev.changes.any { it.isPen() }) st.stylusSeen()
                        if (ev.type != PointerEventType.Press) {
                            // A palm resting while the pen is near must not scroll the page.
                            if (st.palmActive()) ev.changes.filter { !it.isPen() }.forEach { it.consume() }
                            continue
                        }
                        val down = ev.changes.firstOrNull { it.pressed && !it.previousPressed } ?: continue
                        st.trayOpen.value = false
                        val pen = down.isPen()
                        if (!pen && st.palmActive()) { down.consume(); continue }
                        val draws = pen || withFinger
                        if (!draws && tool != Tool.TEXT) continue
                        val eraser = down.type == PointerType.Eraser || ev.buttons.isSecondaryPressed ||
                            ev.buttons.isTertiaryPressed
                        val t = if (eraser) Tool.ERASER else tool

                        if (t == Tool.TEXT) {
                            // A tap (pen or finger) places a text box; a drag is left to scrolling.
                            val start = down.position
                            var tap = false
                            while (true) {
                                val e = awaitPointerEvent()
                                val c = e.changes.firstOrNull { it.id == down.id } ?: break
                                if ((c.position - start).getDistance() > slop) break
                                if (!c.pressed) { c.consume(); tap = true; break }
                            }
                            if (tap) textAt = viewToPage(start)
                            continue
                        }
                        if (!draws) continue

                        down.consume()
                        current.clear()
                        currentTool = t
                        fun addPoint(c: PointerInputChange) {
                            for (h in c.historical) {
                                val p = viewToPage(h.position)
                                current += InkPoint(p.x, p.y, pressureOf(c))
                            }
                            val p = viewToPage(c.position)
                            current += InkPoint(p.x, p.y, pressureOf(c))
                        }
                        addPoint(down)
                        var lastErase = Offset.Unspecified
                        if (t == Tool.ERASER) {
                            st.beginErase(page)
                            val p = viewToPage(down.position)
                            st.eraseAt(page, p.x, p.y, 6f / scale + 2f)
                            lastErase = p
                            eraserAt = down.position
                        }
                        while (true) {
                            val e = awaitPointerEvent()
                            e.changes.forEach { it.consume() }
                            if (e.changes.any { it.isPen() }) st.stylusSeen()
                            val c = e.changes.firstOrNull { it.id == down.id } ?: break
                            if (t == Tool.ERASER) {
                                val p = viewToPage(c.position)
                                eraserAt = c.position
                                if (lastErase == Offset.Unspecified || (p - lastErase).getDistance() * scale > 6f) {
                                    st.eraseAt(page, p.x, p.y, 6f / scale + 2f)
                                    lastErase = p
                                }
                            } else if (c.pressed) addPoint(c)
                            if (!c.pressed) break
                        }
                        val pts = current.toList()
                        current.clear()
                        currentTool = null
                        eraserAt = null
                        if (t == Tool.ERASER) { st.endErase(); continue }
                        finish(st, page, t, pts, penColor, hlColor, penWidth, hlWidth)
                    }
                }
            }
    ) {
        val lives = st.live[page]
        if (lives != null) for (lm in lives) drawMark(lm.mark, scale)
        val ct = currentTool
        if (ct != null && current.isNotEmpty()) {
            val preview = previewMark(ct, current, penColor, hlColor, penWidth, hlWidth)
            if (preview != null) drawMark(preview, scale)
        }
        eraserAt?.let {
            drawCircle(Color(0x33000000), radius = 6f + 2f * scale, center = it)
            drawCircle(Color(0xAA000000.toInt()), radius = 6f + 2f * scale, center = it, style = Stroke(1.5f))
        }
    }

    textAt?.let { at ->
        TextBoxDialog(
            onDone = { text ->
                textAt = null
                if (text.isNotBlank()) st.add(page, Mark.Text(text.trimEnd(), at.x, at.y, 12f, penColor))
            },
            onCancel = { textAt = null },
        )
    }
}

private fun pressureOf(c: PointerInputChange): Float =
    if (c.type == PointerType.Stylus || c.type == PointerType.Eraser) c.pressure.takeIf { it > 0f }?.coerceAtMost(1f) ?: 0.5f else 0.5f

private fun previewMark(t: Tool, pts: List<InkPoint>, pen: Int, hl: Int, width: Float, hlWidth: Float): Mark? {
    val a = pts.first()
    val b = pts.last()
    return when (t) {
        Tool.PEN -> Mark.Ink(listOf(pts.toList()), pen, width)
        Tool.HIGHLIGHTER -> Mark.Ink(listOf(pts.toList()), hl, hlWidth, HIGHLIGHT_ALPHA, pressure = false)
        Tool.LINE, Tool.ARROW, Tool.RECT, Tool.ELLIPSE -> Mark.Shape(t, a.x, a.y, b.x, b.y, pen, width)
        else -> null
    }
}

private fun finish(st: DocAnnotations, page: Int, t: Tool, pts: List<InkPoint>, pen: Int, hl: Int, width: Float, hlWidth: Float) {
    if (pts.isEmpty()) return
    val m = previewMark(t, smooth(pts), pen, hl, width, hlWidth) ?: return
    if (m is Mark.Shape && hypot(m.x1 - m.x0, m.y1 - m.y0) < 2f) return
    st.add(page, m)
}

/** Light smoothing and thinning: drops points closer than 0.4 pt and averages neighbours. */
private fun smooth(pts: List<InkPoint>): List<InkPoint> {
    val thin = ArrayList<InkPoint>(pts.size)
    for (p in pts) {
        val l = thin.lastOrNull()
        if (l == null || hypot(p.x - l.x, p.y - l.y) >= 0.4f) thin += p
    }
    if (pts.size > 1 && thin.last() != pts.last()) thin += pts.last()
    if (thin.size < 3) return thin
    val out = ArrayList<InkPoint>(thin.size)
    out += thin.first()
    for (i in 1 until thin.size - 1) {
        val a = thin[i - 1]; val b = thin[i]; val c = thin[i + 1]
        out += InkPoint((a.x + 2 * b.x + c.x) / 4, (a.y + 2 * b.y + c.y) / 4, b.p)
    }
    out += thin.last()
    return out
}

internal fun argb(c: Int, alpha: Float = 1f) = Color(c).copy(alpha = alpha)

/** Draws [m] (page points) at [scale] pixels per point. */
internal fun DrawScope.drawMark(m: Mark, scale: Float) {
    when (m) {
        is Mark.Ink -> for (s in m.strokes) {
            if (s.isEmpty()) continue
            if (!m.pressure || m.opacity < 1f) {
                val path = Path()
                path.moveTo(s[0].x * scale, s[0].y * scale)
                for (i in 1 until s.size) path.lineTo(s[i].x * scale, s[i].y * scale)
                if (s.size == 1) path.lineTo(s[0].x * scale + 0.1f, s[0].y * scale)
                drawPath(
                    path, argb(m.color, m.opacity),
                    style = Stroke(m.width * scale, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            } else {
                val col = argb(m.color)
                if (s.size == 1) drawCircle(col, m.width * scale * pressureFactor(s[0].p) / 2, Offset(s[0].x * scale, s[0].y * scale))
                for (i in 1 until s.size) {
                    val w = m.width * pressureFactor((s[i - 1].p + s[i].p) / 2) * scale
                    drawLine(
                        col, Offset(s[i - 1].x * scale, s[i - 1].y * scale), Offset(s[i].x * scale, s[i].y * scale),
                        strokeWidth = w, cap = StrokeCap.Round,
                    )
                }
            }
        }
        is Mark.Highlight -> for (r in m.rects) drawRect(
            argb(m.color, HIGHLIGHT_ALPHA), Offset(r[0] * scale, r[1] * scale), Size((r[2] - r[0]) * scale, (r[3] - r[1]) * scale),
        )
        is Mark.Shape -> {
            val col = argb(m.color)
            val sw = m.width * scale
            val a = Offset(m.x0 * scale, m.y0 * scale)
            val b = Offset(m.x1 * scale, m.y1 * scale)
            when (m.kind) {
                Tool.LINE -> drawLine(col, a, b, sw, StrokeCap.Round)
                Tool.ARROW -> {
                    drawLine(col, a, b, sw, StrokeCap.Round)
                    val d = b - a
                    val len = d.getDistance()
                    if (len > 1f) {
                        val u = d / len
                        val head = max(8f * scale, sw * 4f).coerceAtMost(len)
                        val n = Offset(-u.y, u.x)
                        drawLine(col, b, b - u * head + n * head * 0.5f, sw, StrokeCap.Round)
                        drawLine(col, b, b - u * head - n * head * 0.5f, sw, StrokeCap.Round)
                    }
                }
                Tool.RECT -> drawRect(
                    col, Offset(min(a.x, b.x), min(a.y, b.y)), Size(abs(b.x - a.x), abs(b.y - a.y)), style = Stroke(sw),
                )
                else -> drawOval(
                    col, Offset(min(a.x, b.x), min(a.y, b.y)), Size(abs(b.x - a.x), abs(b.y - a.y)), style = Stroke(sw),
                )
            }
        }
        is Mark.Text, is Mark.Picture -> Unit // shown once the page is redrawn
    }
}
