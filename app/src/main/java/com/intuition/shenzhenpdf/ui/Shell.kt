package com.intuition.shenzhenpdf.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.feature.LocalNavigator
import com.intuition.shenzhenpdf.core.viewer.PasswordCapable
import com.intuition.shenzhenpdf.core.viewer.ViewerState
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

/** The whole window: left pane (wide), tabs, toolbar, search bar, the panes; pages and overlays above. */
@Composable
fun Shell(state: ShellState) {
    val ws = state.ws
    val tabs by ws.tabs.collectAsState()
    val layout by ws.layout.collectAsState()
    val active by ws.active.collectAsState()
    androidx.compose.runtime.CompositionLocalProvider(LocalNavigator provides state) {
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val wide = maxWidth >= 600.dp
            state.wide = wide
            val landscape = maxWidth > maxHeight
            Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                if (wide) {
                    LeftPane(state, active)
                    VerticalDivider()
                }
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    if (tabs.isNotEmpty()) TabStrip(state, tabs, layout)
                    val doc = active
                    if (doc == null) {
                        HomeScreen(state)
                    } else {
                        DocToolbar(state, doc)
                        if (wide) ModeBar(doc)
                        if (state.searchOpen) SearchBar(state, doc)
                        Panes(state, layout, landscape, Modifier.weight(1f))
                        if (!wide) ModeBar(doc)
                    }
                }
            }
            state.pages.lastOrNull()?.let { PageHost(state, it) }
            val firstDone by AppGraph.settings.flow(com.intuition.shenzhenpdf.AppSettings.firstRunDone).collectAsState(true)
            if (!firstDone && active == null && state.pages.isEmpty() &&
                !(AppGraph.docFiles as com.intuition.shenzhenpdf.docs.AppDocFiles).hasAllFilesAccess()
            ) FirstRunScreen(state)
            active?.let { d -> UnsavedWatcher(state, d) }
            if (!wide) PanelSheet(state, active)
            remember { AppGraph.features.overlays() }.forEach { o -> key(o.id) { o.content() } }
            SnackbarHost(state.snackbar, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).imePadding())
        }
    }
}

/** The mode's tool bar while a mode is on: under the toolbar on wide windows, at the bottom on phones. */
@Composable
private fun ModeBar(doc: OpenDoc) {
    val modeId by doc.mode.collectAsState()
    val mode = remember(modeId) { modeId?.let { id -> AppGraph.features.docModes().firstOrNull { it.id == id } } } ?: return
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth()) { mode.toolbar(doc) }
    }
}

/** One pane, or two split by the window's shape, with a draggable divider. */
@Composable
private fun Panes(state: ShellState, layout: com.intuition.shenzhenpdf.docs.PaneLayout, landscape: Boolean, modifier: Modifier) {
    val ws = state.ws
    if (!layout.split) {
        Box(modifier.fillMaxWidth()) { PaneContent(state, ws.tab(layout.first), focused = true, split = false, index = 0) }
        return
    }
    val fraction by ws.splitFraction.collectAsState()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val total = with(density) { if (landscape) maxWidth.toPx() else maxHeight.toPx() }
        val drag = rememberDraggableState { d ->
            ws.splitFraction.value = (ws.splitFraction.value + d / total).coerceIn(0.15f, 0.85f)
        }
        val divider = @Composable {
            Box(
                Modifier.then(if (landscape) Modifier.width(12.dp).fillMaxHeight() else Modifier.height(12.dp).fillMaxWidth())
                    .draggable(drag, if (landscape) Orientation.Horizontal else Orientation.Vertical)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.then(if (landscape) Modifier.size(4.dp, 32.dp) else Modifier.size(32.dp, 4.dp))
                        .background(MaterialTheme.colorScheme.outline, RoundedCornerShape(2.dp)),
                )
            }
        }
        if (landscape) Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(fraction).fillMaxHeight()) { PaneContent(state, ws.tab(layout.first), layout.focused == 0, true, 0) }
            divider()
            Box(Modifier.weight(1f - fraction).fillMaxHeight()) { PaneContent(state, ws.tab(layout.second), layout.focused == 1, true, 1) }
        } else Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(fraction).fillMaxWidth()) { PaneContent(state, ws.tab(layout.first), layout.focused == 0, true, 0) }
            divider()
            Box(Modifier.weight(1f - fraction).fillMaxWidth()) { PaneContent(state, ws.tab(layout.second), layout.focused == 1, true, 1) }
        }
    }
}

@Composable
private fun PaneContent(state: ShellState, doc: OpenDoc?, focused: Boolean, split: Boolean, index: Int) {
    val ws = state.ws
    Box(
        Modifier.fillMaxSize()
            // A touch anywhere in a pane focuses it; the viewer still gets the touch.
            .pointerInput(index) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    ws.focusPane(index)
                }
            }
            .then(if (split && focused) Modifier.border(2.dp, MaterialTheme.colorScheme.primary) else Modifier),
    ) {
        if (doc == null) return@Box
        key(doc.id) {
            val viewer = remember(doc.id) { ws.viewer(doc) }
            if (viewer == null) {
                Message("ShenzhenPDF can't show this kind of file.")
            } else {
                val vs by viewer.state.collectAsState()
                viewer.Content(Modifier.fillMaxSize())
                when (val s = vs) {
                    ViewerState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    is ViewerState.Failed ->
                        if (s.needsPassword && viewer is PasswordCapable) PasswordPrompt(viewer)
                        else Message(s.message)
                    ViewerState.Ready -> {}
                }
            }
        }
    }
}

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PasswordPrompt(viewer: PasswordCapable) {
    var pw by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val submit = { scope.launch { wrong = !viewer.unlock(pw) }; Unit }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("This document is protected by a password.", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            OutlinedTextField(
                pw, { pw = it; wrong = false },
                label = { Text("Password") }, singleLine = true, isError = wrong,
                supportingText = if (wrong) ({ Text("That password doesn't open it.") }) else null,
                visualTransformation = PasswordVisualTransformation(),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { submit() }),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                modifier = Modifier.padding(top = 16.dp),
            )
            Button(onClick = submit, enabled = pw.isNotEmpty(), modifier = Modifier.padding(top = 8.dp)) { Text("Open") }
        }
    }
}

/** When changes can't be written to the original (a read-only share), offers to save a copy, once per tab. */
@Composable
private fun UnsavedWatcher(state: ShellState, doc: OpenDoc) {
    androidx.compose.runtime.LaunchedEffect(doc.id) {
        doc.dirty.first { dirty ->
            if (!dirty) return@first false
            kotlinx.coroutines.delay(1500)
            doc.dirty.value && !AppGraph.docFiles.canWrite(doc.ref)
        }
        state.showMessage("Your changes can't be saved to the original file.", "Save a copy") { state.saveCopy(doc) }
    }
}
