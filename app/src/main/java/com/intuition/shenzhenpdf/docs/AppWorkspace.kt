package com.intuition.shenzhenpdf.docs

import android.content.Context
import android.net.Uri
import android.util.Log
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.doc.DocRef
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.doc.RecentDoc
import com.intuition.shenzhenpdf.core.doc.Workspace
import com.intuition.shenzhenpdf.core.viewer.DocTarget
import com.intuition.shenzhenpdf.core.viewer.DocViewer
import com.intuition.shenzhenpdf.core.viewer.ViewerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * What the window shows: the tab in pane 0, the tab in pane 1 (non-null = split), which pane has focus, and
 * whether the home screen covers the panes.
 */
data class PaneLayout(
    val first: String? = null,
    val second: String? = null,
    val focused: Int = 0,
    val home: Boolean = true,
) {
    val split: Boolean get() = first != null && second != null
    fun pane(i: Int): String? = if (i == 0) first else second
    fun focusedId(): String? = pane(focused)
}

/**
 * Tabs, the split and recent documents. All state changes happen on the main thread; [open] may be called from
 * anywhere. Recents and the open tabs (with where each one was) are kept in `files/` and come back on restart.
 */
class AppWorkspace(private val context: Context, private val files: AppDocFiles) : Workspace {
    private val _tabs = MutableStateFlow<List<OpenDoc>>(emptyList())
    override val tabs: StateFlow<List<OpenDoc>> = _tabs

    private val _layout = MutableStateFlow(PaneLayout())
    val layout: StateFlow<PaneLayout> = _layout

    override val active: StateFlow<OpenDoc?> = combine(_tabs, _layout) { t, l ->
        if (l.home) null else t.firstOrNull { it.id == l.focusedId() }
    }.stateIn(AppGraph.scope, SharingStarted.Eagerly, null)

    override val secondary: StateFlow<OpenDoc?> = combine(_tabs, _layout) { t, l ->
        if (l.home || !l.split) null else t.firstOrNull { it.id == l.pane(1 - l.focused) }
    }.stateIn(AppGraph.scope, SharingStarted.Eagerly, null)

    private val _recents = MutableStateFlow<List<RecentDoc>>(emptyList())
    override val recents: StateFlow<List<RecentDoc>> = _recents

    /** How far through each recent document the person got (0..1), by key. */
    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val progress: StateFlow<Map<String, Float>> = _progress

    /** PDFs and Markdown files on the device, for the home screen. */
    val device = DeviceDocs(context)

    private val viewers = HashMap<String, DocViewer>()
    private val trackers = HashMap<String, Job>()
    /** Where each tab was last, as DocPosition.toResume, for the session file. */
    private val resumes = HashMap<String, String>()
    private var nextId = 1

    private val recentsFile = File(context.filesDir, "recents.json")
    private val sessionFile = File(context.filesDir, "session.json")
    private val saveLock = Mutex()

    init {
        _recents.value = loadRecents()
        @OptIn(FlowPreview::class)
        AppGraph.scope.launch { combine(_tabs, _layout) { _, _ -> }.debounce(300).collect { saveSession() } }
    }

    fun tab(id: String?): OpenDoc? = _tabs.value.firstOrNull { it.id == id }

    // ---- Opening ----

    override suspend fun open(
        uri: Uri,
        target: DocTarget?,
        newTab: Boolean,
        inOtherPane: Boolean,
        background: Boolean,
    ): OpenDoc = openLock.withLock {
        // One open at a time, after the last session is back: the same document asked for twice at once (an intent
        // delivered to onCreate and onNewIntent, a double tap) then finds the first tab instead of making a second.
        withContext(Dispatchers.Main) { restore() }
        openLocked(uri, target, newTab, inOtherPane, background)
    }

    private val openLock = Mutex()
    private val restoreDone = kotlinx.coroutines.CompletableDeferred<Unit>()

    private suspend fun openLocked(
        uri: Uri,
        target: DocTarget?,
        newTab: Boolean,
        inOtherPane: Boolean,
        background: Boolean,
    ): OpenDoc {
        val ref = files.resolve(uri)
        // One document, one tab, even when asked for a new one: two tabs saving into one PDF could damage it.
        run {
            val existing = withContext(Dispatchers.Main) { _tabs.value.firstOrNull { it.ref.key == ref.key } }
            if (existing != null) {
                withContext(Dispatchers.Main) {
                    if (inOtherPane) showInOtherPane(existing, focus = !background)
                    else if (!background) focus(existing)
                    touchRecent(existing.ref)
                }
                target?.let { goToWhenReady(existing, it) }
                return existing
            }
        }
        val file = files.localFile(ref)
        val doc = withContext(Dispatchers.Main) {
            val doc = OpenDoc("t${nextId++}", ref, file)
            addTab(doc)
            when {
                inOtherPane -> showInOtherPane(doc, focus = !background)
                background -> if (_layout.value.focusedId() == null) _layout.value = _layout.value.copy(first = doc.id, focused = 0)
                else -> show(doc)
            }
            touchRecent(ref)
            doc
        }
        AppGraph.scope.launch { autoEnterMode(doc) }
        target?.let { goToWhenReady(doc, it) }
        return doc
    }

    private fun addTab(doc: OpenDoc) {
        val list = _tabs.value.toMutableList()
        val at = list.indexOfFirst { it.id == _layout.value.focusedId() }
        if (at >= 0) list.add(at + 1, doc) else list.add(doc)
        viewerFor(doc)
        _tabs.value = list
    }

    /** Creates the tab's viewer if a feature can show its kind. Main thread. */
    private fun viewerFor(doc: OpenDoc): DocViewer? {
        viewers[doc.id]?.let { return it }
        val factory = AppGraph.features.viewers().firstOrNull { doc.ref.kind in it.kinds }
            ?: AppGraph.features.viewers().firstOrNull { doc.ref.kind == DocKind.IMAGE && DocKind.PDF in it.kinds }
            ?: return null
        val v = try { factory.create(doc) } catch (t: Throwable) {
            Log.e("Workspace", "viewer for ${doc.ref.name} failed", t); return null
        }
        viewers[doc.id] = v
        @OptIn(FlowPreview::class)
        trackers[doc.id] = AppGraph.scope.launch(Dispatchers.Main) {
            v.position.sample(1000).collect { p ->
                if (p.toResume.isNotEmpty()) resumes[doc.id] = p.toResume
                val fraction = if (p.pageCount != null && p.pageCount!! > 1) p.page.toFloat() / (p.pageCount!! - 1) else p.fraction
                _progress.value = _progress.value + (doc.ref.key to fraction.coerceIn(0f, 1f))
                updateRecent(doc.ref.key) { it.copy(resume = p.toResume.ifEmpty { it.resume }) }
                saveSession()
            }
        }
        return v
    }

    private suspend fun autoEnterMode(doc: OpenDoc) {
        val modes = AppGraph.features.docModes().filter { doc.ref.kind in it.kinds }
        for (m in modes) {
            val yes = runCatching { m.autoEnter(doc) }.getOrDefault(false)
            if (yes && doc.mode.value == null) { doc.mode.value = m.id; break }
        }
    }

    private fun goToWhenReady(doc: OpenDoc, target: DocTarget) {
        AppGraph.scope.launch(Dispatchers.Main) {
            val v = viewers[doc.id] ?: return@launch
            val s = withTimeoutOrNull(30_000) { v.state.first { it !is ViewerState.Loading } }
            if (s is ViewerState.Ready) v.goTo(target, highlight = target !is DocTarget.Resume)
        }
    }

    // ---- Panes ----

    /** Shows [doc] in the focused pane (or focuses the pane already showing it). */
    fun show(doc: OpenDoc) {
        val l = _layout.value
        _layout.value = when (doc.id) {
            l.first -> l.copy(focused = 0, home = false)
            l.second -> l.copy(focused = 1, home = false)
            else -> if (l.focused == 1 && l.second != null) l.copy(second = doc.id, home = false)
            else l.copy(first = doc.id, focused = 0, home = false)
        }
    }

    fun showInOtherPane(doc: OpenDoc, focus: Boolean = true) {
        val l = _layout.value
        val current = l.focusedId()
        _layout.value = when {
            current == null || current == doc.id && !l.split -> l.copy(first = doc.id, focused = 0, home = false)
            l.split -> {
                val other = 1 - l.focused
                val n = if (other == 0) l.copy(first = doc.id) else l.copy(second = doc.id)
                n.copy(focused = if (focus) other else l.focused, home = false)
            }
            else -> l.copy(first = current, second = doc.id, focused = if (focus) 1 else 0, home = false)
        }
    }

    fun focusPane(i: Int) {
        val l = _layout.value
        if (l.pane(i) != null && l.focused != i) _layout.value = l.copy(focused = i)
    }

    fun showHome() { _layout.value = _layout.value.copy(home = true) }

    fun hideHome() {
        val l = _layout.value
        if (l.focusedId() != null) _layout.value = l.copy(home = false)
        else _tabs.value.firstOrNull()?.let { show(it) }
    }

    /** Pane sizes: fraction of the first pane. */
    val splitFraction = MutableStateFlow(0.5f)

    override fun focus(doc: OpenDoc) = show(doc)

    override fun close(doc: OpenDoc) {
        val list = _tabs.value
        val idx = list.indexOfFirst { it.id == doc.id }
        if (idx < 0) return
        val rest = list.filter { it.id != doc.id }
        val l = _layout.value
        var n = l
        if (l.split && (l.first == doc.id || l.second == doc.id)) {
            n = PaneLayout(first = if (l.first == doc.id) l.second else l.first, focused = 0, home = l.home)
        } else if (l.first == doc.id) {
            val next = rest.getOrNull(idx) ?: rest.getOrNull(idx - 1)
            n = if (next != null) l.copy(first = next.id) else PaneLayout(home = true)
        }
        _layout.value = n
        _tabs.value = rest
        trackers.remove(doc.id)?.cancel()
        resumes.remove(doc.id)
        val v = viewers.remove(doc.id)
        val modeId = doc.mode.value
        AppGraph.scope.launch {
            if (modeId != null) AppGraph.features.docModes().firstOrNull { it.id == modeId }?.let { m ->
                runCatching { m.onExit(doc) }
            }
            if (doc.dirty.value) runCatching { files.commit(doc) }
            withContext(Dispatchers.Main) { runCatching { v?.close() } }
        }
    }

    override fun viewer(doc: OpenDoc): DocViewer? = viewers[doc.id] ?: viewerFor(doc)

    override fun split(first: OpenDoc, second: OpenDoc?) {
        _layout.value = if (second == null || second.id == first.id) PaneLayout(first = first.id, focused = 0, home = false)
        else PaneLayout(first = first.id, second = second.id, focused = 0, home = false)
    }

    fun unsplit() {
        val l = _layout.value
        if (l.split) _layout.value = PaneLayout(first = l.focusedId(), focused = 0, home = l.home)
    }

    fun moveTab(doc: OpenDoc, to: Int) {
        val list = _tabs.value.toMutableList()
        if (!list.remove(doc)) return
        list.add(to.coerceIn(0, list.size), doc)
        _tabs.value = list
    }

    // ---- Recents ----

    override fun forgetRecent(key: String) {
        _recents.value = _recents.value.filter { it.ref.key != key }
        saveRecents()
    }

    private fun touchRecent(ref: DocRef) {
        val old = _recents.value.firstOrNull { it.ref.key == ref.key }
        val item = RecentDoc(ref, System.currentTimeMillis(), old?.resume, old?.thumbnail)
        _recents.value = (listOf(item) + _recents.value.filter { it.ref.key != ref.key }).take(MAX_RECENTS)
        saveRecents()
        refreshThumbnail(ref)
    }

    /** Makes the recent's first-page picture once the document has had time to open. */
    fun refreshThumbnail(ref: DocRef, delayMs: Long = 1500) {
        AppGraph.scope.launch {
            kotlinx.coroutines.delay(delayMs)
            val f = DocPreviews.thumbnail(ref) ?: return@launch
            withContext(Dispatchers.Main) { updateRecent(ref.key) { it.copy(thumbnail = f) } }
        }
    }

    fun updateRecent(key: String, change: (RecentDoc) -> RecentDoc) {
        _recents.value = _recents.value.map { if (it.ref.key == key) change(it) else it }
        saveRecents()
    }

    private fun saveRecents() {
        val snapshot = _recents.value
        val prog = _progress.value
        AppGraph.scope.launch(Dispatchers.IO) {
            saveLock.withLock {
                val arr = JSONArray()
                snapshot.forEach { r ->
                    arr.put(refJson(r.ref).put("openedAt", r.openedAt).put("resume", r.resume ?: "")
                        .put("thumb", r.thumbnail?.absolutePath ?: "").put("fraction", (prog[r.ref.key] ?: -1f).toDouble()))
                }
                writeAtomic(recentsFile, arr.toString())
            }
        }
    }

    private fun loadRecents(): List<RecentDoc> = runCatching {
        val arr = JSONArray(recentsFile.readText())
        val prog = HashMap<String, Float>()
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            o.optDouble("fraction", -1.0).takeIf { it >= 0 }?.let { prog[refOf(o).key] = it.toFloat() }
            RecentDoc(
                refOf(o), o.optLong("openedAt"), o.optString("resume").ifEmpty { null },
                o.optString("thumb").ifEmpty { null }?.let(::File)?.takeIf { it.isFile },
            )
        }.also { _progress.value = prog }
    }.getOrDefault(emptyList())

    // ---- Session (tabs, split, positions) ----

    private fun saveSession() {
        val tabs = _tabs.value
        val l = _layout.value
        val res = HashMap(resumes)
        AppGraph.scope.launch(Dispatchers.IO) {
            saveLock.withLock {
                val arr = JSONArray()
                tabs.forEach { d ->
                    arr.put(refJson(d.ref).put("id", d.id).put("file", d.file.absolutePath).put("resume", res[d.id] ?: ""))
                }
                val o = JSONObject().put("tabs", arr).put("first", l.first ?: "").put("second", l.second ?: "")
                    .put("focused", l.focused).put("home", l.home).put("split", splitFraction.value.toDouble())
                writeAtomic(sessionFile, o.toString())
            }
        }
    }

    private var restored = false

    /** Brings back the tabs, split and places of the last session. Main thread, once; later calls wait for it. */
    suspend fun restore() {
        if (restored) { restoreDone.await(); return }
        restored = true
        try { restoreOnce() } finally { restoreDone.complete(Unit) }
    }

    private suspend fun restoreOnce() {
        val o = withContext(Dispatchers.IO) { runCatching { JSONObject(sessionFile.readText()) }.getOrNull() } ?: return
        val arr = o.optJSONArray("tabs") ?: return
        val docs = mutableListOf<Pair<OpenDoc, String>>()
        for (i in 0 until arr.length()) {
            val t = arr.getJSONObject(i)
            val ref = refOf(t)
            if (docs.any { it.first.ref.key == ref.key }) continue
            val stored = File(t.optString("file"))
            val file = withContext(Dispatchers.IO) {
                if (stored.isFile) stored else runCatching { files.localFile(ref) }.getOrNull()
            } ?: continue
            val id = t.optString("id")
            id.removePrefix("t").toIntOrNull()?.let { if (it >= nextId) nextId = it + 1 }
            docs += OpenDoc(id, ref, file) to t.optString("resume")
        }
        if (docs.isEmpty()) return
        _tabs.value = docs.map { it.first } + _tabs.value.filter { t -> docs.none { it.first.ref.key == t.ref.key } }
        docs.forEach { (d, r) ->
            viewerFor(d)
            if (r.isNotEmpty()) { resumes[d.id] = r; goToWhenReady(d, DocTarget.Resume(r)) }
            // A form comes back in Fill & Sign, as when it was first opened.
            AppGraph.scope.launch { autoEnterMode(d) }
        }
        val ids = docs.map { it.first.id }.toSet()
        val first = o.optString("first").takeIf { it in ids }
        val second = o.optString("second").takeIf { it in ids && first != null && it != first }
        splitFraction.value = o.optDouble("split", 0.5).toFloat().coerceIn(0.15f, 0.85f)
        _layout.value = PaneLayout(
            first = first ?: docs.first().first.id, second = second,
            focused = if (second != null) o.optInt("focused", 0).coerceIn(0, 1) else 0,
            home = o.optBoolean("home", false),
        )
    }

    // ---- JSON helpers ----

    private fun refJson(r: DocRef) = JSONObject().put("uri", r.uri.toString()).put("name", r.name)
        .put("kind", r.kind.name).put("path", r.path ?: "").put("mime", r.mime ?: "")

    private fun refOf(o: JSONObject) = DocRef(
        Uri.parse(o.getString("uri")), o.optString("name"),
        runCatching { DocKind.valueOf(o.optString("kind")) }.getOrDefault(DocKind.OTHER),
        o.optString("path").ifEmpty { null }, o.optString("mime").ifEmpty { null },
    )

    private fun writeAtomic(f: File, text: String) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(text)
        tmp.renameTo(f)
    }

    companion object {
        const val MAX_RECENTS = 100
    }
}
