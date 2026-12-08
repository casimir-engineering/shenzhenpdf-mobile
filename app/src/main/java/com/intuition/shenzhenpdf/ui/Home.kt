package com.intuition.shenzhenpdf.ui

import android.graphics.BitmapFactory
import android.net.Uri
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import com.intuition.shenzhenpdf.core.ui.LocalEink
import com.intuition.shenzhenpdf.core.ui.LocalSzPdf
import com.intuition.shenzhenpdf.core.ui.SzPdfTextStyles
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.doc.DocRef
import com.intuition.shenzhenpdf.core.doc.RecentDoc
import com.intuition.shenzhenpdf.core.viewer.DocTarget
import com.intuition.shenzhenpdf.docs.AppDocFiles
import com.intuition.shenzhenpdf.docs.DeviceDoc
import com.intuition.shenzhenpdf.docs.DocPreviews
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File


/** Home's top bar: the app's name, Open, More (DESIGN.md § 11). */
@Composable
fun HomeTopBar(state: ShellState) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("ShenzhenPDF", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        IconButton(onClick = state.openPicker) { Icon(Icons.Rounded.FolderOpen, "Open a document") }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(text = { Text("Settings") }, onClick = { menu = false; state.openSettings() })
            }
        }
    }
}

/** No document in front: recent documents, what features add, every document on the device, search at the bottom. */
@Composable
fun HomeScreen(state: ShellState) {
    val ws = state.ws
    val recents by ws.recents.collectAsState()
    val progress by ws.progress.collectAsState()
    val device by ws.device.all.collectAsState()
    val sections = remember { AppGraph.features.homeSections() }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var allRecents by rememberSaveable { mutableStateOf(false) }
    val files = AppGraph.docFiles as AppDocFiles
    var allFiles by remember { mutableStateOf(files.hasAllFilesAccess()) }
    val eink = LocalEink.current

    // Re-list device documents whenever the home screen comes back (access may have just been granted).
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            allFiles = files.hasAllFilesAccess()
            ws.device.refresh()
        }
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            if (query.isNotBlank()) {
                SearchEverywhere(state, query.trim(), recents, device.orEmpty())
            } else {
                val docs = device.orEmpty()
                val chips = Filter.entries.filter { f -> f == Filter.ALL || docs.any { f.matches(it) } }
                val shown = docs.filter { filter.matches(it) }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                    if (recents.isNotEmpty()) {
                        item(key = "recent-label") {
                            SectionHeader("Recent", if (recents.size > 8) (if (allRecents) "Show fewer" else "See all") else null) { allRecents = !allRecents }
                        }
                        if (allRecents) {
                            items(recents, key = { "r-" + it.ref.key }) { r -> RecentRow(state, r) }
                        } else item(key = "recent-row") {
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(recents.take(30), key = { it.ref.key }) { r -> RecentCard(state, r, progress[r.ref.key], if (state.wide) 160.dp else 112.dp) }
                            }
                        }
                    }
                    sections.forEach { sec ->
                        item(key = "section-" + sec.id) {
                            SectionHeader(sec.title, null) {}
                            sec.content()
                        }
                    }
                    item(key = "device-label") {
                        Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
                            Text("On this device", style = MaterialTheme.typography.titleMedium)
                            if (allFiles && device != null) Text(
                                "${docs.size}", style = SzPdfTextStyles.meta, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 8.dp, bottom = 2.dp),
                            )
                        }
                    }
                    if (!allFiles) {
                        item(key = "device-access") {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                                Text(
                                    "PDFs and Markdown files on this ${deviceWord()} show up here.",
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                OutlinedButton(onClick = { requestAllFilesAccess(state.activity) }, modifier = Modifier.padding(top = 12.dp)) { Text("Show my documents") }
                            }
                        }
                    } else {
                        if (docs.isNotEmpty()) item(key = "device-chips") {
                            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                chips.forEach { f -> Chip(f.label, filter == f, eink) { filter = f } }
                            }
                        }
                        if (device != null && docs.isEmpty()) item(key = "device-empty") {
                            Text(
                                "No PDF or Markdown files on this ${deviceWord()} yet.", style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        items(shown, key = { "dev-" + it.path }) { d -> DeviceRow(state, d) }
                    }
                }
            }
        }
        SearchBand(query, { query = it })
    }
}

private enum class Filter(val label: String) {
    ALL("All"), PDF("PDF"), MARKDOWN("Markdown"), DOWNLOADS("Downloads"), WECHAT("WeChat");

    fun matches(d: DeviceDoc): Boolean = when (this) {
        ALL -> true
        PDF -> d.kind == DocKind.PDF
        MARKDOWN -> d.kind == DocKind.MARKDOWN
        DOWNLOADS -> d.inDownloads
        WECHAT -> d.fromWeChat
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, eink: Boolean, onClick: () -> Unit) {
    val bg = when {
        selected && eink -> Color.Black
        selected -> MaterialTheme.colorScheme.primaryContainer
        eink -> Color.White
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val fg = when {
        selected && eink -> Color.White
        selected -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant.takeUnless { eink } ?: Color.Black
    }
    Row(
        Modifier.height(32.dp).clip(RoundedCornerShape(8.dp)).background(bg)
            .then(if (eink) Modifier.border(1.5.dp, Color.Black, RoundedCornerShape(8.dp)) else Modifier)
            .clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp).padding(end = 4.dp), tint = fg)
        Text(label, style = MaterialTheme.typography.labelLarge, color = fg)
    }
}

/** The search band pinned at the bottom of home (SZ Files' band). */
@Composable
private fun SearchBand(query: String, onQuery: (String) -> Unit) {
    val eink = LocalEink.current
    Box(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.navigationBars).imePadding().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).clip(CircleShape)
                .background(if (eink) Color.White else MaterialTheme.colorScheme.surfaceContainerHigh)
                .then(if (eink) Modifier.border(1.5.dp, Color.Black, CircleShape) else Modifier)
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            BasicTextField(
                query, onQuery, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
                decorationBox = { inner ->
                    if (query.isEmpty()) Text("Search documents", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    inner()
                },
            )
            if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Rounded.Close, "Clear", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun SectionHeader(text: String, action: String?, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

/** "Show in SZ Files" for a document with a real path, when SZ Files can show it; nothing otherwise. */
@Composable
internal fun ShowInSzFilesItem(path: String?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val intent = remember(path) { com.intuition.shenzhenpdf.SzFilesPicker.showIntent(context, path) } ?: return
    DropdownMenuItem(text = { Text("Show in SZ Files") }, onClick = { onDismiss(); runCatching { context.startActivity(intent) } })
}

/** A recent document's long-press menu, the same everywhere it is listed (DESIGN.md § 11). */
@Composable
internal fun RecentMenu(state: ShellState, r: RecentDoc, expanded: Boolean, onDismiss: () -> Unit) {
    DropdownMenu(expanded, onDismiss) {
        DropdownMenuItem(text = { Text("Open in other pane") }, onClick = { onDismiss(); state.openRecent(r, inOtherPane = true) })
        state.sendAction?.let { send ->
            DropdownMenuItem(text = { Text(send.title) }, onClick = { onDismiss(); state.sendRecent(r) })
        }
        ShowInSzFilesItem(r.ref.path, onDismiss)
        DropdownMenuItem(text = { Text("Remove from Recent") }, onClick = { onDismiss(); state.ws.forgetRecent(r.ref.key) })
    }
}

/** A recent document as a card: its first page, how far you got, name, when (DESIGN.md § 11). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentCard(state: ShellState, r: RecentDoc, fraction: Float?, width: androidx.compose.ui.unit.Dp) {
    var menu by remember { mutableStateOf(false) }
    val bmp = recentThumb(r)
    val edge = LocalSzPdf.current.pageEdge
    Box {
        Column(Modifier.width(width).combinedClickable(onClick = { state.openRecent(r) }, onLongClick = { menu = true })) {
            Box(
                Modifier.size(width, width * 150 / 112).clip(RoundedCornerShape(8.dp))
                    .background(Color.White)
                    .border(1.dp, edge, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val b = bmp
                if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
                else MiniPage(r.ref.kind, Modifier.fillMaxSize())
                if (fraction != null && fraction > 0f) {
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                        Box(Modifier.fillMaxWidth(fraction.coerceIn(0.02f, 1f)).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
                    }
                }
            }
            Text(r.ref.name, style = SzPdfTextStyles.tileName, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            Text(
                relTime(r.openedAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        RecentMenu(state, r, menu) { menu = false }
    }
}

@Composable
private fun recentThumb(r: RecentDoc): android.graphics.Bitmap? {
    val bmp by produceState<android.graphics.Bitmap?>(null, r.thumbnail?.absolutePath, r.thumbnail?.lastModified()) {
        val f = r.thumbnail ?: DocPreviews.thumbnail(r.ref)
        value = f?.let { withContext(Dispatchers.IO) { BitmapFactory.decodeFile(it.absolutePath) } }
    }
    return bmp
}

/** A recent document as a row (See all). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentRow(state: ShellState, r: RecentDoc) {
    var menu by remember { mutableStateOf(false) }
    val bmp = recentThumb(r)
    Box {
        DocRow(
            r.ref.kind, bmp, r.ref.name, listOfNotNull(folderOf(r.ref), relTime(r.openedAt)).joinToString(" · "),
            Modifier.combinedClickable(onClick = { state.openRecent(r) }, onLongClick = { menu = true }),
        )
        RecentMenu(state, r, menu) { menu = false }
    }
}

/** A drawn page standing for a document whose picture isn't made: a coloured band and lines. */
@Composable
private fun MiniPage(kind: DocKind, modifier: Modifier) {
    val eink = LocalEink.current
    val band = if (eink) Color(0xFF808080) else kindGlyph(kind).second
    val line = Color(0xFFD0D0D6)
    Spacer(
        modifier.background(Color.White).drawBehind {
            val bh = size.height * 0.12f
            drawRect(band, size = androidx.compose.ui.geometry.Size(size.width, bh))
            val pad = size.width * 0.16f
            var y = bh + size.height * 0.1f
            val step = size.height * 0.09f
            while (y < size.height * 0.92f) {
                drawLine(line, androidx.compose.ui.geometry.Offset(pad, y), androidx.compose.ui.geometry.Offset(size.width - pad, y), (size.height * 0.018f).coerceAtLeast(1f))
                y += step
            }
        },
    )
}

@Composable
private fun DocRow(kind: DocKind, bmp: android.graphics.Bitmap?, name: String, meta: String, modifier: Modifier) {
    val edge = LocalSzPdf.current.pageEdge
    Row(
        modifier.fillMaxWidth().height(72.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp, 52.dp).clip(RoundedCornerShape(6.dp)).border(1.dp, edge, RoundedCornerShape(6.dp))) {
            if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
            else MiniPage(kind, Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(middleEllipsis(name, 40), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(meta, style = SzPdfTextStyles.meta, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DeviceRow(state: ShellState, d: DeviceDoc) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Box {
        DocRow(
            d.kind, null, d.name,
            listOf(placeOf(d), Formatter.formatShortFileSize(context, d.size), relTime(d.modified)).joinToString(" · "),
            Modifier.combinedClickable(onClick = { state.open(Uri.fromFile(File(d.path))) }, onLongClick = { menu = true }),
        )
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(text = { Text("Open in other pane") }, onClick = { menu = false; state.open(Uri.fromFile(File(d.path)), inOtherPane = true) })
            ShowInSzFilesItem(d.path) { menu = false }
        }
    }
}

/** Where a device document is, as the person knows it: "WeChat", "Downloads", or its folder. */
private fun placeOf(d: DeviceDoc): String = when {
    d.fromWeChat -> "WeChat"
    d.folder.trimEnd('/').equals("Download", true) || d.folder.trimEnd('/').equals("Downloads", true) -> "Downloads"
    else -> d.folder.trimEnd('/').substringAfterLast('/').ifEmpty { "Phone storage" }
}

private class TextHit(val ref: DocRef, val snippet: String, val start: Int, val end: Int, val page: Int?, val occurrence: Int)

/** Names first (recent and on the device), then the words inside recent documents. */
@Composable
private fun SearchEverywhere(state: ShellState, query: String, recents: List<RecentDoc>, device: List<DeviceDoc>) {
    val q = query.lowercase()
    val recentHits = recents.filter { it.ref.name.lowercase().contains(q) }
    val recentPaths = recents.mapNotNull { it.ref.path }.toSet()
    val deviceHits = device.filter { it.name.lowercase().contains(q) && it.path !in recentPaths }.take(50)
    val textHits = remember(query) { mutableStateListOf<TextHit>() }
    var searching by remember(query) { mutableStateOf(true) }
    LaunchedEffect(query) {
        delay(250)
        val refs = (state.ws.tabs.value.map { it.ref } + recents.map { it.ref }).distinctBy { it.key }.take(40)
        for (ref in refs) {
            val text = DocPreviews.text(ref) ?: continue
            val hits = withContext(Dispatchers.Default) { findIn(ref, text, q) }
            textHits.addAll(hits)
        }
        searching = false
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        if (recentHits.isNotEmpty() || deviceHits.isNotEmpty()) item { HomeLabel("Documents") }
        items(recentHits, key = { "rn-" + it.ref.key }) { r ->
            NameRow(r.ref.name, listOfNotNull(folderOf(r.ref), relTime(r.openedAt)).joinToString(" · "), r.ref.kind, query) { state.openRecent(r) }
        }
        items(deviceHits, key = { "dn-" + it.path }) { d ->
            NameRow(d.name, d.folder.trimEnd('/').substringAfterLast('/').ifEmpty { "Phone storage" }, d.kind, query) {
                state.open(Uri.fromFile(File(d.path)))
            }
        }
        if (textHits.isNotEmpty()) item { HomeLabel("In the text") }
        var last: String? = null
        textHits.forEachIndexed { i, h ->
            if (h.ref.key != last) {
                last = h.ref.key
                item(key = "th-" + h.ref.key) {
                    Text(
                        h.ref.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                    )
                }
            }
            item(key = "t-$i") {
                Row(
                    Modifier.fillMaxWidth().clickable {
                        val uri = h.ref.path?.let { Uri.fromFile(File(it)) } ?: h.ref.uri
                        state.open(uri, DocTarget.Quote(query, h.occurrence))
                    }.padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    Text(
                        buildAnnotatedString {
                            append(h.snippet.substring(0, h.start))
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(h.snippet.substring(h.start, h.end)) }
                            append(h.snippet.substring(h.end))
                        },
                        style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    h.page?.let {
                        Text("p. ${it + 1}", style = SzPdfTextStyles.meta, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
        if (!searching && recentHits.isEmpty() && deviceHits.isEmpty() && textHits.isEmpty()) item {
            Text(
                "Nothing found for “$query”.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Composable
private fun HomeLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp))
}

private fun findIn(ref: DocRef, text: String, q: String): List<TextHit> {
    val lower = text.lowercase()
    val out = ArrayList<TextHit>()
    var at = lower.indexOf(q)
    var n = 0
    while (at >= 0 && out.size < 3) {
        // Keep the snippet within its page.
        val pageStart = text.lastIndexOf('\u000C', at) + 1
        val pageEnd = text.indexOf('\u000C', at).let { if (it < 0) text.length else it }
        val s = (at - 40).coerceAtLeast(pageStart)
        val e = (at + q.length + 60).coerceAtMost(pageEnd)
        val raw = text.substring(s, e)
        val snippet = raw.replace('\n', ' ').replace('\u000C', ' ')
        val page = if (ref.kind == DocKind.PDF) text.substring(0, at).count { it == '\u000C' } else null
        val lead = if (s > pageStart) 1 else 0
        out += TextHit(ref, (if (lead == 1) "…" else "") + snippet, lead + at - s, lead + at - s + q.length, page, n)
        n++
        at = lower.indexOf(q, at + q.length)
    }
    return out
}

@Composable
private fun NameRow(name: String, detail: String, kind: DocKind, query: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(kindGlyph(kind).first, null, tint = if (LocalEink.current) Color.Black else kindGlyph(kind).second)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            val i = name.lowercase().indexOf(query.lowercase())
            Text(
                buildAnnotatedString {
                    if (i < 0) append(name) else {
                        append(name.substring(0, i))
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(name.substring(i, i + query.length)) }
                        append(name.substring(i + query.length))
                    }
                },
                style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

fun kindIcon(kind: DocKind) = when (kind) {
    DocKind.PDF -> Icons.Rounded.PictureAsPdf
    DocKind.MARKDOWN -> Icons.AutoMirrored.Rounded.Article
    else -> Icons.Rounded.Description
}

/** When, as people say it: "9:30" today, "Yesterday", "Tue" this week, "2 Dec", "2 Dec 2025". */
fun relTime(ms: Long): String {
    val now = java.util.Calendar.getInstance()
    val then = java.util.Calendar.getInstance().apply { timeInMillis = ms }
    val days = ((startOfDay(now) - startOfDay(then)) / DateUtils.DAY_IN_MILLIS).toInt()
    val loc = java.util.Locale.getDefault()
    return when {
        days <= 0 -> java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT, loc).format(java.util.Date(ms))
        days == 1 -> "Yesterday"
        days < 7 -> java.text.SimpleDateFormat("EEE", loc).format(java.util.Date(ms))
        now.get(java.util.Calendar.YEAR) == then.get(java.util.Calendar.YEAR) -> java.text.SimpleDateFormat("d MMM", loc).format(java.util.Date(ms))
        else -> java.text.SimpleDateFormat("d MMM yyyy", loc).format(java.util.Date(ms))
    }
}

private fun startOfDay(c: java.util.Calendar): Long = (c.clone() as java.util.Calendar).apply {
    set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
}.timeInMillis

fun requestAllFilesAccess(activity: android.app.Activity) {
    val pkg = Uri.parse("package:" + activity.packageName)
    runCatching { activity.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkg)) }
        .recoverCatching { activity.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
}
