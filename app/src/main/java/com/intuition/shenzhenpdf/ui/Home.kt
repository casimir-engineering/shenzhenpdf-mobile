package com.intuition.shenzhenpdf.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.core.AppGraph

/** No document in front: recent documents, then what features add. */
@Composable
fun HomeScreen(state: ShellState) {
    val recents by state.ws.recents.collectAsState()
    val sections = remember { AppGraph.features.homeSections() }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("ShenzhenPDF", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = state.openPicker) { Icon(Icons.Rounded.FolderOpen, "Open…") }
            if (!state.wide) IconButton(onClick = { state.openSettings() }) { Icon(Icons.Rounded.Settings, "Settings") }
        }
        LazyColumn(Modifier.weight(1f)) {
            if (recents.isNotEmpty()) item { SectionLabel("Recent") }
            items(recents, key = { it.ref.key }) { r ->
                ListItem(
                    headlineContent = { Text(r.ref.name) },
                    supportingContent = folderOf(r.ref)?.let { { Text(it) } },
                    modifier = Modifier.clickable { state.openRecent(r) },
                )
            }
            sections.forEach { s ->
                item(key = "section-" + s.id) {
                    SectionLabel(s.title)
                    s.content()
                }
            }
        }
    }
}
