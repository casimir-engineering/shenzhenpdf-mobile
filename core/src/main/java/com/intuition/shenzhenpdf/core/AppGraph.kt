package com.intuition.shenzhenpdf.core

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.intuition.shenzhenpdf.core.doc.DocFiles
import com.intuition.shenzhenpdf.core.doc.Workspace
import com.intuition.shenzhenpdf.core.feature.Feature
import com.intuition.shenzhenpdf.core.feature.FeatureRegistry
import com.intuition.shenzhenpdf.core.review.ReviewService
import com.intuition.shenzhenpdf.core.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * The app's singletons. No DI framework: everything is reached through here.
 * `Application.onCreate` calls [init], sets [docFiles] and [workspace] (`:app`), then [loadFeatures].
 */
@SuppressLint("StaticFieldLeak") // application context only
object AppGraph {
    lateinit var context: Context
        private set

    /** Lives as long as the process; for work that must outlive a screen. Failures don't cancel siblings. */
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val features = FeatureRegistry()
    lateinit var settings: SettingsStore
        private set

    /** Set by `:app`. */
    lateinit var docFiles: DocFiles
    /** Set by `:app`. */
    lateinit var workspace: Workspace
    /** Set by `:review` in its onStart; null until then (comments are then simply not offered). */
    @Volatile
    var review: ReviewService? = null

    /** True for debug and suffixed test builds. */
    var isDebugBuild: Boolean = false
        private set

    fun init(context: Context, debug: Boolean) {
        this.context = context.applicationContext
        isDebugBuild = debug
        settings = SettingsStore(this.context)
    }

    /**
     * Finds every feature declared in the merged manifest (see [Feature]), registers it and runs its
     * [Feature.onStart]. A feature that fails to load is logged and skipped so the rest of the app still works.
     */
    fun loadFeatures() {
        val info = context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
        val meta = info.metaData ?: return
        val names = meta.keySet().filter { meta.getString(it) == FeatureRegistry.MANIFEST_VALUE }.sorted()
        for (name in names) {
            try {
                val cls = Class.forName(name)
                val f = (runCatching { cls.getField("INSTANCE").get(null) }.getOrNull()
                    ?: cls.getDeclaredConstructor().newInstance()) as Feature
                features.register(f)
            } catch (t: Throwable) {
                Log.e("AppGraph", "feature $name failed to load", t)
            }
        }
        for (f in features.all) {
            try { f.onStart(this) } catch (t: Throwable) { Log.e("AppGraph", "feature ${f.id} failed to start", t) }
        }
    }
}
