package com.intuition.shenzhenpdf.pdf

import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.settings.CoreSettings
import com.intuition.shenzhenpdf.core.settings.Setting
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

object PdfSettings {
    /** Pages side by side, one screen each, turned by swiping. Unset: on with e-ink mode, else off. */
    val pageByPage = Setting.bool("pdf.pageByPage", false)

    /** Pages drawn inverted (light text on dark). */
    val nightMode = Setting.bool("pdf.nightMode", false)

    /** [pageByPage] as it applies now: its own value once set, else the e-ink mode. */
    fun pageByPageFlow(): Flow<Boolean> = AppGraph.settings.dataStore.data
        .map { it[pageByPage.key] ?: it[CoreSettings.einkMode.key] ?: false }
        .distinctUntilChanged()
}
