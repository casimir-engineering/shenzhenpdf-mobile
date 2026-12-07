package com.intuition.shenzhenpdf.review

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.feature.ActionContext
import com.intuition.shenzhenpdf.core.feature.DocAction
import com.intuition.shenzhenpdf.core.feature.Feature
import com.intuition.shenzhenpdf.core.feature.FeatureScreen
import com.intuition.shenzhenpdf.core.feature.Order
import com.intuition.shenzhenpdf.core.feature.Overlay
import com.intuition.shenzhenpdf.core.feature.SelectionAction
import com.intuition.shenzhenpdf.core.feature.SidePanel
import com.intuition.shenzhenpdf.core.ui.LocalEink
import com.intuition.shenzhenpdf.core.ui.LocalSzPdf
import com.intuition.shenzhenpdf.core.viewer.DocSelection
import com.intuition.shenzhenpdf.pdf.PageOverlay
import com.intuition.shenzhenpdf.pdf.PdfOverlays

private fun reviewable(doc: OpenDoc?) =
    doc != null && (doc.ref.kind == DocKind.PDF || doc.ref.kind.usesSidecar()) &&
        !MdCommentsFormat.isCommentsFile(doc.ref.name)

object ReviewFeature : Feature {
    override val id = "review"

    override fun onStart(app: AppGraph) {
        app.review = Review
        PdfOverlays.register(pins)
    }

    override fun sidePanels() = listOf(
        SidePanel(
            id = "comments", title = "Comments", icon = Icons.Rounded.ChatBubbleOutline, order = Order.MIDDLE,
            available = ::reviewable,
            badge = { doc ->
                val all by Review.comments(doc).collectAsState()
                all.count { !it.resolved }.takeIf { it > 0 }
            },
            quickAccess = true,
            content = { CommentsPanel(it) },
        ),
        SidePanel(
            id = "versions", title = "Versions", icon = Icons.Rounded.History, order = Order.LATE,
            available = ::reviewable,
            content = { VersionsPanel(it) },
        ),
    )

    override fun docActions(): List<DocAction> = listOf(object : DocAction {
        override val id = "review.newVersion"
        override val title = "New version"
        override val icon = Icons.Rounded.History
        override val order = Order.LATE
        override fun isAvailable(doc: OpenDoc) = reviewable(doc)
        override fun run(context: ActionContext, doc: OpenDoc) { Review.versionAsk.value = doc }
    })

    override fun selectionActions(): List<SelectionAction> = listOf(
        object : SelectionAction {
            override val id = "review.highlight"
            override val title = "Highlight"
            override val icon = Icons.Rounded.BorderColor
            override val order = Order.EARLY
            override fun isAvailable(doc: OpenDoc, selection: DocSelection) =
                doc.ref.kind == DocKind.PDF && selection.page != null && selection.quads.isNotEmpty()
            override fun run(context: ActionContext, doc: OpenDoc, selection: DocSelection) = context.launch {
                try {
                    Review.highlight(doc, selection)
                    runCatching { AppGraph.workspace.viewer(doc)?.clearSelection() }
                } catch (t: Throwable) {
                    context.navigator.showMessage("Couldn't save the highlight")
                }
            }
        },
        object : SelectionAction {
            override val id = "review.comment"
            override val title = "Comment"
            override val icon = Icons.Rounded.ChatBubbleOutline
            override val order = Order.EARLY + 1
            override fun isAvailable(doc: OpenDoc, selection: DocSelection) = reviewable(doc) && selection.text.isNotBlank()
            override fun run(context: ActionContext, doc: OpenDoc, selection: DocSelection) =
                Review.composeComment(doc, selection)
        },
    )

    override fun screens() = listOf(FeatureScreen(COMPARE_ROUTE) { CompareScreen(it) })

    override fun overlays() = listOf(Overlay("review.sheets") { ReviewOverlay() })

    /**
     * Comment pins on PDF pages (DESIGN.md § 15): a 24 dp amber bubble in the margin beside the first line of the
     * commented words, on the side nearest them; comments on one line share a pin with a count. Resolved ones show
     * (grey) only while the Comments panel is on All. Tapping a pin opens its thread.
     */
    private val pins = PageOverlay("review.pins", Order.LATE) {
        val st = remember(doc) { Review.state(doc) }
        val items by st.pdfItems.collectAsState()
        val comments by st.comments.collectAsState()
        val showAll by st.showAll.collectAsState()
        val density = LocalDensity.current
        val pin = with(density) { 24.dp.toPx() }
        val edge = with(density) { 4.dp.toPx() }
        val stacks = remember(items, showAll, pageIndex, scale, pageWidth) {
            val onPage = items.filter {
                it.page == pageIndex && (it.text.isNotEmpty() || it.type == "Text") && (showAll || !it.resolved)
            }
            val out = ArrayList<Stack>()
            for (item in onPage.sortedBy { it.bounds.top }) {
                val right = (item.bounds.left + item.bounds.right) / 2 > pageWidth / 2
                val firstLine = minOf(item.bounds.height(), 14f)
                val y = (item.bounds.top + firstLine / 2) * scale - pin / 2
                val near = out.lastOrNull { it.right == right && kotlin.math.abs(it.y - y) < pin }
                if (near != null) near.items += item else out += Stack(right, y, mutableListOf(item))
            }
            out
        }
        Box(Modifier.fillMaxSize()) {
            for (s in stacks) {
                val x = if (s.right) pageWidth * scale - pin - edge else edge
                val first = s.items.first()
                val c = comments.firstOrNull { it.id == first.id }
                val label = buildString {
                    append("Comment by ").append(first.author.ifBlank { "someone" })
                    c?.replies?.size?.takeIf { it > 0 }?.let { append(", ").append(if (it == 1) "1 reply" else "$it replies") }
                    if (s.items.size > 1) append(", and ${s.items.size - 1} more")
                }
                CommentPin(
                    count = s.items.size,
                    resolved = s.items.all { it.resolved },
                    pulseIds = s.items.map { it.id }.toSet(),
                    label = label,
                    modifier = Modifier.offset { IntOffset(x.toInt(), s.y.coerceAtLeast(edge).toInt()) },
                ) { Review.thread.value = Review.ThreadRequest(doc, first.id) }
            }
        }
    }

    private class Stack(val right: Boolean, val y: Float, val items: MutableList<PdfItem>)
}

@Composable
private fun CommentPin(count: Int, resolved: Boolean, pulseIds: Set<String>, label: String, modifier: Modifier, onClick: () -> Unit) {
    val extras = LocalSzPdf.current
    val eink = LocalEink.current
    val cs = MaterialTheme.colorScheme
    val scale = remember { Animatable(1f) }
    val pulse by Review.pulse.collectAsState()
    LaunchedEffect(pulse) {
        val p = pulse ?: return@LaunchedEffect
        if (eink || p.first !in pulseIds) return@LaunchedEffect
        scale.animateTo(1.2f, tween(150)); scale.animateTo(1f, tween(150))
    }
    val fill = if (resolved && !eink) cs.outline else extras.commentPin
    val glyph = if (resolved && !eink) Color.White else extras.onCommentPin
    Box(modifier.size(24.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value }) {
        Box(
            Modifier.size(24.dp)
                .clip(PinShape)
                .background(fill)
                .border(1.5.dp, if (eink) Color.Black else Color.White, PinShape)
                .clickable(onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.ChatBubble, contentDescription = null, tint = glyph, modifier = Modifier.size(14.dp))
        }
        if (count > 1) {
            Box(
                Modifier.align(Alignment.TopEnd).offset(6.dp, (-6).dp).size(16.dp)
                    .background(if (eink) Color.Black else extras.onCommentPin, CircleShape)
                    .border(1.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text("$count", color = if (eink) Color.White else extras.commentPin, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private val PinShape = RoundedCornerShape(8.dp)
