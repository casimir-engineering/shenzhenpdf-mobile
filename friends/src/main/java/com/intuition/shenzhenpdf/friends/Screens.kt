package com.intuition.shenzhenpdf.friends

import android.app.Activity
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import app.shenzhen.friends.embed.SZFriends
import app.shenzhen.friends.plugin.FriendsAttachable
import app.shenzhen.friends.plugin.FriendsAttachables
import app.shenzhen.friends.plugin.FriendsOpen
import app.shenzhen.friends.plugin.FriendsPanel
import app.shenzhen.friends.plugin.FriendsPanelOptions
import app.shenzhen.friends.plugin.FriendsSettings
import app.shenzhen.friends.plugin.FriendsTheme
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.doc.RecentDoc
import com.intuition.shenzhenpdf.core.feature.LocalNavigator
import com.intuition.shenzhenpdf.core.ui.LocalEink
import com.intuition.shenzhenpdf.core.ui.LocalSzPdf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Friends in ShenzhenPDF's look (DESIGN.md § 4–§ 8, § 19): the app's Material theme as it is (its blue, greys, type,
 * corners, outlined fields, segmented buttons, pill buttons, switches), menus, dialogs and sheets on the app's dialog
 * colour, borders instead of tones on e-ink, and [background] what the panel sits on. [inPanel]: inside the document's
 * panel sheet or pane, under its tabs, where the list's title is a section title rather than a screen title.
 */
@Composable
internal fun pdfFriendsTheme(background: Color = MaterialTheme.colorScheme.surface, inPanel: Boolean = false): FriendsTheme {
    val cs = MaterialTheme.colorScheme
    val extras = LocalSzPdf.current
    val eink = LocalEink.current
    val base = FriendsTheme.fromMaterial()
    // E-ink has no tones: what is a tone elsewhere gets the outline (DESIGN.md § 4).
    val edge = if (eink) cs.outline else Color.Transparent
    val type = MaterialTheme.typography
    return base.copy(
        colors = base.colors.copy(
            surface = background, sheet = extras.dialog, dialog = extras.dialog, menu = extras.dialog,
            menuLine = if (base.dark && !eink) cs.outlineVariant else edge,
            searchLine = edge, cardLine = edge, dialogLine = edge,
            // The search field as the app's filter fields (FilterField); the footer on what the panel sits on.
            search = cs.surfaceContainerHigh, footer = background, footerLine = cs.outlineVariant,
        ),
        type = if (inPanel) base.type.copy(
            headingSize = base.type.rowTitleSize, headingWeight = type.titleMedium.fontWeight?.weight ?: 500,
        ) else base.type,
        shapes = base.shapes.copy(menu = 12.dp),
        // A screen of its own has a back arrow in its title bar; in the document's panel the title is a section title.
        layout = base.layout.copy(headingHeight = if (inPanel) 48.dp else 56.dp, backArrow = !inPanel),
    )
}

/**
 * The Friends panel: full screen (`open:<conversation id>` opens a conversation, `shared` files another app shared),
 * or [inPanel] as a side panel beside the document (no system bar padding, Back left to the app).
 */
@Composable
internal fun FriendsScreen(arg: String = "", inPanel: Boolean = false) {
    val nav = LocalNavigator.current
    val cs = MaterialTheme.colorScheme
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    // What the panel sits on: the tablet's left pane, the phone's panel sheet (the dialog colour), or a screen of its own.
    val theme = pdfFriendsTheme(
        when {
            !inPanel -> cs.surface
            wide -> cs.surfaceContainer
            else -> LocalSzPdf.current.dialog
        },
        inPanel = inPanel,
    )
    // On a phone the panel is a sheet over the document: close it so an opened document shows (the shell's 600 dp rule).
    val stepBack = !inPanel || !wide
    val options = remember(stepBack, nav) {
        FriendsPanelOptions(
            attachables = Documents,
            openFile = { path ->
                val opened = openReceived(path)
                if (opened && stepBack) withContext(Dispatchers.Main) { nav.back() }
                opened
            },
            handleBack = !inPanel,
        )
    }
    val open = when {
        arg == "shared" -> FriendsOpen.SharedFiles
        arg.startsWith("open:") -> FriendsOpen.Conversation(arg.removePrefix("open:").ifEmpty { null })
        else -> null
    }
    val padding = if (inPanel) Modifier.fillMaxSize() else Modifier.fillMaxSize().systemBarsPadding().imePadding()
    Box(Modifier.fillMaxSize().background(theme.colors.surface).then(padding)) {
        FriendsPanel(Modifier.fillMaxSize(), theme = theme, options = options, open = open, onClose = { nav.back() })
    }
}

/** Settings › Friends. */
@Composable
internal fun FriendsSettingsScreen() {
    val theme = pdfFriendsTheme()
    Box(Modifier.fillMaxSize().background(theme.colors.surface).systemBarsPadding().imePadding()) {
        FriendsSettings(Modifier.fillMaxSize(), theme = theme)
    }
}

/** What `#` offers in a conversation: open tabs (the front one first, marked Current), then recent documents. */
private object Documents : FriendsAttachables {
    override val emptyText = "No open or recent document has that name"

    override val items: Flow<List<FriendsAttachable>> = AppGraph.workspace.let { ws ->
        combine(ws.tabs, ws.active, ws.recents) { tabs, active, recents -> list(tabs, active, recents) }
    }

    private fun list(tabs: List<OpenDoc>, active: OpenDoc?, recents: List<RecentDoc>): List<FriendsAttachable> {
        val out = ArrayList<FriendsAttachable>()
        val seen = HashSet<String>()
        for (t in listOfNotNull(active) + tabs.filter { it !== active }) {
            if (!seen.add(t.ref.key)) continue
            out += FriendsAttachable(t.ref.key, t.ref.name, "Open", Friends.kindLabel(t.ref.kind), if (t === active) "Current" else null)
        }
        val now = System.currentTimeMillis()
        for (r in recents) {
            if (!seen.add(r.ref.key)) continue
            out += FriendsAttachable(r.ref.key, r.ref.name, opened(r.openedAt, now), Friends.kindLabel(r.ref.kind))
            if (out.size >= 40) break
        }
        return out
    }

    /** As the panel words it for recent files: "Opened 5 minutes ago". */
    private fun opened(at: Long, now: Long): String =
        "Opened " + android.text.format.DateUtils.getRelativeTimeSpanString(at, now, android.text.format.DateUtils.MINUTE_IN_MILLIS)
            .toString().replaceFirstChar { it.lowercase() }

    /** A private copy of an open tab or a recent document, staged for sending. */
    override suspend fun stage(key: String): File {
        val ws = AppGraph.workspace
        val tab = ws.tabs.value.firstOrNull { it.ref.key == key }
        if (tab != null) return Friends.stage(tab)
        val recent = ws.recents.value.firstOrNull { it.ref.key == key }
            ?: throw IllegalStateException("That document is no longer in your recent documents.")
        return runCatching { Friends.stage(recent.ref) }.getOrElse {
            throw IllegalStateException("${recent.ref.name} was moved or deleted after you opened it, so it can't be attached.")
        }
    }
}

/**
 * Open on a received file: a PDF, Markdown, text or image opens in a tab here (true); anything else goes to the app
 * that opens it on this phone (false, Friends' own Open).
 */
private suspend fun openReceived(path: String): Boolean {
    val name = if (path.startsWith("content://")) Uri.parse(path).lastPathSegment.orEmpty() else File(path).name
    if (DocKind.of(name) == DocKind.OTHER) return false
    // When Friends lives in another app on this phone, the file comes through it.
    val uri = withContext(Dispatchers.IO) { SZFriends.uri(path) ?: localUri(path) } ?: return false
    return runCatching { withContext(Dispatchers.Main) { AppGraph.workspace.open(uri) } }
        .onFailure { android.util.Log.w("SZPdf.Friends", "open $path", it) }.isSuccess
}

/** What the workspace opens: the received file itself when this app can read it, else its MediaStore URI. */
private fun localUri(path: String): Uri? = when {
    path.startsWith("content://") -> Uri.parse(path)
    File(path).canRead() -> Uri.fromFile(File(path))
    else -> mediaStoreUri(path)
}

/** Received files land in Downloads through MediaStore: their content URI, found by path. */
private fun mediaStoreUri(path: String): Uri? = runCatching {
    val collection = android.provider.MediaStore.Files.getContentUri("external")
    AppGraph.context.contentResolver.query(
        collection, arrayOf(android.provider.BaseColumns._ID),
        "${android.provider.MediaStore.MediaColumns.DATA}=?", arrayOf(path), null,
    )?.use { c -> if (c.moveToFirst()) android.content.ContentUris.withAppendedId(collection, c.getLong(0)) else null }
}.getOrNull()

/** The activity behind a Compose context: a bottom sheet or dialog wraps it in a ContextThemeWrapper. */
internal tailrec fun android.content.Context.activity(): Activity = when (this) {
    is Activity -> this
    is android.content.ContextWrapper -> baseContext.activity()
    else -> error("No activity behind $this")
}
