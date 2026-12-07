package com.intuition.shenzhenpdf.pdf

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.feature.ActionContext
import com.intuition.shenzhenpdf.core.feature.DocAction
import kotlinx.coroutines.flow.first
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.feature.Feature
import com.intuition.shenzhenpdf.core.feature.Order
import com.intuition.shenzhenpdf.core.feature.SettingsPage
import com.intuition.shenzhenpdf.core.feature.SidePanel
import com.intuition.shenzhenpdf.core.viewer.DocViewerFactory

object PdfFeature : Feature {
    override val id = "pdf"

    private fun isPdf(doc: OpenDoc?) = doc != null && (doc.ref.kind == DocKind.PDF || doc.ref.kind == DocKind.IMAGE)

    private val panels by lazy {
        listOf(
            SidePanel(
                id = "outline",
                title = "Outline",
                icon = Icons.AutoMirrored.Outlined.List,
                order = Order.EARLY,
                // Offered until the document turns out to have no outline (the app may ask before it has opened).
                available = { doc -> isPdf(doc) && PdfViewer.live[doc!!.id].let { it == null || !it.outlineLoaded || it.outline.value.isNotEmpty() } },
                content = { doc -> doc?.let { PdfViewer.live[it.id] }?.let { OutlinePanel(it) } },
            ),
            SidePanel(
                id = "pages",
                title = "Pages",
                icon = Icons.Outlined.GridView,
                order = Order.EARLY + 10,
                available = { doc -> isPdf(doc) },
                content = { doc -> doc?.let { PdfViewer.live[it.id] }?.let { PagesPanel(it) } },
            ),
        )
    }

    private val settings by lazy {
        listOf(
            SettingsPage(
                id = "pdf",
                title = "PDF pages",
                order = Order.EARLY,
                icon = Icons.Outlined.MenuBook,
                summary = "Page by page, night mode",
                content = { PdfSettingsPage() },
            ),
        )
    }

    /** Night mode (in the toolbar where there is room) and Page by page (overflow), both remembered for every PDF. */
    private val actions: List<DocAction> by lazy {
        listOf(
            object : DocAction {
                override val id = "pdf.nightMode"
                override val title = "Night mode"
                override val icon = Icons.Rounded.DarkMode
                override val order = Order.LATE + 10
                override val prominent = true
                override val checked: @Composable (OpenDoc) -> Boolean =
                    { remember { AppGraph.settings.flow(PdfSettings.nightMode) }.collectAsState(false).value }
                override fun isAvailable(doc: OpenDoc) = isPdf(doc)
                override fun run(context: ActionContext, doc: OpenDoc) = context.launch {
                    AppGraph.settings.set(PdfSettings.nightMode, !AppGraph.settings.get(PdfSettings.nightMode))
                }
            },
            object : DocAction {
                override val id = "pdf.pageByPage"
                override val title = "Page by page"
                override val icon = Icons.Rounded.AutoStories
                override val order = Order.LATE + 20
                override val checked: @Composable (OpenDoc) -> Boolean =
                    { remember { PdfSettings.pageByPageFlow() }.collectAsState(false).value }
                override fun isAvailable(doc: OpenDoc) = isPdf(doc)
                override fun run(context: ActionContext, doc: OpenDoc) = context.launch {
                    AppGraph.settings.set(PdfSettings.pageByPage, !PdfSettings.pageByPageFlow().first())
                }
            },
        )
    }

    override fun docActions(): List<DocAction> = actions
    override fun viewers(): List<DocViewerFactory> = listOf(PdfViewerFactory)
    override fun sidePanels(): List<SidePanel> = panels
    override fun settingsPages(): List<SettingsPage> = settings
}
