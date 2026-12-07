package com.intuition.shenzhenpdf.annotate

import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.settings.CoreSettings
import com.intuition.shenzhenpdf.pdf.PdfSession
import com.intuition.shenzhenpdf.pdf.PdfSessions
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import com.intuition.shenzhenpdf.core.feature.Navigator
import kotlin.math.roundToInt
import java.util.concurrent.ConcurrentHashMap

/** Something drawn that may not be in the page picture yet; drawn by the overlay until [until] (uptime ms). */
class LiveMark(val mark: Mark, @Volatile var until: Long = Long.MAX_VALUE)

/**
 * Annotate's state for one open PDF: the tool, live marks, and undo/redo. Every change to the PDF goes through
 * one queue, so annotations are written in the order they were drawn; the file is saved whenever the queue
 * empties.
 */
class DocAnnotations(val doc: OpenDoc) {
    val tool = MutableStateFlow(Tool.PEN)
    val penColor = MutableStateFlow(AnnotateSettings.penColor.default)
    val penWidth = MutableStateFlow(AnnotateSettings.penWidth.default / 100f)
    val highlightColor = MutableStateFlow(AnnotateSettings.highlightColor.default)
    val highlightWidth = MutableStateFlow(AnnotateSettings.highlightWidth.default / 100f)
    /** The shape the Shapes tool draws. */
    val shape = MutableStateFlow(Tool.RECT)
    /** The phone's colour/width tray is open. */
    val trayOpen = MutableStateFlow(false)
    /** For the first-stylus message; set by the tool bar. */
    @Volatile var navigator: Navigator? = null

    fun setPenColor(c: Int) { penColor.value = c; remember(AnnotateSettings.penColor, c) }
    fun setPenWidth(w: Float) { penWidth.value = w; remember(AnnotateSettings.penWidth, (w * 100).roundToInt()) }
    fun setHighlightColor(c: Int) { highlightColor.value = c; remember(AnnotateSettings.highlightColor, c) }
    fun setHighlightWidth(w: Float) { highlightWidth.value = w; remember(AnnotateSettings.highlightWidth, (w * 100).roundToInt()) }
    fun setShape(t: Tool) {
        shape.value = t; tool.value = t
        remember(AnnotateSettings.shape, t.name)
    }
    private fun <T> remember(s: com.intuition.shenzhenpdf.core.settings.Setting<T>, v: T) {
        AppGraph.scope.launch { AppGraph.settings.set(s, v) }
    }

    /** Marks drawn per page that the page picture may not show yet. */
    val live = mutableStateMapOf<Int, SnapshotStateList<LiveMark>>()

    val canUndo = MutableStateFlow(false)
    val canRedo = MutableStateFlow(false)

    /** Where each visible page is in the host view (Boox raw drawing maps pen points with it). */
    val pageBoxes = ConcurrentHashMap<Int, PageBox>()
    val pageBoxesVersion = MutableStateFlow(0)
    /** Areas over the pages that are not for drawing (the tool bar). */
    val excludeRects: MutableList<android.graphics.Rect> = java.util.concurrent.CopyOnWriteArrayList()

    fun setPageBox(page: Int, box: PageBox?) {
        val old = pageBoxes[page]
        if (old == box) return
        if (box == null) pageBoxes.remove(page) else pageBoxes[page] = box
        pageBoxesVersion.value++
    }

    /** Uptime of the last stylus event anywhere on this document (palm rejection). */
    @Volatile var lastStylus = 0L
    fun stylusSeen() {
        lastStylus = SystemClock.uptimeMillis()
        if (!stylusKnown) {
            stylusKnown = true
            AppGraph.scope.launch { FingerMode.firstStylus(navigator) }
        }
    }
    @Volatile private var stylusKnown = false
    fun palmActive() = SystemClock.uptimeMillis() - lastStylus < 600

    /** Annotations written this session, by /NM, so undo of an erase can rewrite them exactly. */
    private val known = ConcurrentHashMap<String, Mark>()

    private sealed interface Action {
        val page: Int
        class Added(override val page: Int, val name: String, val mark: Mark) : Action
        class Erased(override val page: Int, val snaps: MutableList<PdfWriter.Snapshot>) : Action
        class Moved(override val page: Int, val name: String, val from: FloatArray, val to: FloatArray) : Action
    }

    private val undo = ArrayList<Action>()
    private val redo = ArrayList<Action>()
    private val queue = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        AppGraph.scope.launch {
            val s = AppGraph.settings
            penColor.value = s.get(AnnotateSettings.penColor)
            penWidth.value = s.get(AnnotateSettings.penWidth) / 100f
            highlightColor.value = s.get(AnnotateSettings.highlightColor)
            highlightWidth.value = s.get(AnnotateSettings.highlightWidth) / 100f
            shape.value = runCatching { Tool.valueOf(s.get(AnnotateSettings.shape)) }.getOrNull()?.takeIf { it.isShape } ?: Tool.RECT
            if (s.get(AnnotateSettings.stylusUsed)) stylusKnown = true
        }
        AppGraph.scope.launch {
            for (op in queue) {
                try { op() } catch (t: Throwable) { Log.e("Annotate", "annotation change failed", t) }
                if (queue.isEmpty) {
                    try { session()?.save() } catch (t: Throwable) { Log.e("Annotate", "save failed", t) }
                }
            }
        }
    }

    fun session(): PdfSession? = PdfSessions.of(doc)

    private fun post(op: suspend () -> Unit) { queue.trySend(op) }

    private fun updateFlags() {
        synchronized(undo) {
            canUndo.value = undo.isNotEmpty()
            canRedo.value = redo.isNotEmpty()
        }
    }

    private fun push(a: Action) {
        synchronized(undo) { undo += a; redo.clear() }
        updateFlags()
    }

    private fun liveOn(page: Int) = live.getOrPut(page) { mutableStateListOf() }

    /** Shows [lm] until the page picture has been redrawn with it. */
    private fun expire(page: Int, lm: LiveMark) {
        lm.until = SystemClock.uptimeMillis() + 1200
        AppGraph.scope.launch {
            delay(1300)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { live[page]?.remove(lm) }
        }
    }

    /** Writes [mark] on [page] (0-based) as an annotation. Call on the main thread. */
    fun add(page: Int, mark: Mark, keepLive: Boolean = true): String {
        val lm = LiveMark(mark)
        if (keepLive) liveOn(page).add(lm)
        val name = PdfWriter.newName()
        post {
            val s = session() ?: return@post
            val m = if (mark is Mark.Ink && mark.opacity < 1f && mark.strokes.size == 1) {
                // Highlighter over text becomes a real text highlight.
                s.usePdf { PdfWriter.textUnder(it, page, mark.strokes[0]) }
                    ?.let { Mark.Highlight(it, mark.color) } ?: mark
            } else mark
            val author = author()
            s.usePdf { PdfWriter.write(it, page, m, author, name) }
            known[name] = m
            push(Action.Added(page, name, m))
            s.invalidate(page)
            expire(page, lm)
        }
        return name
    }

    private var erasing: Action.Erased? = null

    /** Starts one eraser gesture: everything it removes is undone together. */
    fun beginErase(page: Int) { post { erasing = Action.Erased(page, ArrayList()) } }

    fun eraseAt(page: Int, x: Float, y: Float, tol: Float) {
        post {
            val s = session() ?: return@post
            val e = erasing?.takeIf { it.page == page } ?: Action.Erased(page, ArrayList()).also { erasing = it }
            val snaps = s.usePdf { pdf ->
                val names = PdfWriter.hit(pdf, page, x, y, tol)
                if (names.isEmpty()) emptyList() else PdfWriter.delete(pdf, page, names, known)
            } ?: emptyList()
            if (snaps.isNotEmpty()) {
                e.snaps += snaps
                s.invalidate(page)
            }
        }
    }

    fun endErase() {
        post {
            val e = erasing ?: return@post
            erasing = null
            if (e.snaps.isNotEmpty()) push(e)
        }
    }

    /** Removes everything the eraser could erase on [page] (drawings, highlights, text boxes, signatures), as one
     *  undo step. */
    fun clearPage(page: Int) {
        post {
            val s = session() ?: return@post
            val snaps = s.usePdf { pdf ->
                val names = PdfWriter.erasable(pdf, page)
                if (names.isEmpty()) emptyList() else PdfWriter.delete(pdf, page, names, known)
            } ?: emptyList()
            if (snaps.isEmpty()) return@post
            push(Action.Erased(page, snaps.toMutableList()))
            s.invalidate(page)
            afterUndoRedo(Action.Erased(page, ArrayList()))
        }
    }

    /** Deletes one annotation (a placed signature or text) as an undo step. */
    fun delete(page: Int, name: String) {
        post {
            val s = session() ?: return@post
            val snaps = s.usePdf { PdfWriter.delete(it, page, listOf(name), known) } ?: emptyList()
            if (snaps.isEmpty()) return@post
            push(Action.Erased(page, snaps.toMutableList()))
            s.invalidate(page)
            afterUndoRedo(Action.Erased(page, ArrayList()))
        }
    }

    /** Moves/resizes an annotation placed this session; [from] and [to] are page rectangles. */
    fun move(page: Int, name: String, from: FloatArray, to: FloatArray) {
        post {
            val s = session() ?: return@post
            s.usePdf { PdfWriter.setRect(it, page, name, to) }
            push(Action.Moved(page, name, from, to))
            s.invalidate(page)
        }
    }

    fun undo() = post {
        val a = synchronized(undo) { undo.removeLastOrNull() } ?: return@post
        val s = session() ?: return@post
        val author = author()
        when (a) {
            is Action.Added -> s.usePdf { PdfWriter.delete(it, a.page, listOf(a.name), known) }
            is Action.Erased -> s.usePdf { PdfWriter.restore(it, a.page, a.snaps, author) }
            is Action.Moved -> s.usePdf { PdfWriter.setRect(it, a.page, a.name, a.from) }
        }
        synchronized(undo) { redo += a }
        updateFlags()
        s.invalidate(a.page)
        afterUndoRedo(a)
    }

    fun redo() = post {
        val a = synchronized(undo) { redo.removeLastOrNull() } ?: return@post
        val s = session() ?: return@post
        val author = author()
        when (a) {
            is Action.Added -> s.usePdf { PdfWriter.write(it, a.page, a.mark, author, a.name) }
            is Action.Erased -> s.usePdf { pdf ->
                val again = PdfWriter.delete(pdf, a.page, a.snaps.map { it.name }, known)
                a.snaps.clear(); a.snaps += again
            }
            is Action.Moved -> s.usePdf { PdfWriter.setRect(it, a.page, a.name, a.to) }
        }
        synchronized(undo) { undo += a }
        updateFlags()
        s.invalidate(a.page)
        afterUndoRedo(a)
    }

    /** Called after undo/redo so Fill & Sign can forget or bring back what it placed. */
    @Volatile var onUndoRedo: ((page: Int) -> Unit)? = null
    private fun afterUndoRedo(a: Action) { onUndoRedo?.invoke(a.page) }

    /** Runs [block] in the change queue (after everything drawn before it). */
    fun enqueue(block: suspend () -> Unit) = post(block)

    /** Saves now (leaving the mode); waits for the queue to drain first. */
    suspend fun flush() {
        val done = kotlinx.coroutines.CompletableDeferred<Unit>()
        post { done.complete(Unit) }
        done.await()
    }

    companion object {
        private val map = ConcurrentHashMap<String, DocAnnotations>()
        fun of(doc: OpenDoc): DocAnnotations = map.getOrPut(doc.id) { DocAnnotations(doc) }

        suspend fun author(): String {
            val n = AppGraph.settings.get(CoreSettings.authorName)
            if (n.isNotBlank()) return n
            return runCatching {
                Settings.Global.getString(AppGraph.context.contentResolver, Settings.Global.DEVICE_NAME)
            }.getOrNull() ?: android.os.Build.MODEL
        }
    }
}
