package com.intuition.shenzhenpdf.agents

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SmartToy
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.feature.BackgroundService
import com.intuition.shenzhenpdf.core.feature.Feature
import com.intuition.shenzhenpdf.core.feature.Order
import com.intuition.shenzhenpdf.core.feature.Overlay
import com.intuition.shenzhenpdf.core.feature.SettingsPage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow

/**
 * Entry point of the `:agents` module: AI apps working with the person's documents, each approved on the device
 * (SZ Files' docs/AI-ACCESS.md, same four ways in). Tools: [Tools].
 */
object AgentsFeature : Feature {
    override val id = "agents"
    const val PAGE_ID = "agents"

    override fun onStart(app: AppGraph) {
        Store.init(app.context)
        // Same as [Service] (idempotent), in case the shell has not started services: AI access the person turned on
        // must come back after the app restarts.
        app.scope.launch { delay(1500); AiAccess.start(app.context) }
    }

    override fun settingsPages() = listOf(
        SettingsPage(PAGE_ID, "AI access", order = Order.LATE, icon = Icons.Outlined.SmartToy,
            summary = "Which AI apps can use your documents") { AiAccessPage() },
    )

    override fun overlays() = listOf(Overlay("agents/approval") { AgentsOverlay() })

    override fun services(): List<BackgroundService> = listOf(Service)

    /** Starts AI access after the first frame; it then runs whatever connection kinds are on. */
    private object Service : BackgroundService {
        override val id = "agents"
        private val _running = MutableStateFlow(false)
        override val running: StateFlow<Boolean> = _running
        override fun start(app: AppGraph) {
            AiAccess.start(app.context)
            _running.value = true
        }
        override fun stop() { _running.value = false }
    }
}
