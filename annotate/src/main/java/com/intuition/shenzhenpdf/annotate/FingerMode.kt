package com.intuition.shenzhenpdf.annotate

import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.feature.Navigator
import com.intuition.shenzhenpdf.core.settings.CoreSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Whether a finger draws (DESIGN.md § 16 "Finger or pen"): what the person chose in Settings › Annotate › Draw with
 * finger, or, while they never chose, a finger draws until a stylus has been used on this device.
 */
object FingerMode {
    /** The person's own choice, or null while they never made one. */
    val chosen: Flow<Boolean?> = AppGraph.settings.dataStore.data.map { it[CoreSettings.drawWithFinger.key] }.distinctUntilChanged()

    val draws: Flow<Boolean> = combine(chosen, AppGraph.settings.flow(AnnotateSettings.stylusUsed)) { c, used -> c ?: !used }
        .distinctUntilChanged()

    fun set(on: Boolean) { AppGraph.scope.launch { AppGraph.settings.set(CoreSettings.drawWithFinger, on) } }

    /** The first stylus touch on this device: the finger switches to scrolling, unless the person chose. */
    internal suspend fun firstStylus(navigator: Navigator?) {
        val s = AppGraph.settings
        if (s.get(AnnotateSettings.stylusUsed)) return
        s.set(AnnotateSettings.stylusUsed, true)
        if (chosen.first() != null) return
        withContext(Dispatchers.Main) {
            navigator?.showMessage("Your finger now scrolls. Draw with the pen.", "Keep finger drawing") { set(true) }
        }
    }
}
