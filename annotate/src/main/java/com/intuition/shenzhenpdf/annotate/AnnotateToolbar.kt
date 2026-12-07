package com.intuition.shenzhenpdf.annotate

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowRightAlt
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.CropSquare
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Highlight
import androidx.compose.material.icons.outlined.HorizontalRule
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.core.doc.OpenDoc

/** Annotate's tool bar: tools, colours, widths, undo/redo. */
@Composable
internal fun AnnotateToolbar(doc: OpenDoc) {
    val st = remember(doc.id) { DocAnnotations.of(doc) }
    val tool by st.tool.collectAsState()
    val pen by st.penColor.collectAsState()
    val hl by st.highlightColor.collectAsState()
    val width by st.width.collectAsState()
    val canUndo by st.canUndo.collectAsState()
    val canRedo by st.canRedo.collectAsState()

    if (Boox.isOnyx) BooxRawDrawing(st)
    Row(
        Modifier
            .onGloballyPositioned { c ->
                // The tool bar is not for drawing on (Boox raw drawing would otherwise draw under it).
                val b = c.boundsInRoot()
                st.excludeRects.clear()
                st.excludeRects += android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
            }
            .horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for ((t, icon, label) in tools) {
            IconToggleButton(checked = tool == t, onCheckedChange = { st.tool.value = t }) {
                Icon(icon, label, tint = if (tool == t) MaterialTheme.colorScheme.primary else LocalIconTint())
            }
        }
        VerticalDivider(Modifier.height(28.dp).padding(horizontal = 4.dp))
        // Colours and widths stay in place for the eraser (dimmed), so Undo never moves under the finger.
        val erasing = tool == Tool.ERASER
        Row(Modifier.alpha(if (erasing) 0.3f else 1f), verticalAlignment = Alignment.CenterVertically) {
            val highlighter = tool == Tool.HIGHLIGHTER
            val colors = if (highlighter) HighlightColors else PenColors
            val sel = if (highlighter) hl else pen
            for (c in colors) Swatch(c, c == sel && !erasing) {
                if (highlighter) st.highlightColor.value = c else st.penColor.value = c
                if (erasing) st.tool.value = Tool.PEN
            }
            VerticalDivider(Modifier.height(28.dp).padding(horizontal = 4.dp))
            for (w in PenWidths) WidthDot(w, w == width && !erasing) {
                st.width.value = w
                if (erasing) st.tool.value = Tool.PEN
            }
        }
        VerticalDivider(Modifier.height(28.dp).padding(horizontal = 4.dp))
        IconButton(onClick = { st.undo() }, enabled = canUndo) { Icon(Icons.AutoMirrored.Outlined.Undo, "Undo") }
        IconButton(onClick = { st.redo() }, enabled = canRedo) { Icon(Icons.AutoMirrored.Outlined.Redo, "Redo") }
    }
}

@Composable
private fun LocalIconTint() = MaterialTheme.colorScheme.onSurfaceVariant

private val tools: List<Triple<Tool, ImageVector, String>> by lazy {
    listOf(
        Triple(Tool.PEN, Icons.Outlined.Draw, "Pen"),
        Triple(Tool.HIGHLIGHTER, Icons.Outlined.Highlight, "Highlighter"),
        Triple(Tool.ERASER, EraserIcon, "Eraser"),
        Triple(Tool.LINE, Icons.Outlined.HorizontalRule, "Line"),
        Triple(Tool.ARROW, Icons.AutoMirrored.Outlined.ArrowRightAlt, "Arrow"),
        Triple(Tool.RECT, Icons.Outlined.CropSquare, "Rectangle"),
        Triple(Tool.ELLIPSE, Icons.Outlined.Circle, "Ellipse"),
        Triple(Tool.TEXT, Icons.Outlined.TextFields, "Text box"),
    )
}

@Composable
internal fun Swatch(color: Int, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(3.dp)
            .size(30.dp)
            .border(2.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
            .padding(4.dp)
            .background(Color(color), CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "Colour" + if (selected) ", chosen" else "" }
    )
}

@Composable
private fun WidthDot(w: Int, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(2.dp)
            .size(32.dp)
            .border(2.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "Width $w" },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size((3 + w * 2).dp).background(MaterialTheme.colorScheme.onSurface, CircleShape))
    }
}

/** An eraser, as Material has none. */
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
        confirmButton = { TextButton(onClick = { onDone(text) }) { Text("Add") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                modifier = Modifier.focusRequester(focus).width(320.dp),
                placeholder = { Text("Text") },
                minLines = 2,
            )
        },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}
