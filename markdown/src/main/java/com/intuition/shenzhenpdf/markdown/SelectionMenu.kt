package com.intuition.shenzhenpdf.markdown

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.feature.ActionContext
import com.intuition.shenzhenpdf.core.feature.LocalNavigator
import kotlinx.coroutines.launch

/** The menu by the selected text: Copy, Share, then what features add (Comment, Highlight…). */
@Composable
internal fun SelectionMenu(viewer: MarkdownViewer) {
    val anchor by viewer.anchor.collectAsState()
    val selection by viewer.selection.collectAsState()
    val a = anchor ?: return
    val sel = selection ?: return
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val gap = with(LocalDensity.current) { 10.dp.roundToPx() }
    val below = with(LocalDensity.current) { 34.dp.roundToPx() } // clear of the selection handles
    val actions = remember(sel) { AppGraph.features.selectionActions().filter { it.isAvailable(viewer.doc, sel) } }

    val provider = remember(a) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize,
            ): IntOffset {
                val r = a.rect
                val cx = anchorBounds.left + (r.left + r.right) / 2
                val x = (cx - popupContentSize.width / 2)
                    .coerceIn(anchorBounds.left + gap, maxOf(anchorBounds.left + gap, anchorBounds.right - popupContentSize.width - gap))
                var y = anchorBounds.top + r.top - popupContentSize.height - gap
                if (y < anchorBounds.top + gap) y = anchorBounds.top + r.bottom + below
                y = y.coerceIn(anchorBounds.top, maxOf(anchorBounds.top, anchorBounds.bottom - popupContentSize.height))
                return IntOffset(x, y)
            }
        }
    }

    Popup(popupPositionProvider = provider, properties = PopupProperties(focusable = false, clippingEnabled = true)) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp)) {
                TextButton(onClick = {
                    copy(context, sel.text)
                    viewer.clearSelection()
                }) { Text("Copy") }
                TextButton(onClick = {
                    share(context, sel.text)
                    viewer.clearSelection()
                }) { Text("Share") }
                for (action in actions) {
                    TextButton(onClick = {
                        val ctx = ActionContext(context, navigator) { block -> scope.launch { block() } }
                        action.run(ctx, viewer.doc, sel)
                        viewer.clearSelection()
                    }) { Text(action.title) }
                }
            }
        }
    }
}

private fun copy(context: Context, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    cm.setPrimaryClip(ClipData.newPlainText("Selection", text))
}

private fun share(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, null))
}
