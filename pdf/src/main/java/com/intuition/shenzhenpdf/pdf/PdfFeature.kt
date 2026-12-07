package com.intuition.shenzhenpdf.pdf

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.MenuBook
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

    override fun viewers(): List<DocViewerFactory> = listOf(PdfViewerFactory)
    override fun sidePanels(): List<SidePanel> = panels
    override fun settingsPages(): List<SettingsPage> = settings
}
