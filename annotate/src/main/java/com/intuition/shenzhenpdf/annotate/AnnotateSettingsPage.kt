package com.intuition.shenzhenpdf.annotate

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.ui.SzPdfTextStyles

/** Settings › Annotate (DESIGN.md § 21). Colours and widths are remembered from the tool bar, per tool. */
@Composable
internal fun AnnotateSettingsPage() {
    val finger by FingerMode.draws.collectAsState(false)
    val chosen by FingerMode.chosen.collectAsState(null)
    val stylusUsed by AppGraph.settings.flow(AnnotateSettings.stylusUsed).collectAsState(false)

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        ListItem(
            headlineContent = { Text("Draw with finger") },
            supportingContent = {
                Text(
                    when {
                        !finger -> "Your finger scrolls when you use a pen"
                        chosen == null && !stylusUsed -> "Your finger draws until you use a pen"
                        else -> "Your finger draws"
                    },
                    style = SzPdfTextStyles.meta,
                )
            },
            trailingContent = { Switch(checked = finger, onCheckedChange = { FingerMode.set(it) }) },
            modifier = Modifier.clickable { FingerMode.set(!finger) },
        )
    }
}
