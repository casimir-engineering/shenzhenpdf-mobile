package com.intuition.shenzhenpdf.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.viewer.SearchProgress
import com.intuition.shenzhenpdf.core.viewer.SearchResult
import kotlinx.coroutines.delay

/** Search in the active document: as you type, a count, next/previous, and the matches grouped by chapter. */
@Composable
fun SearchBar(state: ShellState, doc: OpenDoc) {
    val viewer = remember(doc.id) { state.ws.viewer(doc) } ?: return
    var progress by remember(doc.id) { mutableStateOf<SearchProgress?>(null) }
    var current by remember(doc.id) { mutableIntStateOf(-1) }
    var showList by remember(doc.id) { mutableStateOf(true) }
    val focus = remember { FocusRequester() }
    val query = state.searchQuery

    LaunchedEffect(state.searchFocusTick) { delay(30); runCatching { focus.requestFocus() } }
    LaunchedEffect(doc.id, query) {
        progress = null
        current = -1
        if (query.isBlank()) { viewer.clearSearch(); return@LaunchedEffect }
        delay(120)
        viewer.search(query).collect { p ->
            progress = p
            if (current < 0 && p.results.isNotEmpty()) { current = 0; viewer.showSearchResult(0) }
        }
    }

    val results = progress?.results.orEmpty()
    fun go(i: Int) {
        if (results.isEmpty()) return
        current = ((i % results.size) + results.size) % results.size
        viewer.showSearchResult(current)
    }

    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                BasicTextField(
                    value = query,
                    onValueChange = { state.searchQuery = it; showList = true },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { go(current + 1); showList = false }),
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp).focusRequester(focus)
                        .onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (e.key) {
                                Key.Enter, Key.NumPadEnter -> { go(if (e.isShiftPressed) current - 1 else current + 1); showList = false; true }
                                Key.Escape -> { state.closeSearch(); true }
                                else -> false
                            }
                        },
                    decorationBox = { inner ->
                        if (query.isEmpty()) Text("Search in document", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        inner()
                    },
                )
                val p = progress
                if (query.isNotBlank() && p != null) {
                    Text(
                        when {
                            results.isEmpty() && p.done -> "No matches"
                            results.isEmpty() -> "…"
                            else -> "${current + 1} of ${results.size}${if (p.done) "" else "+"}"
                        },
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { go(current - 1) }, enabled = results.isNotEmpty()) { Icon(Icons.Rounded.KeyboardArrowUp, "Previous match") }
                IconButton(onClick = { go(current + 1) }, enabled = results.isNotEmpty()) { Icon(Icons.Rounded.KeyboardArrowDown, "Next match") }
                IconButton(onClick = { showList = !showList }, enabled = results.isNotEmpty()) {
                    Icon(Icons.AutoMirrored.Rounded.List, if (showList) "Hide matches" else "Show all matches")
                }
                IconButton(onClick = { state.closeSearch() }) { Icon(Icons.Rounded.Close, "Close search") }
            }
            if (showList && results.isNotEmpty()) {
                HorizontalDivider()
                ResultList(results, current) { go(it); showList = false }
            }
        }
    }
}

@Composable
private fun ResultList(results: List<SearchResult>, current: Int, onPick: (Int) -> Unit) {
    val listState = rememberLazyListState()
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp), state = listState) {
        var lastGroup: String? = null
        results.forEachIndexed { i, r ->
            val group = r.heading ?: r.page?.let { "Page ${it + 1}" } ?: ""
            if (group != lastGroup && group.isNotEmpty()) {
                lastGroup = group
                item(key = "g$i") {
                    Text(
                        group, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp),
                    )
                }
            }
            item(key = "r$i") {
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (i == current) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { onPick(i) }.padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(highlighted(r), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    val pg = r.page
                    if (r.heading != null && pg != null) {
                        Text("${pg + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun highlighted(r: SearchResult): AnnotatedString {
    val s = r.context
    val a = r.matchStart.coerceIn(0, s.length)
    val b = r.matchEnd.coerceIn(a, s.length)
    val color = MaterialTheme.colorScheme.primary
    return buildAnnotatedString {
        append(s.substring(0, a))
        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = color)) { append(s.substring(a, b)) }
        append(s.substring(b))
    }
}
