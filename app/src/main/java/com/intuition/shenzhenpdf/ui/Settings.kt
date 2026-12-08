package com.intuition.shenzhenpdf.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.intuition.shenzhenpdf.AppSettings
import com.intuition.shenzhenpdf.BuildConfig
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.feature.Order
import com.intuition.shenzhenpdf.core.settings.CoreSettings
import com.intuition.shenzhenpdf.core.settings.Setting
import com.intuition.shenzhenpdf.docs.AppDocFiles
import com.intuition.updates.UpdateActivity
import com.intuition.updates.Updater
import kotlinx.coroutines.launch

/** The shell's own settings pages by id: title and content. */
fun ownSettingsPage(id: String): Pair<String, @Composable () -> Unit>? = when (id) {
    "about" -> "About" to { AboutPage() }
    else -> null
}

@Composable
private fun <T> setting(s: Setting<T>): T = AppGraph.settings.flow(s).collectAsState(s.default).value

@Composable
fun SettingsList(state: ShellState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pages = remember { AppGraph.features.settingsPages() }
    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val l = Updater.Listener { tick++ }
        Updater.setListener(l)
        onDispose { Updater.clearListener(l) }
    }
    val files = AppGraph.docFiles as AppDocFiles
    var allFiles by remember { mutableStateOf(files.hasAllFilesAccess()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { allFiles = files.hasAllFilesAccess() } }

    val name = setting(CoreSettings.authorName)
    val theme = setting(CoreSettings.theme)
    val eink = setting(CoreSettings.einkMode)
    val keepOn = setting(AppSettings.keepScreenOn)
    var editName by remember { mutableStateOf(false) }
    var pickTheme by remember { mutableStateOf(false) }
    val szFiles = remember { com.intuition.shenzhenpdf.SzFilesPicker.installed(context) }
    val withSzFiles = setting(AppSettings.pickWithSzFiles)
    var pickPicker by remember { mutableStateOf(false) }
    fun <T> set(s: Setting<T>, v: T) { scope.launch { AppGraph.settings.set(s, v) } }

    val colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
    LazyColumn {
        item {
            Header("You")
            ListItem(
                colors = colors, modifier = Modifier.clickable { editName = true },
                headlineContent = { Text("Your name") },
                supportingContent = { Text(name.ifBlank { deviceName(context) }) },
            )
            Header("Appearance")
            ListItem(
                colors = colors, modifier = Modifier.clickable { pickTheme = true },
                headlineContent = { Text("Theme") },
                supportingContent = { Text(if (eink) themeLabel("eink") else themeLabel(theme)) },
            )
            Header("Reading")
            ListItem(
                colors = colors, modifier = Modifier.clickable { set(AppSettings.keepScreenOn, !keepOn) },
                headlineContent = { Text("Keep screen on") },
                trailingContent = { Switch(keepOn, { set(AppSettings.keepScreenOn, it) }) },
            )
        }
        // Reading-related pages of features (PDF pages, Markdown and text, Annotate…) sit with Reading.
        items(pages.filter { it.order < Order.LATE }, key = { it.id }) { p -> FeaturePageRow(state, p) }
        item {
            Header("Documents")
            if (szFiles) ListItem(
                colors = colors, modifier = Modifier.clickable { pickPicker = true },
                headlineContent = { Text("Choose documents with") },
                supportingContent = { Text(if (withSzFiles) "SZ Files" else "Android's file picker") },
            )
            ListItem(
                colors = colors, modifier = Modifier.clickable { requestAllFilesAccess(state.activity) },
                headlineContent = { Text("All files access") },
                supportingContent = { Text(if (allFiles) "On" else "Off: comments made here don't travel with the file") },
                trailingContent = if (allFiles) null else { { TextButton(onClick = { requestAllFilesAccess(state.activity) }) { Text("Turn on") } } },
            )
            if (pages.any { it.order >= Order.LATE }) HorizontalDivider(Modifier.padding(vertical = 8.dp))
        }
        items(pages.filter { it.order >= Order.LATE }, key = { it.id }) { p -> FeaturePageRow(state, p) }
        item {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            @Suppress("UNUSED_EXPRESSION") tick
            val offer = Updater.offer
            val newer = offer != null && offer.version != Updater.skipped(context) && Updater.status == Updater.Status.AVAILABLE
            ListItem(
                colors = colors,
                modifier = Modifier.clickable { context.startActivity(Intent(context, UpdateActivity::class.java)) },
                leadingContent = { Icon(Icons.Rounded.SystemUpdate, null) },
                headlineContent = { Text(if (newer) "Version ${offer!!.version} is available" else "Check for updates") },
                supportingContent = { Text(if (newer) "See what's new" else "Version ${Updater.installedVersion(context)}") },
            )
            ListItem(
                colors = colors, modifier = Modifier.clickable { state.openSettings("about") },
                leadingContent = { Icon(Icons.Outlined.Info, null) },
                headlineContent = { Text("About") },
                supportingContent = { Text("Version, licences") },
            )
        }
    }

    if (editName) {
        var text by remember { mutableStateOf(name) }
        AlertDialog(
            onDismissRequest = { editName = false },
            title = { Text("Your name") },
            text = {
                Column {
                    Text("Shown on your comments and signatures.", style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(text, { text = it }, singleLine = true, placeholder = { Text(deviceName(context)) }, modifier = Modifier.padding(top = 12.dp))
                }
            },
            confirmButton = { TextButton(onClick = { set(CoreSettings.authorName, text.trim()); editName = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editName = false }) { Text("Cancel") } },
        )
    }
    if (pickPicker) {
        AlertDialog(
            onDismissRequest = { pickPicker = false },
            title = { Text("Choose documents with") },
            text = {
                Column {
                    listOf(true to "SZ Files", false to "Android's file picker").forEach { (v, label) ->
                        Row(
                            Modifier.fillMaxWidth().selectable(withSzFiles == v) { set(AppSettings.pickWithSzFiles, v); pickPicker = false }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(withSzFiles == v, null)
                            Text(label, Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = {},
        )
    }
    if (pickTheme) {
        AlertDialog(
            onDismissRequest = { pickTheme = false },
            title = { Text("Theme") },
            text = {
                Column {
                    listOf("system", "light", "dark", "eink").forEach { t ->
                        val on = if (t == "eink") eink else !eink && theme == t
                        Row(
                            Modifier.fillMaxWidth().selectable(on) {
                                if (t == "eink") set(CoreSettings.einkMode, true)
                                else { set(CoreSettings.einkMode, false); set(CoreSettings.theme, t) }
                                pickTheme = false
                            }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(on, null)
                            Text(themeLabel(t), Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = {},
        )
    }
}

@Composable
private fun FeaturePageRow(state: ShellState, p: com.intuition.shenzhenpdf.core.feature.SettingsPage) {
    ListItem(
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.clickable { state.openSettings(p.id) },
        leadingContent = p.icon?.let { { Icon(it, contentDescription = null) } },
        headlineContent = { Text(p.title) },
        supportingContent = p.summary?.let { { Text(it) } },
    )
}

@Composable
private fun Header(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp),
    )
}

private fun themeLabel(t: String) = when (t) {
    "light" -> "Light"; "dark" -> "Dark"; "eink" -> "E-ink: black and white, no animations"; else -> "Same as the system"
}

fun deviceName(context: android.content.Context): String =
    android.provider.Settings.Global.getString(context.contentResolver, android.provider.Settings.Global.DEVICE_NAME)
        ?.takeIf { it.isNotBlank() } ?: android.os.Build.MODEL

private class Licence(val name: String, val licence: String, val url: String)

private val licences = listOf(
    Licence("MuPDF (Artifex Software)", "GNU AGPL 3.0", "https://mupdf.com"),
    Licence("Jetpack Compose and AndroidX", "Apache 2.0", "https://developer.android.com/jetpack"),
    Licence("Kotlin and kotlinx.coroutines", "Apache 2.0", "https://kotlinlang.org"),
    Licence("Material icons", "Apache 2.0", "https://fonts.google.com/icons"),
    Licence("markdown-it", "MIT", "https://github.com/markdown-it/markdown-it"),
    Licence("highlight.js", "BSD 3-Clause", "https://highlightjs.org"),
    Licence("KaTeX", "MIT", "https://katex.org"),
    Licence("Mermaid", "MIT", "https://mermaid.js.org"),
    Licence("Onyx pen SDK", "Onyx International", "https://github.com/onyx-intl/OnyxAndroidDemo"),
)

@Composable
private fun AboutPage() {
    val context = LocalContext.current
    fun open(url: String) = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("ShenzhenPDF", style = MaterialTheme.typography.headlineSmall)
            Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "Free software: you may use, study, share and change it under the GNU General Public License 3.0 or later. " +
                    "Because it includes MuPDF, the app as a whole is distributed under the GNU Affero General Public License 3.0.",
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp),
            )
        }
        ListItem(
            modifier = Modifier.clickable { open("https://github.com/casimir-engineering/shenzhenpdf-mobile") },
            headlineContent = { Text("Source code") },
            supportingContent = { Text("github.com/casimir-engineering/shenzhenpdf-mobile") },
        )
        Header("Licences")
        licences.forEach { l ->
            ListItem(
                modifier = Modifier.clickable { open(l.url) },
                headlineContent = { Text(l.name) },
                supportingContent = { Text(l.licence) },
            )
        }
    }
}
