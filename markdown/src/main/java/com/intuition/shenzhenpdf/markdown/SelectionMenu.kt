package com.intuition.shenzhenpdf.markdown

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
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
import com.intuition.shenzhenpdf.core.feature.SelectionAction
import com.intuition.shenzhenpdf.core.ui.InkColors
import com.intuition.shenzhenpdf.core.ui.LocalEink
import com.intuition.shenzhenpdf.core.ui.LocalPageChrome
import com.intuition.shenzhenpdf.core.ui.LocalSzPdf
import kotlinx.coroutines.launch

private const val HIGHLIGHT = "review.highlight"
private const val COMMENT = "review.comment"

/** The menu by the selected text (DESIGN.md § 13): Copy · Highlight · Comment · (others) · Search · ⋮. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SelectionMenu(viewer: MarkdownViewer) {
    val anchor by viewer.anchor.collectAsState()
    val selection by viewer.selection.collectAsState()
    val outline by viewer.outline.collectAsState()
    val a = anchor ?: return
    val sel = selection ?: return
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val chrome = LocalPageChrome.current
    val eink = LocalEink.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val gap = with(density) { 8.dp.roundToPx() }
    val handles = with(density) { 36.dp.roundToPx() } // the teardrop handles hang under the selection
    val topRoom = with(density) { (if (chrome.shown) chrome.topInset else 0.dp).roundToPx() }
    val maxWidth = (LocalConfiguration.current.screenWidthDp - 16).dp
    val actions = remember(sel) {
        val all = AppGraph.features.selectionActions().filter { it.isAvailable(viewer.doc, sel) }
        val first = listOfNotNull(all.firstOrNull { it.id == HIGHLIGHT }, all.firstOrNull { it.id == COMMENT })
        first + all.filter { it !in first }
    }
    var more by remember(sel) { mutableStateOf(false) }

    val provider = remember(a, topRoom) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize,
            ): IntOffset {
                val r = a.rect
                val cx = anchorBounds.left + (r.left + r.right) / 2
                val x = (cx - popupContentSize.width / 2)
                    .coerceIn(anchorBounds.left + gap, maxOf(anchorBounds.left + gap, anchorBounds.right - popupContentSize.width - gap))
                var y = anchorBounds.top + r.top - popupContentSize.height - gap
                if (y < anchorBounds.top + topRoom + gap) y = anchorBounds.top + r.bottom + handles
                y = y.coerceIn(anchorBounds.top, maxOf(anchorBounds.top, anchorBounds.bottom - popupContentSize.height))
                return IntOffset(x, y)
            }
        }
    }

    // Fade in with a 4 dp rise, 120 ms; nothing moves on e-ink.
    val shown = remember(a.rect.top, a.rect.left) { Animatable(if (eink) 1f else 0f) }
    LaunchedEffect(shown) { if (!eink) shown.animateTo(1f, tween(120)) }
    val rise = with(density) { 4.dp.toPx() }

    fun run(action: SelectionAction) {
        val ctx = ActionContext(context, navigator) { block -> scope.launch { block() } }
        action.run(ctx, viewer.doc, sel)
        viewer.clearSelection()
    }

    Popup(popupPositionProvider = provider, properties = PopupProperties(focusable = false, clippingEnabled = true)) {
        val x = LocalSzPdf.current
        Surface(
            modifier = Modifier
                .graphicsLayer { alpha = shown.value; translationY = (1f - shown.value) * rise }
                .widthIn(max = maxWidth)
                .then(if (eink) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, MaterialTheme.shapes.medium) else Modifier),
            shape = MaterialTheme.shapes.medium,
            color = x.dialog,
            tonalElevation = 0.dp,
            shadowElevation = if (eink) 0.dp else 3.dp,
        ) {
            if (more) {
                // ⋮ shows its items in place of the row, so the menu never leaves the selection.
                Column(Modifier.padding(vertical = 4.dp).width(IntrinsicSize.Max)) {
                    MenuItem("Share") {
                        share(context, sel.text)
                        viewer.clearSelection()
                    }
                    MenuItem(if (outline.isEmpty()) "Select all" else "Select whole section") {
                        more = false
                        viewer.selectSection()
                    }
                }
            } else {
                FlowRow(Modifier.padding(horizontal = 4.dp)) {
                    MenuWord("Copy") {
                        copy(context, sel.text)
                        viewer.clearSelection()
                        navigator.showMessage("Copied")
                    }
                    for (action in actions) {
                        MenuWord(action.title, dot = action.id == HIGHLIGHT) { run(action) }
                    }
                    MenuWord("Search") {
                        val text = sel.text
                        viewer.clearSelection()
                        navigator.searchFor(text)
                    }
                    Box(
                        Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clickable { more = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "More", tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuItem(text: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).widthIn(min = 160.dp).clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun MenuWord(text: String, dot: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (dot) {
            Box(Modifier.size(10.dp).background(InkColors.highlighters[0].second, CircleShape))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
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
