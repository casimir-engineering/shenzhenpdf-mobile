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

private enum class Filter(val label: String) { ALL("All"), PDF("PDF"), MARKDOWN("Markdown"), DOWNLOADS("Downloads"), WECHAT("WeChat") }

/** No document in front: search, recent documents, what features add, then every document on the device. */
@Composable
fun HomeScreen(state: ShellState) {
    val ws = state.ws
    val recents by ws.recents.collectAsState()
    val progress by ws.progress.collectAsState()
    val device by ws.device.all.collectAsState()
    val sections = remember { AppGraph.features.homeSections() }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    val files = AppGraph.docFiles as AppDocFiles
    var allFiles by remember { mutableStateOf(files.hasAllFilesAccess()) }

    // Re-list device documents whenever the home screen comes back (access may have just been granted).
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            allFiles = files.hasAllFilesAccess()
            ws.device.refresh()
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                BasicTextField(
                    query, { query = it }, singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                    decorationBox = { inner ->
                        if (query.isEmpty()) Text("Search documents", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        inner()
                    },
                )
                if (query.isNotEmpty()) Icon(
                    Icons.Rounded.Close, "Clear", tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp).clickable { query = "" },
                )
            }
            IconButton(onClick = state.openPicker) { Icon(Icons.Rounded.FolderOpen, "Open…") }
            if (!state.wide) IconButton(onClick = { state.openSettings() }) { Icon(Icons.Rounded.Settings, "Settings") }
        }

        if (query.isNotBlank()) {
            SearchEverywhere(state, query.trim(), recents, device.orEmpty())
            return@Column
        }

        val shown = device.orEmpty().filter {
            when (filter) {
                Filter.ALL -> true
                Filter.PDF -> it.kind == DocKind.PDF
                Filter.MARKDOWN -> it.kind == DocKind.MARKDOWN
                Filter.DOWNLOADS -> it.inDownloads
                Filter.WECHAT -> it.fromWeChat
            }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (recents.isNotEmpty()) {
                item(key = "recent-label") { HomeLabel("Recent") }
                item(key = "recent-row") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(recents.take(30), key = { it.ref.key }) { r -> RecentCard(state, r, progress[r.ref.key]) }
                    }
                }
            }
            sections.forEach { s ->
                item(key = "section-" + s.id) {
                    HomeLabel(s.title)
                    s.content()
                }
            }
            item(key = "device-label") { HomeLabel("On this device") }
            if (!allFiles) {
                item(key = "device-access") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(
                            "To list the PDFs and Markdown files on this device, ShenzhenPDF needs access to all files.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = { requestAllFilesAccess(state.activity) }, modifier = Modifier.padding(top = 8.dp)) { Text("Allow access") }
                    }
                }
            } else {
                item(key = "device-chips") {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Filter.entries.forEach { f ->
                            FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) })
                        }
                    }
                }
                if (device != null && shown.isEmpty()) item(key = "device-empty") {
                    Text(
                        "No documents here.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
                items(shown, key = { "dev-" + it.path }) { d -> DeviceRow(state, d) }
            }
        }
    }
}

@Composable
private fun HomeLabel(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentCard(state: ShellState, r: RecentDoc, fraction: Float?) {
    var menu by remember { mutableStateOf(false) }
    val bmp by produceState<android.graphics.Bitmap?>(null, r.thumbnail?.absolutePath, r.thumbnail?.lastModified()) {
        val f = r.thumbnail ?: DocPreviews.thumbnail(r.ref)
        value = f?.let { withContext(Dispatchers.IO) { BitmapFactory.decodeFile(it.absolutePath) } }
    }
    Box {
        Column(Modifier.width(132.dp).combinedClickable(onClick = { state.openRecent(r) }, onLongClick = { menu = true })) {
            Box(
                Modifier.size(132.dp, 172.dp).clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val b = bmp
                if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
                else Icon(kindIcon(r.ref.kind), null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                if (fraction != null && fraction > 0f) {
                    LinearProgressIndicator(
                        progress = { fraction }, modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                        drawStopIndicator = {}, gapSize = 0.dp,
                    )
                }
            }
            Text(r.ref.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            Text(
                listOfNotNull(folderOf(r.ref), relTime(r.openedAt)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(text = { Text("Open in other pane") }, onClick = { menu = false; state.openRecent(r, inOtherPane = true) })
            DropdownMenuItem(text = { Text("Remove from Recent") }, onClick = { menu = false; state.ws.forgetRecent(r.ref.key) })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DeviceRow(state: ShellState, d: DeviceDoc) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth()
                .combinedClickable(onClick = { state.open(Uri.fromFile(File(d.path))) }, onLongClick = { menu = true })
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(kindIcon(d.kind), null, tint = if (d.kind == DocKind.PDF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(d.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(d.folder.trimEnd('/').substringAfterLast('/').ifEmpty { "Phone storage" }, Formatter.formatShortFileSize(context, d.size), relTime(d.modified)).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(text = { Text("Open in other pane") }, onClick = { menu = false; state.open(Uri.fromFile(File(d.path)), inOtherPane = true) })
        }
    }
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
        if (textHits.isNotEmpty()) item { HomeLabel("In documents") }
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
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)) { append(h.snippet.substring(h.start, h.end)) }
                            append(h.snippet.substring(h.end))
                        },
                        style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    h.page?.let {
                        Text("p. ${it + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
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
        Icon(kindIcon(kind), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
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

fun relTime(ms: Long): String =
    DateUtils.getRelativeTimeSpanString(ms, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()

fun requestAllFilesAccess(activity: android.app.Activity) {
    val pkg = Uri.parse("package:" + activity.packageName)
    runCatching { activity.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkg)) }
        .recoverCatching { activity.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
}
