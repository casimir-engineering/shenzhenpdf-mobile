package com.intuition.shenzhenpdf.markdown

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.automirrored.rounded.Toc
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.feature.ActionContext
import com.intuition.shenzhenpdf.core.feature.DocAction
import com.intuition.shenzhenpdf.core.feature.Feature
import com.intuition.shenzhenpdf.core.feature.Order
import com.intuition.shenzhenpdf.core.feature.SettingsPage
import com.intuition.shenzhenpdf.core.feature.SidePanel
import com.intuition.shenzhenpdf.core.settings.Setting
import com.intuition.shenzhenpdf.core.ui.LocalEink
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

object MarkdownSettings {
    /** Text size of Markdown, text and code documents, in dp-sized CSS pixels (DESIGN.md § 21: 14–24). */
    val textSize = Setting.int("markdown.textSize", 17)
    const val MIN = 14
    const val MAX = 24

    /** The earlier setting (default 16, 11–30); carried over once, one step up so its default lands on 17. */
    internal val oldFontSize = Setting.int("markdown.fontSize", 16)
}

object MarkdownFeature : Feature {
    override val id = "markdown"

    private fun isOurs(doc: OpenDoc?) = doc != null && (doc.ref.kind == DocKind.MARKDOWN || doc.ref.kind == DocKind.TEXT)

    override fun onStart(app: AppGraph) {
        AppGraph.scope.launch {
            val prefs = AppGraph.settings.dataStore.data.first()
            val old = prefs[MarkdownSettings.oldFontSize.key] ?: return@launch
            AppGraph.settings.edit {
                if (it[MarkdownSettings.textSize.key] == null) {
                    it[MarkdownSettings.textSize.key] = (old + 1).coerceIn(MarkdownSettings.MIN, MarkdownSettings.MAX)
                }
                it.remove(MarkdownSettings.oldFontSize.key)
            }
        }
    }

    override fun viewers() = listOf(MarkdownViewerFactory)

    override fun sidePanels() = listOf(
        SidePanel(
            id = "outline",
            title = "Outline",
            icon = Icons.AutoMirrored.Rounded.Toc,
            order = Order.EARLY,
            available = { isOurs(it) && it?.ref?.kind == DocKind.MARKDOWN },
            content = { doc -> if (doc != null) OutlinePanel(doc) },
        ),
    )

    // Phones have no zoom buttons and the page can't be pinched: these stay in the overflow menu.
    override fun docActions(): List<DocAction> = listOf(TextSizeAction(+1), TextSizeAction(-1))

    override fun settingsPages() = listOf(
        SettingsPage(
            id = "markdown",
            title = "Markdown text size",
            order = Order.MIDDLE,
            icon = Icons.Outlined.TextFields,
            content = { TextSizePage() },
        ),
    )

    private class TextSizeAction(val step: Int) : DocAction {
        override val id = if (step > 0) "markdown.larger" else "markdown.smaller"
        override val title = if (step > 0) "Larger text" else "Smaller text"
        override val icon = if (step > 0) Icons.Filled.TextIncrease else Icons.Filled.TextDecrease
        override val order = Order.LATE
        override fun isAvailable(doc: OpenDoc) = isOurs(doc)
        override fun run(context: ActionContext, doc: OpenDoc) {
            AppGraph.workspace.viewer(doc)?.zoomBy(step)
        }
    }
}

/** DESIGN.md § 14 Outline: filter field, nested headings with chevrons, the current one on a pill. */
@Composable
private fun OutlinePanel(doc: OpenDoc) {
    val viewer = AppGraph.workspace.viewer(doc) as? MarkdownViewer ?: return
    val items by viewer.outline.collectAsState()
    val pos by viewer.position.collectAsState()
    val cs = MaterialTheme.colorScheme
    if (items.isEmpty()) {
        Text(
            "This document has no chapters.",
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
            modifier = Modifier.padding(24.dp),
        )
        return
    }
    var filter by rememberSaveable { mutableStateOf("") }
    var collapsed by remember(items) { mutableStateOf(emptySet<Int>()) }
    val minLevel = items.minOf { it.level }
    // parent[i]: the nearest heading above i with a smaller level, or -1.
    val parent = remember(items) {
        IntArray(items.size) { i -> (i - 1 downTo 0).firstOrNull { items[it].level < items[i].level } ?: -1 }
    }
    val hasChildren = remember(items) { BooleanArray(items.size) { i -> i + 1 < items.size && items[i + 1].level > items[i].level } }
    val depth = remember(items) {
        IntArray(items.size).also { d -> for (i in items.indices) d[i] = if (parent[i] < 0) 0 else d[parent[i]] + 1 }
    }
    // The heading at the top of the screen.
    val current = pos.headingPath.lastOrNull()?.let { title ->
        items.indices.lastOrNull { items[it].title == title }
    }
    val q = filter.trim()
    val visible = remember(items, q, collapsed) {
        if (q.isNotEmpty()) {
            val keep = BooleanArray(items.size)
            for (i in items.indices) if (items[i].title.contains(q, ignoreCase = true)) {
                var j = i
                while (j >= 0 && !keep[j]) { keep[j] = true; j = parent[j] }
            }
            items.indices.filter { keep[it] }
        } else {
            items.indices.filter { i ->
                var p = parent[i]
                var open = true
                while (p >= 0) { if (p in collapsed) { open = false; break }; p = parent[p] }
                open
            }
        }
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = maxOf(0, visible.indexOf(current ?: -1) - 3))

    Column(Modifier.fillMaxSize()) {
        FilterField(filter, { filter = it }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        if (visible.isEmpty()) {
            Text(
                "No chapters match “$q”",
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(24.dp),
            )
        }
        LazyColumn(Modifier.fillMaxSize(), state = listState) {
            items(visible, key = { it }) { i ->
                val item = items[i]
                val isCurrent = i == current
                val open = i !in collapsed || q.isNotEmpty()
                Row(
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .clip(CircleShape)
                        .background(if (isCurrent) cs.primaryContainer else Color.Transparent)
                        .clickable { viewer.goTo(item.target) }
                        .heightIn(min = 48.dp)
                        .padding(start = (16 * depth[i]).dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val tint = if (isCurrent) cs.onPrimaryContainer else cs.onSurfaceVariant
                    if (hasChildren[i]) {
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).clickable(enabled = q.isEmpty()) {
                                collapsed = if (i in collapsed) collapsed - i else collapsed + i
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (open) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                                contentDescription = if (open) "Hide sections under ${item.title}" else "Show sections under ${item.title}",
                                tint = tint,
                            )
                        }
                    } else {
                        Spacer(Modifier.width(40.dp))
                    }
                    Text(
                        item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (item.level == minLevel) FontWeight.Medium else FontWeight.Normal,
                        color = if (isCurrent) cs.onPrimaryContainer else cs.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterField(value: String, onChange: (String) -> Unit, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val eink = LocalEink.current
    val style = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface)
    Row(
        modifier.fillMaxWidth().height(48.dp)
            .clip(CircleShape)
            .background(cs.surfaceContainerHigh)
            .then(if (eink) Modifier.border(1.5.dp, cs.onSurface, CircleShape) else Modifier)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, contentDescription = null, tint = cs.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text("Filter chapters", style = style, color = cs.onSurfaceVariant)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = style,
                cursorBrush = SolidColor(cs.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).clickable { onChange("") },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = cs.onSurfaceVariant) }
        }
    }
}

/** Settings › Markdown text size: a slider with a sample line at that size. */
@Composable
private fun TextSizePage() {
    val stored by remember { AppGraph.settings.flow(MarkdownSettings.textSize) }.collectAsState(MarkdownSettings.textSize.default)
    var dragging by remember { mutableStateOf<Int?>(null) }
    val size = dragging ?: stored
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text(
            "For Markdown, text and code files.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("A", fontSize = MarkdownSettings.MIN.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(
                value = size.toFloat(),
                onValueChange = { dragging = it.roundToInt() },
                onValueChangeFinished = {
                    val v = dragging ?: return@Slider
                    scope.launch { AppGraph.settings.set(MarkdownSettings.textSize, v); dragging = null }
                },
                valueRange = MarkdownSettings.MIN.toFloat()..MarkdownSettings.MAX.toFloat(),
                steps = MarkdownSettings.MAX - MarkdownSettings.MIN - 1,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            )
            Text("A", fontSize = MarkdownSettings.MAX.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "The quick brown fox jumps over the lazy dog.",
            fontSize = size.sp,
            lineHeight = (size * 1.6f).sp,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
