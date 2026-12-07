package com.intuition.shenzhenpdf.agents

import com.intuition.shenzhenpdf.core.ui.LocalSzPdf
import com.intuition.shenzhenpdf.core.ui.SzPdfTextStyles

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.settings.Setting
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Settings › AI access. Reader: the phone's owner, deciding which AI apps may use their documents and how they connect. */
@Composable
internal fun AiAccessPage() {
    val grants by Store.grants.collectAsState()
    var open by remember { mutableStateOf<String?>(null) }
    val g = open?.let { id -> grants.firstOrNull { it.id == id } }
    if (g != null) {
        BackHandler { open = null }
        GrantPage(g, onClose = { open = null })
    } else {
        Overview(grants, onOpen = { open = it })
    }
}

private fun relative(t: Long): String =
    if (t == 0L) "not used yet"
    else if (System.currentTimeMillis() - t < 60_000) "used just now"
    else "used " + DateUtils.getRelativeTimeSpanString(t, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString().lowercase()

private fun meta(g: Grant): String =
    listOf(if (g.write) "Read and change" else "Read only", scopeLabel(g.openOnly), relative(g.lastUse)).joinToString(" · ")

private fun howLabel(ctx: android.content.Context, g: Grant): String = when (g.via) {
    Via.USB -> "From a computer connected by USB"
    Via.WIFI -> "From a device on this Wi-Fi"
    Via.REMOTE -> "From the internet" + (g.verifiedHost?.let { ", through $it" } ?: "")
    Via.DEVICE -> "From an app on this phone" + (g.packageName?.let { ": " + ctx.appLabel(it) } ?: "")
}

/** What a tool call did, in the phone owner's words. */
private fun action(tool: String): String = when (tool) {
    "state" -> "Looked at open documents"; "open" -> "Opened"; "close" -> "Closed"; "goto" -> "Moved to a place in"
    "text" -> "Read"; "search" -> "Searched"; "headings" -> "Read the headings of"; "screenshot" -> "Looked at a page of"
    "comments" -> "Read the comments on"; "comment_add" -> "Commented on"; "comment_reply" -> "Replied to a comment on"
    "comment_resolve" -> "Resolved a comment on"; "version_new" -> "Made a new version of"
    "version_list" -> "Looked at the versions of"; "version_compare" -> "Compared versions of"
    "annotate" -> "Drew on"; "fill" -> "Filled in"; "recent" -> "Looked at Recent"; "send_to_friend" -> "Sent to a friend"
    else -> tool
}

@Composable
private fun Avatar() {
    Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.SmartToy, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp))
}

@Composable
private fun Overview(grants: List<Grant>, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = AppGraph.settings
    val usb by s.flow(AgentSettings.usb).collectAsState(false)
    val wifi by s.flow(AgentSettings.wifi).collectAsState(false)
    val remote by s.flow(AgentSettings.remote).collectAsState(false)
    val device by s.flow(AgentSettings.device).collectAsState(false)
    val connectors by Store.connectors.collectAsState()
    val online by Relay.online.collectAsState()
    var showLink by remember { mutableStateOf<Connector?>(null) }
    var code by remember { mutableStateOf("") }
    var address by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(wifi) {
        while (wifi) { code = WifiPairing.current(); address = WifiPairing.address(); delay(2000) }
    }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    fun turn(setting: Setting<Boolean>, on: Boolean) {
        AiAccess.start(ctx)
        if (on && Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        scope.launch { s.set(setting, on) }
    }
    fun addLink(label: String) {
        val c = Connector(Relay.newConnectorId(), label, System.currentTimeMillis())
        Store.addConnector(c)
        turn(AgentSettings.remote, true)
        showLink = c
    }

    LazyColumn {
        if (grants.isNotEmpty()) {
            item { SectionTitle("Apps that can use your documents") }
            items(grants, key = { it.id }) { g ->
                ListItem(
                    modifier = Modifier.clickable { onOpen(g.id) },
                    leadingContent = { Avatar() },
                    headlineContent = { Text(g.name) },
                    supportingContent = { Text(meta(g), style = SzPdfTextStyles.meta) },
                )
            }
        }
        item { SectionTitle("How AI apps can connect") }
        item {
            SwitchRow("Computer over USB", "For Claude Code, Codex and other programs on a computer connected by cable", usb) {
                turn(AgentSettings.usb, it)
            }
            if (usb) Hint("On the computer, run tools/szpdf-mcp from the ShenzhenPDF source code, with this phone connected.")
        }
        item {
            SwitchRow("Same Wi-Fi", "For AI programs on a computer on this Wi-Fi", wifi) { turn(AgentSettings.wifi, it) }
            if (wifi) {
                val a = address
                Hint(if (a == null) "This phone isn't on Wi-Fi."
                    else "On the computer, run tools/szpdf-mcp --wifi $a --code $code")
                Hint("Anyone on this Wi-Fi could see what AI apps read.", caution = true)
            }
        }
        item {
            SwitchRow("Claude, ChatGPT and other AI apps", "For AI apps on the internet, through a link you add to them", remote) {
                turn(AgentSettings.remote, it)
            }
        }
        if (remote) {
            if (connectors.isNotEmpty() && !online) item { Hint("Connecting…") }
            items(connectors, key = { it.id }) { c ->
                ListItem(
                    modifier = Modifier.clickable { showLink = c }.padding(start = 16.dp),
                    leadingContent = { Icon(Icons.Outlined.Link, null) },
                    headlineContent = { Text("Link for ${if (c.label == "Other") "another AI app" else c.label}") },
                    supportingContent = { Text("Made " + DateUtils.formatDateTime(ctx, c.created, DateUtils.FORMAT_SHOW_DATE)) },
                    trailingContent = {
                        IconButton(onClick = {
                            Store.grants.value.filter { it.connectorId == c.id }.forEach { AiAccess.revoke(it) }
                            Store.removeConnector(c.id)
                        }) { Icon(Icons.Outlined.Close, "Remove this link") }
                    },
                )
            }
            item {
                Column(Modifier.padding(start = 16.dp)) {
                    for ((label, text) in listOf("Claude" to "Add Claude", "ChatGPT" to "Add ChatGPT", "Other" to "Add other AI app")) {
                        ListItem(
                            modifier = Modifier.clickable { addLink(label) },
                            leadingContent = { Icon(Icons.Outlined.Add, null) },
                            headlineContent = { Text(text) },
                        )
                    }
                }
            }
        }
        item {
            SwitchRow("Apps on this phone", "Let apps on this phone ask to use your documents", device) { turn(AgentSettings.device, it) }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    showLink?.let { c -> LinkDialog(c) { showLink = null } }
}

@Composable
private fun SwitchRow(title: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        modifier = Modifier.clickable { onChange(!on) },
        headlineContent = { Text(title) },
        supportingContent = { Text(detail) },
        trailingContent = { Switch(on, onCheckedChange = onChange) },
    )
}

@Composable
private fun Hint(text: String, caution: Boolean = false) {
    Text(text, style = MaterialTheme.typography.bodyMedium,
        color = if (caution) cautionColor else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp))
}

@Composable
private fun LinkDialog(c: Connector, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val url = Relay.connectorUrl(c.id)
    var copied by remember { mutableStateOf(false) }
    val where = when (c.label) {
        "Claude" -> "In Claude (the app or claude.ai), open Settings › Connectors › Add custom connector and paste this link."
        "ChatGPT" -> "In ChatGPT on the web, open Settings › Apps › Advanced settings, turn on Developer mode, then Create app and paste this link."
        else -> "Paste this link where the AI app asks for an MCP server address."
    }
    AlertDialog(
        onDismissRequest = onDone,
        containerColor = LocalSzPdf.current.dialog,
        title = { Text("Link for ${if (c.label == "Other") "another AI app" else c.label}", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                SelectionContainer { Text(url, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium) }
                Spacer(Modifier.height(16.dp))
                Text(where)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Connector link", url))
                copied = true
            }) { Text(if (copied) "Copied" else "Copy") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Done") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GrantPage(g: Grant, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val time = remember { java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.getDefault()) }
    fun change(write: Boolean, openOnly: Boolean) {
        val widening = (write && !g.write) || (!openOnly && g.openOnly)
        val apply = { Store.edit(g.id) { it.copy(write = write, openOnly = openOnly) } }
        if (widening && needsScreenLock(ctx, write, openOnly)) confirmWithScreenLock(ctx, "Change what ${g.name} can do") { apply() } else apply()
    }
    LazyColumn {
        item {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar()
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(g.name, style = MaterialTheme.typography.titleLarge)
                    Text(howLabel(ctx, g), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        (if (g.expires != 0L) "Until " + DateUtils.formatDateTime(ctx, g.expires, DateUtils.FORMAT_SHOW_TIME) + " · " else "") +
                            relative(g.lastUse).replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(!g.write, { change(false, g.openOnly) }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Read only") }
                    SegmentedButton(g.write, { change(true, g.openOnly) }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Read and change") }
                }
                Spacer(Modifier.height(8.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(!g.openOnly, { change(g.write, false) }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("All documents") }
                    SegmentedButton(g.openOnly, { change(g.write, true) }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Ones I have open") }
                }
            }
        }
        item {
            Button(
                onClick = { AiAccess.revoke(g); onClose() },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                modifier = Modifier.fillMaxWidth().padding(16.dp).height(40.dp),
            ) { Text("Remove access") }
        }
        item { SectionTitle("Activity") }
        if (g.log.isEmpty()) item { Hint("Nothing yet.") }
        items(g.log.size) { i ->
            val e = g.log[i]
            ListItem(
                headlineContent = { Text(e.paths.firstOrNull() ?: action(e.tool), maxLines = 2) },
                overlineContent = {
                    Text(time.format(java.util.Date(e.time)) + (if (e.paths.isEmpty()) "" else " · " + action(e.tool)) +
                        (if (e.paths.size > 1) " · ${e.paths.size} items" else "") + (if (!e.ok) " · refused or failed" else ""))
                },
            )
            HorizontalDivider()
        }
    }
}
