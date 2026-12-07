package com.intuition.shenzhenpdf.annotate.fill

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.PathEffect
import com.intuition.shenzhenpdf.core.ui.LocalEink
import com.intuition.shenzhenpdf.core.ui.LocalSzPdf
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.annotate.TextBoxDialog
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.viewer.DocTarget
import com.intuition.shenzhenpdf.pdf.PageOverlayScope
import kotlin.math.hypot
import kotlin.math.roundToInt


/** Fill & Sign's layer over one page: form fields to tap, placed items to move, and taps that place things. */
@Composable
internal fun PageOverlayScope.FillLayer() {
    val st = remember(doc.id) { FillState.of(doc) }
    val page = pageIndex
    val revision by doc.revision.collectAsState()
    LaunchedEffect(page, revision) { st.loadFields(page) }

    val fields = st.fields[page].orEmpty()
    val placed = st.placed[page].orEmpty()
    val selected by st.selected.collectAsState()
    val editing by st.editing.collectAsState()
    val choosing by st.choosing.collectAsState()
    val slop = LocalViewConfiguration.current.touchSlop
    var dragRect by remember { mutableStateOf<FloatArray?>(null) }
    var textAt by remember { mutableStateOf<Offset?>(null) }
    val eink = LocalEink.current
    val primary = MaterialTheme.colorScheme.primary
    val fieldTint = LocalSzPdf.current.formField

    fun handleTap(p: Offset): Boolean {
        placed.lastOrNull { inside(p, it.rect, 2f) }?.let { st.selected.value = it; return true }
        fields.firstOrNull { !it.readOnly && inside(p, it.rect, 0f) }?.let { f ->
            st.selected.value = null
            when {
                f.isText -> st.startEditing(f)
                f.isToggle -> { st.editing.value = null; st.toggle(f) }
                f.isChoice -> { st.editing.value = null; st.choosing.value = f }
                f.isSignature -> {
                    val png = Signatures.png(false)
                    if (png != null) st.placePicture(page, 0f, 0f, png, false, f.rect)
                    else st.pad.value = FillState.PadRequest(false, page, 0f, 0f, f.rect, pageWidth)
                }
            }
            return true
        }
        val tool = st.tool.value
        if (tool != null) {
            st.editing.value = null
            st.selected.value = null
            if (tool == FillTool.TEXT) textAt = p else {
                st.placeAt(page, p.x, p.y, pageWidth = pageWidth)
                if (tool != FillTool.CHECK) st.tool.value = null
            }
            return true
        }
        val had = st.selected.value != null || st.editing.value != null
        st.selected.value = null
        st.editing.value = null
        return had
    }

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(page, scale, fields, placed) {
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent()
                        if (ev.type != PointerEventType.Press) continue
                        if (ev.changes.count { it.pressed } > 1) continue
                        val down = ev.changes.firstOrNull { it.pressed && !it.previousPressed } ?: continue
                        val p = viewToPage(down.position)
                        val sel = st.selected.value?.takeIf { it.page == page }
                        if (sel != null && hypot(p.x - sel.rect[2], p.y - sel.rect[1]) * scale < 24f * density) {
                            // The ✕ at its top-right corner.
                            down.consume()
                            while (true) {
                                val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                c.consume()
                                if (!c.pressed) { st.remove(sel); break }
                            }
                            continue
                        }
                        val onHandle = sel != null && sel.resizable &&
                            hypot(p.x - sel.rect[2], p.y - sel.rect[3]) * scale < 28f * density
                        val onBody = sel != null && inside(p, sel.rect, 4f / scale)
                        if (sel != null && (onHandle || onBody)) {
                            // Move or resize what was just placed.
                            down.consume()
                            val r0 = sel.rect
                            val ratio = (r0[3] - r0[1]) / (r0[2] - r0[0]).coerceAtLeast(1f)
                            while (true) {
                                val e = awaitPointerEvent()
                                val c = e.changes.firstOrNull { it.id == down.id } ?: break
                                e.changes.forEach { it.consume() }
                                val q = viewToPage(c.position)
                                val dx = q.x - p.x; val dy = q.y - p.y
                                dragRect = if (onHandle) {
                                    val w = (r0[2] - r0[0] + dx).coerceAtLeast(12f)
                                    floatArrayOf(r0[0], r0[1], r0[0] + w, r0[1] + w * ratio)
                                } else floatArrayOf(r0[0] + dx, r0[1] + dy, r0[2] + dx, r0[3] + dy)
                                if (!c.pressed) break
                            }
                            val r = dragRect
                            dragRect = null
                            if (r != null && !r.contentEquals(r0)) st.move(sel, r)
                            continue
                        }
                        // Otherwise only a tap is ours; a drag scrolls the page.
                        val start = down.position
                        while (true) {
                            val e = awaitPointerEvent()
                            val c = e.changes.firstOrNull { it.id == down.id } ?: break
                            if (e.changes.count { it.pressed } > 1) break
                            if ((c.position - start).getDistance() > slop) break
                            if (!c.pressed) {
                                if (c.uptimeMillis - down.uptimeMillis < 600 && handleTap(p)) c.consume()
                                break
                            }
                        }
                    }
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            // Fillable fields: a tint and a 1 dp edge (e-ink: a dashed black box).
            val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
            for (f in fields) {
                if (f.readOnly || (editing?.let { it.page == page && it.index == f.index } == true)) continue
                val o = Offset(f.rect[0] * scale, f.rect[1] * scale)
                val s = Size((f.rect[2] - f.rect[0]) * scale, (f.rect[3] - f.rect[1]) * scale)
                if (eink) drawRect(Color.Black, o, s, style = Stroke(1.dp.toPx(), pathEffect = dash))
                else {
                    drawRect(fieldTint, o, s)
                    drawRect(primary.copy(alpha = 0.4f), o, s, style = Stroke(1.dp.toPx()))
                }
            }
            val sel = selected?.takeIf { it.page == page }
            if (sel != null) {
                val r = dragRect ?: sel.rect
                val o = Offset(r[0] * scale, r[1] * scale)
                val s = Size((r[2] - r[0]) * scale, (r[3] - r[1]) * scale)
                val edge = if (eink) Color.Black else primary
                if (dragRect != null && !eink) drawRect(primary.copy(alpha = 0.08f), o, s)
                drawRect(edge, o, s, style = Stroke(1.dp.toPx()))
                if (sel.resizable) drawCircle(edge, 6.dp.toPx(), Offset(r[2] * scale, r[3] * scale))
                // Delete: a ✕ in a white circle at the top-right corner.
                val x = Offset(r[2] * scale, r[1] * scale)
                val rr = 12.dp.toPx()
                drawCircle(Color.White, rr, x)
                drawCircle(if (eink) Color.Black else Color(0xFF8E8E96), rr, x, style = Stroke(1.dp.toPx()))
                val k = 4.5.dp.toPx()
                drawLine(onSurfaceOnWhite, x + Offset(-k, -k), x + Offset(k, k), 1.75.dp.toPx())
                drawLine(onSurfaceOnWhite, x + Offset(-k, k), x + Offset(k, -k), 1.75.dp.toPx())
            }
        }

        val ed = editing?.takeIf { it.page == page }
        if (ed != null) FieldEditor(ed, st)

        val ch = choosing?.takeIf { it.page == page }
        if (ch != null) {
            val d = LocalDensity.current
            Box(
                Modifier
                    .offset { IntOffset((ch.rect[0] * scale).roundToInt(), (ch.rect[3] * scale).roundToInt()) }
                    .size(with(d) { ((ch.rect[2] - ch.rect[0]) * scale).toDp() }, 1.dp)
            ) {
                DropdownMenu(expanded = true, onDismissRequest = { st.choosing.value = null }) {
                    for (o in ch.options) DropdownMenuItem(
                        text = { Text(if (o == ch.value) "$o  ✓" else o) },
                        onClick = { st.choosing.value = null; st.choose(ch, o) },
                    )
                }
            }
        }
    }

    textAt?.let { at ->
        TextBoxDialog(
            onDone = { text ->
                textAt = null
                if (text.isNotBlank()) { st.placeAt(page, at.x, at.y, text.trimEnd()); st.tool.value = null }
            },
            onCancel = { textAt = null },
        )
    }
}

/** Typing in a text field, right where it is on the page. */
@Composable
private fun PageOverlayScope.FieldEditor(f: Field, st: FillState) {
    val d = LocalDensity.current
    val eink = LocalEink.current
    var text by remember(f.page, f.index) { mutableStateOf(f.value) }
    val focus = remember { FocusRequester() }
    var bottomInRoot by remember { mutableStateOf(0f) }
    val h = (f.rect[3] - f.rect[1]) * scale
    val fontPx = if (f.multiline) 12f * scale else (h * 0.55f).coerceAtMost(16f * scale)
    // Whatever is typed is kept when the editor goes away (Next, Done, a tap elsewhere).
    DisposableEffect(f.page, f.index) { onDispose { st.setText(f, text) } }
    BasicTextField(
        value = text,
        onValueChange = { text = it },
        singleLine = !f.multiline,
        textStyle = TextStyle(fontSize = with(d) { fontPx.toSp() }, color = Color.Black),
        keyboardOptions = KeyboardOptions(imeAction = if (f.multiline) ImeAction.Default else ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { st.step(f, true) }),
        // One-line fields: the text sits in the middle of the box, as it will on the page.
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize(), contentAlignment = if (f.multiline) Alignment.TopStart else Alignment.CenterStart) { inner() }
        },
        modifier = Modifier
            .offset { IntOffset((f.rect[0] * scale).roundToInt(), (f.rect[1] * scale).roundToInt()) }
            .size(with(d) { ((f.rect[2] - f.rect[0]) * scale).toDp() }, with(d) { h.toDp() })
            .background(Color.White)
            .background(if (eink) Color.Transparent else LocalSzPdf.current.formField)
            .border(2.dp, if (eink) Color.Black else MaterialTheme.colorScheme.primary)
            .padding(horizontal = 2.dp)
            .onGloballyPositioned { bottomInRoot = it.positionInRoot().y + it.size.height }
            .focusRequester(focus),
    )
    LaunchedEffect(f.page, f.index) { focus.requestFocus() }
    // Keep the field above the keyboard: when the keyboard covers it, scroll it near the top.
    val imeBottom = WindowInsets.ime.getBottom(d)
    val viewH = LocalView.current.height
    LaunchedEffect(f.page, f.index, imeBottom) {
        if (imeBottom <= 0) return@LaunchedEffect
        kotlinx.coroutines.delay(150) // the keyboard is still sliding in while this changes
        if (bottomInRoot > viewH - imeBottom - with(d) { 8.dp.toPx() }) {
            val y = ((f.rect[1] - 48f) / pageHeight).coerceAtLeast(0f)
            AppGraph.workspace.viewer(doc)?.goTo(DocTarget.Page(f.page, y))
        }
    }
}

/** The ✕ is drawn on the white page, so it stays dark in the dark theme too. */
private val onSurfaceOnWhite = Color(0xFF1E1E22)

private fun inside(p: Offset, r: FloatArray, tol: Float) =
    p.x >= r[0] - tol && p.x <= r[2] + tol && p.y >= r[1] - tol && p.y <= r[3] + tol
