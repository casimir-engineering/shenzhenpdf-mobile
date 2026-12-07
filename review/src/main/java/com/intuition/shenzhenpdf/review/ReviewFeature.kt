package com.intuition.shenzhenpdf.review

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.Icon
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.feature.ActionContext
import com.intuition.shenzhenpdf.core.feature.DocAction
import com.intuition.shenzhenpdf.core.feature.Feature
import com.intuition.shenzhenpdf.core.feature.FeatureScreen
import com.intuition.shenzhenpdf.core.feature.LocalNavigator
import com.intuition.shenzhenpdf.core.feature.Order
import com.intuition.shenzhenpdf.core.feature.Overlay
import com.intuition.shenzhenpdf.core.feature.SelectionAction
import com.intuition.shenzhenpdf.core.feature.SidePanel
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
            id = "comments", title = "Comments", icon = Icons.Outlined.ChatBubbleOutline, order = Order.MIDDLE,
            available = ::reviewable,
            badge = { doc ->
                val all by Review.comments(doc).collectAsState()
                all.count { !it.resolved }.takeIf { it > 0 }
            },
            content = { CommentsPanel(it) },
        ),
        SidePanel(
            id = "versions", title = "Versions", icon = Icons.Outlined.History, order = Order.LATE,
            available = ::reviewable,
            content = { VersionsPanel(it) },
        ),
    )

    override fun docActions(): List<DocAction> = listOf(object : DocAction {
        override val id = "review.newVersion"
        override val title = "New version"
        override val icon = Icons.Outlined.Layers
        override val order = Order.LATE
        override fun isAvailable(doc: OpenDoc) = reviewable(doc)
        override fun run(context: ActionContext, doc: OpenDoc) = context.launch { makeVersion(doc, context.navigator) }
    })

    override fun selectionActions(): List<SelectionAction> = listOf(
        object : SelectionAction {
            override val id = "review.comment"
            override val title = "Comment"
            override val icon = Icons.AutoMirrored.Outlined.Comment
            override val order = Order.EARLY
            override fun isAvailable(doc: OpenDoc, selection: DocSelection) = reviewable(doc) && selection.text.isNotBlank()
            override fun run(context: ActionContext, doc: OpenDoc, selection: DocSelection) =
                Review.composeComment(doc, selection)
        },
        object : SelectionAction {
            override val id = "review.highlight"
            override val title = "Highlight"
            override val icon = Icons.Outlined.BorderColor
            override val order = Order.EARLY + 1
            override fun isAvailable(doc: OpenDoc, selection: DocSelection) =
                doc.ref.kind == DocKind.PDF && selection.page != null && selection.quads.isNotEmpty()
            override fun run(context: ActionContext, doc: OpenDoc, selection: DocSelection) = context.launch {
                try {
                    Review.highlight(doc, selection)
                    runCatching { AppGraph.workspace.viewer(doc)?.clearSelection() }
                } catch (t: Throwable) {
                    context.navigator.showMessage(t.message ?: "The highlight could not be saved.")
                }
            }
        },
    )

    override fun screens() = listOf(FeatureScreen(COMPARE_ROUTE) { CompareScreen(it) })

    override fun overlays() = listOf(Overlay("review.commentSheet") { CommentSheetHost() })

    /** A small marker at the top right of each comment on a PDF page; tapping it opens the Comments panel. */
    private val pins = PageOverlay("review.pins", Order.LATE) {
        val items by remember(doc) { Review.pdfItems(doc) }.collectAsState()
        val nav = LocalNavigator.current
        val density = LocalDensity.current
        val half = with(density) { 11.dp.toPx() }
        Box {
            for (item in items) {
                if (item.page != pageIndex || (item.text.isEmpty() && item.type != "Text")) continue
                val at = pageToView(item.bounds.right, item.bounds.top)
                Box(
                    Modifier
                        .offset { IntOffset((at.x - half / 2).toInt(), (at.y - half * 1.6f).toInt()) }
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(if (item.resolved) Color(0xFFB0B0B0) else Color(0xFFFFC21A))
                        .border(1.dp, Color(0x55000000), CircleShape)
                        .clickable { nav.openPanel("comments") },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = "Comment", tint = Color(0xFF3A2E00),
                        modifier = Modifier.size(13.dp))
                }
            }
        }
    }
}
