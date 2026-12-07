package com.intuition.shenzhenpdf

import android.app.Application
import com.intuition.shenzhenpdf.core.AppGraph

class ShenzhenPdfApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppGraph.init(this, debug = BuildConfig.DEBUG || BuildConfig.ID_SUFFIX.isNotEmpty())
        // The shell sets AppGraph.docFiles and AppGraph.workspace here, before features start.
        AppGraph.loadFeatures()
        // Side-by-side test builds (-PidSuffix) are not what people install: no daily update check for them.
        if (BuildConfig.ID_SUFFIX.isEmpty()) com.intuition.updates.Updater.onAppStart(this)
    }
}
