package com.intuition.shenzhenpdf.review

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.feature.LocalNavigator
import com.intuition.shenzhenpdf.core.review.Comment
import com.intuition.shenzhenpdf.core.viewer.DocTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.OffsetDateTime

/** "now", "5 min ago", "2 h ago", "Yesterday", "3 d ago", then the date. */
internal fun ago(iso: String): String {
    val t = runCatching { OffsetDateTime.parse(iso) }.getOrNull() ?: return ""
    val d = Duration.between(t, OffsetDateTime.now())
    val min = d.toMinutes()
    return when {
        min < 1 -> "now"
        min < 60 -> "$min min ago"
        min < 24 * 60 -> "${min / 60} h ago"
        min < 48 * 60 -> "Yesterday"
        min < 7 * 24 * 60 -> "${min / (24 * 60)} d ago"
        else -> DateFormat.getMediumDateFormat(AppGraph.context).format(java.util.Date(t.toInstant().toEpochMilli()))
    }
}

/** Moves the document to a comment's words and marks them. */
internal suspend fun goToComment(doc: OpenDoc, c: Comment) {
    val viewer = runCatching { AppGraph.workspace.viewer(doc) }.getOrNull() ?: return
    if (doc.ref.kind == DocKind.PDF) {
        val page = c.page ?: return
        val item = Review.pdfItems(doc).value.firstOrNull { it.id == c.id }
        val h = runCatching { Review.session(doc).pageSize(page).second }.getOrDefault(0f)
        val y = if (item != null && h > 0) ((item.bounds.top - 24f) / h).coerceIn(0f, 1f) else 0f
        viewer.goTo(DocTarget.Page(page, y), highlight = true)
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
    val all by Review.comments(doc).collectAsState()
    val loaded by Review.state(doc).loaded.collectAsState()
    var showAll by rememberSaveable { mutableStateOf(false) }
    val shown = if (showAll) all else all.filter { !it.resolved }
    val placed = shown.filter { it.placed }
    val unplaced = shown.filter { !it.placed }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !showAll, onClick = { showAll = false }, label = { Text("Open") })
            FilterChip(selected = showAll, onClick = { showAll = true }, label = { Text("All") })
        }
        if (loaded && shown.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(24.dp)) {
                Text(
                    when {
                        all.isNotEmpty() -> "Every comment is resolved."
                        else -> "Select words in the document, then choose Comment."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(placed, key = { it.id }) { CommentCard(doc, it) }
            if (unplaced.isNotEmpty()) {
                item(key = "unplaced") {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)) {
                        Text("Unplaced", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "The words these comments were on are no longer in the document.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(unplaced, key = { it.id }) { CommentCard(doc, it) }
            }
        }
    }
}

@Composable
private fun CommentCard(doc: OpenDoc, c: Comment) {
    val scope = rememberCoroutineScope()
    val nav = LocalNavigator.current
    var replying by remember(c.id) { mutableStateOf(false) }
    var reply by remember(c.id) { mutableStateOf("") }
    var busy by remember(c.id) { mutableStateOf(false) }
    fun act(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { block() } catch (t: Throwable) { nav.showMessage(t.message ?: "That did not work.") }
            busy = false
        }
    }
    Column(
        Modifier.fillMaxWidth().alpha(if (c.resolved) 0.6f else 1f)
            .clickable { scope.launch { goToComment(doc, c) } }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(c.author.ifEmpty { "Someone" }, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text(
                listOfNotNull(ago(c.date).takeIf { it.isNotEmpty() }, c.page?.let { "page ${it + 1}" }, if (c.resolved) "Resolved" else null)
                    .joinToString(" · ", prefix = "  "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (c.quote.isNotBlank()) {
            Row {
                Box(Modifier.width(3.dp).height(36.dp).background(Color.highlight, RoundedCornerShape(2.dp)))
                Spacer(Modifier.width(8.dp))
                Text(
                    c.quote, style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (c.text.isNotBlank()) Text(c.text, style = MaterialTheme.typography.bodyMedium)
        for (r in c.replies) {
            Column(Modifier.padding(start = 12.dp)) {
                Text(
                    r.author.ifEmpty { "Someone" } + (ago(r.date).takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(r.text, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (replying) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = reply, onValueChange = { reply = it }, placeholder = { Text("Reply") },
                    modifier = Modifier.weight(1f),
                )
                IconButton(enabled = reply.isNotBlank() && !busy, onClick = {
                    act {
                        Review.reply(doc, c.id, reply)
                        reply = ""; replying = false
                    }
                }) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send reply") }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!replying) TextButton(onClick = { replying = true }) { Text("Reply") }
            TextButton(onClick = { act { Review.setResolved(doc, c.id, !c.resolved) } }) {
                Text(if (c.resolved) "Reopen" else "Resolve")
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = {
                val undo = Review.deleteLater(doc, c.id)
                nav.showMessage("Comment deleted", "Undo") { undo() }
            }) { Icon(Icons.Outlined.Delete, contentDescription = "Delete comment", tint = LocalContentColor.current.copy(alpha = 0.7f)) }
        }
    }
    HorizontalDivider()
}

internal object Color {
    val highlight = androidx.compose.ui.graphics.Color(0xFFFFDB14)
}
