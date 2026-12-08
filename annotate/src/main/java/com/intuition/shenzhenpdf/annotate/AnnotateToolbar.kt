package com.intuition.shenzhenpdf.annotate

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowRightAlt
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.HorizontalRule
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.activity.compose.BackHandler
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.feature.LocalNavigator
import com.intuition.shenzhenpdf.core.ui.LocalEink
import com.intuition.shenzhenpdf.core.ui.LocalSzPdf
import kotlin.math.abs

/** Phone or tablet: tablets (≥ 600 dp wide) get one strip with everything inline, phones a bar and a tray. */
@Composable
internal fun isTablet() = LocalConfiguration.current.screenWidthDp >= 600

/** Undo / Redo, drawn by the shell at the end of its top bar while Draw or Fill & Sign is on. */
@Composable
internal fun UndoRedo(doc: OpenDoc) {
    val st = remember(doc.id) { DocAnnotations.of(doc) }
    val canUndo by st.canUndo.collectAsState()
    val canRedo by st.canRedo.collectAsState()
    IconButton(onClick = { st.undo() }, enabled = canUndo) { Icon(Icons.AutoMirrored.Rounded.Undo, "Undo") }
    IconButton(onClick = { st.redo() }, enabled = canRedo) { Icon(Icons.AutoMirrored.Rounded.Redo, "Redo") }
}

/** Draw's tools (DESIGN.md § 16): the phone's bar with its tray, or the tablet's strip. */
@Composable
internal fun AnnotateToolbar(doc: OpenDoc) {
    val st = remember(doc.id) { DocAnnotations.of(doc) }
    val nav = LocalNavigator.current
    SideEffect { st.navigator = nav }
    var clearAsk by remember { mutableStateOf<Int?>(null) }
    val askClear = { clearAsk = AppGraph.workspace.viewer(doc)?.position?.value?.page ?: 0 }

    if (Boox.isOnyx) BooxRawDrawing(st)
    Box(
        Modifier
            .fillMaxWidth()
            .onGloballyPositioned { c ->
                // The tool bar is not for drawing on (Boox raw drawing would otherwise draw under it).
                val b = c.boundsInRoot()
                st.excludeRects.clear()
                st.excludeRects += android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
            },
        contentAlignment = Alignment.Center,
    ) {
        if (isTablet()) TabletStrip(st, askClear) else PhoneBar(st, askClear)
    }
    clearAsk?.let { page ->
        ClearPageDialog(page, onClear = { clearAsk = null; st.clearPage(page) }, onCancel = { clearAsk = null })
    }
}

private val shapeTools = listOf(
    Triple(Tool.LINE, Icons.Rounded.HorizontalRule, "Line"),
    Triple(Tool.ARROW, Icons.AutoMirrored.Rounded.ArrowRightAlt, "Arrow"),
    Triple(Tool.RECT, Icons.Rounded.CropSquare, "Rectangle"),
    Triple(Tool.ELLIPSE, Icons.Outlined.Circle, "Ellipse"),
)

private enum class Slot(val label: String) { PEN("Pen"), HIGHLIGHTER("Highlighter"), ERASER("Eraser"), SHAPES("Shapes"), TEXT("Text box") }

private fun slotOf(t: Tool) = when {
    t == Tool.PEN -> Slot.PEN
    t == Tool.HIGHLIGHTER -> Slot.HIGHLIGHTER
    t == Tool.ERASER -> Slot.ERASER
    t == Tool.TEXT -> Slot.TEXT
    else -> Slot.SHAPES
}

private fun slotIcon(s: Slot): ImageVector = when (s) {
    Slot.PEN -> Icons.Rounded.Edit
    Slot.HIGHLIGHTER -> Icons.Rounded.BorderColor
    Slot.ERASER -> EraserIcon
    Slot.SHAPES -> Icons.Rounded.Category
    Slot.TEXT -> Icons.Rounded.TextFields
}

private fun DocAnnotations.choose(s: Slot) {
    tool.value = when (s) {
        Slot.PEN -> Tool.PEN
        Slot.HIGHLIGHTER -> Tool.HIGHLIGHTER
        Slot.ERASER -> Tool.ERASER
        Slot.SHAPES -> shape.value
        Slot.TEXT -> Tool.TEXT
    }
}

/** The ink colour a tool's glyph takes when selected (pen and highlighter only). */
@Composable
private fun glyphTint(s: Slot, selected: Boolean, pen: Int, hl: Int): Color {
    val eink = LocalEink.current
    return when {
        !selected -> MaterialTheme.colorScheme.onSurfaceVariant
        eink -> MaterialTheme.colorScheme.onPrimaryContainer
        s == Slot.PEN -> Color(pen)
        s == Slot.HIGHLIGHTER -> Color(hl)
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }
}

// ---- phone ----------------------------------------------------------------------------------------------------

@Composable
private fun PhoneBar(st: DocAnnotations, askClear: () -> Unit) {
    val tool by st.tool.collectAsState()
    val pen by st.penColor.collectAsState()
    val hl by st.highlightColor.collectAsState()
    val penW by st.penWidth.collectAsState()
    val hlW by st.highlightWidth.collectAsState()
    val tray by st.trayOpen.collectAsState()
    val current = slotOf(tool)
    // A tap outside the tray closes it before the tap reaches a button here; that button must not reopen it.
    var closedAt by remember { mutableStateOf(0L) }
    fun toggleTray() {
        if (tray) st.trayOpen.value = false
        else if (SystemClock.uptimeMillis() - closedAt > 300) st.trayOpen.value = true
    }

    Row(
        Modifier.fillMaxWidth().height(64.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (s in Slot.entries) {
            val sel = s == current
            ToolSlot(slotIcon(s), s.label, sel, glyphTint(s, sel, pen, hl)) {
                if (sel) toggleTray() else { st.trayOpen.value = false; st.choose(s) }
            }
        }
        BarDivider()
        val color = if (current == Slot.HIGHLIGHTER) hl else pen
        val widthIndex = when (current) {
            Slot.HIGHLIGHTER -> HighlightWidths.indexOf(hlW)
            Slot.PEN, Slot.SHAPES -> PenWidths.indexOf(penW)
            else -> -1
        }
        CurrentSwatch(color, widthIndex, current, onClick = ::toggleTray)
    }

    // Back closes the tray first; only the next Back leaves Annotate.
    BackHandler(enabled = tray) { st.trayOpen.value = false; closedAt = SystemClock.uptimeMillis() }
    if (tray) {
        Popup(
            popupPositionProvider = AboveBar,
            onDismissRequest = { st.trayOpen.value = false; closedAt = SystemClock.uptimeMillis() },
            properties = PopupProperties(focusable = false, dismissOnClickOutside = true),
        ) {
            Tray { TrayContent(st, current, pen, hl, penW, hlW, tool, onClear = { st.trayOpen.value = false; askClear() }) }
        }
    }
}

/** Puts the tray right above the tool bar, across the window. */
private object AboveBar : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) =
        IntOffset((windowSize.width - popupContentSize.width) / 2, anchorBounds.top - popupContentSize.height)
}

@Composable
private fun Tray(content: @Composable () -> Unit) {
    val eink = LocalEink.current
    val rise = with(LocalDensity.current) { 4.dp.roundToPx() }
    val shown = remember { MutableTransitionState(eink).apply { targetState = true } }
    val shape = MaterialTheme.shapes.medium
    Box(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)) {
        AnimatedVisibility(
            shown,
            enter = if (eink) fadeIn(tween(0)) else fadeIn(tween(120)) + slideInVertically(tween(120)) { rise },
        ) {
            Surface(
                color = LocalSzPdf.current.dialog,
                shape = shape,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (eink) Modifier.border(2.dp, Color.Black, shape) else Modifier.shadow(3.dp, shape)),
            ) {
                Box(Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) { content() }
            }
        }
    }
}

@Composable
private fun TrayContent(
    st: DocAnnotations, slot: Slot, pen: Int, hl: Int, penW: Float, hlW: Float, tool: Tool, onClear: () -> Unit,
) {
    if (slot == Slot.ERASER) {
        ClearPageButton(onClear)
        return
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) { Colours(st, slot, pen, hl) }
        if (slot != Slot.TEXT) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                if (slot == Slot.SHAPES) {
                    Shapes(st, tool)
                    BarDivider()
                }
                Widths(st, slot, pen, hl, penW, hlW)
            }
        }
    }
}

// ---- tablet ---------------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TabletStrip(st: DocAnnotations, askClear: () -> Unit) {
    val tool by st.tool.collectAsState()
    val pen by st.penColor.collectAsState()
    val hl by st.highlightColor.collectAsState()
    val penW by st.penWidth.collectAsState()
    val hlW by st.highlightWidth.collectAsState()
    val finger by FingerMode.draws.collectAsState(false)
    val current = slotOf(tool)

    Row(
        Modifier.height(56.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (s in Slot.entries) {
            val sel = s == current
            ToolSlot(slotIcon(s), s.label, sel, glyphTint(s, sel, pen, hl)) { st.choose(s) }
        }
        BarDivider()
        CompositionLocalProvider(LocalSlot provides 44.dp) {
            when (current) {
                Slot.ERASER -> ClearPageButton(askClear)
                else -> {
                    Colours(st, current, pen, hl, MaterialTheme.colorScheme.surface)
                    if (current == Slot.SHAPES) { BarDivider(); Shapes(st, tool) }
                    if (current != Slot.TEXT) { BarDivider(); Widths(st, current, pen, hl, penW, hlW) }
                }
            }
        }
        BarDivider()
        TooltipBox(
            positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
            tooltip = { PlainTooltip { Text("Draw with finger") } },
            state = rememberTooltipState(),
        ) {
            val eink = LocalEink.current
            IconToggleButton(
                checked = finger,
                onCheckedChange = { FingerMode.set(it) },
                colors = IconButtonDefaults.iconToggleButtonColors(
                    checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            ) { Icon(Icons.Rounded.TouchApp, "Draw with finger", tint = if (finger && eink) Color.White else androidx.compose.material3.LocalContentColor.current) }
        }
    }
}

/** Width of one slot in the bars: 48, a little less inline on the tablet strip so everything fits in one row. */
private val LocalSlot = staticCompositionLocalOf { 48.dp }

// ---- pieces ---------------------------------------------------------------------------------------------------

@Composable
private fun BarDivider() {
    Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(32.dp).background(MaterialTheme.colorScheme.outlineVariant))
}

/** A tool: a 48 target, selected on a `primaryContainer` pill 48 × 32 (inverted on e-ink). */
@Composable
private fun ToolSlot(icon: ImageVector, label: String, selected: Boolean, tint: Color, onClick: () -> Unit) {
    val eink = LocalEink.current
    Box(
        Modifier
            .size(LocalSlot.current, 48.dp)
            .selectable(
                selected = selected, onClick = onClick, role = Role.RadioButton,
                interactionSource = remember { MutableInteractionSource() },
                indication = if (eink) null else androidx.compose.material3.ripple(bounded = false, radius = 24.dp),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Box(Modifier.size(LocalSlot.current, 32.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape))
        Icon(icon, label, tint = tint)
    }
}

/** The phone bar's last slot: the current tool's colour, 28 dp, in a ring as thick as its width. */
@Composable
private fun CurrentSwatch(color: Int, widthIndex: Int, slot: Slot, onClick: () -> Unit) {
    val dimmed = slot == Slot.ERASER
    val ring = MaterialTheme.colorScheme.onSurfaceVariant
    val eink = LocalEink.current
    Box(
        Modifier
            .size(48.dp)
            .selectable(
                selected = false, onClick = onClick, role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = if (eink) null else androidx.compose.material3.ripple(bounded = false, radius = 24.dp),
            )
            .semantics {
                contentDescription = when (slot) {
                    Slot.ERASER -> "Clear page"
                    Slot.TEXT -> "Colour"
                    else -> "Colour and width"
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(28.dp)) {
            val r = size.minDimension / 2
            val ringW = when (widthIndex) { 0 -> 1.dp.toPx(); 1 -> 2.dp.toPx(); 2 -> 3.5.dp.toPx(); else -> 1.dp.toPx() }
            drawCircle(if (eink) Color.Black else ring, r - ringW / 2, style = Stroke(ringW))
            drawCircle(Color(color).copy(alpha = if (dimmed) 0.35f else 1f), r - ringW - 2.dp.toPx())
        }
    }
}

@Composable
private fun Colours(st: DocAnnotations, slot: Slot, pen: Int, hl: Int, against: Color = LocalSzPdf.current.dialog) {
    val highlighter = slot == Slot.HIGHLIGHTER
    val colors = if (highlighter) HighlightColors else PenColors
    val sel = if (highlighter) hl else pen
    for (c in colors) ColourSwatch(c, c == sel, against) {
        if (highlighter) st.setHighlightColor(c) else st.setPenColor(c)
    }
}

/** A 32 dp colour in a 48 target; the chosen one has a 2 dp ring 2 dp out (e-ink: every swatch ringed, chosen checked). */
@Composable
internal fun ColourSwatch(color: Int, selected: Boolean, against: Color = LocalSzPdf.current.dialog, onClick: () -> Unit) {
    val eink = LocalEink.current
    val ring = MaterialTheme.colorScheme.onSurface
    // A colour close to what is behind it (black on the dark theme) gets a hairline so it can be seen.
    val faint = abs(Color(color).luminance() - against.luminance()) < 0.08f
    val hair = MaterialTheme.colorScheme.outline
    Box(
        Modifier
            .size(LocalSlot.current, 48.dp)
            .selectable(
                selected = selected, onClick = onClick, role = Role.RadioButton,
                interactionSource = remember { MutableInteractionSource() },
                indication = if (eink) null else androidx.compose.material3.ripple(bounded = false, radius = 24.dp),
            )
            .semantics { contentDescription = colorName(color) },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(40.dp)) {
            val r = 16.dp.toPx()
            drawCircle(Color(color), r)
            if (faint && !eink) drawCircle(hair, r - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
            if (eink) drawCircle(Color.Black, r - 0.75.dp.toPx(), style = Stroke(1.5.dp.toPx()))
            else if (selected) drawCircle(ring, r + 3.dp.toPx(), style = Stroke(2.dp.toPx()))
        }
        if (eink && selected) {
            Icon(Icons.Rounded.Check, null, tint = if (Color(color).luminance() > 0.4f) Color.Black else Color.White)
        }
    }
}

@Composable
private fun Widths(st: DocAnnotations, slot: Slot, pen: Int, hl: Int, penW: Float, hlW: Float) {
    val highlighter = slot == Slot.HIGHLIGHTER
    val widths = if (highlighter) HighlightWidths else PenWidths
    val sel = if (highlighter) hlW else penW
    widths.forEachIndexed { i, w ->
        WidthDot(w, highlighter, if (highlighter) Color(hl) else Color(pen), w == sel, WidthNames[i]) {
            if (highlighter) st.setHighlightWidth(w) else st.setPenWidth(w)
        }
    }
}

/** A dot for a width in a 48 target, the chosen one on a pill. Highlighters show their width at 100 % zoom
 *  (1 pt = 4/3 dp); pen widths that thin could not be told apart, so they grow from a 2 dp base. */
@Composable
private fun WidthDot(widthPt: Float, highlighter: Boolean, color: Color, selected: Boolean, name: String, onClick: () -> Unit) {
    val eink = LocalEink.current
    val d: Dp = (if (highlighter) widthPt * 4f / 3f else 2f + widthPt * 2.2f).dp
    Box(
        Modifier
            .size(LocalSlot.current, 48.dp)
            .selectable(
                selected = selected, onClick = onClick, role = Role.RadioButton,
                interactionSource = remember { MutableInteractionSource() },
                indication = if (eink) null else androidx.compose.material3.ripple(bounded = false, radius = 24.dp),
            )
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Box(Modifier.size(LocalSlot.current, 32.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape))
        Box(Modifier.size(d).background(if (eink) (if (selected) Color.White else Color.Black) else color, CircleShape))
    }
}

@Composable
private fun Shapes(st: DocAnnotations, tool: Tool) {
    for ((t, icon, label) in shapeTools) {
        val sel = tool == t
        ToolSlot(icon, label, sel, if (sel) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant) {
            st.setShape(t)
        }
    }
}

@Composable
private fun ClearPageButton(onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.height(48.dp)) {
        Icon(Icons.Rounded.DeleteSweep, null, Modifier.padding(end = 8.dp))
        Text("Clear page")
    }
}

@Composable
private fun ClearPageDialog(page: Int, onClear: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Clear all drawings on page ${page + 1}?", style = MaterialTheme.typography.titleLarge) },
        containerColor = LocalSzPdf.current.dialog,
        confirmButton = {
            Button(
                onClick = onClear,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) { Text("Clear") }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}

/** An eraser, as Material's InkEraser is not in this icon set. */
internal val EraserIcon: ImageVector by lazy {
    ImageVector.Builder("Eraser", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineJoin = StrokeJoin.Round) {
            moveTo(14f, 3.5f); lineTo(20.5f, 10f); lineTo(11f, 19.5f); lineTo(4.5f, 13f); close()
            moveTo(8.5f, 9f); lineTo(15f, 15.5f)
            moveTo(11f, 20.5f); lineTo(20.5f, 20.5f)
        }
    }.build()
}

/** Asks for the text of a text box. */
@Composable
internal fun TextBoxDialog(initial: String = "", onDone: (String) -> Unit, onCancel: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = LocalSzPdf.current.dialog,
        confirmButton = { TextButton(onClick = { onDone(text) }, enabled = text.isNotBlank()) { Text("Add") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                modifier = Modifier.focusRequester(focus).widthIn(max = 320.dp),
                placeholder = { Text("Type the text") },
                minLines = 2,
            )
        },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}
