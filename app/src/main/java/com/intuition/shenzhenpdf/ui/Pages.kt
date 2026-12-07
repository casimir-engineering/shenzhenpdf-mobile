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
