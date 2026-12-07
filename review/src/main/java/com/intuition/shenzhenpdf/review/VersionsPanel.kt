package com.intuition.shenzhenpdf.review

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.feature.LocalNavigator
import com.intuition.shenzhenpdf.core.feature.Navigator
import com.intuition.shenzhenpdf.core.review.DocVersion
import com.intuition.shenzhenpdf.core.ui.LocalSzPdf
import com.intuition.shenzhenpdf.core.ui.SzPdfTextStyles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File

internal const val COMPARE_ROUTE = "review/compare"

/** Bumped after a version is saved, so open Versions panels list it. */
private val savedVersions = MutableStateFlow(0)

/** Freezes the document as the next version and says which number it got. */
internal suspend fun makeVersion(doc: OpenDoc, nav: Navigator) {
    try {
        val v = Review.newVersion(doc, "open")
        savedVersions.value++
        nav.showMessage("Saved version ${v.number}")
    } catch (t: Throwable) {
        nav.showMessage("Couldn't save a version of ${doc.ref.name}")
    }
}

/** "Save this as version 4?", for the panel's button and the overflow's New version. */
@Composable
internal fun NewVersionDialogHost() {
    val doc by Review.versionAsk.collectAsState()
    val d = doc ?: return
    val nav = LocalNavigator.current
    var next by remember(d) { mutableStateOf<Int?>(null) }
    LaunchedEffect(d) {
        next = runCatching { Versions.list(d.ref, d.file).lastOrNull { it.current }?.number }.getOrNull() ?: 1
    }
    val n = next ?: return
    val dismiss = { Review.versionAsk.value = null }
    AlertDialog(
        onDismissRequest = dismiss,
        containerColor = LocalSzPdf.current.dialog,
        title = { Text("Save this as version $n?", style = MaterialTheme.typography.titleLarge) },
        text = {
            Text("${d.ref.name} stays as it is and you keep working on it. Version $n keeps today's text and comments.")
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
        confirmButton = {
            Button(onClick = { dismiss(); AppGraph.scope.launch { makeVersion(d, nav) } }) { Text("Save version") }
        },
    )
}

private class Row(val v: DocVersion, val comments: Int, val open: Int)

@Composable
internal fun VersionsPanel(doc: OpenDoc?) {
    if (doc == null) return
    val revision by doc.revision.collectAsState()
    val saved by savedVersions.collectAsState()
    val comments by Review.comments(doc).collectAsState()
    var rows by remember(doc) { mutableStateOf<List<Row>?>(null) }
    LaunchedEffect(doc, revision, saved) {
        rows = runCatching {
            Versions.list(doc.ref, doc.file).reversed().map { v ->
                val (all, open) = if (v.current) 0 to 0 else Versions.commentCount(v, doc.ref.kind)
                Row(v, all, open)
            }
        }.getOrDefault(emptyList())
    }
    Column(Modifier.fillMaxSize()) {
        OutlinedButton(
            onClick = { Review.versionAsk.value = doc },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(40.dp),
        ) {
            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("New version")
        }
        val list = rows ?: return@Column
        if (list.none { !it.v.current }) {
            Text(
                "No versions yet. New version saves today's text to come back to.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            )
            return@Column
        }
        val current = list.firstOrNull { it.v.current }?.v
        val openNow = comments.count { !it.resolved }
        LazyColumn(Modifier.fillMaxSize()) {
            items(list, key = { it.v.path }) { row ->
                VersionRow(doc, row, current, openNow)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VersionRow(doc: OpenDoc, row: Row, current: DocVersion?, openNow: Int) {
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val v = row.v
    var menu by remember { mutableStateOf(false) }
    fun open(otherPane: Boolean) = scope.launch {
        runCatching { AppGraph.workspace.open(Uri.fromFile(File(v.path)), inOtherPane = otherPane) }
            .onFailure { nav.showMessage("Couldn't open version ${v.number}") }
    }
    val meta = if (v.current) {
        listOfNotNull(
            "Edited " + shortWhen(v.date),
            when (openNow) { 0 -> null; 1 -> "1 open comment"; else -> "$openNow open comments" },
        ).joinToString(" · ")
    } else {
        listOfNotNull(
            longWhen(v.date),
            when (row.comments) { 0 -> null; 1 -> "1 comment"; else -> "${row.comments} comments" },
        ).joinToString(" · ")
    }
    Box {
        Column(
            Modifier.fillMaxWidth()
                .combinedClickable(
                    enabled = true,
                    onClick = { if (!v.current) open(false) },
                    onLongClick = { if (!v.current) menu = true },
                )
                .heightIn(min = 64.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Text(
                if (v.current) "Current" else "Version ${v.number}",
                style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
            )
            Text(meta, style = SzPdfTextStyles.meta, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (current != null) DropdownMenuItem(text = { Text("Compare with current") }, onClick = {
                menu = false; nav.openScreen(COMPARE_ROUTE, v.path + "\n" + current.path)
            })
            DropdownMenuItem(text = { Text("Open in other pane") }, onClick = { menu = false; open(true) })
        }
    }
}
