package com.intuition.shenzhenpdf.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuOpen
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.docs.PaneLayout
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import com.intuition.shenzhenpdf.core.ui.LocalEink

/** The strip of open tabs. Tap shows a tab; long press: close, open in the other pane. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TabStrip(state: ShellState, tabs: List<OpenDoc>, layout: PaneLayout) {
    val listState = rememberLazyListState()
    val eink = LocalEink.current
    val focusedId = if (layout.home) null else layout.focusedId()
    LaunchedEffect(focusedId, tabs.size) {
        val i = tabs.indexOfFirst { it.id == focusedId }
        if (i >= 0) { if (eink) listState.scrollToItem(i) else listState.animateScrollToItem(i) }
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        LazyRow(
            state = listState,
            modifier = Modifier.fillMaxWidth().height(40.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
        ) {
            itemsIndexed(tabs, key = { _, d -> d.id }) { _, doc ->
                val inFocused = doc.id == focusedId
                val inOther = !layout.home && layout.split && (doc.id == layout.first || doc.id == layout.second) && !inFocused
                var menu by remember { mutableStateOf(false) }
                Box {
                    Row(
                        Modifier.height(32.dp).widthIn(max = 220.dp).clip(RoundedCornerShape(8.dp))
                            .background(
                                when {
                                    inFocused -> MaterialTheme.colorScheme.surface
                                    inOther -> MaterialTheme.colorScheme.surfaceContainerHighest
                                    else -> MaterialTheme.colorScheme.surfaceContainer
                                },
                            )
                            .then(if (eink && inFocused) Modifier.border(1.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(8.dp)) else Modifier)
                            .combinedClickable(onClick = { state.ws.show(doc) }, onLongClick = { menu = true })
                            .padding(start = 12.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            doc.ref.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (inFocused) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        IconButton(onClick = { state.closeTab(doc) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, "Close", Modifier.size(16.dp))
                        }
                    }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("Close") }, onClick = { menu = false; state.closeTab(doc) })
                        DropdownMenuItem(text = { Text("Open in other pane") }, onClick = { menu = false; state.ws.showInOtherPane(doc) })
                        if (layout.split) DropdownMenuItem(text = { Text("Show one pane") }, onClick = {
                            menu = false; state.ws.show(doc); state.ws.unsplit()
                        })
                    }
                }
            }
        }
    }
}

/** The bar above the document: home, name, search, modes, actions, panels, overflow. */
@Composable
fun DocToolbar(state: ShellState, doc: OpenDoc) {
    val modes = remember(doc.id) { AppGraph.features.docModes().filter { doc.ref.kind in it.kinds } }
    val tick = docTick(state, doc)
    val actions = remember(doc.id, tick) { AppGraph.features.docActions().filter { runCatching { it.isAvailable(doc) }.getOrDefault(false) } }
    val panels = remember(doc.id, tick) { AppGraph.features.sidePanels().filter { runCatching { it.available(doc) }.getOrDefault(false) } }
    val mode by doc.mode.collectAsState()
    var overflow by remember { mutableStateOf(false) }
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp)
                // Swipe along the toolbar to go to the next or previous tab.
                .pointerInput(doc.id) {
                    var dx = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dx = 0f },
                        onDragEnd = {
                            val tabs = state.ws.tabs.value
                            val i = tabs.indexOfFirst { it.id == doc.id }
                            val n = if (dx < -120f) i + 1 else if (dx > 120f) i - 1 else i
                            tabs.getOrNull(n)?.takeIf { n != i }?.let { state.ws.show(it) }
                        },
                    ) { change, d -> change.consume(); dx += d }
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.wide) {
                IconButton(onClick = { state.leftOpen = !state.leftOpen }) {
                    Icon(if (state.leftOpen) Icons.AutoMirrored.Rounded.MenuOpen else Icons.Rounded.ViewSidebar, if (state.leftOpen) "Hide side panel" else "Show side panel")
                }
            }
            IconButton(onClick = { state.home() }) { Icon(Icons.Rounded.Home, "Home") }
            Text(
                doc.ref.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
            )
            IconButton(onClick = { if (state.searchOpen) state.closeSearch() else state.openSearch() }) { Icon(Icons.Rounded.Search, "Search") }
            modes.forEach { m ->
                IconToggleButton(checked = mode == m.id, onCheckedChange = { state.toggleMode(doc, m.id) }) {
                    Icon(m.icon, m.title, tint = if (mode == m.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                }
            }
            if (state.wide) actions.filter { it.prominent && it.icon != null }.forEach { a ->
                IconButton(onClick = { a.run(state.actionContext(), doc) }) { Icon(a.icon!!, a.title) }
            }
            if (!state.wide && panels.isNotEmpty()) {
                IconButton(onClick = { state.sheetPanel = panels.first().id }) { Icon(Icons.Rounded.ViewAgenda, "Panels") }
            }
            Box {
                IconButton(onClick = { overflow = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                DropdownMenu(overflow, { overflow = false }) {
                    val inMenu = if (state.wide) actions.filter { !(it.prominent && it.icon != null) } else actions
                    inMenu.forEach { a ->
                        DropdownMenuItem(
                            text = { Text(a.title) },
                            leadingIcon = a.icon?.let { { Icon(it, null) } },
                            onClick = { overflow = false; a.run(state.actionContext(), doc) },
                        )
                    }
                    if (inMenu.isNotEmpty()) HorizontalDivider()
                    val layout = state.ws.layout.value
                    if (layout.split) DropdownMenuItem(text = { Text("Show one pane") }, onClick = { overflow = false; state.ws.unsplit() })
                    else if (state.ws.tabs.value.size > 1) DropdownMenuItem(text = { Text("Split") }, onClick = {
                        overflow = false
                        val other = state.ws.tabs.value.firstOrNull { it.id != doc.id }
                        if (other != null) state.ws.split(doc, other)
                    })
                    DropdownMenuItem(text = { Text("Save a copy…") }, onClick = { overflow = false; state.saveCopy(doc) })
                    DropdownMenuItem(text = { Text("Close") }, onClick = { overflow = false; state.closeTab(doc) })
                    DropdownMenuItem(
                        text = { Text("Settings") }, leadingIcon = { Icon(Icons.Rounded.Settings, null) },
                        onClick = { overflow = false; state.openSettings() },
                    )
                }
            }
        }
    }
}

/** Panels the left pane / sheet can show for [doc]: the shell's Documents panel first, then features'. */
@Composable
fun availablePanels(doc: OpenDoc?): List<PanelEntry> {
    val tick = docTick(null, doc)
    val features = remember(doc?.id, tick) { AppGraph.features.sidePanels().filter { runCatching { it.available(doc) }.getOrDefault(false) } }
    return listOf(PanelEntry(PANEL_DOCUMENTS, "Documents", Icons.Rounded.FolderOpen, null)) +
        features.map { PanelEntry(it.id, it.title, it.icon, it) }
}

class PanelEntry(
    val id: String,
    val title: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val panel: com.intuition.shenzhenpdf.core.feature.SidePanel?,
)

@Composable
fun PanelContent(state: ShellState, entry: PanelEntry, doc: OpenDoc?) {
    if (entry.panel == null) DocumentsPanel(state) else entry.panel.content(doc)
}

/** Wide windows: an icon rail with the panels, and the chosen panel when open. */
@Composable
fun LeftPane(state: ShellState, doc: OpenDoc?) {
    val entries = availablePanels(doc)
    val current = entries.firstOrNull { it.id == state.leftPanel } ?: entries.first()
    Row(Modifier.fillMaxHeight()) {
        Column(
            Modifier.width(56.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(top = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            entries.forEach { e ->
                val selected = state.leftOpen && e.id == current.id
                Box {
                    IconButton(onClick = {
                        if (selected) state.leftOpen = false else { state.leftPanel = e.id; state.leftOpen = true }
                    }) {
                        Icon(e.icon, e.title, tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (doc != null) e.panel?.badge?.let { b -> b(doc)?.takeIf { it > 0 }?.let { n -> Badge(n, Modifier.align(Alignment.TopEnd)) } }
                }
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { state.openSettings() }) { Icon(Icons.Rounded.Settings, "Settings", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (state.leftOpen) {
            Column(Modifier.width(300.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainerLow)) {
                Text(
                    current.title, style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
                )
                Box(Modifier.fillMaxSize()) { PanelContent(state, current, doc) }
            }
        }
    }
}

@Composable
private fun Badge(n: Int, modifier: Modifier) {
    Box(
        modifier.padding(4.dp).heightIn(min = 16.dp).widthIn(min = 16.dp)
            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) { Text("$n", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary) }
}

/** Phones: the panels in a bottom sheet, one tab per panel. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun PanelSheet(state: ShellState, doc: OpenDoc?) {
    val id = state.sheetPanel ?: return
    val entries = availablePanels(doc)
    val current = entries.firstOrNull { it.id == id } ?: entries.first()
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = { state.sheetPanel = null },
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        androidx.compose.material3.PrimaryScrollableTabRow(
            selectedTabIndex = entries.indexOf(current).coerceAtLeast(0),
            edgePadding = 8.dp,
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
        ) {
            entries.forEach { e ->
                androidx.compose.material3.Tab(
                    selected = e.id == current.id,
                    onClick = { state.sheetPanel = e.id },
                    text = { Text(e.title) },
                )
            }
        }
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.75f)) { PanelContent(state, current, doc) }
    }
}

/** The shell's own panel: open tabs, then recent documents. */
@Composable
fun DocumentsPanel(state: ShellState) {
    val tabs by state.ws.tabs.collectAsState()
    val recents by state.ws.recents.collectAsState()
    val active by state.ws.active.collectAsState()
    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize()) {
        if (tabs.isNotEmpty()) {
            item { SectionLabel("Open") }
            tabs.forEach { d ->
                item(key = "tab-" + d.id) {
                    PanelRow(d.ref.name, null, selected = d.id == active?.id) { state.ws.show(d); state.sheetPanel = null }
                }
            }
        }
        val openKeys = tabs.map { it.ref.key }.toSet()
        val rest = recents.filter { it.ref.key !in openKeys }
        if (rest.isNotEmpty()) {
            item { SectionLabel("Recent") }
            rest.forEach { r ->
                item(key = "recent-" + r.ref.key) {
                    PanelRow(r.ref.name, folderOf(r.ref), selected = false) { state.sheetPanel = null; state.openRecent(r) }
                }
            }
        }
    }
}

@Composable
fun SectionLabel(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun PanelRow(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(8.dp))
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        if (subtitle != null) Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The folder a document is in, as the person would name it. */
fun folderOf(ref: com.intuition.shenzhenpdf.core.doc.DocRef): String? {
    val p = ref.path ?: return null
    val parent = java.io.File(p).parentFile ?: return null
    val root = android.os.Environment.getExternalStorageDirectory().absolutePath
    return if (parent.absolutePath == root) "Phone storage" else parent.name
}

/**
 * Changes whenever what features base their availability on may have changed: the viewer finished loading, its
 * outline or page count arrived, the file was rewritten, the mode changed. Panels and actions are re-checked then.
 */
@Composable
fun docTick(@Suppress("UNUSED_PARAMETER") state: ShellState?, doc: OpenDoc?): Int {
    if (doc == null) return 0
    return androidx.compose.runtime.key(doc.id) {
        val viewer = remember { AppGraph.workspace.viewer(doc) }
        val vs = viewer?.state?.collectAsState()?.value
        val outline = viewer?.outline?.collectAsState()?.value
        val pages = viewer?.pageCount?.collectAsState()?.value
        val rev by doc.revision.collectAsState()
        val mode by doc.mode.collectAsState()
        java.util.Objects.hash(vs, outline?.size, pages, rev, mode)
    }
}
