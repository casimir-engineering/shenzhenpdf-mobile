package com.intuition.shenzhenpdf

import android.app.Application
import android.os.Build
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.settings.CoreSettings
import com.intuition.shenzhenpdf.core.settings.Setting
import com.intuition.shenzhenpdf.docs.AppDocFiles
import com.intuition.shenzhenpdf.docs.AppWorkspace
import kotlinx.coroutines.launch

/** Settings only the shell uses. */
object AppSettings {
    val keepScreenOn = Setting.bool("keepScreenOn", false)
    /** The first-run screen (All files access) was answered. */
    val firstRunDone = Setting.bool("firstRunDone", false)
    /** E-ink detection ran once (later the person decides in Settings). */
    val einkChecked = Setting.bool("einkChecked", false)
    /** Open a document picks with SZ Files when it is installed (false: Android's file picker). */
    val pickWithSzFiles = com.intuition.shenzhenpdf.core.settings.CoreSettings.pickWithSzFiles
}

class ShenzhenPdfApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppGraph.init(this, debug = BuildConfig.DEBUG || BuildConfig.ID_SUFFIX.isNotEmpty())
        val files = AppDocFiles(this)
        AppGraph.docFiles = files
        AppGraph.workspace = AppWorkspace(this, files)
        AppGraph.loadFeatures()
        AppGraph.scope.launch {
            val s = AppGraph.settings
            if (!s.get(AppSettings.einkChecked)) {
                if (isEinkDevice()) s.set(CoreSettings.einkMode, true)
                s.set(AppSettings.einkChecked, true)
            }
        }
        // Side-by-side test builds (-PidSuffix) are not what people install: no daily update check for them.
        if (BuildConfig.ID_SUFFIX.isEmpty()) com.intuition.updates.Updater.onAppStart(this)
    }

    private var servicesStarted = false

    /** Starts features' background services; called once the first frame is drawn. */
    fun startServices() {
        if (servicesStarted) return
        servicesStarted = true
        for (svc in AppGraph.features.services()) {
            try { svc.start(AppGraph) } catch (t: Throwable) { android.util.Log.e("App", "service ${svc.id} failed to start", t) }
        }
    }

    /** Onyx Boox and other e-ink readers. */
    private fun isEinkDevice(): Boolean {
        val m = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
        return listOf("onyx", "boox", "remarkable", "pocketbook", "hisense e-ink", "bigme", "meebook").any { it in m }
    }
}
