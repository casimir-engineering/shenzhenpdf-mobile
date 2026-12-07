package com.intuition.shenzhenpdf.review

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.settings.CoreSettings
import kotlinx.coroutines.launch

/** The sheet where the person types a comment on the words they selected. Phones: a bottom sheet over the keyboard. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommentSheetHost() {
    val request by Review.composing.collectAsState()
    val r = request ?: return
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val savedName by AppGraph.settings.flow(CoreSettings.authorName).collectAsState(initial = null)
    var text by remember(r) { mutableStateOf("") }
    var name by remember(r) { mutableStateOf<String?>(null) }
    var busy by remember(r) { mutableStateOf(false) }
    var error by remember(r) { mutableStateOf<String?>(null) }
    // The first time: ask the name comments are signed with, once.
    val askName = savedName?.isBlank() == true
    LaunchedEffect(askName) { if (askName && name == null) name = Review.deviceName() }
    val scope = rememberCoroutineScope()
    val dismiss = { Review.composing.value = null }
    val submit: () -> Unit = submit@{
        if (text.isBlank() || busy) return@submit
        busy = true
        scope.launch {
            try {
                if (askName) name?.trim()?.takeIf { it.isNotEmpty() }?.let { AppGraph.settings.set(CoreSettings.authorName, it) }
                Review.add(r.doc, r.anchor, text)
                runCatching { AppGraph.workspace.viewer(r.doc)?.clearSelection() }
                Review.composing.value = null
            } catch (t: Throwable) {
                error = t.message ?: "The comment could not be saved."
                busy = false
            }
        }
    }

    val body: @Composable () -> Unit = {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (r.anchor.text.isNotBlank()) {
                Text(
                    "“" + MarkdownAnchors.collapsed(r.anchor.text) + "”",
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = FontStyle.Italic,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                        .padding(10.dp),
                )
            }
            if (askName && name != null) {
                OutlinedTextField(
                    value = name ?: "", onValueChange = { name = it }, singleLine = true,
                    label = { Text("Your name") },
                    supportingText = { Text("Shown with your comments") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            OutlinedTextField(
                value = text, onValueChange = { text = it; error = null },
                placeholder = { Text("Comment") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                isError = error != null,
                supportingText = error?.let { e -> { Text(e) } },
                modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp).focusRequester(focus),
            )
        }
    }

    if (wide) {
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text("Comment") },
            text = body,
            confirmButton = { Button(onClick = submit, enabled = text.isNotBlank() && !busy) { Text("Comment") } },
            dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
        )
    } else {
        ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding().imePadding()) {
                body()
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = dismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = submit, enabled = text.isNotBlank() && !busy) { Text("Comment") }
                }
            }
        }
    }
}
