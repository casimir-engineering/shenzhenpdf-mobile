package com.intuition.shenzhenpdf.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.ui.LocalEink
import com.intuition.shenzhenpdf.core.ui.SzPdfTextStyles
import com.intuition.shenzhenpdf.core.viewer.DocViewer
import com.intuition.shenzhenpdf.core.viewer.SearchProgress
import com.intuition.shenzhenpdf.core.viewer.SearchResult
import kotlinx.coroutines.delay

/** One document's search: the query lives in [ShellState], results and the current match here. */
class DocSearch(val viewer: DocViewer) {
    var progress by mutableStateOf<SearchProgress?>(null)
    var current by mutableIntStateOf(-1)
    val results: List<SearchResult> get() = progress?.results.orEmpty()

    fun go(i: Int) {
        val r = results
        if (r.isEmpty()) return
        current = ((i % r.size) + r.size) % r.size
        viewer.showSearchResult(current)
    }

    /** "3 / 41", "12 / 40+" while still looking, "" before anything. */
    fun count(query: String): String {
        val p = progress ?: return ""
        if (query.isBlank()) return ""
        return when {
            results.isEmpty() && p.done -> "0"
            results.isEmpty() -> ""
            else -> "${current + 1} / ${results.size}${if (p.done) "" else "+"}"
        }
    }
}

@Composable
private fun rememberDocSearch(state: ShellState, doc: OpenDoc): DocSearch? {
    val viewer = remember(doc.id) { state.ws.viewer(doc) } ?: return null
    val s = remember(doc.id) { DocSearch(viewer) }
    val query = state.searchQuery
    LaunchedEffect(doc.id, query) {
        s.progress = null
        s.current = -1
        if (query.isBlank()) { viewer.clearSearch(); return@LaunchedEffect }
        delay(120)
        viewer.search(query).collect { p ->
            s.progress = p
            if (s.current < 0 && p.results.isNotEmpty()) { s.current = 0; viewer.showSearchResult(0) }
        }
    }
    return s
}

/**
 * Phone: the bottom pill turned into a search field riding on the keyboard, with the count and previous/next, and
 * the matches in a panel above it (DESIGN.md § 12).
 */
@Composable
fun PhoneSearchBar(state: ShellState, doc: OpenDoc) {
    val s = rememberDocSearch(state, doc) ?: return
    var showList by remember(doc.id) { mutableStateOf(true) }
    var tall by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val query = state.searchQuery
    val screenH = LocalConfiguration.current.screenHeightDp
    Column(Modifier.fillMaxWidth()) {
        if (showList && query.isNotBlank() && s.progress != null) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = (screenH * if (tall) 0.85f else 0.5f).dp)
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    .pointerInput(Unit) {
                        detectVerticalDragGestures { change, d ->
                            change.consume()
                            if (d > 12f) { if (tall) tall = false else showList = false }
                            if (d < -12f) tall = true
                        }
                    },
            ) {
                Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(32.dp, 4.dp).background(MaterialTheme.colorScheme.outline, CircleShape))
                }
                Results(s, query) { i -> s.go(i); showList = false; focusManager.clearFocus() }
            }
        }
        SearchField(
            state, s, onBack = { state.closeSearch() }, back = true,
            onType = { showList = true },
            onReturn = { showList = false; focusManager.clearFocus() },
            modifier = Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp),
        )
    }
}

/** Tablet: the left pane's Search tab. */
@Composable
fun SearchPanel(state: ShellState, doc: OpenDoc) {
    val s = rememberDocSearch(state, doc) ?: return
    LaunchedEffect(Unit) { state.searchOpen = true }
    Column(Modifier.fillMaxSize()) {
        SearchField(
            state, s, onBack = { state.closeSearch() }, back = false, onType = {}, onReturn = {},
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(56.dp),
        )
        Results(s, state.searchQuery) { s.go(it) }
    }
}

@Composable
private fun SearchField(
    state: ShellState,
    s: DocSearch,
    onBack: () -> Unit,
    back: Boolean,
    onType: () -> Unit,
    onReturn: () -> Unit,
    modifier: Modifier,
) {
    val focus = remember { FocusRequester() }
    val eink = LocalEink.current
    val query = state.searchQuery
    LaunchedEffect(state.searchFocusTick) { delay(30); runCatching { focus.requestFocus() } }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (back) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Close search") }
        Box(
            Modifier.weight(1f).height(48.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
                .then(if (eink) Modifier.border(1.5.dp, Color.Black, CircleShape) else Modifier),
        ) {
            Row(Modifier.fillMaxSize().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!back) Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
                BasicTextField(
                    value = query,
                    onValueChange = { state.searchQuery = it; onType() },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onReturn() }),
                    modifier = Modifier.weight(1f).focusRequester(focus)
                        .onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (e.key) {
                                Key.Enter, Key.NumPadEnter -> { s.go(if (e.isShiftPressed) s.current - 1 else s.current + 1); onReturn(); true }
                                Key.F3 -> { s.go(if (e.isShiftPressed) s.current - 1 else s.current + 1); true }
                                Key.Escape -> { onBack(); true }
                                else -> false
                            }
                        },
                    decorationBox = { inner ->
                        if (query.isEmpty()) Text("Search in document", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        inner()
                    },
                )
                val count = s.count(query)
                if (count.isNotEmpty()) Text(count, style = SzPdfTextStyles.meta, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 6.dp))
                if (query.isNotEmpty() && !back) IconButton(onClick = { state.searchQuery = "" }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Close, "Clear", Modifier.size(18.dp))
                }
            }
            val looking = query.isNotBlank() && s.progress?.done == false
            if (looking && !eink) LinearProgressIndicator(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 20.dp).height(2.dp),
                trackColor = Color.Transparent,
            )
        }
        IconButton(onClick = { s.go(s.current - 1) }, enabled = s.results.isNotEmpty()) { Icon(Icons.Rounded.KeyboardArrowUp, "Previous match") }
        IconButton(onClick = { s.go(s.current + 1) }, enabled = s.results.isNotEmpty()) { Icon(Icons.Rounded.KeyboardArrowDown, "Next match") }
    }
}

@Composable
private fun Results(s: DocSearch, query: String, onPick: (Int) -> Unit) {
    val results = s.results
    val p = s.progress ?: return
    if (query.isBlank()) return
    if (results.isEmpty()) {
        if (p.done) Text(
            "No matches for “${query.trim()}”",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
        return
    }
    val listState = rememberLazyListState()
    val eink = LocalEink.current
    LazyColumn(Modifier.fillMaxWidth(), state = listState) {
        var lastGroup: String? = null
        results.forEachIndexed { i, r ->
            val group = r.heading ?: r.page?.let { "Page ${it + 1}" } ?: ""
            if (group != lastGroup && group.isNotEmpty()) {
                lastGroup = group
                item(key = "g$i") {
                    Text(
                        group, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().height(36.dp).padding(start = 16.dp, end = 16.dp, top = 14.dp),
                    )
                }
            }
            item(key = "r$i") {
                val cur = i == s.current
                val fg = if (cur && eink) Color.White else MaterialTheme.colorScheme.onSurface
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .background(if (!cur) Color.Transparent else if (eink) Color.Black else MaterialTheme.colorScheme.primaryContainer)
                        .clickable { onPick(i) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(highlighted(r), style = MaterialTheme.typography.bodyMedium, color = fg, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    r.page?.let { pg ->
                        Text("${pg + 1}", style = SzPdfTextStyles.meta, color = if (cur && eink) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        }
    }
}

private fun highlighted(r: SearchResult): AnnotatedString {
    val s = r.context
    val a = r.matchStart.coerceIn(0, s.length)
    val b = r.matchEnd.coerceIn(a, s.length)
    return buildAnnotatedString {
        append(s.substring(0, a))
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(s.substring(a, b)) }
        append(s.substring(b))
    }
}
