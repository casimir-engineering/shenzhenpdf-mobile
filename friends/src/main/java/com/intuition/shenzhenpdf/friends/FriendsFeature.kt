package com.intuition.shenzhenpdf.friends

import android.app.Activity
import android.app.Application
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Send
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.feature.ActionContext
import com.intuition.shenzhenpdf.core.feature.BackgroundService
import com.intuition.shenzhenpdf.core.feature.DocAction
import com.intuition.shenzhenpdf.core.feature.Feature
import com.intuition.shenzhenpdf.core.feature.FeatureScreen
import com.intuition.shenzhenpdf.core.feature.LocalNavigator
import com.intuition.shenzhenpdf.core.feature.Order
import com.intuition.shenzhenpdf.core.feature.Overlay
import com.intuition.shenzhenpdf.core.feature.SettingsPage
import com.intuition.shenzhenpdf.core.feature.SidePanel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import app.shenzhen.friends.plugin.FriendsConfig
import app.shenzhen.friends.plugin.FriendsHost

/** Shenzhen Friends in ShenzhenPDF: the embedded core, its panel, Send to a friend and received documents. */
object FriendsFeature : Feature {
    override val id = "friends"

    /** The open document the Send sheet is about, or null when it is closed. */
    private val sending = MutableStateFlow<OpenDoc?>(null)

    override fun onStart(app: AppGraph) {
        FriendsHost.install(
            app.context as Application,
            // Notification taps (shenzhenpdf://friends/…) go through the app's shell to the screens below.
            FriendsConfig(appName = "ShenzhenPDF", linkScheme = "shenzhenpdf", handlesLinks = false, logTag = "SZPdf.Friends"),
        )
    }

    override fun services(): List<BackgroundService> = listOf(object : BackgroundService {
        private val _running = MutableStateFlow(false)
        override val id = "friends"
        override val running: StateFlow<Boolean> = _running
        override fun start(app: AppGraph) {
            FriendsHost.start()
            _running.value = true
        }
        override fun stop() {}
    })

    override fun sidePanels() = listOf(
        SidePanel(
            id = "friends",
            title = "Friends",
            icon = Icons.Rounded.People,
            order = Order.LATE + 100,
            available = { true },
            footer = true,
            badge = { _ ->
                val badge by FriendsHost.badge.collectAsState()
                badge?.optInt("count")?.takeIf { it > 0 }
            },
        ) { FriendsScreen(inPanel = true) },
    )

    override fun screens() = listOf(
        FeatureScreen("friends/panel") { arg -> FriendsScreen(arg) },
        // A notification's tap: shenzhenpdf://friends/conversation/<id> (the shell passes the link as the argument).
        FeatureScreen("friends/conversation") { arg ->
            val id = android.net.Uri.parse(arg).pathSegments.getOrNull(1).orEmpty()
            FriendsScreen("open:$id")
        },
    )

    override fun settingsPages() = listOf(
        SettingsPage("friends", "Friends", order = Order.LATE, icon = Icons.Rounded.People,
            summary = "Your name and ID, notifications, received files") { FriendsSettingsScreen() },
    )

    override fun docActions(): List<DocAction> = listOf(
        object : DocAction {
            override val id = "friends.send"
            override val title = "Send to a friend"
            override val icon = Icons.Rounded.Send
            override val order = Order.EARLY
            override val prominent = true
            override val accent = true
            override fun run(context: ActionContext, doc: OpenDoc) {
                sending.value = doc
            }
        },
    )

    override fun overlays() = listOf(Overlay("friends") { FriendsOverlay() })

    @Composable
    private fun FriendsOverlay() {
        val nav = LocalNavigator.current
        val activity = LocalContext.current.activity()
        val open by FriendsHost.pendingOpen.collectAsState()
        LaunchedEffect(open) {
            val o = open ?: return@LaunchedEffect
            FriendsHost.pendingOpen.value = null
            nav.openScreen("friends/panel", if (o.shared) "shared" else "open:${o.conversationId.orEmpty()}")
        }
        val doc = sending.collectAsState().value
        if (doc != null) SendSheet(doc, nav, otherApps = { shareWithApps(activity, doc) }) { sending.value = null }
    }

    /** "Other apps": Android's share sheet with a copy of the document as it is now. */
    private fun shareWithApps(context: Context, doc: OpenDoc) {
        AppGraph.scope.launch(Dispatchers.IO) {
            val file = runCatching { Friends.stage(doc) }.getOrNull() ?: return@launch
            val uri = runCatching {
                val dir = java.io.File(context.cacheDir, "szfriends-share").apply { mkdirs() }
                val copy = java.io.File(dir, file.name).also { file.copyTo(it, overwrite = true) }
                FileProvider.getUriForFile(context, context.packageName + ".szfriends.share", copy)
            }.getOrNull() ?: return@launch
            file.parentFile?.deleteRecursively()
            val intent = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uri)
                .setType(doc.ref.mime ?: android.webkit.MimeTypeMap.getSingleton()
                    .getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*")
            intent.clipData = ClipData.newRawUri("", uri)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            withContext(Dispatchers.Main) { context.startActivity(Intent.createChooser(intent, null)) }
        }
    }
}
