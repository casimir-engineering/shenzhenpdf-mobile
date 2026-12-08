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
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.produceState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.intuition.shenzhenpdf.core.feature.Navigator
import com.intuition.shenzhenpdf.core.feature.SelectionAction
import com.intuition.shenzhenpdf.core.ui.InkColors
import com.intuition.shenzhenpdf.core.ui.LocalEink
import com.intuition.shenzhenpdf.core.ui.LocalPageChrome
import com.intuition.shenzhenpdf.core.ui.LocalSzPdf
import com.intuition.shenzhenpdf.core.ui.PageChrome
import com.intuition.shenzhenpdf.core.ui.SzPdfTextStyles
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

/** The pages. Loading, errors and the password prompt are drawn by the app around this. */
@Composable
internal fun PdfContent(v: PdfViewer, modifier: Modifier) {
    val st by v.state.collectAsState()
    Box(modifier.fillMaxSize().background(LocalSzPdf.current.desk)) {
        if (st == ViewerState.Ready) DocumentView(v)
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
    val focus = remember { FocusRequester() }
    val ctl = remember(v) { Controller(v, scope) }
    val chrome = LocalPageChrome.current
    val navigator = runCatching { LocalNavigator.current }.getOrNull()
    val view = LocalView.current
    val tablet = LocalConfiguration.current.screenWidthDp >= 600
    ctl.density = density
    ctl.context = context
    ctl.chrome = chrome
    ctl.navigator = navigator
    ctl.view = view
    ctl.haptic = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
    // The pages take the keys (volume keys turn pages; arrows and shortcuts with a keyboard).
    ctl.onTapFocus = { runCatching { focus.requestFocus() } }
    DisposableEffect(v, ctl) {
        val step: (Int) -> Unit = { ctl.zoomStep(it) }
        v.zoomStep = step
        onDispose { if (v.zoomStep === step) v.zoomStep = null }
    }
    // The volume keys turn pages (or a screen when scrolling), so the pages take the keys.
    LaunchedEffect(v, v.paged) { runCatching { focus.requestFocus() } }

    // Ask for the pictures the view needs as it moves.
    LaunchedEffect(v) {
        snapshotFlow { Engine.needs(vp, v.engine).also { v.engine.version } }
            .distinctUntilChanged()
            .collect { v.engine.schedule(it) }
    }
    LaunchedEffect(v) {
        ctl.extendRequests.filterNotNull().collectLatest { (page, a, b) -> v.selectRange(page, a, b) }
    }

    // Gaps between pages; the room kept above the first page and below the last for the reading bars, which
    // stays the same whether they show or not, so the page never moves when they hide.
    val gapPx = with(density) { (if (tablet) 12.dp else 8.dp).toPx() }
    val topPx = with(density) { chrome.topInset.toPx() } + gapPx
    val bottomPx = with(density) { chrome.bottomInset.toPx() } + gapPx
    var size by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(size, gapPx, topPx, bottomPx) {
        if (size.width > 0 && size.height > 0) v.setViewSize(size.width.toFloat(), size.height.toFloat(), gapPx, topPx, bottomPx)
    }
    val edge = LocalSzPdf.current.pageEdge
    val edgePaint = remember { Paint().apply { style = Paint.Style.STROKE } }
    edgePaint.color = edge.toArgb()
    edgePaint.strokeWidth = with(density) { 1.dp.toPx() }
    val pagePaint = remember { Paint() }
    val bmpPaint = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
    val r = remember { RectF() }
    val dst = remember { RectF() }

    Box(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { size = it }
            .onKeyEvent { e ->
                val volume = e.key == Key.VolumeUp || e.key == Key.VolumeDown
                if (volume) { if (e.type == KeyEventType.KeyDown) ctl.key(e.key, false); true }
                else e.type == KeyEventType.KeyDown && ctl.key(e.key, e.isCtrlPressed)
            }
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
                        if (edgePaint.alpha > 0) {
                            val h = edgePaint.strokeWidth / 2
                            nc.drawRect(r.left - h, r.top - h, r.right + h, r.bottom + h, edgePaint)
                        }
                    }
                }
            },
        )
        OverlayLayer(v)
        // Search matches, the passage gone to, and the selection.
        val x = LocalSzPdf.current
        val hitColor = x.searchMatch.toArgb()
        val currentColor = x.searchCurrent.toArgb()
        val flashColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f).toArgb()
        val selColor = x.textSelection.toArgb()
        val hlPaint = remember { Paint() }
        val currentEdge = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE } }
        currentEdge.color = x.searchCurrentEdge.toArgb()
        currentEdge.strokeWidth = with(density) { (if (LocalEink.current) 3.dp else 2.dp).toPx() }
        val hr = remember { RectF() }
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                val search = v.search
                val current = v.currentHit
                val flash = v.flash
                val sel = v.sel
                drawIntoCanvas { c ->
                    val nc = c.nativeCanvas
                    fun fill(page: Int, rects: List<RectF>, color: Int, outline: Boolean = false) {
                        vp.pageRect(page, r)
                        val ss = vp.screenScale(page)
                        hlPaint.color = color
                        for (q in rects) {
                            hr.set(r.left + q.left * ss, r.top + q.top * ss, r.left + q.right * ss, r.top + q.bottom * ss)
                            if (android.graphics.Color.alpha(color) > 0) nc.drawRect(hr, hlPaint)
                            if (outline) {
                                val h = currentEdge.strokeWidth / 2
                                hr.inset(-h, -h)
                                nc.drawRect(hr, currentEdge)
                            }
                        }
                    }
                    for (i in vp.visibleRange()) {
                        search.byPage[i]?.forEach { k ->
                            if (k == current) fill(i, search.hits[k].rects, currentColor, outline = true)
                            else fill(i, search.hits[k].rects, hitColor)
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
    var chrome: PageChrome = PageChrome()
    var navigator: Navigator? = null
    var view: android.view.View? = null
    private var anim: Job? = null
    /** Last time the zoom changed by a pinch or a zoom step, for the "150 %" in the pill. */
    var zoomedAt by mutableStateOf(0L)
    private var turns = 0
    var selecting by mutableStateOf(false)
    var draggingHandle by mutableStateOf(false)
    /** Last time the view moved, for the page pill and the scroll thumb. */
    var movedAt by mutableStateOf(0L)
    val extendRequests = MutableStateFlow<Triple<Int, PointF, PointF>?>(null)

    fun stop() { anim?.cancel(); anim = null }
    fun moved() { movedAt = SystemClock.uptimeMillis() }

    fun currentPage() = vp.currentPage()

    fun pan(d: Offset) { val m = vp.panBy(-d.x, -d.y); moved(); report(m.y) }

    /** Tells the reading chrome the person moved through the document by [dy] pixels (forward positive). */
    fun report(dy: Float) {
        if (abs(dy) < 0.01f) return
        chrome.scrolled(dy, atStart(), atEnd())
    }

    private fun atStart(): Boolean {
        val l = vp.layout ?: return true
        return if (l.paged) vp.currentPage() == 0 else vp.scrollY <= 0.5f
    }

    private fun atEnd(): Boolean {
        val l = vp.layout ?: return true
        return if (l.paged) vp.currentPage() >= l.n - 1 else vp.scrollY >= vp.maxY() - 0.5f
    }

    /** A page turn (page by page): on e-ink, every tenth clears the ghosting with a full refresh. */
    fun turned() {
        if (!v.eink) return
        turns++
        if (turns % 10 == 0) view?.let { EinkRefresh.full(it) }
    }

    fun pinch(c: Offset, factor: Float, pan: Offset) {
        vp.zoomAt(vp.zoom * factor, c)
        vp.panBy(-pan.x, -pan.y)
        moved()
        zoomedAt = SystemClock.uptimeMillis()
    }

    fun pinchSettled() { vp.settledZoom = vp.zoom }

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
                    report(vp.scrollY - before)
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
        if (target != startPage) { report((target - startPage) * l.viewH); turned() }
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
        if (vp.zoom < 1.5f) zoomTo(2f, pos) else zoomTo(1f, pos)
    }

    /** The zoom buttons and Ctrl+= / Ctrl+- / Ctrl+0: +1 / -1 a step of fit width, 0 back to fit width. */
    fun zoomStep(step: Int) {
        val l = vp.layout ?: return
        val z = vp.zoom
        val t = when {
            step > 0 -> zoomSteps.firstOrNull { it > z * 1.01f } ?: min(MAX_ZOOM, z * 1.25f)
            step < 0 -> zoomSteps.lastOrNull { it < z / 1.01f } ?: max(MIN_ZOOM, z / 1.25f)
            else -> 1f
        }
        zoomedAt = SystemClock.uptimeMillis()
        zoomTo(t, Offset(l.viewW / 2, l.viewH / 2))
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
            val from = vp.currentPage()
            val back = vp.anchor()
            v.showRegion(link.page, RectF(0f, link.y, v.pageWidthPt(link.page), link.y + 1f), topThird = false)
            moved()
            if (link.page != from) navigator?.showMessage("Back to page ${from + 1}", "Back") {
                vp.restore(back)
                moved()
            }
        }
        return true
    }

    /** A single tap the page did not use: clears a selection, turns the page (page by page, sides) or toggles the
     *  reading chrome. */
    fun tap(pos: Offset) {
        onTapFocus()
        if (v.sel != null) { v.clearSelection(); return }
        val l = vp.layout
        if (l != null && l.paged && vp.zoom <= 1.01f) {
            if (pos.x < l.viewW * 0.3f) { page(-1); return }
            if (pos.x > l.viewW * 0.7f) { page(+1); return }
        }
        chrome.tapped()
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
            ctrl && (k == Key.Equals || k == Key.Plus || k == Key.NumPadAdd) -> zoomStep(+1)
            ctrl && (k == Key.Minus || k == Key.NumPadSubtract) -> zoomStep(-1)
            ctrl && k == Key.Zero -> zoomStep(0)
            k == Key.VolumeDown -> page(+1)
            k == Key.VolumeUp -> page(-1)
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
            val from = vp.currentPage()
            val t = (from + dir).coerceIn(0, l.n - 1)
            vp.zoom = 1f; vp.settledZoom = 1f
            vp.scrollX = vp.slotScrollX(t)
            vp.clamp()
            if (t != from) { report((t - from) * l.viewH); turned() }
        } else report(vp.panBy(0f, dir * l.viewH * 0.9f).y)
        moved()
    }

    fun wheel(delta: Offset, pos: Offset, ctrl: Boolean) {
        if (ctrl) {
            vp.zoomAt(vp.zoom * if (delta.y < 0) 1.1f else 1 / 1.1f, pos)
            vp.settledZoom = vp.zoom
        } else {
            val l = vp.layout ?: return
            if (l.paged && vp.zoom <= 1.01f) page(if (delta.y > 0) 1 else -1)
            else report(vp.panBy(delta.x * with(density) { 48.dp.toPx() }, delta.y * with(density) { 48.dp.toPx() }).y)
        }
        moved()
    }
}

private val zoomSteps = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f, 4f)

/** Full e-ink refresh through the Onyx SDK, when this is a Boox and the SDK is in the app; otherwise nothing. */
internal object EinkRefresh {
    private val refresh: ((android.view.View) -> Unit)? by lazy {
        val onyx = android.os.Build.MANUFACTURER.equals("ONYX", true) || android.os.Build.BRAND.equals("ONYX", true) ||
            android.os.Build.BRAND.equals("BOOX", true)
        if (!onyx) return@lazy null
        runCatching {
            val epd = Class.forName("com.onyx.android.sdk.api.device.epd.EpdController")
            val modes = Class.forName("com.onyx.android.sdk.api.device.epd.UpdateMode")
            val all = modes.enumConstants.orEmpty().associateBy { (it as Enum<*>).name }
            val gc = all["GC"] ?: all["GCC"] ?: all["GC4"] ?: error("no GC mode")
            val m = epd.getMethod("invalidate", android.view.View::class.java, modes)
            val f: (android.view.View) -> Unit = { view -> m.invoke(null, view, gc) }
            f
        }.getOrNull()
    }

    fun full(view: android.view.View) { runCatching { refresh?.invoke(view) } }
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
                // One finger lifted before the other: the zoom is done, draw the pages sharp at it.
                ctl.pinchSettled()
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
    val handle = 20.dp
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
                    // The teardrop's point touches the end of the selection.
                    IntOffset((e.x - if (start) handlePx else 0f).roundToInt(), e.y.roundToInt())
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

/** The menu over a selection (DESIGN.md § 13): Copy · Highlight · Comment · Search · ⋮, in words. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectionMenu(v: PdfViewer, s: Sel) {
    val hlSetting = com.intuition.shenzhenpdf.core.settings.CoreSettings.highlightColor
    val hlColor by remember { AppGraph.settings.flow(hlSetting) }.collectAsState(hlSetting.default)
    var colours by remember(s) { mutableStateOf(false) }
    val vp = v.viewport
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val chrome = LocalPageChrome.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val eink = LocalEink.current
    val tokens = LocalSzPdf.current
    var menu by remember { mutableStateOf(IntSize.Zero) }
    var more by remember(s) { mutableStateOf(false) }
    val sel = DocSelection(s.text, s.page, s.rects)
    val all = remember(s) {
        AppGraph.features.selectionActions().filter { runCatching { it.isAvailable(v.doc, sel) }.getOrDefault(false) }
    }
    val highlight = all.firstOrNull { it.id == "review.highlight" }
    val comment = all.firstOrNull { it.id == "review.comment" }
    val others = all.filter { it !== highlight && it !== comment }
    val gap = with(density) { 8.dp.toPx() }
    val handle = with(density) { 20.dp.toPx() }
    val rise = with(density) { 4.dp.toPx() }
    val appear = remember(s.page, s.a, s.b) { Animatable(if (eink) 1f else 0f) }
    LaunchedEffect(appear) { if (!eink) appear.animateTo(1f, tween(120)) }
    val maxW = with(density) { (vp.viewW - 2 * gap).coerceAtLeast(0f).toDp() }

    fun run(a: SelectionAction) {
        // The menu leaves as the selection clears, so the action's work must outlive it.
        val ac = ActionContext(context, navigator) { block -> AppGraph.scope.launch(kotlinx.coroutines.Dispatchers.Main) { block() } }
        runCatching { a.run(ac, v.doc, sel) }
        v.clearSelection()
    }
    fun copy(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(v.doc.ref.name, text))
        v.clearSelection()
        navigator.showMessage("Copied")
    }

    Surface(
        modifier = Modifier
            .offset {
                val r = vp.pageRect(s.page)
                val ss = vp.screenScale(s.page)
                val u = PdfViewer.union(s.rects)
                val top = r.top + u.top * ss
                val bottom = r.top + u.bottom * ss
                val cx = r.left + u.centerX() * ss
                val topLimit = chrome.topInset.toPx() + gap
                val bottomLimit = vp.viewH - chrome.bottomInset.toPx() - gap - menu.height
                val x = (cx - menu.width / 2).coerceIn(gap, max(gap, vp.viewW - menu.width - gap))
                val above = top - gap - menu.height
                // Above the words; below them (clear of the handles) when there is no room above.
                val y = if (above >= topLimit) above else min(bottom + handle + gap, max(topLimit, bottomLimit))
                IntOffset(x.roundToInt(), (y + (1f - appear.value) * rise).roundToInt())
            }
            .graphicsLayer { alpha = appear.value }
            .onSizeChanged { menu = it }
            .widthIn(max = maxW)
            .then(if (eink) Modifier.border(2.dp, Color.Black, MaterialTheme.shapes.medium) else Modifier),
        shape = MaterialTheme.shapes.medium,
        color = tokens.dialog,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = if (eink) 0.dp else 3.dp,
    ) {
        FlowRow(Modifier.padding(horizontal = 4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            if (colours && highlight != null) {
                // Long-press on Highlight: the four highlighter colours in place of the menu.
                for ((name, c) in InkColors.highlighters) {
                    val argb = c.toArgb()
                    Box(
                        Modifier.size(48.dp).clip(CircleShape)
                            .semantics { contentDescription = "Highlight $name" }
                            .clickable {
                                AppGraph.scope.launch { AppGraph.settings.set(hlSetting, argb) }
                                run(highlight)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.size(32.dp).background(c, CircleShape)
                                .then(if (eink) Modifier.border(1.5.dp, Color.Black, CircleShape) else Modifier)
                                .then(if (argb == hlColor) Modifier.padding(2.dp).border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier),
                        )
                    }
                }
                return@FlowRow
            }
            MenuWord("Copy") { copy(s.text) }
            highlight?.let { a ->
                MenuWord("Highlight", leading = {
                    Box(Modifier.size(10.dp).background(Color(hlColor), CircleShape))
                    Spacer(Modifier.width(8.dp))
                }, onLongClick = { colours = true }) { run(a) }
            }
            comment?.let { a -> MenuWord(a.title) { run(a) } }
            for (a in others) MenuWord(a.title) { run(a) }
            MenuWord("Search") {
                navigator.searchFor(s.text.trim())
                v.clearSelection()
            }
            Box {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable { more = true },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.MoreVert, contentDescription = "More", Modifier.size(20.dp)) }
                DropdownMenu(
                    expanded = more,
                    onDismissRequest = { more = false },
                    shape = MaterialTheme.shapes.medium,
                    containerColor = tokens.dialog,
                    tonalElevation = 0.dp,
                    shadowElevation = if (eink) 0.dp else 3.dp,
                    border = if (eink) androidx.compose.foundation.BorderStroke(2.dp, Color.Black) else null,
                ) {
                    DropdownMenuItem(text = { Text("Share") }, onClick = {
                        more = false
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s.text)
                        runCatching { context.startActivity(Intent.createChooser(send, null)) }
                        v.clearSelection()
                    })
                    DropdownMenuItem(text = { Text("Copy with page number") }, onClick = {
                        more = false
                        copy("${s.text} (page ${s.page + 1})")
                    })
                    DropdownMenuItem(text = { Text("Select all on page") }, onClick = {
                        more = false
                        val p = s.page
                        scope.launch { v.selectRange(p, PointF(0f, 0f), PointF(v.pageWidthPt(p), v.pageHeightPt(p))) }
                    })
                }
            }
        }
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun MenuWord(text: String, leading: (@Composable () -> Unit)? = null, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .clip(MaterialTheme.shapes.small)
            .then(
                if (onLongClick != null) Modifier.combinedClickable(onLongClick = onLongClick, onClick = onClick)
                else Modifier.clickable(onClick = onClick)
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        leading?.invoke()
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
    }
}

// ------------------------------------------------------------------------------------------------ scroll chrome

/** Page pill (§ 9), fast-scroll thumb with its bubble, and search match ticks along the right edge. */
@Composable
private fun ScrollChrome(v: PdfViewer, ctl: Controller) {
    val vp = v.viewport
    val n = v.pageCount.collectAsState().value ?: return
    if (n < 1) return
    val eink = LocalEink.current
    val chrome = LocalPageChrome.current
    val tokens = LocalSzPdf.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    var active by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    LaunchedEffect(v) {
        var first = true
        snapshotFlow { Triple(vp.scrollX, vp.scrollY, vp.zoom) }.collectLatest {
            if (first) { first = false; return@collectLatest }
            active = true
            delay(1500)
            active = false
        }
    }
    val zooming by produceState(false, ctl.zoomedAt) {
        if (ctl.zoomedAt == 0L) return@produceState
        value = true
        delay(1000)
        value = false
    }
    val show = active || dragging || typing || zooming
    val alpha by animateFloatAsState(
        if (show) 1f else 0f,
        animationSpec = tween(if (eink) 0 else if (show) 100 else 200),
        label = "pill",
    )
    val page by remember(v) { derivedStateOf { vp.currentPage() } }
    val pillBottom by animateDpAsState(
        16.dp + if (chrome.shown) chrome.bottomInset else 0.dp,
        animationSpec = tween(if (eink) 0 else 200),
        label = "pillBottom",
    )
    Box(Modifier.fillMaxSize()) {
        // Page pill: "12 / 240", or the zoom while it changes; tap to type a page number.
        if ((alpha > 0f || typing) && !dragging) {
            Surface(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = pillBottom)
                    .alpha(if (typing) 1f else alpha)
                    .height(28.dp)
                    .clip(if (eink) MaterialTheme.shapes.extraSmall else CircleShape)
                    .clickable(enabled = !typing) { typing = true },
                shape = if (eink) MaterialTheme.shapes.extraSmall else CircleShape,
                color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = if (eink) 1f else 0.88f),
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            ) {
                Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                    if (typing) PageField(n, page, onGo = { p ->
                        typing = false
                        if (p != null) v.goTo(com.intuition.shenzhenpdf.core.viewer.DocTarget.Page(p))
                    })
                    else Text(
                        if (zooming) "${(vp.zoom * 100).roundToInt()} %" else "${page + 1} / $n",
                        style = SzPdfTextStyles.pagePill,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        }

        val l = vp.layout ?: return@Box
        val thumbH = 48.dp
        val thumbHPx = with(density) { thumbH.toPx() }
        val trackTop = with(density) { chrome.topInset.toPx() + 8.dp.toPx() }
        val trackBottom = l.viewH - with(density) { chrome.bottomInset.toPx() + 8.dp.toPx() }
        val range = max(1f, trackBottom - trackTop - thumbHPx)
        fun fracOfPage(p: Int): Float =
            if (l.paged) p.toFloat() / max(1, n - 1)
            else if (vp.maxY() > 0f) ((l.top[p] * vp.zoom + vp.offY() - l.padTop) / vp.maxY()).coerceIn(0f, 1f) else 0f

        // Search matches: small ticks along the right edge where they are.
        val ticks = v.search.byPage.keys
        if (ticks.isNotEmpty()) {
            val tickColor = tokens.searchCurrentEdge
            Spacer(
                Modifier.fillMaxSize().drawBehind {
                    val t = 2.dp.toPx()
                    val x = size.width - 4.dp.toPx() - 4.dp.toPx()
                    for (p in ticks) {
                        val y = trackTop + range * fracOfPage(p) + thumbHPx / 2
                        drawRect(tickColor, Offset(x, y - t / 2), androidx.compose.ui.geometry.Size(t, t))
                    }
                },
            )
        }

        if (n < 6 || (alpha <= 0f && !dragging)) return@Box
        val frac = if (l.paged) page.toFloat() / max(1, n - 1)
        else if (vp.maxY() > 0f) vp.scrollY / vp.maxY() else 0f
        val thumbY = trackTop + range * frac.coerceIn(0f, 1f)

        // Fast-scroll thumb: 6 × 48 at the right edge in a 32 wide touch strip.
        var dragFrac by remember { mutableStateOf(0f) }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(0, (thumbY - 8.dp.toPx()).roundToInt()) }
                .size(width = 32.dp, height = thumbH + 16.dp)
                .alpha(if (dragging) 1f else alpha)
                .pointerInput(v, n) {
                    detectVerticalDragGestures(
                        onDragStart = {
                            ctl.stop()
                            dragging = true
                            dragFrac = if (l.paged) vp.currentPage().toFloat() / max(1, n - 1)
                            else if (vp.maxY() > 0f) vp.scrollY / vp.maxY() else 0f
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                    ) { change, dy ->
                        change.consume()
                        val ll = vp.layout ?: return@detectVerticalDragGestures
                        dragFrac = (dragFrac + dy / range).coerceIn(0f, 1f)
                        if (ll.paged) {
                            val t = (dragFrac * (n - 1)).roundToInt()
                            val from = vp.currentPage()
                            vp.zoom = 1f; vp.settledZoom = 1f
                            vp.scrollX = vp.slotScrollX(t)
                            vp.clamp()
                            if (t != from) ctl.report((t - from) * ll.viewH)
                        } else {
                            val before = vp.scrollY
                            vp.scrollY = dragFrac * vp.maxY()
                            ctl.report(vp.scrollY - before)
                        }
                        ctl.moved()
                    }
                },
            contentAlignment = Alignment.CenterEnd,
        ) {
            Box(
                Modifier
                    .padding(end = 4.dp)
                    .size(width = 6.dp, height = thumbH)
                    .background(
                        when {
                            eink -> Color.Black
                            dragging -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.outline
                        },
                        CircleShape,
                    ),
            )
        }

        // While dragging: a bubble 16 left of the thumb with the page, its number and its chapter.
        if (dragging) {
            var bubbleH by remember { mutableStateOf(0) }
            val headingIndex = remember(page) { v.headingAt(page, v.pageHeightPt(page) / 2).second }
            var lastHeading by remember { mutableStateOf(headingIndex) }
            LaunchedEffect(headingIndex) {
                if (headingIndex != lastHeading && headingIndex >= 0) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                lastHeading = headingIndex
            }
            val chapter = remember(page) { v.headingAt(page, v.pageHeightPt(page) / 2).first.lastOrNull() }
            val bmp by produceState<android.graphics.Bitmap?>(null, page) { value = v.thumbnail(page, 240) }
            Surface(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 26.dp)
                    .offset { IntOffset(0, (thumbY + thumbHPx / 2 - bubbleH / 2).roundToInt()) }
                    .onSizeChanged { bubbleH = it.height }
                    .then(if (eink) Modifier.border(2.dp, Color.Black, MaterialTheme.shapes.medium) else Modifier),
                shape = MaterialTheme.shapes.medium,
                color = tokens.dialog,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shadowElevation = if (eink) 0.dp else 3.dp,
            ) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .width(56.dp)
                            .aspectRatio(v.pageWidthPt(page) / v.pageHeightPt(page))
                            .background(Color.White)
                            .border(1.dp, if (tokens.pageEdge.alpha > 0f) tokens.pageEdge else MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        bmp?.let { Image(it.asImageBitmap(), contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                    }
                    Column(Modifier.padding(start = 12.dp, end = 8.dp)) {
                        Text("Page ${page + 1}", style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"))
                        if (chapter != null) Text(
                            chapter,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 160.dp),
                        )
                    }
                }
            }
        }
    }
}

/** The pill's page number field: type a page, Return goes there. */
@Composable
private fun PageField(n: Int, current: Int, onGo: (Int?) -> Unit) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    fun go() = onGo(text.toIntOrNull()?.let { (it - 1).coerceIn(0, n - 1) })
    Row(verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            value = text,
            onValueChange = { t -> text = t.filter { it.isDigit() }.take(6) },
            singleLine = true,
            textStyle = SzPdfTextStyles.pagePill.copy(color = MaterialTheme.colorScheme.inverseOnSurface, textAlign = TextAlign.End),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.inverseOnSurface),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { go() }, onDone = { go() }),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterEnd) {
                    if (text.isEmpty()) Text(
                        "${current + 1}",
                        style = SzPdfTextStyles.pagePill,
                        color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.5f),
                    )
                    inner()
                }
            },
            modifier = Modifier
                .width(40.dp)
                .focusRequester(focus)
                .onFocusChanged { if (focused && !it.isFocused) onGo(null); focused = it.isFocused },
        )
        Text(" / $n", style = SzPdfTextStyles.pagePill)
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}
