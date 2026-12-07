package com.intuition.shenzhenpdf.markdown

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.core.ui.LocalEink
import com.intuition.shenzhenpdf.core.ui.LocalPageChrome
import com.intuition.shenzhenpdf.core.ui.SzPdfTextStyles
import kotlinx.coroutines.delay

/** DESIGN.md § 9 page pill, Markdown flavour: the current heading, while scrolling and for 1.5 s after. */
@Composable
internal fun HeadingPill(viewer: MarkdownViewer, modifier: Modifier) {
    val outline by viewer.outline.collectAsState()
    val pos by viewer.position.collectAsState()
    val tick by viewer.scrollTick.collectAsState()
    val eink = LocalEink.current
    val chrome = LocalPageChrome.current
    val heading = pos.headingPath.lastOrNull()
    val alpha = remember { Animatable(0f) }
    var shown by remember { mutableStateOf(false) }

    LaunchedEffect(tick) {
        if (tick == 0) return@LaunchedEffect
        shown = true
        if (eink) alpha.snapTo(1f) else alpha.animateTo(1f, tween(100))
        delay(1500)
        if (eink) alpha.snapTo(0f) else alpha.animateTo(0f, tween(200))
        shown = false
    }
    if (outline.isEmpty() || heading.isNullOrBlank() || !shown) return

    val cs = MaterialTheme.colorScheme
    val bottom = 16.dp + if (chrome.shown) chrome.bottomInset else 0.dp
    Box(
        modifier
            .padding(bottom = bottom)
            .graphicsLayer { this.alpha = alpha.value }
            .height(28.dp)
            .background(
                cs.inverseSurface.copy(alpha = if (eink) 1f else 0.88f),
                if (eink) MaterialTheme.shapes.extraSmall else CircleShape,
            )
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            heading,
            style = SzPdfTextStyles.pagePill,
            color = cs.inverseOnSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 200.dp),
        )
    }
}
