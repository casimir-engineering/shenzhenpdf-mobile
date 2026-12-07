package com.intuition.shenzhenpdf.core.doc

import android.net.Uri
import com.intuition.shenzhenpdf.core.viewer.DocTarget
import com.intuition.shenzhenpdf.core.viewer.DocViewer
import kotlinx.coroutines.flow.StateFlow

/**
 * The open tabs, the split, and recent documents. Implemented by `:app`'s shell; reached through
 * [com.intuition.shenzhenpdf.core.AppGraph.workspace]. Everything that opens or closes documents for the person
 * (the UI, Friends, AI agents) goes through here, so the screen always shows what happened.
 */
interface Workspace {
    /** Open tabs, in strip order. */
    val tabs: StateFlow<List<OpenDoc>>

    /** The tab in the focused pane, or null on the home screen. */
    val active: StateFlow<OpenDoc?>

    /** When split: the tab shown in the other pane; null when not split. */
    val secondary: StateFlow<OpenDoc?>

    val recents: StateFlow<List<RecentDoc>>

    /**
     * Opens [uri] (file: or content:) and returns its tab. If the document is already open its tab is focused:
     * one document is never in two tabs (two tabs saving into one PDF could damage it), so [newTab] is ignored. [target] moves to a page/heading/quote once shown. [inOtherPane] opens it in the second
     * pane (splitting the window if needed). [background] opens it without taking focus (agents use this).
     */
    suspend fun open(
        uri: Uri,
        target: DocTarget? = null,
        newTab: Boolean = false,
        inOtherPane: Boolean = false,
        background: Boolean = false,
    ): OpenDoc

    fun focus(doc: OpenDoc)
    fun close(doc: OpenDoc)

    /** The live viewer of a tab, once it has been created (it is created when the tab is first shown or opened). */
    fun viewer(doc: OpenDoc): DocViewer?

    /** Shows two tabs side by side (or one above the other on a tall window); null [second] ends the split. */
    fun split(first: OpenDoc, second: OpenDoc?)

    fun forgetRecent(key: String)
}
