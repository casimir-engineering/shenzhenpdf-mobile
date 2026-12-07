package com.intuition.shenzhenpdf.core.viewer

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Makes viewers for some kinds of document. `:pdf` registers one for [DocKind.PDF] (and images), `:markdown` one
 * for [DocKind.MARKDOWN] and [DocKind.TEXT]. Contributed through [com.intuition.shenzhenpdf.core.feature.Feature.viewers].
 */
interface DocViewerFactory {
    val kinds: Set<DocKind>
    /** Called on the main thread; open the document lazily (in [DocViewer.Content] or a coroutine), never block. */
    fun create(doc: OpenDoc): DocViewer
}

/**
 * One tab's viewer. The shell draws [Content] in the pane, its own chrome around it (tabs, toolbar, search bar,
 * side panels) and talks to the viewer only through this interface; features and AI agents do the same.
 */
interface DocViewer {
    val doc: OpenDoc

    /** The document itself, filling the pane. The viewer handles scrolling, zoom, links and text selection. */
    @Composable
    fun Content(modifier: Modifier)

    /** Null while loading; an error message the person can read if the document cannot be shown. */
    val state: StateFlow<ViewerState>

    /** Where the person is. Updated as they scroll (throttled is fine). */
    val position: StateFlow<DocPosition>

    /** Chapters / headings, for the Outline panel; empty when the document has none. */
    val outline: StateFlow<List<OutlineItem>>

    /** Moves to [target]; [highlight] also marks the passage for a moment (search results, agents, comments). */
    fun goTo(target: DocTarget, highlight: Boolean = false)

    /**
     * Searches the document. Emits growing results as they are found (a 2,000-page PDF must show its first matches
     * at once); completes when done. The viewer also highlights every match on the page while results are shown.
     */
    fun search(query: String, matchCase: Boolean = false): Flow<SearchProgress>

    /** Marks result [index] of the last search as the current one and moves to it. */
    fun showSearchResult(index: Int)

    /** Removes search highlights. */
    fun clearSearch()

    /** The current text selection, or null. */
    val selection: StateFlow<DocSelection?>

    fun clearSelection()

    /** Page count for paged documents (PDF, and Markdown laid out as pages); null for flowing text. */
    val pageCount: StateFlow<Int?>

    /** The text of one page (0-based), or of the whole document when [page] is null. For agents and Translate. */
    suspend fun text(page: Int? = null): String

    /**
     * A picture of page [page] (0-based; flowing documents: the screenful at that index) [widthPx] wide, with
     * annotations. For thumbnails, the tab preview and agents' screenshots. Null if it cannot be drawn.
     */
    suspend fun renderPage(page: Int, widthPx: Int): Bitmap?

    /** Releases memory and native handles. The tab is gone. */
    fun close()

    /** Ctrl+= / Ctrl+- / Ctrl+0 and the tablet's zoom buttons: [step] +1 zooms in, -1 out, 0 back to the
     *  default (PDF: fit width; text: the text size setting's step). Default: nothing. */
    fun zoomBy(step: Int) {}
}

sealed interface ViewerState {
    data object Loading : ViewerState
    data object Ready : ViewerState
    /** [needsPassword]: show a password field and call [PasswordCapable.unlock]. */
    data class Failed(val message: String, val needsPassword: Boolean = false) : ViewerState
}

/** A viewer that can open password-protected documents. */
interface PasswordCapable {
    suspend fun unlock(password: String): Boolean
}

/** Where to go in a document. */
sealed interface DocTarget {
    /** 0-based page; [yFraction] from the top of the page (0..1). */
    data class Page(val index: Int, val yFraction: Float = 0f) : DocTarget
    /** A heading, matched like the desktop's `szpdf open --heading` (case-insensitive, words in order). */
    data class Heading(val text: String) : DocTarget
    /** 1-based source line (Markdown and text). */
    data class Line(val line: Int) : DocTarget
    /** Words as the reader shows them; [occurrence] picks one when they occur several times. */
    data class Quote(val text: String, val occurrence: Int = 0) : DocTarget
    /** A position saved by [DocPosition.toResume]. */
    data class Resume(val token: String) : DocTarget
}

data class DocPosition(
    /** 0-based current page (or screenful). */
    val page: Int = 0,
    /** Total pages, when paged. */
    val pageCount: Int? = null,
    /** Heading path of what is at the top of the screen, outermost first. */
    val headingPath: List<String> = emptyList(),
    /** 0..1 through the document. */
    val fraction: Float = 0f,
    val zoom: Float = 1f,
    /** Opaque token that restores this exact place and zoom via [DocTarget.Resume]. */
    val toResume: String = "",
)

data class OutlineItem(
    val title: String,
    val level: Int,
    val target: DocTarget,
    /** 0-based page where known, shown at the right of the row. */
    val page: Int? = null,
)

data class SearchProgress(
    val results: List<SearchResult>,
    val done: Boolean,
)

data class SearchResult(
    /** Text around the match, with the match itself between [matchStart] and [matchEnd]. */
    val context: String,
    val matchStart: Int,
    val matchEnd: Int,
    /** 0-based page, when paged. */
    val page: Int? = null,
    /** The chapter or heading the match is under, for grouping. */
    val heading: String? = null,
)

/**
 * Selected text, with enough to anchor a comment or highlight on it. PDF: [page] and [quads] (page points, origin
 * top-left). Markdown/text: [line] (1-based source line of the block), [headingPath], and the words around it.
 */
data class DocSelection(
    val text: String,
    val page: Int? = null,
    val quads: List<RectF> = emptyList(),
    val line: Int? = null,
    val headingPath: List<String> = emptyList(),
    val contextBefore: String = "",
    val contextAfter: String = "",
)
