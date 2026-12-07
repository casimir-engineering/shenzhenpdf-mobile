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
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandMore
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

/** Chapters and headings as a tree; the one being read is marked; a tap goes there. */
@Composable
internal fun OutlinePanel(v: PdfViewer) {
    val entries by v.entries.collectAsState()
    if (entries.isEmpty()) {
        if (v.outlineLoaded) Text(
            "This document has no chapters or headings.",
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
    var collapsed by remember(entries) {
        mutableStateOf(if (entries.size > 60) entries.filter { it.hasChildren && it.level >= 1 }.map { it.index }.toSet() else emptySet())
    }
    val rows = remember(entries, collapsed) {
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
    val list = rememberLazyListState(initialFirstVisibleItemIndex = max(0, rows.indexOfFirst { it.index == current } - 3))
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(vertical = 4.dp)) {
        items(rows, key = { it.index }) { e ->
            val isCurrent = e.index == current
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isCurrent) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .clickable(enabled = e.page >= 0) {
                        v.showRegion(e.page, RectF(0f, e.y, v.pageWidthPt(e.page), e.y + 1f), topThird = false)
                    }
                    .padding(start = (8 + 16 * e.level).dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (e.hasChildren) {
                    Icon(
                        if (e.index in collapsed) Icons.Filled.ChevronRight else Icons.Filled.ExpandMore,
                        contentDescription = if (e.index in collapsed) "Show sections" else "Hide sections",
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(50))
                            .clickable { collapsed = if (e.index in collapsed) collapsed - e.index else collapsed + e.index }
                            .padding(4.dp),
                    )
                } else Spacer(Modifier.width(32.dp))
                Text(
                    e.title.ifEmpty { "Untitled" },
                    Modifier.weight(1f).padding(vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isCurrent || e.level == 0) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isCurrent) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (e.page >= 0) Text(
                    "${e.page + 1}",
                    Modifier.padding(start = 8.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Every page as a small picture; the current one is marked; a tap goes there. */
@Composable
internal fun PagesPanel(v: PdfViewer) {
    val n = v.pageCount.collectAsState().value ?: return
    val current by remember(v) { derivedStateOf { v.viewport.currentPage() } }
    val grid = rememberLazyGridState(initialFirstVisibleItemIndex = max(0, current - 2))
    LazyVerticalGrid(
        columns = GridCells.Adaptive(96.dp),
        state = grid,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(n, key = { it }) { i ->
            val isCurrent = i == current
            Column(
                Modifier.clip(RoundedCornerShape(6.dp)).clickable { v.goTo(DocTarget.Page(i)) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val bmp by produceState<Bitmap?>(null, i, v.engine.version) { value = v.thumbnail(i, 240) }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(v.pageWidthPt(i) / v.pageHeightPt(i))
                        .border(
                            if (isCurrent) 3.dp else 1.dp,
                            if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(4.dp),
                        )
                        .padding(if (isCurrent) 3.dp else 1.dp)
                        .background(Color.White),
                ) {
                    bmp?.let {
                        Image(it.asImageBitmap(), contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    }
                }
                Text(
                    "${i + 1}",
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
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
            supportingContent = { Text("Swipe sideways to turn pages, one page per screen") },
            trailingContent = {
                Switch(paged, onCheckedChange = { scope.launch { AppGraph.settings.set(PdfSettings.pageByPage, it) } })
            },
            modifier = Modifier.clickable { scope.launch { AppGraph.settings.set(PdfSettings.pageByPage, !paged) } },
        )
        ListItem(
            headlineContent = { Text("Night mode") },
            supportingContent = { Text("Light text on dark pages") },
            trailingContent = {
                Switch(night, onCheckedChange = { scope.launch { AppGraph.settings.set(PdfSettings.nightMode, it) } })
            },
            modifier = Modifier.clickable { scope.launch { AppGraph.settings.set(PdfSettings.nightMode, !night) } },
        )
    }
}
