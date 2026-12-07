package com.intuition.shenzhenpdf.markdown

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import kotlinx.coroutines.launch

object MarkdownSettings {
    /** Text size of Markdown, text and code documents, in dp-sized CSS pixels. */
    val fontSize = Setting.int("markdown.fontSize", 16)
    const val MIN = 11
    const val MAX = 30
}

object MarkdownFeature : Feature {
    override val id = "markdown"

    private fun isOurs(doc: OpenDoc?) = doc != null && (doc.ref.kind == DocKind.MARKDOWN || doc.ref.kind == DocKind.TEXT)

    override fun viewers() = listOf(MarkdownViewerFactory)

    override fun sidePanels() = listOf(
        SidePanel(
            id = "outline",
            title = "Outline",
            icon = Icons.AutoMirrored.Filled.FormatListBulleted,
            order = Order.EARLY,
            available = { isOurs(it) && it?.ref?.kind == DocKind.MARKDOWN },
            content = { doc -> if (doc != null) OutlinePanel(doc) },
        ),
    )

    override fun docActions(): List<DocAction> = listOf(TextSizeAction(+1), TextSizeAction(-1))

    override fun settingsPages() = listOf(
        SettingsPage(
            id = "markdown",
            title = "Markdown and text",
            order = Order.MIDDLE,
            icon = Icons.Outlined.TextFields,
            summary = "Text size",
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
            context.launch {
                val s = AppGraph.settings
                val v = (s.get(MarkdownSettings.fontSize) + step).coerceIn(MarkdownSettings.MIN, MarkdownSettings.MAX)
                s.set(MarkdownSettings.fontSize, v)
            }
        }
    }
}

@Composable
private fun OutlinePanel(doc: OpenDoc) {
    val viewer = AppGraph.workspace.viewer(doc) as? MarkdownViewer ?: return
    val items by viewer.outline.collectAsState()
    val pos by viewer.position.collectAsState()
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.TopStart) {
            Text("No headings in this document.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val currentTitle = pos.headingPath.lastOrNull()
    val currentIndex = items.indexOfLast { it.title == currentTitle }.takeIf { it >= 0 }
    val minLevel = items.minOf { it.level }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = maxOf(0, (currentIndex ?: 0) - 3))
    LazyColumn(Modifier.fillMaxSize(), state = listState) {
        itemsIndexed(items) { i, item ->
            val current = i == currentIndex
            Row(
                Modifier.fillMaxWidth()
                    .clickable { viewer.goTo(item.target) }
                    .background(if (current) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0f))
                    .padding(start = (16 + 16 * (item.level - minLevel)).dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
            ) {
                Text(
                    item.title,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = if (item.level == minLevel) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (current) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun TextSizePage() {
    val size by remember { AppGraph.settings.flow(MarkdownSettings.fontSize) }.collectAsState(MarkdownSettings.fontSize.default)
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text("Text size", style = MaterialTheme.typography.titleMedium)
        Text(
            "For Markdown, text and code documents.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
            value = size.toFloat(),
            onValueChange = { v -> scope.launch { AppGraph.settings.set(MarkdownSettings.fontSize, v.toInt()) } },
            valueRange = MarkdownSettings.MIN.toFloat()..MarkdownSettings.MAX.toFloat(),
            steps = MarkdownSettings.MAX - MarkdownSettings.MIN - 1,
        )
        Text("The quick brown fox jumps over the lazy dog.", fontSize = size.sp)
    }
}
