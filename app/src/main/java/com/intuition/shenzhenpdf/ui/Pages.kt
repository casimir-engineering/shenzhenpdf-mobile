package com.intuition.shenzhenpdf.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.core.AppGraph
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import kotlinx.coroutines.launch

/** A full-screen page (Settings or a feature's screen) over the shell, with a back arrow. */
@Composable
fun PageHost(state: ShellState, page: Page) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        when (page) {
            is Page.Settings -> {
                val p = page.pageId?.let { id -> remember(id) { AppGraph.features.settingsPages().firstOrNull { it.id == id } } }
                val own = page.pageId?.let { ownSettingsPage(it) }
                PageTop(state, p?.title ?: own?.first ?: "Settings")
                Box(Modifier.weight(1f)) {
                    when {
                        p != null -> p.content()
                        own != null -> own.second()
                        else -> SettingsList(state)
                    }
                }
            }
            is Page.Screen -> {
                val screen = remember(page.route) { AppGraph.features.screens().firstOrNull { it.route == page.route } }
                if (screen != null) screen.content(page.arg)
                else {
                    PageTop(state, "")
                    Text(
                        "This page isn't available.", textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun PageTop(state: ShellState, title: String) {
    Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { state.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 8.dp))
    }
}

/** First run: offers All files access, with "Not now". */
@Composable
fun FirstRunScreen(state: ShellState) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun done() { scope.launch { AppGraph.settings.set(com.intuition.shenzhenpdf.AppSettings.firstRunDone, true) } }
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.weight(1f).widthIn(max = 480.dp), verticalArrangement = Arrangement.Center) {
            Icon(Icons.Rounded.PictureAsPdf, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(24.dp))
            Text("Open your documents where they are", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))
            Text(
                buildAnnotatedString {
                    append("To show the PDFs and Markdown files on this ${deviceWord()} and keep their comments beside them, " +
                        "Android needs your permission. On the next screen, turn on ")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Allow access to manage all files") }
                    append(".")
                },
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
            FirstRunRow(Icons.Rounded.Bolt, "Opens in a blink, even 2,000 pages")
            FirstRunRow(Icons.Outlined.ChatBubbleOutline, "Comments and versions that open on your computer too")
            FirstRunRow(Icons.Rounded.Lock, "Nothing leaves this ${deviceWord()} unless you send it")
        }
        Row(Modifier.widthIn(max = 480.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = { done() }, modifier = Modifier.weight(1f)) { Text("Not now") }
            Button(onClick = { done(); requestAllFilesAccess(state.activity) }, modifier = Modifier.weight(1f)) { Text("Continue") }
        }
    }
}

@Composable
private fun FirstRunRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(16.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

/** "phone" or "tablet", for text that names the device in the reader's hands. */
@Composable
fun deviceWord(): String =
    if (androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp >= 600) "tablet" else "phone"
