package com.intuition.shenzhenpdf.review

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.feature.LocalNavigator
import com.intuition.shenzhenpdf.core.feature.Navigator
import com.intuition.shenzhenpdf.core.review.Comment
import com.intuition.shenzhenpdf.core.settings.CoreSettings
import com.intuition.shenzhenpdf.core.ui.LocalEink
import com.intuition.shenzhenpdf.core.ui.LocalSzPdf
import com.intuition.shenzhenpdf.core.ui.SzPdfTextStyles
import kotlinx.coroutines.launch

/** Everything `:review` draws above the screens: the comment sheet, the thread sheet, the New version dialog. */
@Composable
internal fun ReviewOverlay() {
    CommentSheetHost()
    ThreadSheetHost()
    NewVersionDialogHost()
}

/** Text typed straight on the sheet: no box, a 1 dp `outlineVariant` rule under it (DESIGN.md § 15). */
@Composable
internal fun PlainField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    minHeight: Int = 48,
) {
    val cs = MaterialTheme.colorScheme
    Column(modifier) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
            cursorBrush = SolidColor(cs.primary),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth().heightIn(min = minHeight.dp).padding(vertical = 8.dp),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant)
                    inner()
                }
            },
        )
        Box(Modifier.fillMaxWidth().height(1.dp).background(if (LocalEink.current) cs.onSurface else cs.outlineVariant))
    }
}

/** The sheet where the person types a comment on the words they selected; first time, their name. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CommentSheetHost() {
    val request by Review.composing.collectAsState()
    val r = request ?: return
    val savedName by AppGraph.settings.flow(CoreSettings.authorName).collectAsState(initial = null)
    val name = savedName ?: return
    val scope = rememberCoroutineScope()

    if (name.isBlank()) {
        var typed by remember(r) { mutableStateOf(Review.deviceName()) }
        AlertDialog(
            onDismissRequest = { Review.composing.value = null },
            containerColor = LocalSzPdf.current.dialog,
            title = { Text("What name should your comments show?", style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    value = typed, onValueChange = { typed = it }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = {
                        if (typed.isNotBlank()) scope.launch { AppGraph.settings.set(CoreSettings.authorName, typed.trim()) }
                    }),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(enabled = typed.isNotBlank(), onClick = {
                    scope.launch { AppGraph.settings.set(CoreSettings.authorName, typed.trim()) }
                }) { Text("Save") }
            },
        )
        return
    }

    val key = remember(r) { Review.draftKey(r.doc, r.anchor) }
    var text by remember(r) { mutableStateOf(Review.drafts[key].orEmpty()) }
    var busy by remember(r) { mutableStateOf(false) }
    var error by remember(r) { mutableStateOf<String?>(null) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // Back or a tap above the sheet keeps what was typed for this selection; Cancel drops it.
    val keep = {
        if (text.isNotBlank()) Review.drafts[key] = text else Review.drafts.remove(key)
        Review.composing.value = null
    }
    val cancel = { Review.drafts.remove(key); Review.composing.value = null }
    val submit: () -> Unit = submit@{
        if (text.isBlank() || busy) return@submit
        busy = true
        scope.launch {
            try {
                Review.add(r.doc, r.anchor, text)
                Review.drafts.remove(key)
                runCatching { AppGraph.workspace.viewer(r.doc)?.clearSelection() }
                Review.composing.value = null
            } catch (t: Throwable) {
                error = "Your comment couldn't be saved. " + ((t as? IllegalStateException ?: t as? IllegalArgumentException)?.message ?: "")
                busy = false
            }
        }
    }
    ModalBottomSheet(
        onDismissRequest = keep,
        sheetState = sheet,
        containerColor = LocalSzPdf.current.dialog,
        tonalElevation = 0.dp,
    ) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).navigationBarsPadding().imePadding()) {
            if (r.anchor.text.isNotBlank()) {
                // A PDF selection comes without the passage around it: read it from the page.
                val around by produceState(r.anchor.contextBefore to r.anchor.contextAfter, r) {
                    val page = r.anchor.page
                    if (page != null && r.anchor.quads.isNotEmpty() && value.first.isEmpty() && value.second.isEmpty()) {
                        runCatching { Review.session(r.doc).usePdf { PdfComments.quoteAt(it, page, r.anchor.quads) } }
                            .getOrNull()?.takeIf { it.first.isNotEmpty() }?.let { value = it.second to it.third }
                    }
                }
                QuoteBlock(
                    quoteText(MarkdownAnchors.collapsed(r.anchor.text), around.first, around.second),
                    maxLines = 3,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
            PlainField(
                value = text, onValueChange = { text = it; error = null }, placeholder = "Add a comment",
                modifier = Modifier.focusRequester(focus),
            )
            error?.let {
                Text(it.trim(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp))
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = cancel) { Text("Cancel") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = submit, enabled = text.isNotBlank() && !busy) { Text("Comment") }
            }
        }
    }
}

/** Resolves [c] and offers Undo. */
internal fun resolveWithUndo(doc: OpenDoc, c: Comment, nav: Navigator) {
    AppGraph.scope.launch {
        try {
            Review.setResolved(doc, c.id, true)
            nav.showMessage("Resolved", "Undo") { AppGraph.scope.launch { runCatching { Review.setResolved(doc, c.id, false) } } }
        } catch (t: Throwable) {
            nav.showMessage("Couldn't resolve this comment")
        }
    }
}

/** Hides [c] at once, deletes it a few seconds later, and offers Undo. A highlight with no note says so. */
internal fun deleteWithUndo(doc: OpenDoc, c: Comment, nav: Navigator) {
    val undo = Review.deleteLater(doc, c.id)
    nav.showMessage(if (c.text.isBlank()) "Highlight removed" else "Comment deleted", "Undo") { undo() }
}

/** One comment and its replies: tap a pin, a row's "2 replies", or Reply in a row's menu. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThreadSheetHost() {
    val request by Review.thread.collectAsState()
    val r = request ?: return
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val all by Review.comments(r.doc).collectAsState()
    val c = all.firstOrNull { it.id == r.commentId }
    if (c == null) {
        LaunchedEffect(r) { Review.thread.value = null }
        return
    }
    val cs = MaterialTheme.colorScheme
    val close = { Review.thread.value = null }
    var reply by remember(r) { mutableStateOf("") }
    var editing by remember(r) { mutableStateOf<String?>(null) }
    var busy by remember(r) { mutableStateOf(false) }
    var menu by remember(r) { mutableStateOf(false) }
    fun act(failed: String, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { block() } catch (t: Throwable) { nav.showMessage(failed) }
            busy = false
        }
    }
    val ctx = Review.state(r.doc).contexts[c.id]
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = LocalSzPdf.current.dialog,
        tonalElevation = 0.dp,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding()) {
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(c.author)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.author.ifBlank { "Someone" }, style = MaterialTheme.typography.titleSmall)
                        Text(
                            listOfNotNull(longWhen(c.date).ifEmpty { null }, c.page?.let { "page ${it + 1}" }).joinToString(" · "),
                            style = SzPdfTextStyles.meta, color = cs.onSurfaceVariant,
                        )
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "More") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (c.text.isNotBlank()) DropdownMenuItem(text = { Text("Edit") }, onClick = { menu = false; editing = c.text })
                            DropdownMenuItem(text = { Text("Delete") }, onClick = {
                                menu = false; close(); deleteWithUndo(r.doc, c, nav)
                            })
                        }
                    }
                }
                if (c.quote.isNotBlank()) {
                    QuoteBlock(quoteText(c.quote, ctx?.first.orEmpty(), ctx?.second.orEmpty()), maxLines = 3,
                        modifier = Modifier.padding(top = 12.dp))
                }
                val draft = editing
                if (draft != null) {
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                    PlainField(draft, { editing = it }, "Add a comment", Modifier.padding(top = 8.dp).focusRequester(focus))
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { editing = null }) { Text("Cancel") }
                        Spacer(Modifier.width(8.dp))
                        Button(enabled = draft.isNotBlank() && !busy, onClick = {
                            act("Your change couldn't be saved") {
                                val changed = Review.edit(r.doc, c.id, draft)
                                editing = null
                                if (changed.id != c.id) Review.thread.value = Review.ThreadRequest(r.doc, changed.id)
                            }
                        }) { Text("Save") }
                    }
                } else if (c.text.isNotBlank()) {
                    Text(c.text, style = MaterialTheme.typography.bodyMedium, color = cs.onSurface, modifier = Modifier.padding(top = 12.dp))
                }
                for (rep in c.replies) {
                    Row(Modifier.padding(start = 16.dp, top = 16.dp).height(IntrinsicSize.Min)) {
                        Box(Modifier.width(2.dp).fillMaxHeight().background(cs.outlineVariant))
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Avatar(rep.author)
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(rep.author.ifBlank { "Someone" }, style = MaterialTheme.typography.titleSmall)
                                    longWhen(rep.date).takeIf { it.isNotEmpty() }?.let {
                                        Text(it, style = SzPdfTextStyles.meta, color = cs.onSurfaceVariant)
                                    }
                                }
                            }
                            Text(rep.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
            Column(Modifier.padding(horizontal = 24.dp)) {
                OutlinedButton(enabled = !busy, border = BorderStroke(1.dp, cs.outline), onClick = {
                    if (c.resolved) act("Couldn't reopen this comment") { Review.setResolved(r.doc, c.id, false) }
                    else { close(); resolveWithUndo(r.doc, c, nav) }
                }) {
                    Icon(if (c.resolved) Icons.Rounded.Replay else Icons.Rounded.CheckCircleOutline, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (c.resolved) "Reopen" else "Resolve")
                }
                ReplyField(reply, { reply = it }, focused = r.reply, enabled = !busy) {
                    act("Your reply couldn't be saved") { Review.reply(r.doc, c.id, reply); reply = "" }
                }
            }
        }
    }
}

@Composable
private fun ReplyField(value: String, onValueChange: (String) -> Unit, focused: Boolean, enabled: Boolean, send: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val eink = LocalEink.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(focused) { if (focused) runCatching { focus.requestFocus() } }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp).heightIn(min = 56.dp)
            .then(
                if (eink) Modifier.border(1.5.dp, cs.onSurface, MaterialTheme.shapes.extraLarge)
                // A tint of the text colour, so the pill shows on the sheet in light and dark alike.
                else Modifier.background(cs.onSurface.copy(alpha = 0.07f), MaterialTheme.shapes.extraLarge),
            )
            .padding(start = 20.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = value, onValueChange = onValueChange,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
            cursorBrush = SolidColor(cs.primary),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            maxLines = 5,
            modifier = Modifier.weight(1f).padding(vertical = 12.dp).focusRequester(focus),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) Text("Reply", style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant)
                    inner()
                }
            },
        )
        IconButton(onClick = send, enabled = enabled && value.isNotBlank()) {
            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send reply",
                tint = if (value.isNotBlank()) cs.primary else cs.onSurfaceVariant)
        }
    }
}
