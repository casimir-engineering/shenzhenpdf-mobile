package com.intuition.shenzhenpdf.annotate

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.HistoryEdu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.intuition.shenzhenpdf.annotate.fill.FillLayer
import com.intuition.shenzhenpdf.annotate.fill.FillState
import com.intuition.shenzhenpdf.annotate.fill.FillToolbar
import com.intuition.shenzhenpdf.annotate.fill.SaveFinalCopy
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.feature.DocAction
import com.intuition.shenzhenpdf.core.feature.DocMode
import com.intuition.shenzhenpdf.core.feature.Feature
import com.intuition.shenzhenpdf.core.feature.Order
import com.intuition.shenzhenpdf.core.feature.SettingsPage
import com.intuition.shenzhenpdf.pdf.PageOverlay
import com.intuition.shenzhenpdf.pdf.PageOverlayScope
import com.intuition.shenzhenpdf.pdf.PdfOverlays

object AnnotateFeature : Feature {
    override val id = "annotate"

    const val MODE_ANNOTATE = "annotate"
    const val MODE_FILL = "fill"

    override fun onStart(app: AppGraph) {
        PdfOverlays.register(PageOverlay("annotate", Order.MIDDLE) { ModeLayer() })
    }

    override fun docModes() = listOf(
        DocMode(
            id = MODE_ANNOTATE,
            title = "Annotate",
            label = "Draw",
            icon = Icons.Rounded.Draw,
            kinds = setOf(DocKind.PDF),
            order = Order.EARLY,
            onExit = { doc -> DocAnnotations.of(doc).run { trayOpen.value = false; flush() } },
            actions = { doc -> UndoRedo(doc) },
            toolbar = { doc -> AnnotateToolbar(doc) },
        ),
        DocMode(
            id = MODE_FILL,
            title = "Fill & Sign",
            label = "Fill & Sign",
            icon = Icons.Rounded.HistoryEdu,
            kinds = setOf(DocKind.PDF),
            order = Order.EARLY + 10,
            autoEnter = { doc -> FillState.hasForm(doc) },
            onExit = { doc -> FillState.of(doc).leave() },
            actions = { doc -> UndoRedo(doc) },
            toolbar = { doc -> FillToolbar(doc) },
        ),
    )

    override fun docActions(): List<DocAction> = listOf(SaveFinalCopy)

    override fun settingsPages() = listOf(
        SettingsPage(
            id = "annotate",
            title = "Annotate",
            order = Order.MIDDLE,
            icon = Icons.Rounded.Draw,
            summary = "Drawing with a finger or a pen",
        ) { AnnotateSettingsPage() },
    )
}

@Composable
private fun PageOverlayScope.ModeLayer() {
    val mode by doc.mode.collectAsState()
    when (mode) {
        AnnotateFeature.MODE_ANNOTATE -> InkLayer()
        AnnotateFeature.MODE_FILL -> FillLayer()
        else -> Unit
    }
}
