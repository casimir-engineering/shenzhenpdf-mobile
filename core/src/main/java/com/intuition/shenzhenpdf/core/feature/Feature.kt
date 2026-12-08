package com.intuition.shenzhenpdf.core.feature

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.viewer.DocSelection
import com.intuition.shenzhenpdf.core.viewer.DocViewerFactory
import kotlinx.coroutines.flow.StateFlow

/**
 * A workstream's entry point (`:pdf`, `:markdown`, `:annotate`, `:review`, `:friends`, `:agents`). `:app` never
 * names a feature in code: it finds them in the merged manifest and renders whatever they contribute.
 *
 * To register, a module declares in its own `AndroidManifest.xml`:
 * ```
 * <application>
 *   <meta-data android:name="com.intuition.shenzhenpdf.pdf.PdfFeature" android:value="shenzhenpdf.feature" />
 * </application>
 * ```
 * where the name is a Kotlin `object` (or a class with a no-argument constructor) implementing this interface.
 *
 * Start-up: every feature's [onStart] runs on the main thread in `Application.onCreate` (register, launch work in
 * [AppGraph.scope]; keep it short); [services] start after the first frame.
 */
interface Feature {
    /** Short stable id, also the prefix of the module's settings: "pdf", "markdown", "annotate"... */
    val id: String

    fun onStart(app: AppGraph) {}

    /** Viewers for kinds of document. */
    fun viewers(): List<DocViewerFactory> = emptyList()

    /** Rows on the home screen, after the shell's own (Recent, On this device). */
    fun homeSections(): List<HomeSection> = emptyList()

    /** Panels beside the document (tablet: the left pane; phone: a sheet): Outline, Pages, Comments, Versions... */
    fun sidePanels(): List<SidePanel> = emptyList()

    /** Commands on the open document (toolbar or its overflow menu): Send to a friend, New version... */
    fun docActions(): List<DocAction> = emptyList()

    /** Tool modes a document can enter (Annotate, Fill & Sign): a toggle in the toolbar and a tool bar while on. */
    fun docModes(): List<DocMode> = emptyList()

    /** Commands on selected text (the menu by the selection): Comment, Highlight... */
    fun selectionActions(): List<SelectionAction> = emptyList()

    fun settingsPages(): List<SettingsPage> = emptyList()
    fun services(): List<BackgroundService> = emptyList()

    /** Full screens other parts of the app open with [Navigator.openScreen] (route "<featureId>/<name>"). */
    fun screens(): List<FeatureScreen> = emptyList()

    /** Composables drawn above every screen, e.g. the agent approval sheet; draw nothing when idle. */
    fun overlays(): List<Overlay> = emptyList()
}

/** What `:app` gives features to move around. Implemented by the shell; obtain it from [LocalNavigator]. */
interface Navigator {
    fun openScreen(route: String, arg: String = "")
    /** Opens a [SettingsPage] by id, or the settings list if null. */
    fun openSettings(pageId: String? = null)
    /** Opens a [SidePanel] by id for the active document (tablet: in the left pane; phone: as a sheet). */
    fun openPanel(panelId: String)
    fun home()
    fun back()
    /** A short message at the bottom of the screen, with an optional action. */
    fun showMessage(text: String, actionLabel: String? = null, action: (() -> Unit)? = null)

    /** Opens search in the active document with [text] typed in (the selection menu's Search). */
    fun searchFor(text: String) {}
}

val LocalNavigator = androidx.compose.runtime.staticCompositionLocalOf<Navigator> {
    error("No Navigator: compose inside the app shell")
}

/** Standard order values, so contributions from different modules interleave predictably. */
object Order {
    const val FIRST = 100
    const val EARLY = 300
    const val MIDDLE = 500
    const val LATE = 700
    const val LAST = 900
}

/** A row on the home screen; the shell draws [title] above [content]. */
class HomeSection(val id: String, val title: String, val order: Int, val content: @Composable () -> Unit)

/**
 * A panel about the active document. [available] says whether to offer it for that document (e.g. Outline only
 * when there is one). [content] gets the active document, or null on the home screen.
 */
class SidePanel(
    val id: String,
    val title: String,
    val icon: ImageVector,
    val order: Int,
    val available: (OpenDoc?) -> Boolean = { it != null },
    /** A number shown on the panel's tab (e.g. open comments), or null. */
    val badge: (@Composable (OpenDoc) -> Int?)? = null,
    /** Also gets its own button in the phone's bottom reading bar (Comments). */
    val quickAccess: Boolean = false,
    /** Tablet left pane: shown as the pinned row at the bottom instead of in the icon row (Friends). */
    val footer: Boolean = false,
    val content: @Composable (OpenDoc?) -> Unit,
)

interface DocAction {
    val id: String
    val title: String
    val icon: ImageVector?
    val order: Int get() = Order.MIDDLE
    /** True puts it in the toolbar when there is room; otherwise it goes in the overflow menu. */
    val prominent: Boolean get() = false
    /** Goes to a person (Send to a friend): drawn in Friends' jade, and kept in the phone's top bar. */
    val accent: Boolean get() = false
    /** For on/off commands (Night mode): whether it is on now, shown as a check in menus. Null: not a toggle. */
    val checked: (@Composable (OpenDoc) -> Boolean)? get() = null
    fun isAvailable(doc: OpenDoc): Boolean = true
    /** Runs on the main thread; launch long work in [ActionContext.launch]. */
    fun run(context: ActionContext, doc: OpenDoc)
}

/** What an action gets when it runs. */
class ActionContext(
    /** The current Activity (for dialogs, intents, the share sheet). */
    val activity: Context,
    val navigator: Navigator,
    val launch: (suspend () -> Unit) -> Unit,
)

/**
 * A tool mode. The shell shows a toggle for it on documents of [kinds]; while [OpenDoc.mode] == [id] it draws
 * [toolbar] (bottom on phones, beside the document on tablets) and the mode's owner draws on the document
 * (for PDFs through `:pdf`'s page overlays). [onExit] runs when the person leaves the mode (save there).
 */
class DocMode(
    val id: String,
    val title: String,
    val icon: ImageVector,
    val kinds: Set<DocKind>,
    val order: Int = Order.MIDDLE,
    /** Whether to enter this mode by itself when the document opens (e.g. Fill & Sign on a PDF with a form). */
    val autoEnter: suspend (OpenDoc) -> Boolean = { false },
    val onExit: suspend (OpenDoc) -> Unit = {},
    /** Its name in the mode switch at the top while a mode is on ("Draw | Fill & Sign"). */
    val label: String = title,
    /** Drawn at the end of the shell's top bar while this mode is on (Undo, Redo). */
    val actions: @Composable (OpenDoc) -> Unit = {},
    val toolbar: @Composable (OpenDoc) -> Unit,
)

interface SelectionAction {
    val id: String
    val title: String
    val icon: ImageVector?
    val order: Int get() = Order.MIDDLE
    fun isAvailable(doc: OpenDoc, selection: DocSelection): Boolean = true
    fun run(context: ActionContext, doc: OpenDoc, selection: DocSelection)
}

/** A page under Settings. The shell lists [title]/[summary]; tapping shows [content] full screen with a back arrow. */
class SettingsPage(
    val id: String,
    val title: String,
    val order: Int,
    val icon: ImageVector? = null,
    val summary: String? = null,
    val content: @Composable () -> Unit,
)

class FeatureScreen(val route: String, val content: @Composable (arg: String) -> Unit)

class Overlay(val id: String, val content: @Composable () -> Unit)

/** Long-running background work (MCP server, Friends core). Started after the first frame. */
interface BackgroundService {
    val id: String
    val running: StateFlow<Boolean>
    fun start(app: AppGraph)
    fun stop()
}

/** All registered features and their contributions, sorted. Filled at start-up. */
class FeatureRegistry {
    @Volatile
    var all: List<Feature> = emptyList()
        private set

    fun register(feature: Feature) {
        if (all.none { it.id == feature.id }) all = all + feature
    }

    fun viewers() = all.flatMap { it.viewers() }
    fun homeSections() = all.flatMap { it.homeSections() }.sortedBy { it.order }
    fun sidePanels() = all.flatMap { it.sidePanels() }.sortedBy { it.order }
    fun docActions() = all.flatMap { it.docActions() }.sortedBy { it.order }
    fun docModes() = all.flatMap { it.docModes() }.sortedBy { it.order }
    fun selectionActions() = all.flatMap { it.selectionActions() }.sortedBy { it.order }
    fun settingsPages() = all.flatMap { it.settingsPages() }.sortedBy { it.order }
    fun services() = all.flatMap { it.services() }
    fun screens() = all.flatMap { it.screens() }
    fun overlays() = all.flatMap { it.overlays() }

    companion object {
        /** The meta-data value that marks a feature class name in a manifest. */
        const val MANIFEST_VALUE = "shenzhenpdf.feature"
    }
}

/**
 * Something on its way that the shell shows as a capsule above the bottom bar (Send to a friend, DESIGN.md § 19):
 * [label], and a bar when [fraction] is known, split into [segments] (fractions of the whole, each in its colour;
 * empty: one bar in Friends' jade). Tapping it runs [onClick].
 */
class ProgressCapsule(
    val label: String,
    val fraction: Float? = null,
    val segments: List<Pair<androidx.compose.ui.graphics.Color, Float>> = emptyList(),
    val onClick: (() -> Unit)? = null,
)

/** The capsule the shell shows now; null: none. Features set it, the shell draws it. */
object ProgressCapsules {
    val current = kotlinx.coroutines.flow.MutableStateFlow<ProgressCapsule?>(null)
}
