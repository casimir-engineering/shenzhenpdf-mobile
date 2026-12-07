package com.intuition.shenzhenpdf.review

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.feature.LocalNavigator
import com.intuition.shenzhenpdf.core.review.Comment
import com.intuition.shenzhenpdf.core.ui.LocalEink
import com.intuition.shenzhenpdf.core.ui.SzPdfTextStyles
import com.intuition.shenzhenpdf.core.viewer.DocTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private var pulses = 0

/** Moves the document to a comment's words, marks them, and pulses its pin once. */
internal suspend fun goToComment(doc: OpenDoc, c: Comment) {
    val viewer = runCatching { AppGraph.workspace.viewer(doc) }.getOrNull() ?: return
    if (doc.ref.kind == DocKind.PDF) {
        val page = c.page ?: return
        val item = Review.pdfItems(doc).value.firstOrNull { it.id == c.id }
        val h = runCatching { Review.session(doc).pageSize(page).second }.getOrDefault(0f)
        val y = if (item != null && h > 0) ((item.bounds.top - 24f) / h).coerceIn(0f, 1f) else 0f
        viewer.goTo(DocTarget.Page(page, y), highlight = true)
        Review.pulse.value = c.id to ++pulses
        return
    }
    if (!c.placed || c.quote.isBlank()) {
        c.line?.let { viewer.goTo(DocTarget.Line(it), highlight = true) }
        return
    }
    val occurrence = withContext(Dispatchers.IO) {
        runCatching {
            val anchors = MarkdownAnchors(doc.file.readText())
            anchors.place(MdComment(quote = c.quote, line = c.line ?: 0, headingPath = emptyList()))?.occurrence
        }.getOrNull()
    } ?: 0
    viewer.goTo(DocTarget.Quote(c.quote, occurrence), highlight = true)
}

@Composable
internal fun CommentsPanel(doc: OpenDoc?) {
    if (doc == null) return
    val st = remember(doc) { Review.state(doc) }
    val all by st.comments.collectAsState()
    val loaded by st.loaded.collectAsState()
    val showAll by st.showAll.collectAsState()
    var selected by rememberSaveable(doc.ref.key) { mutableStateOf<String?>(null) }
    val shown = if (showAll) all else all.filter { !it.resolved }
    val placed = shown.filter { it.placed }
    val unplaced = shown.filter { !it.placed }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChoice("Open", !showAll) { st.showAll.value = false }
            FilterChoice("All", showAll) { st.showAll.value = true }
        }
        if (loaded && shown.isEmpty()) {
            Text(
                if (all.isEmpty()) "No comments yet. Select words to add one." else "Every comment is resolved.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            )
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(placed, key = { it.id }) { CommentRow(doc, it, it.id == selected) { selected = it.id } }
            if (unplaced.isNotEmpty()) {
                item(key = "unplaced") {
                    Text(
                        "On words no longer in the document",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                    )
                }
                items(unplaced, key = { it.id }) { CommentRow(doc, it, it.id == selected) { selected = it.id } }
            }
        }
    }
}

@Composable
private fun FilterChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    val eink = LocalEink.current
    FilterChip(
        selected = selected, onClick = onClick, label = { Text(label) },
        leadingIcon = if (selected) ({ Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }) else null,
        colors = if (eink) FilterChipDefaults.filterChipColors(
            selectedContainerColor = Color.Black, selectedLabelColor = Color.White, selectedLeadingIconColor = Color.White,
        ) else FilterChipDefaults.filterChipColors(),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CommentRow(doc: OpenDoc, c: Comment, selected: Boolean, onSelect: () -> Unit) {
    val scope = rememberCoroutineScope()
    val nav = LocalNavigator.current
    val cs = MaterialTheme.colorScheme
    val eink = LocalEink.current
    var menu by remember { mutableStateOf(false) }
    val shape = MaterialTheme.shapes.large
    Box {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)
                .then(
                    when {
                        !selected -> Modifier
                        eink -> Modifier.border(2.dp, Color.Black, shape)
                        else -> Modifier.background(cs.primaryContainer.copy(alpha = 0.55f), shape)
                    },
                )
                .combinedClickable(
                    onClick = { onSelect(); scope.launch { goToComment(doc, c) } },
                    onLongClick = { menu = true },
                )
                .heightIn(min = 72.dp)
                .padding(horizontal = 8.dp, vertical = 12.dp),
        ) {
            Avatar(c.author)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        if (c.resolved) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = "Resolved", tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            c.author.ifBlank { "Someone" }, style = MaterialTheme.typography.titleSmall,
                            color = if (c.resolved) cs.onSurfaceVariant else cs.onSurface,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                        )
                        shortWhen(c.date).takeIf { it.isNotEmpty() }?.let {
                            Text(" · $it", style = SzPdfTextStyles.meta, color = cs.onSurfaceVariant, maxLines = 1)
                        }
                    }
                    c.page?.let { Text("p. ${it + 1}", style = SzPdfTextStyles.meta, color = cs.onSurfaceVariant) }
                }
                if (c.quote.isNotBlank()) QuoteBlock(if (c.resolved) AnnotatedString(c.quote) else quoteText(c.quote), maxLines = 2, bold = !c.resolved)
                if (c.text.isNotBlank()) {
                    Text(
                        c.text, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        color = if (c.resolved) cs.onSurfaceVariant else cs.onSurface,
                    )
                }
                if (c.replies.isNotEmpty()) {
                    Text(
                        if (c.replies.size == 1) "1 reply" else "${c.replies.size} replies",
                        style = MaterialTheme.typography.labelMedium, color = cs.primary,
                        modifier = Modifier.combinedClickable(onClick = { Review.thread.value = Review.ThreadRequest(doc, c.id) })
                            .padding(vertical = 4.dp),
                    )
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Reply") }, onClick = {
                menu = false; Review.thread.value = Review.ThreadRequest(doc, c.id, reply = true)
            })
            DropdownMenuItem(text = { Text(if (c.resolved) "Reopen" else "Resolve") }, onClick = {
                menu = false
                if (c.resolved) scope.launch { runCatching { Review.setResolved(doc, c.id, false) } }
                else resolveWithUndo(doc, c, nav)
            })
            DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; deleteWithUndo(doc, c, nav) })
        }
    }
}
