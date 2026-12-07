package com.intuition.shenzhenpdf.review

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.feature.LocalNavigator
import com.intuition.shenzhenpdf.core.feature.Navigator
import com.intuition.shenzhenpdf.core.review.DocVersion
import kotlinx.coroutines.launch
import java.io.File

internal const val COMPARE_ROUTE = "review/compare"

/** Freezes the document as the next version and tells the person which number it got. */
internal suspend fun makeVersion(doc: OpenDoc, nav: Navigator) {
    try {
        val v = Review.newVersion(doc, "open")
        nav.showMessage("Saved this text as version ${v.number}")
    } catch (t: Throwable) {
        nav.showMessage(t.message ?: "The version could not be saved.")
    }
}

@Composable
internal fun VersionsPanel(doc: OpenDoc?) {
    if (doc == null) return
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val revision by doc.revision.collectAsState()
    var versions by remember(doc) { mutableStateOf<List<Pair<DocVersion, Pair<Int, Int>>>?>(null) }
    var refresh by remember { mutableStateOf(0) }
    LaunchedEffect(doc, revision, refresh) {
        versions = runCatching {
            Versions.list(doc.ref, doc.file).reversed().map { it to Versions.commentCount(it, doc.ref.kind) }
        }.getOrDefault(emptyList())
    }
    Column(Modifier.fillMaxSize()) {
        FilledTonalButton(
            onClick = { scope.launch { makeVersion(doc, nav); refresh++ } },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        ) { Text("New version") }
        val list = versions ?: return@Column
        if (list.size <= 1) {
            Text(
                "New version keeps this text as it is now, with its comments, so you can compare it with later changes.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        val current = list.firstOrNull { it.first.current }?.first
        LazyColumn(Modifier.fillMaxSize()) {
            items(list, key = { it.first.path }) { (v, counts) ->
                Column(
                    Modifier.fillMaxWidth()
                        .clickable(enabled = !v.current) {
                            scope.launch { runCatching { AppGraph.workspace.open(Uri.fromFile(File(v.path))) } }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Version ${v.number}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        if (v.current) Text("  · current", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Text(
                        listOfNotNull(
                            ago(v.date).takeIf { it.isNotEmpty() },
                            when (counts.first) {
                                0 -> null
                                1 -> if (counts.second == 1) "1 open comment" else "1 comment, resolved"
                                else -> "${counts.first} comments, ${counts.second} open"
                            },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!v.current && current != null) {
                        TextButton(
                            onClick = { nav.openScreen(COMPARE_ROUTE, v.path + "\n" + current.path) },
                            modifier = Modifier.align(Alignment.Start),
                        ) { Text("Compare with current") }
                    }
                }
                HorizontalDivider()
            }
        }
    }
}
