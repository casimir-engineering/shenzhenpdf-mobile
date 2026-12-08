package com.intuition.shenzhenpdf.ui

import android.app.Activity
import android.net.Uri
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.feature.ActionContext
import com.intuition.shenzhenpdf.core.feature.Navigator
import com.intuition.shenzhenpdf.core.viewer.DocTarget
import com.intuition.shenzhenpdf.docs.AppWorkspace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Full-screen pages drawn over the shell. */
sealed interface Page {
    data class Settings(val pageId: String? = null) : Page
    data class Screen(val route: String, val arg: String) : Page
}

/** Panel ids the shell itself owns. */
const val PANEL_DOCUMENTS = "documents"

/**
 * The shell's UI state (one per activity): pages over the shell, the panel sheet / left pane, the search bar.
 * Also the [Navigator] features use.
 */
class ShellState(
    val activity: Activity,
    val scope: CoroutineScope,
    val snackbar: SnackbarHostState,
    val openPicker: () -> Unit,
    /** Asks where to save a copy of the document, then writes it there. */
    val saveCopy: (OpenDoc) -> Unit,
) : Navigator {
    val ws: AppWorkspace get() = AppGraph.workspace as AppWorkspace

    val pages = mutableStateListOf<Page>()

    /** Phone: the panel sheet shows this panel id; null = closed. */
    var sheetPanel by mutableStateOf<String?>(null)

    /** Tablet: the left pane's panel and whether the pane is open. */
    var leftPanel by mutableStateOf(PANEL_DOCUMENTS)
    var leftOpen by mutableStateOf(true)

    /** Whether the window is wide (≥ 600 dp): left pane instead of the sheet. Set by the shell each frame. */
    var wide by mutableStateOf(false)

    /** The search bar of the active document, open or not. */
    var searchOpen by mutableStateOf(false)
    var searchQuery by mutableStateOf("")
    /** Bumped to move focus to the search field (Ctrl+F while it is already open). */
    var searchFocusTick by mutableStateOf(0)

    fun openSearch() {
        if (ws.active.value == null) return
        if (wide) { leftPanel = PANEL_SEARCH; leftOpen = true }
        searchOpen = true
        searchFocusTick++
    }

    override fun searchFor(text: String) {
        searchQuery = text.trim().replace(Regex("\\s+"), " ").take(200)
        sheetPanel = null
        openSearch()
    }

    /** The reading chrome on phones (bars that hide while reading). */
    val chrome = ShellChrome(activity.resources.displayMetrics.density)

    private var lastSheet: String? = null
    fun rememberSheetPanel(id: String) { lastSheet = id }
    /** The panel the Panels button opens: the last one used, else the first. */
    fun lastSheetPanel(panels: List<com.intuition.shenzhenpdf.core.feature.SidePanel>): String =
        panels.firstOrNull { it.id == lastSheet }?.id ?: panels.first().id

    /** Shares the document's file through the Android share sheet. */
    fun share(doc: OpenDoc) {
        runCatching {
            val f = doc.ref.path?.let { java.io.File(it) }?.takeIf { it.canRead() } ?: doc.file
            val uri = androidx.core.content.FileProvider.getUriForFile(activity, activity.packageName + ".files", f)
            val send = android.content.Intent(android.content.Intent.ACTION_SEND)
                .setType(doc.ref.mime ?: if (doc.ref.kind == com.intuition.shenzhenpdf.core.doc.DocKind.PDF) "application/pdf" else "text/plain")
                .putExtra(android.content.Intent.EXTRA_STREAM, uri)
                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            activity.startActivity(android.content.Intent.createChooser(send, doc.ref.name))
        }.onFailure { showMessage("This document can't be shared from here.") }
    }

    fun closeSearch() {
        searchOpen = false
        ws.active.value?.let { ws.viewer(it)?.clearSearch() }
    }

    fun actionContext() = ActionContext(activity, this) { block -> scope.launch { block() } }

    fun open(uri: Uri, target: DocTarget? = null, inOtherPane: Boolean = false) {
        scope.launch {
            try {
                AppGraph.workspace.open(uri, target, inOtherPane = inOtherPane)
                pages.clear()
            } catch (t: Throwable) {
                showMessage("This document couldn't be opened.")
            }
        }
    }

    fun openRecent(r: com.intuition.shenzhenpdf.core.doc.RecentDoc, inOtherPane: Boolean = false) {
        val uri = r.ref.path?.let { java.io.File(it) }?.takeIf { it.canRead() }?.let { Uri.fromFile(it) } ?: r.ref.uri
        open(uri, r.resume?.let { DocTarget.Resume(it) }, inOtherPane)
    }

    /** The action that sends a document to a person (Send to a friend), when a feature offers one. */
    val sendAction: com.intuition.shenzhenpdf.core.feature.DocAction?
        get() = AppGraph.features.docActions().firstOrNull { it.accent }

    /** Send to a friend for a recent document that isn't open: it goes as it is on disk, without opening a tab. */
    fun sendRecent(r: com.intuition.shenzhenpdf.core.doc.RecentDoc) {
        val action = sendAction ?: return
        scope.launch {
            val file = runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AppGraph.docFiles.localFile(r.ref) }
            }.getOrNull()
            if (file == null || !file.isFile) {
                showMessage("${r.ref.name} isn't there anymore.")
                return@launch
            }
            action.run(actionContext(), OpenDoc("send-" + r.ref.key.hashCode(), r.ref, file))
        }
    }

    fun closeTab(doc: OpenDoc) {
        if (ws.active.value?.id == doc.id) closeSearch()
        ws.close(doc)
    }

    // ---- Navigator ----

    override fun openScreen(route: String, arg: String) { sheetPanel = null; pages += Page.Screen(route, arg) }

    override fun openSettings(pageId: String?) { sheetPanel = null; pages += Page.Settings(pageId) }

    override fun openPanel(panelId: String) {
        pages.clear()
        if (wide) { leftPanel = panelId; leftOpen = true } else sheetPanel = panelId
    }

    override fun home() {
        pages.clear()
        sheetPanel = null
        ws.showHome()
    }

    override fun back() {
        when {
            pages.isNotEmpty() -> pages.removeAt(pages.lastIndex)
            sheetPanel != null -> sheetPanel = null
            searchOpen -> closeSearch()
            ws.active.value?.mode?.value != null -> exitMode(ws.active.value!!)
            ws.active.value != null -> ws.showHome()
            else -> activity.moveTaskToBack(true)
        }
    }

    fun exitMode(doc: OpenDoc) {
        val id = doc.mode.value ?: return
        doc.mode.value = null
        AppGraph.features.docModes().firstOrNull { it.id == id }?.let { m -> scope.launch { runCatching { m.onExit(doc) } } }
    }

    fun toggleMode(doc: OpenDoc, modeId: String) {
        if (doc.mode.value == modeId) exitMode(doc)
        else {
            exitMode(doc)
            doc.mode.value = modeId
        }
    }

    override fun showMessage(text: String, actionLabel: String?, action: (() -> Unit)?) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (actionLabel == null) { snackbar.showSnackbar(text, duration = SnackbarDuration.Short); return@launch }
            // 8 s when there is something to do (Undo, Back to page 12).
            val timer = launch {
                kotlinx.coroutines.delay(8000)
                snackbar.currentSnackbarData?.takeIf { it.visuals.message == text }?.dismiss()
            }
            val r = snackbar.showSnackbar(text, actionLabel, duration = SnackbarDuration.Indefinite)
            timer.cancel()
            if (r == SnackbarResult.ActionPerformed) action?.invoke()
        }
    }
}

/**
 * Phone reading chrome: hides as the person reads forward, comes back on scrolling back, at either end of the
 * document, or with a tap on the page (DESIGN.md § 9). While [locked] (a mode, search, a sheet) it stays.
 */
class ShellChrome(private val density: Float) : com.intuition.shenzhenpdf.core.ui.PageChrome() {
    var locked = false
        set(v) { field = v; if (v) shown = true }
    /** E-ink: no hiding on scroll, only the centre tap. */
    var eink = false
    private var forward = 0f
    private var back = 0f

    override fun scrolled(dyPx: Float, atStart: Boolean, atEnd: Boolean) {
        if (locked) return
        if (atStart || atEnd) { shown = true; forward = 0f; back = 0f; return }
        if (eink) return
        if (dyPx > 0) {
            back = 0f; forward += dyPx
            if (forward > 24 * density) shown = false
        } else if (dyPx < 0) {
            forward = 0f; back -= dyPx
            if (back > 64 * density) shown = true
        }
    }

    override fun tapped() {
        if (locked) return
        shown = !shown
        forward = 0f; back = 0f
    }

    fun reset() { shown = true; forward = 0f; back = 0f }
}
