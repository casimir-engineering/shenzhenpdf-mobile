package com.intuition.shenzhenpdf.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.AppSettings
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.feature.DocAction
import com.intuition.shenzhenpdf.core.feature.DocMode
import com.intuition.shenzhenpdf.core.feature.Order
import com.intuition.shenzhenpdf.core.feature.SidePanel
import com.intuition.shenzhenpdf.core.ui.LocalEink
import com.intuition.shenzhenpdf.core.ui.LocalSzPdf
import com.intuition.shenzhenpdf.core.ui.SzPdfTextStyles
import com.intuition.shenzhenpdf.core.viewer.DocTarget
import com.intuition.shenzhenpdf.docs.PaneLayout
import kotlinx.coroutines.launch

// ------------------------------------------------------------------------------------------------ tab strip

/** The strip of open tabs (DESIGN.md § 10). Tap shows a tab; long press: a menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TabStrip(state: ShellState, tabs: List<OpenDoc>, layout: PaneLayout) {
    val listState = rememberLazyListState()
    val eink = LocalEink.current
    val wide = state.wide
    val focusedId = if (layout.home) null else layout.focusedId()
    LaunchedEffect(focusedId, tabs.size) {
        val i = tabs.indexOfFirst { it.id == focusedId }
        if (i >= 0) { if (eink) listState.scrollToItem(i) else listState.animateScrollToItem(i) }
    }
    val strip = MaterialTheme.colorScheme.surfaceContainer
    val h = if (wide) 40.dp else 36.dp
    Box(
        Modifier.fillMaxWidth().height(h).background(strip)
            .then(if (eink) Modifier.drawBehind { drawLine(Color.Black, Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), 2.dp.toPx()) } else Modifier),
    ) {
        LazyRow(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.Bottom,
            contentPadding = PaddingValues(horizontal = 8.dp),
        ) {
            itemsIndexed(tabs, key = { _, d -> d.id }) { _, doc ->
                val active = doc.id == focusedId
                val inOther = !layout.home && layout.split && (doc.id == layout.first || doc.id == layout.second) && !active
                var menu by remember { mutableStateOf(false) }
                val shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)
                Box {
                    Row(
                        Modifier.height(h - 4.dp).widthIn(max = if (wide) 240.dp else 180.dp).clip(shape)
                            .background(if (active) MaterialTheme.colorScheme.surface else Color.Transparent)
                            .then(if (eink && active) Modifier.border(2.dp, Color.Black, shape) else Modifier)
                            .combinedClickable(onClick = { state.ws.show(doc) }, onLongClick = { menu = true })
                            .padding(start = 12.dp, end = if (active) 2.dp else 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val (glyph, tint) = kindGlyph(doc.ref.kind)
                        Icon(glyph, null, Modifier.size(16.dp), tint = if (eink) Color.Black else tint)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            doc.ref.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = if (wide) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelMedium,
                            color = if (active || inOther) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (active) IconButton(onClick = { state.closeTab(doc) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Close, "Close ${doc.ref.name}", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("Close") }, onClick = { menu = false; state.closeTab(doc) })
                        if (tabs.size > 1) DropdownMenuItem(text = { Text("Close other tabs") }, onClick = {
                            menu = false; tabs.filter { it.id != doc.id }.forEach { state.closeTab(it) }
                        })
                        if (tabs.size > 1) DropdownMenuItem(text = { Text("Open in other pane") }, onClick = { menu = false; state.ws.showInOtherPane(doc) })
                        val send = remember(doc.id) { AppGraph.features.docActions().firstOrNull { it.accent && runCatching { it.isAvailable(doc) }.getOrDefault(false) } }
                        if (send != null) DropdownMenuItem(text = { Text(send.title) }, onClick = { menu = false; send.run(state.actionContext(), doc) })
                    }
                }
            }
        }
    }
}

/** The document type's glyph and colour, for tabs and rows. */
fun kindGlyph(kind: DocKind): Pair<ImageVector, Color> = when (kind) {
    DocKind.PDF -> Icons.Rounded.PictureAsPdf to Color(0xFFE01B24)
    DocKind.MARKDOWN -> Icons.AutoMirrored.Rounded.Article to Color(0xFF1C71D8)
    DocKind.TEXT -> Icons.Rounded.Code to Color(0xFF5E5E66)
    else -> Icons.Rounded.Description to Color(0xFF5E5E66)
}

// ------------------------------------------------------------------------------------------------ what a document offers

/** Actions, modes and panels for [doc], re-checked as it loads. */
class DocOffer(
    val actions: List<DocAction>,
    val modes: List<DocMode>,
    val panels: List<SidePanel>,
)

@Composable
fun docOffer(state: ShellState, doc: OpenDoc): DocOffer {
    val tick = docTick(state, doc)
    return remember(doc.id, tick) {
        DocOffer(
            AppGraph.features.docActions().filter { runCatching { it.isAvailable(doc) }.getOrDefault(false) },
            AppGraph.features.docModes().filter { doc.ref.kind in it.kinds },
            AppGraph.features.sidePanels().filter { runCatching { it.available(doc) }.getOrDefault(false) },
        )
    }
}

/** The mode the Annotate button enters: the one that would start by itself (Fill & Sign on a form), else the first. */
@Composable
fun entryMode(doc: OpenDoc, modes: List<DocMode>): DocMode? {
    val auto by produceState<DocMode?>(null, doc.id, modes) {
        value = modes.firstOrNull { m -> runCatching { m.autoEnter(doc) }.getOrDefault(false) }
    }
    return auto ?: modes.firstOrNull()
}

// ------------------------------------------------------------------------------------------------ top bars

/** Phone reading top bar: back to documents, name, Send, overflow (DESIGN.md § 9). */
@Composable
fun PhoneTopBar(state: ShellState, doc: OpenDoc, offer: DocOffer, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp).swipeTabs(state, doc),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { state.home() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Documents") }
        DocName(doc, MaterialTheme.typography.titleSmall, Modifier.weight(1f).padding(start = 4.dp))
        trailing()
        offer.actions.filter { it.accent && it.icon != null }.forEach { a -> ActionButton(state, doc, a) }
        Overflow(state, doc, offer, inBar = offer.actions.filter { it.accent && it.icon != null })
    }
}

/** Tablet top bar: left pane toggle, name, page field, zoom, actions, Annotate, Send, overflow (DESIGN.md § 8). */
@Composable
fun TabletTopBar(state: ShellState, doc: OpenDoc, offer: DocOffer) {
    val mode by doc.mode.collectAsState()
    val entry = entryMode(doc, offer.modes)
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { state.leftOpen = !state.leftOpen }) {
            Icon(Icons.Rounded.ViewSidebar, if (state.leftOpen) "Hide side panel" else "Show side panel")
        }
        DocName(doc, MaterialTheme.typography.titleMedium, Modifier.weight(1f).padding(start = 8.dp))
        PageField(state, doc)
        IconButton(onClick = { state.ws.viewer(doc)?.zoomBy(-1) }) { Icon(Icons.Rounded.Remove, "Zoom out") }
        IconButton(onClick = { state.ws.viewer(doc)?.zoomBy(1) }) { Icon(Icons.Rounded.Add, "Zoom in") }
        val inBar = offer.actions.filter { it.prominent && !it.accent && it.icon != null }
        inBar.forEach { a -> ActionButton(state, doc, a) }
        if (entry != null && mode == null) IconButton(onClick = { state.toggleMode(doc, entry.id) }) { Icon(entry.icon, entry.title) }
        val accent = offer.actions.filter { it.accent && it.icon != null }
        accent.forEach { a -> ActionButton(state, doc, a) }
        Overflow(state, doc, offer, inBar = inBar + accent)
    }
}

@Composable
private fun DocName(doc: OpenDoc, style: TextStyle, modifier: Modifier) {
    Text(middleEllipsis(doc.ref.name, 48), maxLines = 1, overflow = TextOverflow.Ellipsis, style = style, modifier = modifier)
}

/** Long names keep their start and their extension: "Desk Lamp Assem…Guide.pdf". */
fun middleEllipsis(name: String, max: Int): String {
    if (name.length <= max) return name
    val ext = name.substringAfterLast('.', "").let { if (it.isNotEmpty() && it.length <= 5) ".$it" else "" }
    val base = name.removeSuffix(ext)
    val keepEnd = 6.coerceAtMost(base.length / 3)
    val keepStart = max - ext.length - keepEnd - 1
    if (keepStart <= 4) return name
    return base.take(keepStart) + "…" + base.takeLast(keepEnd) + ext
}

/** "12 / 240", tappable to type a page number. */
@Composable
private fun PageField(state: ShellState, doc: OpenDoc) {
    val viewer = remember(doc.id) { state.ws.viewer(doc) } ?: return
    val pos by viewer.position.collectAsState()
    val count by viewer.pageCount.collectAsState()
    val n = count ?: return
    var editing by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    Box(
        Modifier.padding(horizontal = 8.dp).height(36.dp).widthIn(min = 72.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable { text = ""; editing = true }.padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (editing) {
            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
            var hadFocus by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { focus.requestFocus() }
            BasicTextField(
                text, { t -> text = t.filter { it.isDigit() }.take(6) }, singleLine = true,
                textStyle = SzPdfTextStyles.pagePill.copy(color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = {
                    text.toIntOrNull()?.let { p -> viewer.goTo(DocTarget.Page((p - 1).coerceIn(0, n - 1))) }
                    editing = false
                }),
                modifier = Modifier.width(56.dp).focusRequester(focus)
                    .onFocusChanged { f -> if (f.isFocused) hadFocus = true else if (hadFocus) editing = false },
                decorationBox = { inner -> Box(contentAlignment = Alignment.Center) { if (text.isEmpty()) Text("${pos.page + 1}", style = SzPdfTextStyles.pagePill, color = MaterialTheme.colorScheme.onSurfaceVariant); inner() } },
            )
        } else {
            Text("${pos.page + 1} / $n", style = SzPdfTextStyles.pagePill.copy(fontSize = MaterialTheme.typography.titleSmall.fontSize))
        }
    }
}

@Composable
private fun ActionButton(state: ShellState, doc: OpenDoc, a: DocAction) {
    val on = a.checked?.invoke(doc)
    val tint = when {
        a.accent -> LocalSzPdf.current.friends
        on == true -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    IconButton(onClick = { a.run(state.actionContext(), doc) }) { Icon(a.icon!!, a.title, tint = tint) }
}

/** The overflow menu (DESIGN.md § 9): features' actions not in the bar, then the shell's own. */
@Composable
private fun Overflow(state: ShellState, doc: OpenDoc, offer: DocOffer, inBar: List<DocAction>) {
    var open by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val keepOn by AppGraph.settings.flow(AppSettings.keepScreenOn).collectAsState(false)
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Rounded.MoreVert, "More") }
        DropdownMenu(open, { open = false }) {
            val layout = state.ws.layout.value
            val tabs = state.ws.tabs.value
            if (layout.split) DropdownMenuItem(text = { Text("Show one document") }, onClick = { open = false; state.ws.unsplit() })
            else if (tabs.size > 1) DropdownMenuItem(text = { Text("Show two documents") }, onClick = {
                open = false
                tabs.firstOrNull { it.id != doc.id }?.let { state.ws.split(doc, it) }
            })
            val menu = offer.actions.filter { it !in inBar }
            val (toggles, commands) = menu.partition { it.checked != null }
            commands.filter { it.order < Order.LATE }.forEach { a -> ActionItem(state, doc, a) { open = false } }
            toggles.forEach { a -> ActionItem(state, doc, a) { open = false } }
            CheckItem("Keep screen on", keepOn) {
                open = false; scope.launch { AppGraph.settings.set(AppSettings.keepScreenOn, !keepOn) }
            }
            HorizontalDivider()
            DropdownMenuItem(text = { Text("Save a copy") }, onClick = { open = false; state.saveCopy(doc) })
            ShowInSzFilesItem(doc.ref.path) { open = false }
            commands.filter { it.order >= Order.LATE }.forEach { a -> ActionItem(state, doc, a) { open = false } }
            DropdownMenuItem(text = { Text("Share") }, onClick = { open = false; state.share(doc) })
            DropdownMenuItem(text = { Text("Settings") }, onClick = { open = false; state.openSettings() })
        }
    }
}

@Composable
private fun ActionItem(state: ShellState, doc: OpenDoc, a: DocAction, close: () -> Unit) {
    val on = a.checked?.invoke(doc)
    if (on != null) CheckItem(a.title, on) { close(); a.run(state.actionContext(), doc) }
    else DropdownMenuItem(text = { Text(a.title) }, onClick = { close(); a.run(state.actionContext(), doc) })
}

@Composable
private fun CheckItem(title: String, on: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(title) }, onClick = onClick,
        trailingIcon = if (on) ({ Icon(Icons.Rounded.Check, "On", tint = MaterialTheme.colorScheme.primary) }) else null,
    )
}

/** Swipe sideways along a bar to go to the next or previous tab. */
fun Modifier.swipeTabs(state: ShellState, doc: OpenDoc): Modifier = pointerInput(doc.id) {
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
}

// ------------------------------------------------------------------------------------------------ phone bottom bar

/** Search pill, Panels, Comments, Annotate (DESIGN.md § 9). */
@Composable
fun ReadingButtons(state: ShellState, doc: OpenDoc, offer: DocOffer, pill: Boolean) {
    val entry = entryMode(doc, offer.modes)
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (pill) SearchPill(state, Modifier.weight(1f).swipeTabs(state, doc))
        else IconButton(onClick = { state.openSearch() }) { Icon(Icons.Rounded.Search, "Search in document") }
        val sheetPanels = offer.panels
        if (sheetPanels.isNotEmpty()) IconButton(onClick = { state.sheetPanel = state.lastSheetPanel(sheetPanels) }) {
            Icon(Icons.AutoMirrored.Rounded.MenuBook, "Chapters, pages and more")
        }
        offer.panels.filter { it.quickAccess }.forEach { p ->
            val n = p.badge?.invoke(doc)
            IconButton(onClick = { state.sheetPanel = p.id }) {
                Box {
                    Icon(p.icon, p.title)
                    if (n != null && n > 0) CountBadge(n, Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-8).dp))
                }
            }
        }
        if (entry != null) IconButton(onClick = { state.toggleMode(doc, entry.id) }) { Icon(entry.icon, entry.title) }
    }
}

@Composable
fun SearchPill(state: ShellState, modifier: Modifier) {
    val eink = LocalEink.current
    Row(
        modifier.padding(start = 12.dp, end = 4.dp).height(48.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(if (eink) Modifier.border(1.5.dp, Color.Black, CircleShape) else Modifier)
            .clickable { state.openSearch() }.padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            state.searchQuery.ifEmpty { "Search in document" }, style = MaterialTheme.typography.bodyLarge, maxLines = 1,
            overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

@Composable
fun CountBadge(n: Int, modifier: Modifier = Modifier, color: Color = LocalSzPdf.current.commentPin, content: Color = LocalSzPdf.current.onCommentPin) {
    Box(
        modifier.heightIn(min = 18.dp).widthIn(min = 18.dp).background(color, CircleShape).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) { Text(if (n > 99) "99+" else "$n", style = MaterialTheme.typography.labelSmall, color = content) }
}

// ------------------------------------------------------------------------------------------------ modes

/** Phone top bar while a mode is on: Done, the mode switch, the mode's own actions (DESIGN.md § 16). */
@Composable
fun ModeTopBar(state: ShellState, doc: OpenDoc, offer: DocOffer, mode: DocMode) {
    Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { state.exitMode(doc) }) { Icon(Icons.Rounded.Check, "Done") }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { ModeSwitch(state, doc, offer.modes, mode) }
        mode.actions(doc)
    }
}

/** Tablet: the mode's tools in a strip under the top bar, with the switch, its actions and Done. */
@Composable
fun ModeStrip(state: ShellState, doc: OpenDoc, offer: DocOffer, mode: DocMode) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                ModeSwitch(state, doc, offer.modes, mode)
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { mode.toolbar(doc) }
                mode.actions(doc)
                IconButton(onClick = { state.exitMode(doc) }) { Icon(Icons.Rounded.Check, "Done") }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ModeSwitch(state: ShellState, doc: OpenDoc, modes: List<DocMode>, current: DocMode) {
    if (modes.size < 2) {
        Text(current.label, style = MaterialTheme.typography.titleSmall)
        return
    }
    SingleChoiceSegmentedButtonRow(Modifier.widthIn(min = (modes.size * 116).dp)) {
        modes.forEachIndexed { i, m ->
            SegmentedButton(
                selected = m.id == current.id,
                onClick = { if (m.id != current.id) state.toggleMode(doc, m.id) },
                shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                icon = {},
                label = { Text(m.label, maxLines = 1, softWrap = false) },
            )
        }
    }
}

// ------------------------------------------------------------------------------------------------ panels

/** Panels the left pane / sheet can show for [doc]. */
@Composable
fun availablePanels(doc: OpenDoc?): List<PanelEntry> {
    val tick = docTick(null, doc)
    return remember(doc?.id, tick) {
        AppGraph.features.sidePanels().filter { runCatching { it.available(doc) }.getOrDefault(false) }
            .map { PanelEntry(it.id, it.title, it.icon, it) }
    }
}

class PanelEntry(
    val id: String,
    val title: String,
    val icon: ImageVector,
    val panel: SidePanel?,
)

const val PANEL_SEARCH = "search"

@Composable
fun PanelContent(state: ShellState, entry: PanelEntry, doc: OpenDoc?) {
    when {
        entry.id == PANEL_DOCUMENTS -> DocumentsPanel(state)
        entry.id == PANEL_SEARCH -> if (doc != null) SearchPanel(state, doc) else Unit
        else -> entry.panel?.content?.invoke(doc)
    }
}

/** Tablet left pane (DESIGN.md § 14): icon row, the chosen panel, Friends pinned at the bottom. */
@Composable
fun LeftPane(state: ShellState, doc: OpenDoc?, width: androidx.compose.ui.unit.Dp) {
    val all = availablePanels(doc)
    val footer = all.filter { it.panel?.footer == true }
    val rail = buildList {
        add(PanelEntry(PANEL_DOCUMENTS, "Documents", Icons.Rounded.Description, null))
        val main = all.filter { it.panel?.footer != true }
        val early = main.filter { (it.panel?.order ?: 0) < Order.MIDDLE }
        addAll(early)
        if (doc != null) add(PanelEntry(PANEL_SEARCH, "Search", Icons.Rounded.Search, null))
        addAll(main - early.toSet())
    }
    val current = (rail + footer).firstOrNull { it.id == state.leftPanel } ?: rail.first()
    val eink = LocalEink.current
    Column(Modifier.width(width).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainer)) {
        if (current in footer) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { state.leftPanel = PANEL_DOCUMENTS }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                Text(current.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 4.dp))
            }
        } else {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                rail.forEach { e ->
                    val selected = e.id == current.id
                    Box(
                        Modifier.size(48.dp).clickable(role = androidx.compose.ui.semantics.Role.Tab) { state.leftPanel = e.id },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.size(48.dp, 32.dp).clip(CircleShape)
                                .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                e.icon, e.title, Modifier.size(22.dp),
                                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (doc != null) e.panel?.badge?.let { b -> b(doc)?.takeIf { it > 0 }?.let { n -> CountBadge(n, Modifier.align(Alignment.TopEnd)) } }
                    }
                }
            }
            Text(current.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp))
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            PanelContent(state, current, doc)
        }
        footer.forEach { f ->
            HorizontalDivider(color = if (eink) Color.Black else MaterialTheme.colorScheme.outlineVariant)
            val badge = f.panel?.badge
            val n = if (badge != null && doc != null) badge(doc) else null
            Row(
                Modifier.fillMaxWidth().height(48.dp).clickable { state.leftPanel = f.id }.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(f.icon, null, tint = LocalSzPdf.current.friends, modifier = Modifier.size(22.dp))
                Text(f.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(start = 16.dp))
                if (n != null && n > 0) CountBadge(n, color = MaterialTheme.colorScheme.tertiary, content = MaterialTheme.colorScheme.onTertiary)
            }
        }
    }
}

/** Phones: the panels in a bottom sheet, one tab per panel (DESIGN.md § 14). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun PanelSheet(state: ShellState, doc: OpenDoc?) {
    val id = state.sheetPanel ?: return
    val entries = availablePanels(doc)
    if (entries.isEmpty()) { state.sheetPanel = null; return }
    val current = entries.firstOrNull { it.id == id } ?: entries.first()
    LaunchedEffect(current.id) { state.rememberSheetPanel(current.id) }
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = { state.sheetPanel = null },
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(),
        containerColor = LocalSzPdf.current.dialog,
        tonalElevation = 0.dp,
    ) {
        val fits = entries.size <= 5 && androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.15f
        val tabsContent: @Composable () -> Unit = {
            entries.forEach { e ->
                androidx.compose.material3.Tab(
                    selected = e.id == current.id,
                    onClick = { state.sheetPanel = e.id },
                    modifier = Modifier.height(48.dp),
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ) {
                    // Tab's own 16 dp side padding clips "Comments" when five tabs share a phone's width.
                    Text(e.title, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 4.dp))
                }
            }
        }
        if (fits) androidx.compose.material3.PrimaryTabRow(
            selectedTabIndex = entries.indexOf(current).coerceAtLeast(0),
            containerColor = Color.Transparent, divider = {}, tabs = tabsContent,
        ) else androidx.compose.material3.PrimaryScrollableTabRow(
            selectedTabIndex = entries.indexOf(current).coerceAtLeast(0),
            edgePadding = 8.dp, containerColor = Color.Transparent, divider = {}, tabs = tabsContent,
        )
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.85f).windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.navigationBars)) {
            PanelContent(state, current, doc)
        }
        SheetSnackbar(state)
    }
}

/**
 * The sheet sits in its own window above the shell, so the shell's messages ("Resolved" + Undo) would show behind
 * it. While one shows, this draws it in a popup at the bottom of the screen, over the sheet.
 */
@Composable
private fun SheetSnackbar(state: ShellState) {
    if (state.snackbar.currentSnackbarData == null) return
    val density = androidx.compose.ui.platform.LocalDensity.current
    val bottom = with(density) { 12.dp.roundToPx() } // the popup's window already ends above the navigation bar
    val position = remember(bottom) {
        object : androidx.compose.ui.window.PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: androidx.compose.ui.unit.IntRect, windowSize: androidx.compose.ui.unit.IntSize,
                layoutDirection: androidx.compose.ui.unit.LayoutDirection, popupContentSize: androidx.compose.ui.unit.IntSize,
            ) = androidx.compose.ui.unit.IntOffset((windowSize.width - popupContentSize.width) / 2, windowSize.height - popupContentSize.height - bottom)
        }
    }
    androidx.compose.ui.window.Popup(popupPositionProvider = position) {
        ShellSnackbarHost(state, Modifier.widthIn(max = 640.dp))
    }
}

/** The shell's own panel: open tabs, then recent documents. */
@Composable
fun DocumentsPanel(state: ShellState) {
    val tabs by state.ws.tabs.collectAsState()
    val recents by state.ws.recents.collectAsState()
    val active by state.ws.active.collectAsState()
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = state.openPicker).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.FolderOpen, null, tint = MaterialTheme.colorScheme.primary)
                Text("Open a document", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 16.dp))
            }
        }
        if (tabs.isNotEmpty()) {
            item { SectionLabel("Open") }
            tabs.forEach { d ->
                item(key = "tab-" + d.id) {
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        PanelRow(d.ref.kind, d.ref.name, folderOf(d.ref), selected = d.id == active?.id, onLongClick = { menu = true }) {
                            state.ws.show(d); state.sheetPanel = null
                        }
                        DropdownMenu(menu, { menu = false }) {
                            if (tabs.size > 1) DropdownMenuItem(text = { Text("Open in other pane") }, onClick = { menu = false; state.ws.showInOtherPane(d) })
                            state.sendAction?.takeIf { runCatching { it.isAvailable(d) }.getOrDefault(false) }?.let { send ->
                                DropdownMenuItem(text = { Text(send.title) }, onClick = { menu = false; send.run(state.actionContext(), d) })
                            }
                            ShowInSzFilesItem(d.ref.path) { menu = false }
                            DropdownMenuItem(text = { Text("Close") }, onClick = { menu = false; state.closeTab(d) })
                        }
                    }
                }
            }
        }
        val openKeys = tabs.map { it.ref.key }.toSet()
        val rest = recents.filter { it.ref.key !in openKeys }
        if (rest.isNotEmpty()) {
            item { SectionLabel("Recent") }
            rest.forEach { r ->
                item(key = "recent-" + r.ref.key) {
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        PanelRow(
                            r.ref.kind, r.ref.name, listOfNotNull(folderOf(r.ref), relTime(r.openedAt)).joinToString(" · "),
                            selected = false, onLongClick = { menu = true },
                        ) { state.sheetPanel = null; state.openRecent(r) }
                        RecentMenu(state, r, menu) { menu = false }
                    }
                }
            }
        }
    }
}

@Composable
fun SectionLabel(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PanelRow(kind: DocKind, title: String, subtitle: String?, selected: Boolean, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val eink = LocalEink.current
    val bg = when {
        !selected -> Color.Transparent
        eink -> Color.Black
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val fg = if (selected && eink) Color.White else if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(12.dp)).background(bg)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick).heightIn(min = 56.dp).padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val (glyph, tint) = kindGlyph(kind)
        Icon(glyph, null, Modifier.size(20.dp), tint = if (eink) fg else tint)
        Column(Modifier.padding(start = 12.dp)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, color = fg)
            if (subtitle != null) Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = SzPdfTextStyles.meta, color = if (selected) fg else MaterialTheme.colorScheme.onSurfaceVariant)
        }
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
