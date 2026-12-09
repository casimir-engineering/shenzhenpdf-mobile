package com.intuition.shenzhenpdf

import android.content.Context
import android.content.Intent

/** SZ Files, when installed: the file picker, and Show in SZ Files. */
object SzFilesPicker {
    const val PACKAGE = "com.intuition.szfiles"
    /** Absolute paths of the picked documents, in the order of the returned URIs. */
    const val EXTRA_PATHS = "com.intuition.szfiles.extra.PATHS"

    /**
     * SZ Files beside this build: a test build (com.intuition.shenzhenpdf.<suffix>) pairs with SZ Files' test build
     * of the same suffix, as Friends pairs them; a release with the release.
     */
    fun packageFor(context: Context): String {
        val suffix = context.packageName.removePrefix("com.intuition.shenzhenpdf").removePrefix(".")
        return if (suffix.isEmpty()) PACKAGE else "$PACKAGE.$suffix"
    }

    fun installed(context: Context): Boolean =
        runCatching { context.packageManager.getPackageInfo(packageFor(context), 0) }.isSuccess

    /** The intent that picks [types] in SZ Files, or null when SZ Files isn't there or doesn't pick documents. */
    fun intent(context: Context, types: Array<String>): Intent? {
        if (!installed(context)) return null
        val pkg = packageFor(context)
        for (action in listOf(Intent.ACTION_OPEN_DOCUMENT, Intent.ACTION_GET_CONTENT)) {
            val intent = Intent(action).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, types).setPackage(pkg)
            val found = intent.resolveActivity(context.packageManager)
            if (found != null && found.packageName == pkg) return intent
        }
        return null
    }

    /** One photo chosen in SZ Files (read once, not kept), or null when SZ Files isn't there. */
    fun photoIntent(context: Context): Intent? {
        if (!installed(context)) return null
        val pkg = packageFor(context)
        val intent = Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*").setPackage(pkg)
        return intent.takeIf { it.resolveActivity(context.packageManager)?.packageName == pkg }
    }

    const val ACTION_SHOW_FILE = "com.intuition.szfiles.action.SHOW_FILE"
    const val EXTRA_PATH = "com.intuition.szfiles.extra.PATH"

    /** Opens SZ Files at [path]'s folder with it selected; null when there is no real file or SZ Files can't. */
    fun showIntent(context: Context, path: String?): Intent? {
        path ?: return null
        val pkg = packageFor(context)
        val intent = Intent(ACTION_SHOW_FILE).setPackage(pkg).putExtra(EXTRA_PATH, path)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return intent.takeIf { it.resolveActivity(context.packageManager)?.packageName == pkg }
    }
}
