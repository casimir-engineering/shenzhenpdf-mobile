package com.intuition.shenzhenpdf.annotate

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.settings.CoreSettings
import kotlinx.coroutines.launch

@Composable
internal fun AnnotateSettingsPage() {
    val s = AppGraph.settings
    val scope = rememberCoroutineScope()
    val finger by s.flow(CoreSettings.drawWithFinger).collectAsState(false)
    val pen by s.flow(AnnotateSettings.penColor).collectAsState(AnnotateSettings.penColor.default)
    val hl by s.flow(AnnotateSettings.highlightColor).collectAsState(AnnotateSettings.highlightColor.default)

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        ListItem(
            headlineContent = { Text("Draw with finger") },
            supportingContent = {
                Text(if (finger) "A finger draws too; scroll and zoom with two fingers." else "Only a pen draws; a finger scrolls and zooms.")
            },
            trailingContent = {
                Switch(checked = finger, onCheckedChange = { v -> scope.launch { s.set(CoreSettings.drawWithFinger, v) } })
            },
            modifier = Modifier.clickable { scope.launch { s.set(CoreSettings.drawWithFinger, !finger) } },
        )
        Text("Pen colour", Modifier.padding(start = 16.dp, top = 16.dp), style = MaterialTheme.typography.titleSmall)
        FlowRow(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            for (c in PenColors) Swatch(c, c == pen) { scope.launch { s.set(AnnotateSettings.penColor, c) } }
        }
        Text("Highlighter colour", Modifier.padding(start = 16.dp, top = 16.dp), style = MaterialTheme.typography.titleSmall)
        FlowRow(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            for (c in HighlightColors) Swatch(c, c == hl) { scope.launch { s.set(AnnotateSettings.highlightColor, c) } }
        }
    }
}
