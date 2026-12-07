package com.intuition.shenzhenpdf.pdf

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.input.ImeAction
import com.intuition.shenzhenpdf.core.ui.LocalEink
import com.intuition.shenzhenpdf.core.ui.LocalSzPdf
import com.intuition.shenzhenpdf.core.ui.SzPdfTextStyles
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.viewer.DocTarget
import kotlinx.coroutines.launch
import kotlin.math.max

/** Chapters and headings as a tree (DESIGN.md § 14); the one being read is marked; a tap goes there. */
@Composable
internal fun OutlinePanel(v: PdfViewer) {
    val entries by v.entries.collectAsState()
    if (entries.isEmpty()) {
        if (v.outlineLoaded) Text(
            "This document has no chapters.",
            Modifier.padding(24.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val current by remember(v) {
        derivedStateOf {
            val a = v.viewport.anchor()
            v.headingAt(a.page, a.yFrac * v.pageHeightPt(a.page) + 20f).second
        }
    }
    var filter by remember { mutableStateOf("") }
    var collapsed by remember(entries) {
        mutableStateOf(if (entries.size > 60) entries.filter { it.hasChildren && it.level >= 1 }.map { it.index }.toSet() else emptySet())
    }
    val rows = remember(entries, collapsed, filter) {
        val q = filter.trim()
        if (q.isNotEmpty()) {
            // Matching chapters and the chapters they sit in.
            val keep = HashSet<Int>()
            val path = ArrayList<OEntry>()
            for (e in entries) {
                while (path.isNotEmpty() && path.last().level >= e.level) path.removeAt(path.size - 1)
                if (e.title.contains(q, ignoreCase = true)) { keep += e.index; path.forEach { keep += it.index } }
                path += e
            }
            entries.filter { it.index in keep }
        } else {
            val out = ArrayList<OEntry>()
            var hideBelow = Int.MAX_VALUE
            for (e in entries) {
                if (e.level > hideBelow) continue
                hideBelow = Int.MAX_VALUE
                out += e
                if (e.index in collapsed) hideBelow = e.level
            }
            out
        }
    }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = max(0, rows.indexOfFirst { it.index == current } - 3))
    Column(Modifier.fillMaxSize()) {
        FilterField(filter, { filter = it }, "Filter chapters")
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 8.dp)) {
            items(rows, key = { it.index }) { e ->
                val isCurrent = e.index == current
                val open = e.index !in collapsed
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .heightIn(min = 48.dp)
                        .clip(CircleShape)
                        .background(if (isCurrent) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                        .clickable(enabled = e.page >= 0) {
                            v.showRegion(e.page, RectF(0f, e.y, v.pageWidthPt(e.page), e.y + 1f), topThird = false)
                        }
                        .padding(start = (4 + 16 * e.level).dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (e.hasChildren && filter.isBlank()) {
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable { collapsed = if (open) collapsed + e.index else collapsed - e.index },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (open) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                                contentDescription = if (open) "Hide sections" else "Show sections",
                                modifier = Modifier.size(20.dp),
                                tint = if (isCurrent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else Spacer(Modifier.width(40.dp))
                    Text(
                        e.title.ifEmpty { "Untitled" },
                        Modifier.weight(1f).padding(vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (e.level == 0) FontWeight.Medium else FontWeight.Normal,
                        color = if (isCurrent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (e.page >= 0) Text(
                        "${e.page + 1}",
                        Modifier.padding(start = 12.dp),
                        style = SzPdfTextStyles.meta,
                        color = if (isCurrent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (rows.isEmpty()) item {
                Text(
                    "No chapters match \u201c${filter.trim()}\u201d",
                    Modifier.padding(24.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** A filter field at the top of a panel: 48 tall pill with a search glyph. */
@Composable
internal fun FilterField(value: String, onChange: (String) -> Unit, placeholder: String) {
    val eink = LocalEink.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .height(48.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(if (eink) Modifier.border(1.5.dp, Color.Black, CircleShape) else Modifier)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, contentDescription = null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) Box(
            Modifier.size(40.dp).clip(CircleShape).clickable { onChange("") },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Close, contentDescription = "Clear", Modifier.size(20.dp)) }
    }
}

/** Every page as a small picture (phone 3 columns, tablet pane 2); the current one is ringed; a tap goes there. */
@Composable
internal fun PagesPanel(v: PdfViewer) {
    val n = v.pageCount.collectAsState().value ?: return
    val current by remember(v) { derivedStateOf { v.viewport.currentPage() } }
    val grid = rememberLazyGridState(initialFirstVisibleItemIndex = max(0, current - 2))
    val tablet = LocalConfiguration.current.screenWidthDp >= 600
    val edge = LocalSzPdf.current.pageEdge.takeIf { it.alpha > 0f } ?: MaterialTheme.colorScheme.outlineVariant
    LazyVerticalGrid(
        columns = GridCells.Fixed(if (tablet) 2 else 3),
        state = grid,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(n, key = { it }) { i ->
            val isCurrent = i == current
            Column(
                Modifier.clip(MaterialTheme.shapes.small).clickable { v.goTo(DocTarget.Page(i)) }.padding(2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val bmp by produceState<Bitmap?>(null, i, v.engine.version) { value = v.thumbnail(i, 240) }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(v.pageWidthPt(i) / v.pageHeightPt(i))
                        .then(
                            if (isCurrent) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp)).padding(3.dp)
                            else Modifier.border(1.dp, edge).padding(1.dp),
                        )
                        .background(Color.White),
                ) {
                    bmp?.let {
                        Image(it.asImageBitmap(), contentDescription = "Page ${i + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    }
                }
                Text(
                    "${i + 1}",
                    Modifier.padding(top = 4.dp),
                    style = SzPdfTextStyles.meta,
                    fontWeight = if (isCurrent) FontWeight.Medium else FontWeight.Normal,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun PdfSettingsPage() {
    val scope = rememberCoroutineScope()
    val paged by PdfSettings.pageByPageFlow().collectAsState(initial = false)
    val night by AppGraph.settings.flow(PdfSettings.nightMode).collectAsState(initial = false)
    Column(Modifier.fillMaxWidth()) {
        ListItem(
            headlineContent = { Text("Page by page") },
            supportingContent = { Text("One page per screen; swipe or tap the sides to turn") },
            trailingContent = {
                Switch(paged, onCheckedChange = { scope.launch { AppGraph.settings.set(PdfSettings.pageByPage, it) } })
            },
            modifier = Modifier.clickable { scope.launch { AppGraph.settings.set(PdfSettings.pageByPage, !paged) } },
        )
        ListItem(
            headlineContent = { Text("Night mode") },
            supportingContent = { Text("Pages turn dark with light text; colours keep their hue") },
            trailingContent = {
                Switch(night, onCheckedChange = { scope.launch { AppGraph.settings.set(PdfSettings.nightMode, it) } })
            },
            modifier = Modifier.clickable { scope.launch { AppGraph.settings.set(PdfSettings.nightMode, !night) } },
        )
    }
}
