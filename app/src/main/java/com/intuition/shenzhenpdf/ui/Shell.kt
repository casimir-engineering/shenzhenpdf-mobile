package com.intuition.shenzhenpdf.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.feature.LocalNavigator
import com.intuition.shenzhenpdf.core.ui.LocalEink
import com.intuition.shenzhenpdf.core.ui.LocalPageChrome
import com.intuition.shenzhenpdf.core.ui.LocalSzPdf
import com.intuition.shenzhenpdf.core.ui.PageChrome
import com.intuition.shenzhenpdf.core.viewer.PasswordCapable
import com.intuition.shenzhenpdf.core.viewer.ViewerState
import com.intuition.shenzhenpdf.docs.PaneLayout
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The whole window (DESIGN.md § 8): phone reading chrome or tablet left pane + top bar; pages and overlays above. */
@Composable
fun Shell(state: ShellState) {
    val ws = state.ws
    val tabs by ws.tabs.collectAsState()
    val layout by ws.layout.collectAsState()
    val active by ws.active.collectAsState()
    CompositionLocalProvider(LocalNavigator provides state) {
        Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val wide = maxWidth >= 600.dp
                state.wide = wide
                val landscape = maxWidth > maxHeight
                if (wide) TabletShell(state, tabs, layout, active, landscape, maxWidth)
                else PhoneShell(state, tabs, layout, active, landscape)

                state.pages.lastOrNull()?.let { PageHost(state, it) }
                val firstDone by AppGraph.settings.flow(com.intuition.shenzhenpdf.AppSettings.firstRunDone).collectAsState(true)
                if (!firstDone && active == null && state.pages.isEmpty() &&
                    !(AppGraph.docFiles as com.intuition.shenzhenpdf.docs.AppDocFiles).hasAllFilesAccess()
                ) FirstRunScreen(state)
                active?.let { d -> UnsavedWatcher(state, d) }
                if (!wide) PanelSheet(state, active)
                remember { AppGraph.features.overlays() }.forEach { o -> key(o.id) { o.content() } }
                ProgressCapsuleHost(Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing))
                val bottomBarRoom = if (!wide && active != null && state.chrome.shown && state.pages.isEmpty()) 64.dp else 0.dp
                ShellSnackbarHost(
                    state,
                    Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).imePadding()
                        .padding(bottom = bottomBarRoom).widthIn(max = 640.dp),
                )
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ phone

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PhoneShell(state: ShellState, tabs: List<OpenDoc>, layout: PaneLayout, active: OpenDoc?, landscape: Boolean) {
    val doc = active
    if (doc == null) {
        state.chrome.locked = true
        SystemBars(state, visible = true)
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
            HomeTopBar(state)
            if (tabs.isNotEmpty()) TabStrip(state, tabs, layout)
            HomeScreen(state)
        }
        return
    }
    val offer = docOffer(state, doc)
    val modeId by doc.mode.collectAsState()
    val mode = offer.modes.firstOrNull { it.id == modeId }
    val chrome = state.chrome
    chrome.eink = LocalEink.current
    LaunchedEffect(doc.id) { chrome.reset() }
    chrome.locked = mode != null || state.searchOpen || state.sheetPanel != null || layout.split
    SystemBars(state, visible = chrome.shown)

    val density = LocalDensity.current
    val statusH = with(density) { WindowInsets.statusBarsIgnoringVisibility.getTop(this).toDp() }
    val navH = with(density) { WindowInsets.navigationBarsIgnoringVisibility.getBottom(this).toDp() }
    val stripH = if (tabs.size >= 2) 36.dp else 0.dp
    // In landscape the bottom bar's buttons sit in the top bar, so the page gets the height.
    val bottomBar = !landscape || state.searchOpen || mode != null
    chrome.topInset = statusH + 56.dp + stripH
    chrome.bottomInset = if (bottomBar) 64.dp + navH else 0.dp

    val surface = MaterialTheme.colorScheme.surface
    val divider = if (LocalEink.current) Color.Black else MaterialTheme.colorScheme.outlineVariant
    val motion = !LocalEink.current
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))) {
        if (layout.split) {
            // Two documents: fixed bars, the panes between them.
            Column(Modifier.fillMaxSize()) {
                Column(Modifier.background(surface).windowInsetsPadding(WindowInsets.statusBars)) {
                    if (mode != null) ModeTopBar(state, doc, offer, mode) else PhoneTopBar(state, doc, offer)
                    if (tabs.size >= 2) TabStrip(state, tabs, layout)
                }
                Panes(state, layout, landscape, Modifier.weight(1f), PageChrome())
                BottomArea(state, doc, offer, mode, divider)
            }
            return@Box
        }
        Panes(state, layout, landscape, Modifier.fillMaxSize(), chrome)
        AnimatedVisibility(
            chrome.shown, Modifier.align(Alignment.TopCenter),
            enter = if (motion) slideInVertically(tween(200)) { -it } + fadeIn(tween(200)) else androidx.compose.animation.EnterTransition.None,
            exit = if (motion) slideOutVertically(tween(150)) { -it } + fadeOut(tween(150)) else androidx.compose.animation.ExitTransition.None,
        ) {
            Column(Modifier.fillMaxWidth().background(surface).windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)) {
                if (mode != null) ModeTopBar(state, doc, offer, mode)
                else PhoneTopBar(state, doc, offer, trailing = {
                    if (landscape) ReadingButtons(state, doc, offer, pill = false)
                })
                if (tabs.size >= 2) TabStrip(state, tabs, layout)
            }
        }
        if (bottomBar) AnimatedVisibility(
            chrome.shown, Modifier.align(Alignment.BottomCenter),
            enter = if (motion) slideInVertically(tween(200)) { it } + fadeIn(tween(200)) else androidx.compose.animation.EnterTransition.None,
            exit = if (motion) slideOutVertically(tween(150)) { it } + fadeOut(tween(150)) else androidx.compose.animation.ExitTransition.None,
        ) {
            BottomArea(state, doc, offer, mode, divider)
        }
    }
}

/** Phone bottom: the mode's tool bar, the search field, or the reading bar. */
@Composable
private fun BottomArea(state: ShellState, doc: OpenDoc, offer: DocOffer, mode: com.intuition.shenzhenpdf.core.feature.DocMode?, divider: Color) {
    val surface = MaterialTheme.colorScheme.surface
    Column(
        Modifier.fillMaxWidth()
            .then(if (state.searchOpen) Modifier.imePadding() else Modifier),
    ) {
        when {
            mode != null -> Column(Modifier.fillMaxWidth().background(surface).windowInsetsPadding(WindowInsets.navigationBars)) {
                HorizontalDivider(color = divider)
                Box(Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) { mode.toolbar(doc) }
            }
            state.searchOpen -> Column(Modifier.fillMaxWidth().background(surface).windowInsetsPadding(WindowInsets.navigationBars)) {
                HorizontalDivider(color = divider)
                PhoneSearchBar(state, doc)
            }
            else -> Column(Modifier.fillMaxWidth().background(surface).windowInsetsPadding(WindowInsets.navigationBars)) {
                Box(Modifier.fillMaxWidth().height(64.dp).padding(end = 4.dp), contentAlignment = Alignment.CenterStart) {
                    ReadingButtons(state, doc, offer, pill = true)
                }
            }
        }
    }
}

/** Status and navigation bars hide with the reading chrome and come back by a swipe from the edge. */
@Composable
private fun SystemBars(state: ShellState, visible: Boolean) {
    val window = (state.activity as android.app.Activity).window
    SideEffect {
        val c = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        c.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (visible) c.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        else c.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
    }
}

// ------------------------------------------------------------------------------------------------ tablet

@Composable
private fun TabletShell(state: ShellState, tabs: List<OpenDoc>, layout: PaneLayout, active: OpenDoc?, landscape: Boolean, width: Dp) {
    SystemBars(state, visible = true)
    val paneW = if (width >= 840.dp) 312.dp else 288.dp
    Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
        if (state.leftOpen) {
            LeftPane(state, active, paneW)
            VerticalDivider(color = if (LocalEink.current) Color.Black else MaterialTheme.colorScheme.outlineVariant)
        }
        Column(Modifier.weight(1f).fillMaxHeight().background(MaterialTheme.colorScheme.surface)) {
            val doc = active
            if (doc == null) {
                HomeTopBar(state)
                if (tabs.isNotEmpty()) TabStrip(state, tabs, layout)
                HomeScreen(state)
            } else {
                val offer = docOffer(state, doc)
                val modeId by doc.mode.collectAsState()
                val mode = offer.modes.firstOrNull { it.id == modeId }
                TabletTopBar(state, doc, offer)
                if (mode != null) ModeStrip(state, doc, offer, mode)
                if (tabs.isNotEmpty()) TabStrip(state, tabs, layout)
                Panes(state, layout, landscape, Modifier.weight(1f), PageChrome())
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ panes

/** One pane, or two split by the window's shape, with a draggable divider (DESIGN.md § 8). */
@Composable
private fun Panes(state: ShellState, layout: PaneLayout, landscape: Boolean, modifier: Modifier, chrome: PageChrome) {
    val ws = state.ws
    if (!layout.split) {
        Box(modifier.fillMaxWidth()) {
            CompositionLocalProvider(LocalPageChrome provides chrome) {
                PaneContent(state, ws.tab(layout.first), focused = true, split = false, index = 0)
            }
        }
        return
    }
    val fraction by ws.splitFraction.collectAsState()
    val density = LocalDensity.current
    val eink = LocalEink.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val total = with(density) { if (landscape) maxWidth.toPx() else maxHeight.toPx() }
        val minFrac = with(density) { (if (landscape) 280.dp else 200.dp).toPx() } / total
        val drag = rememberDraggableState { d ->
            ws.splitFraction.value = (ws.splitFraction.value + d / total).coerceIn(minFrac.coerceAtMost(0.45f), 1f - minFrac.coerceAtMost(0.45f))
        }
        val line = if (eink) Color.Black else MaterialTheme.colorScheme.outlineVariant
        val handle = MaterialTheme.colorScheme.outline
        val divider = @Composable {
            Box(
                Modifier.then(if (landscape) Modifier.width(24.dp).fillMaxHeight() else Modifier.height(24.dp).fillMaxWidth())
                    .draggable(
                        drag, if (landscape) Orientation.Horizontal else Orientation.Vertical,
                        onDragStopped = {
                            // Snaps to the middle when close to it.
                            if (kotlin.math.abs(ws.splitFraction.value - 0.5f) < 0.05f) ws.splitFraction.value = 0.5f
                        },
                    )
                    .pointerInput(Unit) { detectTapGestures(onDoubleTap = { ws.splitFraction.value = 0.5f }) }
                    .background(LocalSzPdf.current.desk)
                    .drawBehind {
                        val w = 1.dp.toPx()
                        if (landscape) drawLine(line, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), w)
                        else drawLine(line, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), w)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.then(if (landscape) Modifier.size(4.dp, 32.dp) else Modifier.size(32.dp, 4.dp))
                        .background(handle, RoundedCornerShape(2.dp)),
                )
            }
        }
        CompositionLocalProvider(LocalPageChrome provides chrome) {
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
}

@Composable
private fun PaneContent(state: ShellState, doc: OpenDoc?, focused: Boolean, split: Boolean, index: Int) {
    val ws = state.ws
    val marker = LocalSzPdf.current.activePane
    val eink = LocalEink.current
    Box(
        Modifier.fillMaxSize()
            // A touch anywhere in a pane focuses it; the viewer still gets the touch.
            .pointerInput(index) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    ws.focusPane(index)
                }
            },
    ) {
        if (doc == null) return@Box
        key(doc.id) {
            val viewer = remember(doc.id) { ws.viewer(doc) }
            if (viewer == null) {
                Message("ShenzhenPDF can't open this file.", null)
            } else {
                val vs by viewer.state.collectAsState()
                viewer.Content(Modifier.fillMaxSize())
                when (val s = vs) {
                    ViewerState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    is ViewerState.Failed ->
                        if (s.needsPassword && viewer is PasswordCapable) PasswordPrompt(viewer)
                        else Message("ShenzhenPDF can't open this file.", s.message.takeIf { it.isNotBlank() })
                    ViewerState.Ready -> {}
                }
            }
        }
        // The active pane of two: a line across its top edge.
        if (split && focused) Spacer(
            Modifier.fillMaxWidth().height(if (eink) 3.dp else 2.dp).background(marker).align(Alignment.TopCenter),
        )
    }
}

@Composable
private fun Message(text: String, reason: String?) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            if (reason != null && reason != text) Text(
                reason, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** DESIGN.md § 9 "Password". */
@Composable
private fun PasswordPrompt(viewer: PasswordCapable) {
    var pw by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val submit = { scope.launch { wrong = !viewer.unlock(pw) }; Unit }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(32.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 360.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.Lock, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("This document is locked", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 16.dp))
            OutlinedTextField(
                pw, { pw = it; wrong = false },
                placeholder = { Text("Password") }, singleLine = true, isError = wrong,
                supportingText = if (wrong) ({ Text("That password didn't work") }) else null,
                visualTransformation = PasswordVisualTransformation(),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { submit() }),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                modifier = Modifier.padding(top = 16.dp).fillMaxWidth(),
            )
            Button(onClick = submit, enabled = pw.isNotEmpty(), modifier = Modifier.padding(top = 8.dp)) { Text("Open") }
        }
    }
}

/** When changes can't be written to the original (a read-only share), offers to save a copy, once per tab. */
@Composable
private fun UnsavedWatcher(state: ShellState, doc: OpenDoc) {
    LaunchedEffect(doc.id) {
        doc.dirty.first { dirty ->
            if (!dirty) return@first false
            kotlinx.coroutines.delay(1500)
            doc.dirty.value && !AppGraph.docFiles.canWrite(doc.ref)
        }
        state.showMessage("Changes can't be saved to this file", "Save a copy") { state.saveCopy(doc) }
    }
}

/** The shell's messages ("Resolved" + Undo…). Also drawn inside the panel sheet, which would otherwise cover them. */
@Composable
fun ShellSnackbarHost(state: ShellState, modifier: Modifier) {
    SnackbarHost(state.snackbar, modifier) { data ->
        Snackbar(
            data, shape = MaterialTheme.shapes.medium,
            containerColor = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            actionColor = MaterialTheme.colorScheme.inversePrimary,
        )
    }
}

/**
 * What a feature has on its way (Send to a friend: "Sending to Mei · 42 %"), as a capsule above the phone's bottom
 * bar and the home's search band (DESIGN.md § 19).
 */
@Composable
private fun ProgressCapsuleHost(modifier: Modifier) {
    val current by com.intuition.shenzhenpdf.core.feature.ProgressCapsules.current.collectAsState()
    var last by remember { mutableStateOf(current) }
    if (current != null) last = current
    androidx.compose.animation.AnimatedVisibility(
        current != null, modifier.padding(bottom = 88.dp),
        enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it / 2 },
        exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { it / 2 },
    ) {
        val c = last ?: return@AnimatedVisibility
        val shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)
        Surface(
            shape = shape, color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface, shadowElevation = 6.dp,
            modifier = Modifier.widthIn(min = 220.dp, max = 360.dp).clip(shape)
                .then(if (c.onClick != null) Modifier.clickable { c.onClick?.invoke() } else Modifier),
        ) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text(c.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                val bar = androidx.compose.foundation.shape.RoundedCornerShape(2.dp)
                Box(Modifier.fillMaxWidth().height(4.dp).clip(bar).background(MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.2f))) {
                    val f = c.fraction
                    if (f != null) {
                        if (c.segments.isEmpty()) {
                            Box(Modifier.fillMaxWidth(f.coerceIn(0f, 1f)).fillMaxHeight().background(MaterialTheme.colorScheme.inversePrimary))
                        } else Row(Modifier.fillMaxSize()) {
                            for ((color, part) in c.segments) if (part > 0f) Box(Modifier.weight(part).fillMaxHeight().background(color))
                            val rest = 1f - c.segments.sumOf { it.second.toDouble() }.toFloat()
                            if (rest > 0.001f) Spacer(Modifier.weight(rest))
                        }
                    }
                }
            }
        }
    }
}
