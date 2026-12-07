package com.intuition.shenzhenpdf.review

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.artifex.mupdf.fitz.Document
import com.github.difflib.DiffUtils
import com.github.difflib.patch.DeltaType
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.feature.LocalNavigator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal enum class Kind { SAME, REMOVED, ADDED, CHANGED }

internal class DiffLine(val kind: Kind, val oldNo: Int?, val old: String?, val newNo: Int?, val new: String?)

internal class Comparison(val oldName: String, val newName: String, val rows: List<DiffLine>, val changes: Int)

private fun textLines(path: String): List<String> {
    val f = File(path)
    if (DocKind.of(f.name) != DocKind.PDF) return f.readText().replace("\r\n", "\n").split("\n")
    val d = Document.openDocument(path)
    try {
        val out = ArrayList<String>()
        for (i in 0 until d.countPages()) {
            val p = d.loadPage(i)
            try {
                val st = p.toStructuredText()
                try { out += st.asText().replace("\r\n", "\n").trimEnd('\n').split("\n") } finally { st.destroy() }
            } finally { p.destroy() }
        }
        return out
    } finally { d.destroy() }
}

private fun versionLabel(path: String): String {
    val stem = MdCommentsFormat.stem(File(path).name)
    return Regex(" v([0-9]+)$").find(stem)?.let { "Version ${it.groupValues[1]}" } ?: "Current"
}

internal fun compare(oldPath: String, newPath: String): Comparison {
    val a = textLines(oldPath)
    val b = textLines(newPath)
    val patch = DiffUtils.diff(a, b)
    val rows = ArrayList<DiffLine>()
    var i = 0; var j = 0
    fun same(untilOld: Int) {
        while (i < untilOld) { rows += DiffLine(Kind.SAME, i + 1, a[i], j + 1, b[j]); i++; j++ }
    }
    for (delta in patch.deltas) {
        same(delta.source.position)
        val olds = delta.source.lines; val news = delta.target.lines
        when (delta.type) {
            DeltaType.DELETE -> olds.forEach { rows += DiffLine(Kind.REMOVED, i + 1, it, null, null); i++ }
            DeltaType.INSERT -> news.forEach { rows += DiffLine(Kind.ADDED, null, null, j + 1, it); j++ }
            else -> {
                val n = maxOf(olds.size, news.size)
                for (k in 0 until n) {
                    val o = olds.getOrNull(k); val nw = news.getOrNull(k)
                    val kind = when { o != null && nw != null -> Kind.CHANGED; o != null -> Kind.REMOVED; else -> Kind.ADDED }
                    rows += DiffLine(kind, o?.let { i + 1 }, o, nw?.let { j + 1 }, nw)
                    if (o != null) i++
                    if (nw != null) j++
                }
            }
        }
    }
    same(a.size)
    return Comparison(versionLabel(oldPath), versionLabel(newPath), rows, patch.deltas.size)
}

private val removedBg = Color(0x33E5484D)
private val addedBg = Color(0x3346A758)

@Composable
internal fun CompareScreen(arg: String) {
    val nav = LocalNavigator.current
    val paths = arg.split("\n")
    var result by remember(arg) { mutableStateOf<Comparison?>(null) }
    var error by remember(arg) { mutableStateOf<String?>(null) }
    LaunchedEffect(arg) {
        try {
            result = withContext(Dispatchers.IO) { compare(paths[0], paths.getOrElse(1) { paths[0] }) }
        } catch (t: Throwable) {
            error = "These versions could not be read."
        }
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
                IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                val r = result
                Column {
                    Text(
                        if (r != null) "${r.oldName} → ${r.newName}" else "Compare",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (r != null) Text(
                        when (r.changes) { 0 -> "No differences"; 1 -> "1 change"; else -> "${r.changes} changes" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val r = result
            when {
                error != null -> Text(error!!, Modifier.padding(16.dp))
                r == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                    if (maxWidth > maxHeight) SideBySide(r) else Stacked(r)
                }
            }
        }
    }
}

@Composable
private fun LineNo(n: Int?) {
    Text(
        n?.toString() ?: "", modifier = Modifier.width(36.dp).padding(end = 6.dp), textAlign = TextAlign.End,
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontFamily = FontFamily.Monospace,
    )
}

@Composable
private fun CodeText(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
}

@Composable
private fun SideBySide(r: Comparison) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
            Text(r.oldName, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Text(r.newName, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(r.rows) { line ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                    val oldBg = if (line.kind == Kind.REMOVED || line.kind == Kind.CHANGED) removedBg else Color.Transparent
                    val newBg = if (line.kind == Kind.ADDED || line.kind == Kind.CHANGED) addedBg else Color.Transparent
                    Row(Modifier.weight(1f).background(if (line.old != null) oldBg else Color.Transparent)) {
                        LineNo(line.oldNo); CodeText(line.old ?: "", Modifier.weight(1f))
                    }
                    VerticalDivider()
                    Row(Modifier.weight(1f).background(if (line.new != null) newBg else Color.Transparent)) {
                        LineNo(line.newNo); CodeText(line.new ?: "", Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun Stacked(r: Comparison) {
    LazyColumn(Modifier.fillMaxSize()) {
        items(r.rows) { line ->
            Column(Modifier.fillMaxWidth()) {
                if (line.kind == Kind.SAME) {
                    Row { LineNo(line.newNo); CodeText(line.new ?: "", Modifier.weight(1f)) }
                } else {
                    if (line.old != null) Row(Modifier.fillMaxWidth().background(removedBg)) {
                        LineNo(line.oldNo); CodeText("− " + line.old, Modifier.weight(1f))
                    }
                    if (line.new != null) Row(Modifier.fillMaxWidth().background(addedBg)) {
                        LineNo(line.newNo); CodeText("+ " + line.new, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
