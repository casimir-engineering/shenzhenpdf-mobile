package com.intuition.shenzhenpdf.review

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.artifex.mupdf.fitz.Document
import com.github.difflib.DiffUtils
import com.github.difflib.patch.DeltaType
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.feature.LocalNavigator
import com.intuition.shenzhenpdf.core.ui.LocalEink
import com.intuition.shenzhenpdf.core.ui.LocalSzPdf
import com.intuition.shenzhenpdf.core.ui.SzPdfTextStyles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal enum class Kind { SAME, REMOVED, ADDED, CHANGED }

internal class DiffLine(val kind: Kind, val oldNo: Int?, val old: String?, val newNo: Int?, val new: String?)

internal class Comparison(val oldName: String, val newName: String, val rows: List<DiffLine>, val changes: Int, val code: Boolean)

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
    return Comparison(versionLabel(oldPath), versionLabel(newPath), rows, patch.deltas.size, DocKind.of(File(newPath).name) != DocKind.PDF)
}

/** A row on the Compare screen: a line (pair), or a fold of unchanged lines. */
private sealed class Shown {
    class Line(val row: DiffLine) : Shown()
    class Fold(val id: Int, val count: Int) : Shown()
}

private const val CONTEXT = 2

/** Unchanged runs longer than 6 lines fold to one row, keeping [CONTEXT] lines next to each change. */
private fun shown(rows: List<DiffLine>, open: Set<Int>): List<Shown> {
    val out = ArrayList<Shown>()
    var i = 0
    while (i < rows.size) {
        if (rows[i].kind != Kind.SAME) { out += Shown.Line(rows[i]); i++; continue }
        var j = i
        while (j < rows.size && rows[j].kind == Kind.SAME) j++
        val run = j - i
        val keepBefore = if (i == 0) 0 else CONTEXT
        val keepAfter = if (j == rows.size) 0 else CONTEXT
        val folded = run - keepBefore - keepAfter
        if (run > 6 && folded > 0 && i !in open) {
            for (k in i until i + keepBefore) out += Shown.Line(rows[k])
            out += Shown.Fold(i, folded)
            for (k in j - keepAfter until j) out += Shown.Line(rows[k])
        } else for (k in i until j) out += Shown.Line(rows[k])
        i = j
    }
    return out
}

private val TOKEN = Regex("""\s+|[\p{L}\p{N}_]+|[^\s\p{L}\p{N}_]""")

/** The two sides of a changed line with the words that differ in weight 700 and underlined. */
private fun wordDiff(old: String, new: String): Pair<AnnotatedString, AnnotatedString> {
    val a = TOKEN.findAll(old).map { it.value }.toList()
    val b = TOKEN.findAll(new).map { it.value }.toList()
    val changedA = HashSet<Int>(); val changedB = HashSet<Int>()
    for (d in DiffUtils.diff(a, b).deltas) {
        for (k in 0 until d.source.size()) changedA += d.source.position + k
        for (k in 0 until d.target.size()) changedB += d.target.position + k
    }
    val mark = SpanStyle(fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline)
    fun build(tokens: List<String>, changed: Set<Int>) = buildAnnotatedString {
        tokens.forEachIndexed { k, t -> if (k in changed && t.isNotBlank()) withStyle(mark) { append(t) } else append(t) }
    }
    return build(a, changedA) to build(b, changedB)
}

@Composable
internal fun CompareScreen(arg: String) {
    val nav = LocalNavigator.current
    val paths = arg.split("\n")
    var result by remember(arg) { mutableStateOf<Comparison?>(null) }
    var failed by remember(arg) { mutableStateOf(false) }
    LaunchedEffect(arg) {
        try {
            result = withContext(Dispatchers.IO) { compare(paths[0], paths.getOrElse(1) { paths[0] }) }
        } catch (t: Throwable) {
            failed = true
        }
    }
    var open by remember(arg) { mutableStateOf(emptySet<Int>()) }
    val r = result
    val list = remember(r, open) { r?.let { shown(it.rows, open) } ?: emptyList() }
    // Where each change starts in the list, for "4 of 12" and the arrows.
    val starts = remember(list) {
        list.indices.filter { k ->
            val line = (list[k] as? Shown.Line)?.row ?: return@filter false
            line.kind != Kind.SAME && ((list.getOrNull(k - 1) as? Shown.Line)?.row?.kind ?: Kind.SAME) == Kind.SAME
        }
    }
    var at by remember(arg) { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    fun go(k: Int) {
        if (starts.isEmpty()) return
        at = k.coerceIn(0, starts.size - 1)
        scope.launch { listState.animateScrollToItem((starts[at] - 1).coerceAtLeast(0)) }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                Text(
                    if (r != null) "${r.oldName} → ${r.newName}" else "",
                    style = MaterialTheme.typography.titleSmall, maxLines = 1,
                    modifier = Modifier.weight(1f).padding(start = 4.dp),
                )
                if (starts.isNotEmpty()) {
                    Text("${at + 1} of ${starts.size}", style = SzPdfTextStyles.meta, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    IconButton(onClick = { go(at - 1) }, enabled = at > 0) {
                        Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous change")
                    }
                    IconButton(onClick = { go(at + 1) }, enabled = at < starts.size - 1) {
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next change")
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            when {
                failed -> Centred("Couldn't read these versions.")
                r == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                r.changes == 0 -> Centred("These two are the same.")
                else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                    val style = if (r.code) SzPdfTextStyles.mono else MaterialTheme.typography.bodyMedium
                    val wide = maxWidth >= 600.dp
                    LazyColumn(Modifier.fillMaxSize(), state = listState) {
                        itemsIndexed(list) { _, item ->
                            when (item) {
                                is Shown.Fold -> FoldRow(item.count) { open = open + item.id }
                                is Shown.Line -> if (wide) PairRow(item.row, style) else StackedRows(item.row, style)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Centred(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun FoldRow(count: Int, expand: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = 40.dp).background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClick = expand).padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(if (count == 1) "1 unchanged line" else "$count unchanged lines", style = SzPdfTextStyles.meta,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private enum class Side { OLD, NEW }

/** One side of a line: number, a −/+ mark when changed, the text. */
@Composable
private fun SideCell(no: Int?, text: AnnotatedString?, kind: Kind, side: Side, style: TextStyle, modifier: Modifier) {
    val x = LocalSzPdf.current
    val eink = LocalEink.current
    val changed = text != null && kind != Kind.SAME
    val bg = when {
        !changed -> Color.Transparent
        side == Side.OLD -> x.removed
        else -> x.added
    }
    val fg = when {
        !changed -> MaterialTheme.colorScheme.onSurface
        side == Side.OLD -> x.removedText
        else -> x.addedText
    }
    Row(modifier.background(bg).padding(vertical = 2.dp)) {
        Text(
            no?.toString() ?: "", modifier = Modifier.width(40.dp).padding(end = 4.dp), textAlign = TextAlign.End,
            style = SzPdfTextStyles.mono, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            if (changed) (if (side == Side.OLD) "−" else "+") else "", modifier = Modifier.width(16.dp),
            textAlign = TextAlign.Center, style = SzPdfTextStyles.mono, color = fg,
        )
        Text(
            text ?: AnnotatedString(""), modifier = Modifier.weight(1f).padding(end = 8.dp), style = style, color = fg,
            textDecoration = if (eink && changed && side == Side.OLD) TextDecoration.LineThrough else null,
        )
    }
}

private fun texts(line: DiffLine): Pair<AnnotatedString?, AnnotatedString?> =
    if (line.kind == Kind.CHANGED && line.old != null && line.new != null) {
        val (o, n) = wordDiff(line.old, line.new); o to n
    } else line.old?.let { AnnotatedString(it) } to line.new?.let { AnnotatedString(it) }

@Composable
private fun PairRow(line: DiffLine, style: TextStyle) {
    val (o, n) = remember(line) { texts(line) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        SideCell(line.oldNo, o, line.kind, Side.OLD, style, Modifier.weight(1f))
        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SideCell(line.newNo, n, line.kind, Side.NEW, style, Modifier.weight(1f))
    }
}

@Composable
private fun StackedRows(line: DiffLine, style: TextStyle) {
    val (o, n) = remember(line) { texts(line) }
    Column(Modifier.fillMaxWidth()) {
        if (line.kind == Kind.SAME) {
            SideCell(line.newNo, n, line.kind, Side.NEW, style, Modifier.fillMaxWidth())
        } else {
            if (o != null) SideCell(line.oldNo, o, line.kind, Side.OLD, style, Modifier.fillMaxWidth())
            if (n != null) SideCell(line.newNo, n, line.kind, Side.NEW, style, Modifier.fillMaxWidth())
        }
    }
}
