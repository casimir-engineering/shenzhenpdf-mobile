package com.intuition.shenzhenpdf.annotate.fill

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.annotate.isTablet
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.ui.LocalEink

/** Fill & Sign's tools (DESIGN.md § 17), or the field bar while typing in a form field. */
@Composable
internal fun FillToolbar(doc: OpenDoc) {
    val st = remember(doc.id) { FillState.of(doc) }
    val tool by st.tool.collectAsState()
    val editing by st.editing.collectAsState()
    val pad by st.pad.collectAsState()
    val sigVersion by Signatures.version.collectAsState()

    val ed = editing
    if (ed != null) {
        FieldBar(st, ed)
    } else Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            Modifier.then(if (isTablet()) Modifier.height(56.dp) else Modifier.fillMaxWidth().height(64.dp)),
            horizontalArrangement = if (isTablet()) Arrangement.spacedBy(8.dp) else Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for ((t, icon, label) in fillTools) {
                val initials = t == FillTool.INITIALS
                val pictured = t == FillTool.SIGNATURE || initials
                var menu by remember { mutableStateOf(false) }
                Box {
                    FillToolItem(
                        icon, label, tool == t,
                        onClick = {
                            when {
                                tool != t -> st.tool.value = t
                                // Tapped again: the saved one can be changed.
                                pictured && sigVersion >= 0 && Signatures.png(initials) != null -> menu = true
                                else -> st.tool.value = null
                            }
                        },
                        onLongClick = if (pictured) ({ menu = true }) else null,
                    )
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(if (initials) "Change initials" else "Change signature") },
                            onClick = { menu = false; st.pad.value = FillState.PadRequest(initials, null, 0f, 0f) },
                        )
                    }
                }
            }
        }
    }

    pad?.let { req ->
        SignaturePad(
            initials = req.initials,
            onSaved = { png ->
                st.pad.value = null
                val page = req.page
                if (page != null) {
                    st.placePicture(page, req.x, req.y, png, req.initials, req.box, req.pageWidth)
                    st.tool.value = null
                }
            },
            onCancel = { st.pad.value = null },
        )
    }
}

/** A tool: icon over its name; the selected one's icon on a `primaryContainer` pill (inverted on e-ink). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FillToolItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit, onLongClick: (() -> Unit)?) {
    val eink = LocalEink.current
    val c = MaterialTheme.colorScheme
    Column(
        Modifier
            .width(72.dp)
            .height(56.dp)
            .semantics { this.selected = selected }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = if (eink) null else ripple(bounded = false, radius = 32.dp),
                role = Role.Tab,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(56.dp, 32.dp).then(if (selected) Modifier.background(c.primaryContainer, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = if (selected) c.onPrimaryContainer else c.onSurfaceVariant) }
        Text(
            label, style = MaterialTheme.typography.labelMedium, maxLines = 1,
            color = if (selected && !eink) c.onSurface else c.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/** While typing in a field: previous / next field, which field this is, and Done. */
@Composable
private fun FieldBar(st: FillState, f: Field) {
    val all = st.typedFields()
    val i = all.indexOfFirst { it.page == f.page && it.index == f.index }
    val n = all.size
    val where = if (i >= 0) "${i + 1} of $n" else ""
    val text = when {
        i < 0 -> f.label.orEmpty()
        f.label != null -> "${f.label} · $where"
        else -> "Field $where"
    }
    Row(
        Modifier.fillMaxWidth().height(48.dp).background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { st.step(f, false) }, enabled = i > 0) { Icon(Icons.Rounded.KeyboardArrowUp, "Previous field") }
        IconButton(onClick = { st.step(f, true) }, enabled = i in 0 until n - 1) { Icon(Icons.Rounded.KeyboardArrowDown, "Next field") }
        Text(
            text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        TextButton(onClick = { st.editing.value = null }) { Text("Done") }
    }
}

private val fillTools: List<Triple<FillTool, ImageVector, String>> by lazy {
    listOf(
        Triple(FillTool.TEXT, Icons.Rounded.TextFields, "Text"),
        Triple(FillTool.CHECK, Icons.Rounded.Check, "Check"),
        Triple(FillTool.DATE, Icons.Rounded.CalendarToday, "Date"),
        Triple(FillTool.SIGNATURE, Icons.Rounded.Gesture, "Signature"),
        Triple(FillTool.INITIALS, Icons.Rounded.Title, "Initials"),
    )
}
