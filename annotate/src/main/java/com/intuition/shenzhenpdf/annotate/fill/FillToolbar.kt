package com.intuition.shenzhenpdf.annotate.fill

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.annotate.DocAnnotations
import com.intuition.shenzhenpdf.core.doc.OpenDoc

/** Fill & Sign's tool bar: what a tap places, or Previous/Next/Done while typing in a field. */
@Composable
internal fun FillToolbar(doc: OpenDoc) {
    val st = remember(doc.id) { FillState.of(doc) }
    val ann = remember(doc.id) { DocAnnotations.of(doc) }
    val tool by st.tool.collectAsState()
    val editing by st.editing.collectAsState()
    val pad by st.pad.collectAsState()
    val canUndo by ann.canUndo.collectAsState()
    val canRedo by ann.canRedo.collectAsState()
    var menu by remember { mutableStateOf(false) }

    val ed = editing
    if (ed != null) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { st.step(ed, false) }) { Text("Previous") }
            TextButton(onClick = { st.step(ed, true) }) { Text("Next") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { st.editing.value = null }) { Text("Done") }
        }
    } else {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for ((t, icon, label) in fillTools) {
                FilterChip(
                    selected = tool == t,
                    onClick = { st.tool.value = if (tool == t) null else t },
                    label = { Text(label) },
                    leadingIcon = { Icon(icon, null) },
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
            VerticalDivider(Modifier.height(28.dp).padding(horizontal = 4.dp))
            IconButton(onClick = { ann.undo() }, enabled = canUndo) { Icon(Icons.AutoMirrored.Outlined.Undo, "Undo") }
            IconButton(onClick = { ann.redo() }, enabled = canRedo) { Icon(Icons.AutoMirrored.Outlined.Redo, "Redo") }
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Outlined.MoreVert, "More")
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("New signature") },
                        onClick = { menu = false; st.pad.value = FillState.PadRequest(false, null, 0f, 0f) },
                    )
                    DropdownMenuItem(
                        text = { Text("New initials") },
                        onClick = { menu = false; st.pad.value = FillState.PadRequest(true, null, 0f, 0f) },
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
        }
    }

    pad?.let { req ->
        SignaturePad(
            initials = req.initials,
            onSaved = { png ->
                st.pad.value = null
                val page = req.page
                if (page != null) {
                    st.placePicture(page, req.x, req.y, png, req.initials, req.box)
                    st.tool.value = null
                }
            },
            onCancel = { st.pad.value = null },
        )
    }
}

private val fillTools: List<Triple<FillTool, ImageVector, String>> by lazy {
    listOf(
        Triple(FillTool.TEXT, Icons.Outlined.TextFields, "Text"),
        Triple(FillTool.CHECK, Icons.Outlined.Check, "Tick"),
        Triple(FillTool.DATE, Icons.Outlined.Today, "Date"),
        Triple(FillTool.SIGNATURE, Icons.Outlined.Gesture, "Signature"),
        Triple(FillTool.INITIALS, Icons.Outlined.Title, "Initials"),
    )
}
