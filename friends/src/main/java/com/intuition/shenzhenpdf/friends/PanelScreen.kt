package com.intuition.shenzhenpdf.friends

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.doc.RecentDoc
import com.intuition.shenzhenpdf.core.feature.LocalNavigator
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import org.json.JSONArray
import org.json.JSONObject

/**
 * The page that shows Shenzhen 3D's Friends panel (assets/friends-panel, built by friends-core/update-friends.sh): one
 * WebView per mode, kept for the activity's life so the panel stays where the person left it.
 */
internal class PanelPage private constructor(context: Context, val mode: String) {
    @SuppressLint("SetJavaScriptEnabled")
    val web = WebView(context)
    val bridge = PanelBridge(web, "panel-$mode-${System.identityHashCode(web)}")
    private var loaded = false
    private val queue = ArrayList<String>()

    init {
        web.setBackgroundColor(Color.TRANSPARENT)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = true
        web.addJavascriptInterface(bridge, "SZFriendsAndroid")
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
            override fun onPageFinished(view: WebView, url: String) {
                loaded = true
                applyTheme()
                queue.forEach { web.evaluateJavascript(it, null) }
                queue.clear()
            }
        }
        web.loadUrl("file:///android_asset/friends-panel/index.html" + if (mode == SETTINGS) "#settings" else "")
    }

    fun js(script: String) {
        if (loaded) web.evaluateJavascript(script, null) else queue += script
    }

    /** The documents `#` offers in a conversation: open tabs (the front one first, marked Current), then recents. */
    fun attachables(json: String) = js("window.szfHost&&window.szfHost.attachables($json)")

    /** The app's theme (it may differ from the system's), and the colour of what the panel sits on. */
    private var dark = false
    private var background = "#f7f9f9"

    fun theme(dark: Boolean, background: String) {
        this.dark = dark; this.background = background
        if (loaded) applyTheme()
    }

    private fun applyTheme() {
        web.evaluateJavascript(
            "window.szfHost&&window.szfHost.theme($dark);" +
                "document.documentElement.style.setProperty('--surface','$background');" +
                "document.documentElement.style.setProperty('--bench','$background')",
            null,
        )
    }

    fun open(conversationId: String?) =
        js("window.szfHost&&window.szfHost.open(${conversationId?.let { JSONObject.quote(it) } ?: "null"})")

    /** Holds files for the friend chosen next ("Send 2 files to…"). */
    fun send(files: JSONArray) = js("window.szfHost&&window.szfHost.send($files)")

    /** Files shared from another app may be waiting: the page looks again. */
    fun lookForShares() = js("document.dispatchEvent(new Event('visibilitychange'))")

    companion object {
        const val PANEL = "panel"
        const val SETTINGS = "settings"
        private val pages = HashMap<Pair<Int, String>, PanelPage>()

        fun get(activity: Activity, mode: String): PanelPage =
            pages.getOrPut(System.identityHashCode(activity) to mode) { PanelPage(activity, mode) }

        /** The panel page of [activity] if it was made already. */
        fun existing(activity: Activity, mode: String = PANEL): PanelPage? = pages[System.identityHashCode(activity) to mode]

        fun destroy(activity: Activity) {
            val key = System.identityHashCode(activity)
            for (k in pages.keys.filter { it.first == key }) {
                pages.remove(k)?.let { FriendsHost.forget(it.bridge.label); it.web.destroy() }
            }
        }
    }
}

/**
 * [mode] PANEL or SETTINGS. [inPanel]: drawn as a side panel beside the document (no system bar padding, Back left
 * to the app); otherwise full screen.
 */
@Composable
internal fun FriendsPageView(mode: String, arg: String = "", inPanel: Boolean = false) {
    val activity = LocalContext.current.activity()
    val nav = LocalNavigator.current
    val page = PanelPage.get(activity, mode)
    val cs = androidx.compose.material3.MaterialTheme.colorScheme
    // Settings: which app on this phone holds Friends for every app (null: this one keeps it to itself).
    var homeName by remember { mutableStateOf<String?>(null) }
    if (mode == PanelPage.SETTINGS) LaunchedEffect(Unit) {
        homeName = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { app.shenzhen.friends.embed.SZFriends.homeName() }.getOrNull()
        }
    }
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    // What the panel sits on: the tablet's left pane, the phone's panel sheet, or a screen of its own.
    val bg = when {
        !inPanel -> cs.background
        wide -> cs.surfaceContainer
        else -> cs.surfaceContainerLow
    }
    val isDark = cs.surface.luminance() < 0.5f
    LaunchedEffect(page, isDark, bg) { page.theme(isDark, "#%06X".format(bg.toArgb() and 0xFFFFFF)) }
    LaunchedEffect(page, arg) {
        when {
            arg == "shared" -> page.lookForShares()
            arg.startsWith("open:") -> page.open(arg.removePrefix("open:").ifEmpty { null })
        }
    }
    LaunchedEffect(page) {
        val ws = AppGraph.workspace
        combine(ws.tabs, ws.active, ws.recents) { tabs, active, recents -> attachablesJson(tabs, active, recents) }
            .distinctUntilChanged()
            .collect { page.attachables(it) }
    }
    // On a phone the panel is a sheet over the document: close it so the opened file shows (the shell's 600 dp rule).
    val sheet = inPanel && androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 600
    DisposableEffect(page, inPanel, sheet) {
        page.web.onResume()
        page.bridge.onOpened = if (inPanel && !sheet) null else ({ nav.back() })
        onDispose { (page.web.parent as? ViewGroup)?.removeView(page.web) }
    }
    if (mode == PanelPage.PANEL && !inPanel) {
        BackHandler {
            page.web.evaluateJavascript("window.szfHost?window.szfHost.back():'close'") { result ->
                if (result?.trim('"') != "pop") nav.back()
            }
        }
    }
    val padding = if (inPanel) Modifier.fillMaxSize() else Modifier.fillMaxSize().systemBarsPadding().imePadding()
    Column(padding.background(bg)) {
        homeName?.let { name ->
            androidx.compose.material3.Text(
                "Friends for all your apps is in $name.",
                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
        AndroidView(
            factory = { (page.web.parent as? ViewGroup)?.removeView(page.web); page.web },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private fun attachablesJson(tabs: List<OpenDoc>, active: OpenDoc?, recents: List<RecentDoc>): String {
    val out = JSONArray()
    val seen = HashSet<String>()
    val ordered = listOfNotNull(active) + tabs.filter { it !== active }
    for (t in ordered) {
        if (!seen.add(t.ref.key)) continue
        out.put(JSONObject().put("key", t.ref.key).put("title", t.ref.name).put("detail", "Open")
            .put("kind_label", Friends.kindLabel(t.ref.kind)).also { if (t === active) it.put("badge", "Current") })
    }
    val now = System.currentTimeMillis()
    for (r in recents) {
        if (!seen.add(r.ref.key)) continue
        out.put(JSONObject().put("key", r.ref.key).put("title", r.ref.name).put("detail", opened(r.openedAt, now))
            .put("kind_label", Friends.kindLabel(r.ref.kind)))
        if (out.length() >= 40) break
    }
    return out.toString()
}

/** As the panel words it for recent files: "Opened 5 minutes ago". */
private fun opened(at: Long, now: Long): String =
    "Opened " + android.text.format.DateUtils.getRelativeTimeSpanString(at, now, android.text.format.DateUtils.MINUTE_IN_MILLIS)
        .toString().replaceFirstChar { it.lowercase() }


/** The activity behind a Compose context: a bottom sheet or dialog wraps it in a ContextThemeWrapper. */
internal tailrec fun android.content.Context.activity(): Activity = when (this) {
    is Activity -> this
    is android.content.ContextWrapper -> baseContext.activity()
    else -> error("No activity behind $this")
}
