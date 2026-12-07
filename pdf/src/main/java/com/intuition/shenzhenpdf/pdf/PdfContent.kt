package com.intuition.shenzhenpdf.pdf

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.net.Uri
import android.os.SystemClock
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.splineBasedDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.feature.ActionContext
import com.intuition.shenzhenpdf.core.feature.LocalNavigator
import com.intuition.shenzhenpdf.core.viewer.DocSelection
import com.intuition.shenzhenpdf.core.viewer.ViewerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

@Composable
internal fun PdfContent(v: PdfViewer, modifier: Modifier) {
    val st by v.state.collectAsState()
    val bg = if (v.night) Color(0xFF1B1B1B) else MaterialTheme.colorScheme.surfaceContainerHigh
    Box(modifier.fillMaxSize().background(bg)) {
        when (val s = st) {
            ViewerState.Loading -> {
                var show by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { delay(400); show = true }
                if (show) CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
            is ViewerState.Failed ->
                if (s.needsPassword) PasswordPrompt(v, Modifier.align(Alignment.Center))
                else Text(
                    s.message,
                    Modifier.align(Alignment.Center).padding(32.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge,
                )
            ViewerState.Ready -> DocumentView(v)
        }
    }
}

// ------------------------------------------------------------------------------------------------ document view

private val nightFilter = ColorMatrixColorFilter(ColorMatrix().apply {
    // Invert, then turn hues back round so colours keep their hue (red stays red) while white becomes black.
    val invert = ColorMatrix(floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f))
    val hue = ColorMatrix(floatArrayOf(
        -0.574f, 1.430f, 0.144f, 0f, 0f,
        0.426f, 0.430f, 0.144f, 0f, 0f,
        0.426f, 1.430f, -0.856f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    ))
    setConcat(hue, invert)
})

@Composable
private fun DocumentView(v: PdfViewer) {
    val vp = v.viewport
    val density = LocalDensity.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val hasKeyboard = LocalConfiguration.current.keyboard != Configuration.KEYBOARD_NOKEYS
    val focus = remember { FocusRequester() }
    val ctl = remember(v) { Controller(v, scope) }
    ctl.density = density
    ctl.context = context
    ctl.haptic = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
    ctl.onTapFocus = { if (hasKeyboard) runCatching { focus.requestFocus() } }

    // Ask for the pictures the view needs as it moves.
    LaunchedEffect(v) {
        snapshotFlow { Engine.needs(vp, v.engine).also { v.engine.version } }
            .distinctUntilChanged()
            .collect { v.engine.schedule(it) }
    }
    LaunchedEffect(v) {
        ctl.extendRequests.filterNotNull().collectLatest { (page, a, b) -> v.selectRange(page, a, b) }
    }

    val gapPx = with(density) { 8.dp.toPx() }
    val pagePaint = remember { Paint() }
    val bmpPaint = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
    val r = remember { RectF() }
    val dst = remember { RectF() }

    Box(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { v.setViewSize(it.width.toFloat(), it.height.toFloat(), gapPx) }
            .onKeyEvent { e -> e.type == KeyEventType.KeyDown && ctl.key(e.key, e.isCtrlPressed) }
            .focusRequester(focus)
            .focusable()
            .pointerInput(v) { gestures(ctl) },
    ) {
        // Pages.
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                v.engine.version
                val night = v.night
                pagePaint.color = if (night) android.graphics.Color.BLACK else android.graphics.Color.WHITE
                bmpPaint.colorFilter = if (night) nightFilter else null
                drawIntoCanvas { c ->
                    val nc = c.nativeCanvas
                    for (i in vp.visibleRange()) {
                        vp.pageRect(i, r)
                        nc.drawRect(r, pagePaint)
                        val ss = vp.screenScale(i)
                        for (t in v.engine.tilesOf(i)) {
                            if (t.bitmap.isRecycled) continue
                            dst.set(r.left + t.pt.left * ss, r.top + t.pt.top * ss, r.left + t.pt.right * ss, r.top + t.pt.bottom * ss)
                            if (dst.right < 0 || dst.left > size.width || dst.bottom < 0 || dst.top > size.height) continue
                            nc.drawBitmap(t.bitmap, null, dst, bmpPaint)
                        }
                    }
                }
            },
        )
        OverlayLayer(v)
        // Search matches, the passage gone to, and the selection.
        val hitColor = Color(0x66FFD54F).toArgb()
        val currentColor = Color(0x99FF9800).toArgb()
        val flashColor = Color(0x664FC3F7).toArgb()
        val selColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f).toArgb()
        val hlPaint = remember { Paint() }
        val hr = remember { RectF() }
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                val search = v.search
                val current = v.currentHit
                val flash = v.flash
                val sel = v.sel
                drawIntoCanvas { c ->
                    val nc = c.nativeCanvas
                    fun fill(page: Int, rects: List<RectF>, color: Int) {
                        vp.pageRect(page, r)
                        val ss = vp.screenScale(page)
                        hlPaint.color = color
                        for (q in rects) {
                            hr.set(r.left + q.left * ss, r.top + q.top * ss, r.left + q.right * ss, r.top + q.bottom * ss)
                            nc.drawRect(hr, hlPaint)
                        }
                    }
                    for (i in vp.visibleRange()) {
                        search.byPage[i]?.forEach { k ->
                            fill(i, search.hits[k].rects, if (k == current) currentColor else hitColor)
                        }
                        if (flash != null && flash.first == i) fill(i, flash.second, flashColor)
                        if (sel != null && sel.page == i) fill(i, sel.rects, selColor)
                    }
                }
            },
        )
        v.sel?.let { SelectionUi(v, it, ctl) }
        ScrollChrome(v, ctl)
    }
}

/** Features' drawings over each visible page ([PdfOverlays]). */
@Composable
private fun OverlayLayer(v: PdfViewer) {
    val overlays by PdfOverlays.all.collectAsState()
    if (overlays.isEmpty()) return
    val vp = v.viewport
    val range by remember(v) { derivedStateOf { vp.visibleRange() } }
    val r = remember { RectF() }
    Layout(
        content = {
            for (i in range) key(i) {
                Box(Modifier.layoutId(i)) {
                    val scope = remember(v, i) { OverlayScope(v, i) }
                    for (o in overlays) key(o.id) { o.content(scope) }
                }
            }
        },
    ) { ms, c ->
        val placed = ms.map { m ->
            val i = m.layoutId as Int
            vp.pageRect(i, r)
            val w = r.width().roundToInt().coerceIn(0, 32_000)
            val h = r.height().roundToInt().coerceIn(0, 60_000)
            Triple(m.measure(Constraints.fixed(w, h)), r.left.roundToInt(), r.top.roundToInt())
        }
        layout(c.maxWidth, c.maxHeight) { placed.forEach { (p, x, y) -> p.place(x, y) } }
    }
}

private class OverlayScope(private val v: PdfViewer, override val pageIndex: Int) : PageOverlayScope {
    override val doc: OpenDoc get() = v.doc
    override val session: PdfSession get() = v.session
    override val pageWidth: Float get() = v.pageWidthPt(pageIndex)
    override val pageHeight: Float get() = v.pageHeightPt(pageIndex)
    override val scale: Float get() = v.viewport.screenScale(pageIndex)
}

// ------------------------------------------------------------------------------------------------ gestures

private class Controller(val v: PdfViewer, val scope: CoroutineScope) {
    val vp get() = v.viewport
    lateinit var density: Density
    lateinit var context: Context
    var haptic: () -> Unit = {}
    var onTapFocus: () -> Unit = {}
    private var anim: Job? = null
    var selecting by mutableStateOf(false)
    var draggingHandle by mutableStateOf(false)
    /** Last time the view moved, for the page pill and the scroll thumb. */
    var movedAt by mutableStateOf(0L)
    val extendRequests = MutableStateFlow<Triple<Int, PointF, PointF>?>(null)

    fun stop() { anim?.cancel(); anim = null }
    fun moved() { movedAt = SystemClock.uptimeMillis() }

    fun currentPage() = vp.currentPage()

    fun pan(d: Offset) { vp.panBy(-d.x, -d.y); moved() }

    fun pinch(c: Offset, factor: Float, pan: Offset) {
        vp.zoomAt(vp.zoom * factor, c)
        vp.panBy(-pan.x, -pan.y)
        moved()
    }

    fun pinchEnd(startPage: Int) {
        vp.settledZoom = vp.zoom
        if (vp.layout?.paged == true) settlePaged(Velocity.Zero, startPage)
    }

    fun fling(vel: Velocity, startPage: Int) {
        if (vp.layout?.paged == true) { settlePaged(vel, startPage); return }
        if (v.eink) return
        decay(vel, 0f, vp.maxX())
    }

    private fun decay(vel: Velocity, xMin: Float, xMax: Float) {
        stop()
        val spec = splineBasedDecay<Float>(density)
        anim = scope.launch {
            launch {
                var last = 0f
                AnimationState(0f, -vel.x).animateDecay(spec) {
                    val d = value - last; last = value
                    val before = vp.scrollX
                    vp.scrollX = (vp.scrollX + d).coerceIn(min(xMin, xMax), max(xMin, xMax))
                    moved()
                    if (vp.scrollX == before && d != 0f) cancelAnimation()
                }
            }
            launch {
                var last = 0f
                AnimationState(0f, -vel.y).animateDecay(spec) {
                    val d = value - last; last = value
                    val before = vp.scrollY
                    vp.scrollY = (vp.scrollY + d).coerceIn(0f, vp.maxY())
                    moved()
                    if (vp.scrollY == before && d != 0f) cancelAnimation()
                }
            }
        }
    }

    /** Page-by-page: after a swipe, turn to the next or previous page, or settle on this one. */
    fun settlePaged(vel: Velocity, startPage: Int) {
        val l = vp.layout ?: return
        val r = vp.pageRect(startPage)
        val w = l.viewW
        val fast = with(density) { 400.dp.toPx() }
        var target = startPage
        if (r.width() <= w + 1f) {
            val dx = r.centerX() - w / 2
            if (dx > w * 0.2f || (dx > 0 && vel.x > fast)) target = startPage - 1
            else if (dx < -w * 0.2f || (dx < 0 && vel.x < -fast)) target = startPage + 1
        } else {
            if (r.left > w * 0.25f || (r.left > 0 && vel.x > fast)) target = startPage - 1
            else if (r.right < w * 0.75f || (r.right < w && vel.x < -fast)) target = startPage + 1
            else {
                // Zoomed in, still inside the page: keep the page edges on screen and coast.
                val minX = vp.scrollX + r.left
                val maxX = vp.scrollX + r.right - w
                if (v.eink) { vp.scrollX = vp.scrollX.coerceIn(minX, maxX); return }
                decay(vel, minX, maxX)
                return
            }
        }
        target = target.coerceIn(0, l.n - 1)
        stop()
        anim = scope.launch {
            if (vp.zoom > 1.01f && target != startPage) {
                vp.zoom = 1f; vp.settledZoom = 1f; vp.clamp()
            }
            val toX = vp.slotScrollX(target)
            val toY = vp.scrollY.coerceIn(0f, vp.maxY())
            if (v.eink) { vp.scrollX = toX; vp.scrollY = toY; moved(); return@launch }
            val fromX = vp.scrollX
            val fromY = vp.scrollY
            animate(0f, 1f, animationSpec = tween(220)) { f, _ ->
                vp.scrollX = fromX + (toX - fromX) * f
                vp.scrollY = fromY + (toY - fromY) * f
                moved()
            }
            vp.scrollX = toX
            vp.clamp()
        }
    }

    fun zoomTo(z: Float, focus: Offset) {
        stop()
        anim = scope.launch {
            if (v.eink) vp.zoomAt(z, focus)
            else animate(vp.zoom, z, animationSpec = tween(220)) { value, _ -> vp.zoomAt(value, focus); moved() }
            vp.settledZoom = vp.zoom
            if (vp.layout?.paged == true && vp.zoom <= 1.01f) settlePaged(Velocity.Zero, vp.currentPage())
        }
    }

    fun doubleTap(pos: Offset) {
        if (vp.zoom < 1.5f) zoomTo(2.5f, pos) else zoomTo(1f, pos)
    }

    /** The page under [pos] and the point there, in page points. */
    fun hit(pos: Offset): Pair<Int, PointF>? {
        val r = RectF()
        for (i in vp.visibleRange()) {
            vp.pageRect(i, r)
            if (r.contains(pos.x, pos.y)) {
                val ss = vp.screenScale(i)
                return i to PointF((pos.x - r.left) / ss, (pos.y - r.top) / ss)
            }
        }
        return null
    }

    /** Follows a link under [pos]; true if there was one. */
    fun tapLink(pos: Offset): Boolean {
        val (page, pt) = hit(pos) ?: return false
        val slack = 4f
        val link = v.engine.links[page]?.firstOrNull {
            pt.x >= it.rect.left - slack && pt.x <= it.rect.right + slack && pt.y >= it.rect.top - slack && pt.y <= it.rect.bottom + slack
        } ?: return false
        if (link.external) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        } else {
            v.showRegion(link.page, RectF(0f, link.y, v.pageWidthPt(link.page), link.y + 1f), topThird = false)
            moved()
        }
        return true
    }

    fun tap(pos: Offset) {
        onTapFocus()
        if (v.sel != null) v.clearSelection()
    }

    fun longPress(pos: Offset) {
        val (page, pt) = hit(pos) ?: return
        selecting = true
        scope.launch {
            if (v.selectWord(page, pt.x, pt.y)) haptic() else selecting = false
        }
    }

    fun selectDrag(pos: Offset) {
        val s = v.sel ?: return
        val r = vp.pageRect(s.page)
        val ss = vp.screenScale(s.page)
        val pt = PointF(
            ((pos.x - r.left) / ss).coerceIn(0f, v.pageWidthPt(s.page)),
            ((pos.y - r.top) / ss).coerceIn(0f, v.pageHeightPt(s.page)),
        )
        extendRequests.value = Triple(s.page, s.a, pt)
    }

    fun selectEnd() { selecting = false }

    fun key(k: Key, ctrl: Boolean): Boolean {
        val l = vp.layout ?: return false
        val step = with(density) { 64.dp.toPx() }
        val c = Offset(l.viewW / 2, l.viewH / 2)
        when {
            ctrl && (k == Key.Equals || k == Key.Plus || k == Key.NumPadAdd) -> zoomTo(vp.zoom * 1.25f, c)
            ctrl && (k == Key.Minus || k == Key.NumPadSubtract) -> zoomTo(vp.zoom / 1.25f, c)
            ctrl && k == Key.Zero -> zoomTo(1f, c)
            k == Key.PageDown || k == Key.Spacebar -> page(+1)
            k == Key.PageUp -> page(-1)
            k == Key.DirectionDown -> pan(Offset(0f, -step))
            k == Key.DirectionUp -> pan(Offset(0f, step))
            k == Key.DirectionRight -> if (l.paged && vp.zoom <= 1.01f) page(+1) else pan(Offset(-step, 0f))
            k == Key.DirectionLeft -> if (l.paged && vp.zoom <= 1.01f) page(-1) else pan(Offset(step, 0f))
            k == Key.MoveHome -> v.goTo(com.intuition.shenzhenpdf.core.viewer.DocTarget.Page(0))
            k == Key.MoveEnd -> v.goTo(com.intuition.shenzhenpdf.core.viewer.DocTarget.Page(l.n - 1))
            k == Key.Escape && v.sel != null -> v.clearSelection()
            else -> return false
        }
        return true
    }

    private fun page(dir: Int) {
        val l = vp.layout ?: return
        if (l.paged) {
            val t = (vp.currentPage() + dir).coerceIn(0, l.n - 1)
            vp.zoom = 1f; vp.settledZoom = 1f
            vp.scrollX = vp.slotScrollX(t)
            vp.clamp()
        } else vp.panBy(0f, dir * l.viewH * 0.9f)
        moved()
    }

    fun wheel(delta: Offset, pos: Offset, ctrl: Boolean) {
        if (ctrl) {
            vp.zoomAt(vp.zoom * if (delta.y < 0) 1.1f else 1 / 1.1f, pos)
            vp.settledZoom = vp.zoom
        } else {
            val l = vp.layout ?: return
            if (l.paged && vp.zoom <= 1.01f) page(if (delta.y > 0) 1 else -1)
            else vp.panBy(delta.x * with(density) { 48.dp.toPx() }, delta.y * with(density) { 48.dp.toPx() })
        }
        moved()
    }
}

private fun centroid(ps: List<PointerInputChange>): Offset {
    var x = 0f; var y = 0f
    ps.forEach { x += it.position.x; y += it.position.y }
    return Offset(x / ps.size, y / ps.size)
}

private fun span(ps: List<PointerInputChange>, c: Offset): Float {
    var s = 0f
    ps.forEach { s += (it.position - c).getDistance() }
    return s / ps.size
}

/**
 * Scroll, fling, pinch, double tap, long-press selection and link taps. Pointers another layer consumed (an
 * overlay taking the stylus) are ignored for the rest of their life.
 */
private suspend fun PointerInputScope.gestures(ctl: Controller) {
    val slop = viewConfiguration.touchSlop
    val longPressMs = viewConfiguration.longPressTimeoutMillis
    val doubleTapMs = viewConfiguration.doubleTapTimeoutMillis
    awaitEachGesture {
        val ignored = HashSet<PointerId>()
        var first: PointerInputChange? = null
        while (first == null) {
            val ev = awaitPointerEvent()
            if (ev.type == PointerEventType.Scroll) {
                val ch = ev.changes.first()
                ctl.wheel(ch.scrollDelta, ch.position, ev.keyboardModifiers.isCtrlPressed)
                ch.consume()
                continue
            }
            ev.changes.forEach { if (it.isConsumed) ignored += it.id }
            first = ev.changes.firstOrNull { it.changedToDownIgnoreConsumed() && it.id !in ignored }
            if (first == null && ev.changes.none { it.pressed }) return@awaitEachGesture
        }
        ctl.stop()
        val downPos = first.position
        val downTime = first.uptimeMillis
        val startPage = ctl.currentPage()
        val vt = VelocityTracker()
        vt.addPosition(first.uptimeMillis, first.position)
        var mode = 0 // 0 undecided, 1 pan, 2 pinch, 3 select
        var lastCentroid = Offset.Zero
        var lastSpan = 0f
        var lastCount = 0
        var lastPos = downPos
        while (true) {
            val ev = if (mode == 0) {
                val left = longPressMs - (SystemClock.uptimeMillis() - downTime)
                withTimeoutOrNull(max(1L, left)) { awaitPointerEvent() }
            } else awaitPointerEvent()
            if (ev == null) {
                mode = 3
                ctl.longPress(downPos)
                continue
            }
            ev.changes.forEach { if (it.isConsumed) ignored += it.id }
            val active = ev.changes.filter { it.pressed && it.id !in ignored }
            if (active.isEmpty()) {
                when (mode) {
                    1 -> ctl.fling(vt.calculateVelocity(), startPage)
                    2 -> ctl.pinchEnd(startPage)
                    3 -> ctl.selectEnd()
                    else -> if (first.id !in ignored) {
                        if (ctl.tapLink(downPos)) return@awaitEachGesture
                        if (ctl.v.sel != null) { ctl.tap(downPos); return@awaitEachGesture }
                        val second = withTimeoutOrNull(doubleTapMs) { awaitFirstDown(requireUnconsumed = true) }
                        if (second == null) { ctl.tap(downPos); return@awaitEachGesture }
                        while (true) {
                            val e = awaitPointerEvent()
                            if (e.changes.none { it.pressed }) { ctl.doubleTap(second.position); break }
                            if (e.changes.any { (it.position - second.position).getDistance() > slop }) break
                        }
                    }
                }
                return@awaitEachGesture
            }
            if (active.size >= 2 && mode != 3) {
                val c = centroid(active)
                val s = span(active, c)
                if (mode != 2 || active.size != lastCount) {
                    mode = 2
                    ctl.stop()
                } else {
                    val f = if (lastSpan > 0f && s > 0f) s / lastSpan else 1f
                    ctl.pinch(c, f, c - lastCentroid)
                }
                lastCentroid = c; lastSpan = s; lastCount = active.size
                active.forEach { it.consume() }
                continue
            }
            val p = active[0]
            if (mode == 2) {
                mode = 1
                lastPos = p.position
                vt.resetTracking()
                vt.addPosition(p.uptimeMillis, p.position)
                continue
            }
            vt.addPosition(p.uptimeMillis, p.position)
            when (mode) {
                0 -> if ((p.position - downPos).getDistance() > slop) {
                    mode = 1
                    lastPos = p.position
                    p.consume()
                }
                1 -> { ctl.pan(p.position - lastPos); lastPos = p.position; p.consume() }
                3 -> { ctl.selectDrag(p.position); p.consume() }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ selection

@Composable
private fun SelectionUi(v: PdfViewer, s: Sel, ctl: Controller) {
    val vp = v.viewport
    val density = LocalDensity.current
    val handle = 22.dp
    val handlePx = with(density) { handle.toPx() }
    val color = MaterialTheme.colorScheme.primary
    if (s.rects.isEmpty()) return
    // Screen positions of the selection's ends (read in layout so scrolling only moves them).
    fun end(start: Boolean): Offset {
        val r = vp.pageRect(s.page)
        val ss = vp.screenScale(s.page)
        val q = if (start) s.rects.first() else s.rects.last()
        return Offset(r.left + (if (start) q.left else q.right) * ss, r.top + q.bottom * ss)
    }
    for (start in listOf(true, false)) key(start) {
        var drag by remember { mutableStateOf<Offset?>(null) }
        Box(
            Modifier
                .offset {
                    val e = drag ?: end(start)
                    IntOffset((e.x - handlePx / 2).roundToInt(), e.y.roundToInt())
                }
                .size(handle)
                .pointerInput(s.page, start) {
                    detectDragGestures(
                        onDragStart = { drag = end(start); ctl.draggingHandle = true },
                        onDragEnd = { drag = null; ctl.draggingHandle = false },
                        onDragCancel = { drag = null; ctl.draggingHandle = false },
                    ) { change, amount ->
                        change.consume()
                        val d = (drag ?: end(start)) + amount
                        drag = d
                        val cur = v.sel ?: return@detectDragGestures
                        val r = vp.pageRect(cur.page)
                        val ss = vp.screenScale(cur.page)
                        // The handle hangs below the line: aim at the line above the finger.
                        val pt = PointF(
                            ((d.x - r.left) / ss).coerceIn(0f, v.pageWidthPt(cur.page)),
                            ((d.y - handlePx * 0.6f - r.top) / ss).coerceIn(0f, v.pageHeightPt(cur.page)),
                        )
                        ctl.extendRequests.value =
                            if (start) Triple(cur.page, pt, cur.b) else Triple(cur.page, cur.a, pt)
                    }
                }
                .drawBehind {
                    drawCircle(color, radius = size.minDimension / 2, center = Offset(size.width / 2, size.height / 2))
                    drawRect(color, topLeft = Offset(if (start) size.width / 2 else 0f, 0f), size = androidx.compose.ui.geometry.Size(size.width / 2, size.height / 2))
                },
        )
    }
    if (!ctl.selecting && !ctl.draggingHandle) SelectionMenu(v, s)
}

@Composable
private fun SelectionMenu(v: PdfViewer, s: Sel) {
    val vp = v.viewport
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var menu by remember { mutableStateOf(IntSize.Zero) }
    val sel = DocSelection(s.text, s.page, s.rects)
    val actions = remember(s) { AppGraph.features.selectionActions().filter { runCatching { it.isAvailable(v.doc, sel) }.getOrDefault(false) } }
    val gap = with(density) { 12.dp.toPx() }
    val below = with(density) { 36.dp.toPx() }
    Surface(
        modifier = Modifier
            .offset {
                val r = vp.pageRect(s.page)
                val ss = vp.screenScale(s.page)
                val u = PdfViewer.union(s.rects)
                val top = r.top + u.top * ss
                val bottom = r.top + u.bottom * ss
                val cx = r.left + u.centerX() * ss
                val x = (cx - menu.width / 2).coerceIn(8f, max(8f, vp.viewW - menu.width - 8f))
                val y = if (top - gap - menu.height > 8f) top - gap - menu.height else min(bottom + below, vp.viewH - menu.height - 8f)
                IntOffset(x.roundToInt(), y.roundToInt())
            }
            .onSizeChanged { menu = it }
            .widthIn(max = 560.dp),
        shape = RoundedCornerShape(10.dp),
        shadowElevation = 6.dp,
        tonalElevation = 2.dp,
    ) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp)) {
            TextButton(onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText(v.doc.ref.name, s.text))
                v.clearSelection()
            }) { Text("Copy") }
            TextButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s.text)
                runCatching { context.startActivity(Intent.createChooser(send, null)) }
                v.clearSelection()
            }) { Text("Share") }
            for (a in actions) {
                TextButton(onClick = {
                    val ac = ActionContext(context, navigator) { block -> scope.launch { block() } }
                    runCatching { a.run(ac, v.doc, sel) }
                    v.clearSelection()
                }) { Text(a.title) }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ scroll chrome

@Composable
private fun ScrollChrome(v: PdfViewer, ctl: Controller) {
    val vp = v.viewport
    val n = v.pageCount.collectAsState().value ?: return
    if (n < 1) return
    var active by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(v) {
        var first = true
        snapshotFlow { Triple(vp.scrollX, vp.scrollY, vp.zoom) }.collectLatest {
            if (first) { first = false; return@collectLatest }
            active = true
            delay(1500)
            active = false
        }
    }
    val show = active || dragging
    val alpha by animateFloatAsState(if (show) 1f else 0f, animationSpec = tween(if (v.eink) 0 else 250), label = "chrome")
    val page by remember(v) { derivedStateOf { vp.currentPage() } }
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize()) {
        // Page pill.
        if (alpha > 0f && !dragging) {
            Surface(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp).alpha(alpha),
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.85f),
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            ) { Text("${page + 1} / $n", Modifier.padding(horizontal = 14.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge) }
        }
        // Fast-scroll thumb.
        if (n > 2 && (alpha > 0f)) {
            val thumbH = 56.dp
            val thumbHPx = with(density) { thumbH.toPx() }
            val frac = if (vp.layout?.paged == true) page.toFloat() / max(1, n - 1)
            else if (vp.maxY() > 0f) vp.scrollY / vp.maxY() else 0f
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(0, ((vp.viewH - thumbHPx) * frac.coerceIn(0f, 1f)).roundToInt()) }
                    .alpha(alpha)
                    .pointerInput(v) {
                        detectVerticalDragGestures(
                            onDragStart = { dragging = true; ctl.stop() },
                            onDragEnd = { dragging = false },
                            onDragCancel = { dragging = false },
                        ) { change, _ ->
                            change.consume()
                            val l = vp.layout ?: return@detectVerticalDragGestures
                            // Finger position along the track (thumb-local y + where the thumb is).
                            val cur = if (l.paged) vp.currentPage().toFloat() / max(1, n - 1)
                            else if (vp.maxY() > 0f) vp.scrollY / vp.maxY() else 0f
                            val trackY = (l.viewH - thumbHPx) * cur + change.position.y - thumbHPx / 2
                            val f = (trackY / (l.viewH - thumbHPx)).coerceIn(0f, 1f)
                            if (l.paged) {
                                val t = (f * (n - 1)).roundToInt()
                                vp.zoom = 1f; vp.settledZoom = 1f
                                vp.scrollX = vp.slotScrollX(t)
                                vp.clamp()
                            } else vp.scrollY = f * vp.maxY()
                            ctl.moved()
                        }
                    },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (dragging) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.inverseSurface,
                            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        ) { Text("${page + 1} / $n", Modifier.padding(horizontal = 14.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge) }
                        Spacer(Modifier.width(8.dp))
                    }
                    Box(Modifier.size(width = 28.dp, height = thumbH), contentAlignment = Alignment.CenterEnd) {
                        Box(
                            Modifier
                                .padding(end = 4.dp)
                                .size(width = 8.dp, height = thumbH - 8.dp)
                                .shadow(2.dp, CircleShape)
                                .background(MaterialTheme.colorScheme.primary, CircleShape),
                        )
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ password

@Composable
private fun PasswordPrompt(v: PdfViewer, modifier: Modifier) {
    var pw by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun submit() {
        if (pw.isEmpty() || busy) return
        busy = true
        scope.launch {
            val ok = runCatching { v.unlock(pw) }.getOrDefault(false)
            busy = false
            wrong = !ok
        }
    }
    Column(
        modifier.padding(24.dp).widthIn(max = 360.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Outlined.Lock, contentDescription = null, Modifier.size(40.dp))
        Text("Password needed", style = MaterialTheme.typography.titleLarge)
        Text(
            "Enter the password for ${v.doc.ref.name} to open it.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        OutlinedTextField(
            value = pw,
            onValueChange = { pw = it; wrong = false },
            label = { Text("Password") },
            singleLine = true,
            isError = wrong,
            supportingText = if (wrong) ({ Text("That password is not right. Try again.") }) else null,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = { submit() }, enabled = pw.isNotEmpty() && !busy, modifier = Modifier.fillMaxWidth()) {
            Text("Open")
        }
    }
}
