package com.intuition.shenzhenpdf.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.updates.UpdateActivity
import com.intuition.updates.Updater

/** The shell's own settings pages by id: title and content. */
fun ownSettingsPage(id: String): Pair<String, @Composable () -> Unit>? = null

@Composable
fun SettingsList(state: ShellState) {
    val context = LocalContext.current
    val pages = remember { AppGraph.features.settingsPages() }
    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val l = Updater.Listener { tick++ }
        Updater.setListener(l)
        onDispose { Updater.clearListener(l) }
    }
    val colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
    LazyColumn {
        items(pages, key = { it.id }) { p ->
            ListItem(
                colors = colors,
                modifier = Modifier.clickable { state.openSettings(p.id) },
                leadingContent = p.icon?.let { { Icon(it, contentDescription = null) } },
                headlineContent = { Text(p.title) },
                supportingContent = p.summary?.let { { Text(it) } },
            )
        }
        item {
            @Suppress("UNUSED_EXPRESSION") tick
            val offer = Updater.offer
            val newer = offer != null && offer.version != Updater.skipped(context) && Updater.status == Updater.Status.AVAILABLE
            ListItem(
                colors = colors,
                modifier = Modifier.clickable { context.startActivity(Intent(context, UpdateActivity::class.java)) },
                headlineContent = { Text(if (newer) "Version ${offer!!.version} is available" else "Check for updates") },
                supportingContent = { Text(if (newer) "See what's new" else "Version ${Updater.installedVersion(context)}") },
            )
        }
    }
}
