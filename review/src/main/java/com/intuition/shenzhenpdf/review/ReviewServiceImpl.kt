package com.intuition.shenzhenpdf.review

import android.os.Build
import android.os.FileObserver
import android.provider.Settings
import android.util.Log
import com.artifex.mupdf.fitz.PDFDocument
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.doc.DocRef
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.review.Comment
import com.intuition.shenzhenpdf.core.review.CommentReply
import com.intuition.shenzhenpdf.core.review.DocVersion
import com.intuition.shenzhenpdf.core.review.ReviewService
import com.intuition.shenzhenpdf.core.settings.CoreSettings
import com.intuition.shenzhenpdf.core.viewer.DocSelection
import com.intuition.shenzhenpdf.pdf.PdfSession
import com.intuition.shenzhenpdf.pdf.PdfSessions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Comments of Markdown and text documents live in the sidecar file; PDFs keep theirs as annotations. */
internal fun DocKind.usesSidecar() = this == DocKind.MARKDOWN || this == DocKind.TEXT

/** One document's comments, shared by every tab showing it. */
internal class DocComments(val key: String) {
    val comments = MutableStateFlow<List<Comment>>(emptyList())
    /** PDF: the top-level items, for pins. */
    val pdfItems = MutableStateFlow<List<PdfItem>>(emptyList())
    val loaded = MutableStateFlow(false)
    val mutex = Mutex()
    val hidden = MutableStateFlow<Set<String>>(emptySet())
    var all: List<Comment> = emptyList()
    /** Markdown: the words around each comment's quote, by comment id. */
    @Volatile var contexts: Map<String, Pair<String, String>> = emptyMap()
    /** The Comments panel's filter: true = All (resolved pins show, grey, on the page too). */
    val showAll = MutableStateFlow(false)
    var allPdf: List<PdfItem> = emptyList()
    var observers: List<FileObserver> = emptyList()
    val jobs = ArrayList<Job>()
    /** The doc used to reach files (first tab that asked). */
    lateinit var doc: OpenDoc

    fun publish() {
        val h = hidden.value
        comments.value = all.filter { it.id !in h }
        pdfItems.value = allPdf.filter { it.inReplyTo < 0 && it.id !in h }
        loaded.value = true
    }
}

object Review : ReviewService {
    private const val TAG = "Review"
    private val states = ConcurrentHashMap<String, DocComments>()

    /** The sheet the person types a comment in; drawn by [CommentSheetHost]. */
    internal val composing = MutableStateFlow<ComposeRequest?>(null)

    internal class ComposeRequest(val doc: OpenDoc, val anchor: DocSelection)

    /** The thread sheet: which comment, and whether to start in the Reply field. Drawn by [ThreadSheetHost]. */
    internal val thread = MutableStateFlow<ThreadRequest?>(null)

    internal class ThreadRequest(val doc: OpenDoc, val commentId: String, val reply: Boolean = false)

    /** The pin to pulse once after going to its comment: (comment id, a count so the same one can pulse again). */
    internal val pulse = MutableStateFlow<Pair<String, Int>?>(null)

    /** The New version dialog, for this document. */
    internal val versionAsk = MutableStateFlow<OpenDoc?>(null)

    /** Comments typed and left with Back, per document and selection, until the document closes. */
    internal val drafts = ConcurrentHashMap<String, String>()

    internal fun draftKey(doc: OpenDoc, anchor: DocSelection) =
        doc.ref.key + "\u0000" + (anchor.page ?: -1) + "\u0000" + (anchor.line ?: -1) + "\u0000" + anchor.text

    /** Last-used highlighter colour (ARGB), one of the four highlighter colours; the selection menu shows its dot. */
    val highlightColor = com.intuition.shenzhenpdf.core.settings.Setting.int("review.highlightColor", 0xFFFFD43B.toInt())

    // ---- names ----

    internal fun deviceName(): String {
        val ctx = AppGraph.context
        return runCatching { Settings.Global.getString(ctx.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: Build.MODEL ?: "Android"
    }

    internal suspend fun authorName(): String =
        AppGraph.settings.get(CoreSettings.authorName).trim().ifEmpty { deviceName() }

    // ---- state ----

    internal fun state(doc: OpenDoc): DocComments {
        states[doc.ref.key]?.let { return it }
        val s = DocComments(doc.ref.key).also { it.doc = doc }
        val prev = states.putIfAbsent(doc.ref.key, s)
        if (prev != null) return prev
        start(s, doc)
        return s
    }

    private fun start(s: DocComments, doc: OpenDoc) {
        s.jobs += AppGraph.scope.launch { reload(s) }
        s.jobs += AppGraph.scope.launch { doc.revision.drop(1).collect { reload(s) } }
        if (doc.ref.kind == DocKind.PDF) {
            s.jobs += AppGraph.scope.launch { session(doc).invalidated.collect { delay(150); reload(s) } }
        } else if (doc.ref.kind.usesSidecar()) {
            s.jobs += AppGraph.scope.launch(Dispatchers.IO) { watch(s, doc) }
        }
        // Forget the document when its last tab closes.
        s.jobs += AppGraph.scope.launch {
            val ws = runCatching { AppGraph.workspace }.getOrNull() ?: return@launch
            ws.tabs.collect { tabs ->
                if (tabs.isNotEmpty() && tabs.none { it.ref.key == s.key }) {
                    states.remove(s.key)
                    drafts.keys.removeAll { it.startsWith(s.key + "\u0000") }
                    s.observers.forEach { it.stopWatching() }
                    s.jobs.forEach { it.cancel() }
                }
            }
        }
    }

    private suspend fun watch(s: DocComments, doc: OpenDoc) {
        val sidecar = sidecarFile(doc)
        val dirs = setOfNotNull(sidecar.parentFile, doc.file.parentFile)
        val names = setOf(sidecar.name, doc.file.name)
        val observers = dirs.map { dir ->
            @Suppress("DEPRECATION")
            object : FileObserver(dir, CLOSE_WRITE or MOVED_TO or DELETE or CREATE or MOVED_FROM) {
                override fun onEvent(event: Int, path: String?) {
                    if (path != null && path in names) AppGraph.scope.launch { delay(100); reload(s) }
                }
            }.also { it.startWatching() }
        }
        s.observers = observers
    }

    internal fun session(doc: OpenDoc): PdfSession = PdfSessions.of(doc) ?: PdfSessions.open(doc)

    internal suspend fun sidecarFile(doc: OpenDoc): File = sidecarFile(doc.ref)

    internal suspend fun sidecarFile(ref: DocRef): File =
        File(AppGraph.docFiles.besideDir(ref), MdCommentsFormat.commentsFileName(ref.name))

    internal suspend fun reload(s: DocComments) {
        try {
            s.mutex.withLock { if (s.doc.ref.kind == DocKind.PDF) loadPdf(s) else loadMd(s) }
        } catch (t: Throwable) {
            Log.w(TAG, "comments of ${s.key} could not be read", t)
            s.loaded.value = true
        }
    }

    // ---- Markdown ----

    private class MdState(val comments: MutableList<MdComment>, val ids: List<String>, val file: File)

    private suspend fun readMd(doc: OpenDoc): MdState = withContext(Dispatchers.IO) {
        val file = sidecarFile(doc)
        val text = if (file.exists()) file.readText() else ""
        val comments = MdCommentsFormat.read(text).toMutableList()
        val ids = MdCommentsFormat.ids(comments)
        // Place them in the document as it is now.
        val source = runCatching { doc.file.readText() }.getOrNull()
        if (source != null) {
            val anchors = MarkdownAnchors(source)
            for (c in comments) {
                val p = anchors.place(c)
                if (p == null) c.position = null else { c.position = p.position; c.line = p.line; c.headingPath = p.headingPath }
            }
        }
        MdState(comments, ids, file)
    }

    private fun toComment(c: MdComment, id: String) = Comment(
        id = id, author = c.author, date = c.date?.let { MdCommentsFormat.exact(it) } ?: "", text = c.text,
        quote = c.quote, page = null, line = c.line.takeIf { it > 0 },
        headingPath = c.headingPath.map { it.trimStart('#').trim() }, resolved = c.resolved,
        replies = c.replies.map { CommentReply(it.author, it.date?.let { d -> MdCommentsFormat.exact(d) } ?: "", it.text) },
        placed = c.placed,
    )

    private suspend fun loadMd(s: DocComments) {
        val st = readMd(s.doc)
        val order = MdCommentsFormat.sorted(st.comments)
        s.all = order.map { c -> toComment(c, st.ids[st.comments.indexOf(c)]) }
        s.contexts = order.associate { c -> st.ids[st.comments.indexOf(c)] to (c.contextBefore to c.contextAfter) }
        s.allPdf = emptyList()
        if (AppGraph.isDebugBuild) Log.d(TAG, "comments ${s.key}: " + s.all.joinToString { "${it.id}${if (it.placed) "" else "(unplaced)"}" })
        s.publish()
    }

    private suspend fun writeMd(doc: OpenDoc, st: MdState) = withContext(Dispatchers.IO) {
        st.file.parentFile?.mkdirs()
        if (st.comments.isEmpty()) {
            st.file.delete()
        } else {
            val tmp = File(st.file.parentFile, ".${st.file.name}.tmp")
            tmp.writeText(MdCommentsFormat.fileText(doc.ref.name, st.comments))
            if (!tmp.renameTo(st.file)) { st.file.writeText(tmp.readText()); tmp.delete() }
        }
    }

    private suspend fun changeMd(doc: OpenDoc, id: String, change: (MdState, Int) -> Unit): Comment {
        val s = state(doc)
        return s.mutex.withLock {
            val st = readMd(doc)
            val i = st.ids.indexOf(id)
            require(i >= 0) { "This comment is no longer there." }
            val target = st.comments[i]
            change(st, i)
            writeMd(doc, st)
            loadMd(s)
            val again = readMd(doc)
            val j = again.comments.indexOfFirst { sameMd(it, target) }
            if (j >= 0) toComment(again.comments[j], again.ids[j]) else toComment(target, id)
        }
    }

    private fun sameMd(a: MdComment, b: MdComment) =
        a.quote == b.quote && a.author == b.author && a.text == b.text && a.date?.toEpochSecond() == b.date?.toEpochSecond()

    // ---- PDF ----

    private suspend fun loadPdf(s: DocComments) {
        val items = session(s.doc).usePdf { PdfComments.load(it) } ?: emptyList()
        s.allPdf = items
        // Drawings made in Annotate are not comments unless someone wrote something on them or replied.
        s.all = items.filter { it.inReplyTo < 0 }
            .filterNot { top -> top.type in DRAWINGS && top.text.isBlank() && items.none { it.inReplyTo == top.index } }
            .map { top -> toComment(top, items) }
        s.contexts = items.filter { it.inReplyTo < 0 }.associate { it.id to (it.contextBefore to it.contextAfter) }
        if (AppGraph.isDebugBuild) Log.d(TAG, "comments ${s.key}: " + items.joinToString { "${it.id}/${it.objNum}/irt${it.inReplyTo}" })
        s.publish()
    }

    private val DRAWINGS = setOf("Ink", "Square", "Circle", "Line", "PolyLine", "Polygon", "Stamp", "FreeText")

    private fun toComment(top: PdfItem, items: List<PdfItem>) = Comment(
        id = top.id, author = top.author, date = PdfComments.epochToIso(top.modified) ?: "", text = top.text,
        quote = top.quote, page = top.page, line = null, headingPath = top.headingPath, resolved = top.resolved,
        replies = items.filter { it.inReplyTo == top.index }
            .map { CommentReply(it.author, PdfComments.epochToIso(it.modified) ?: "", it.text) },
        placed = true,
    )

    private suspend fun <T> changePdf(doc: OpenDoc, page: Int?, block: (PDFDocument) -> T): T {
        val s = state(doc)
        val session = session(doc)
        val result = s.mutex.withLock {
            val r = session.usePdf(block) ?: error("Comments can only be added to PDF files.")
            saveFresh(session)
            session.invalidate(page ?: -1)
            loadPdf(s)
            r
        }
        return result
    }

    /**
     * Saves, then reopens the file. MuPDF appends each save to the file, but a document kept open after an
     * appended save writes the next one with offsets from before it, which breaks the file (readers then
     * repair it and drop the newest annotations). Reopening after each save keeps the offsets right.
     */
    private suspend fun saveFresh(session: PdfSession) {
        session.save()
        session.reload()
    }

    private suspend fun changePdfComment(doc: OpenDoc, id: String, block: (PDFDocument, PdfItem) -> Unit): Comment {
        var page = -1
        changePdf(doc, null) { pdf ->
            val item = PdfComments.load(pdf).firstOrNull { it.id == id && it.inReplyTo < 0 }
                ?: error("This comment is no longer there.")
            page = item.page
            block(pdf, item)
        }
        val s = state(doc)
        // Ids depend on author and text, which replies and resolving do not change.
        return s.all.firstOrNull { it.id == id } ?: s.all.firstOrNull { it.page == page } ?: error("This comment is no longer there.")
    }

    // ---- ReviewService ----

    override fun comments(doc: OpenDoc): StateFlow<List<Comment>> = state(doc).comments

    internal fun pdfItems(doc: OpenDoc): StateFlow<List<PdfItem>> = state(doc).pdfItems

    override suspend fun add(doc: OpenDoc, anchor: DocSelection, text: String, author: String?): Comment {
        val by = author ?: authorName()
        val body = text.trim()
        if (doc.ref.kind == DocKind.PDF) {
            val page = anchor.page ?: 0
            val before = state(doc).allPdf.map { it.objNum }.toSet()
            changePdf(doc, page) { pdf ->
                if (anchor.quads.isNotEmpty()) PdfComments.addHighlight(pdf, page, anchor.quads, body, by)
                else PdfComments.addNote(pdf, page, body, by)
            }
            val s = state(doc)
            val fresh = s.allPdf.lastOrNull { it.inReplyTo < 0 && it.objNum !in before && it.page == page }
            return s.all.firstOrNull { it.id == fresh?.id } ?: s.all.last { it.page == page }
        }
        val s = state(doc)
        return s.mutex.withLock {
            val st = readMd(doc)
            val source = withContext(Dispatchers.IO) { runCatching { doc.file.readText() }.getOrDefault("") }
            val anchors = MarkdownAnchors(source)
            val quote = MarkdownAnchors.collapsed(anchor.text)
            val place = anchors.anchor(quote, anchor.line)
            val (before, after) = MarkdownAnchors.context(anchor.contextBefore, anchor.contextAfter)
            val line = place?.line ?: anchor.line ?: 0
            val c = MdComment(
                author = by, text = body, date = MdCommentsFormat.now(), quote = quote,
                headingPath = place?.headingPath ?: if (line > 0) anchors.headingPathAt(line) else emptyList(),
                line = line, contextBefore = before, contextAfter = after,
                position = place?.position ?: anchors.positionForLine(line),
            )
            st.comments.add(c)
            writeMd(doc, st)
            loadMd(s)
            val again = readMd(doc)
            val j = again.comments.indexOfFirst { sameMd(it, c) }
            toComment(if (j >= 0) again.comments[j] else c, if (j >= 0) again.ids[j] else MdCommentsFormat.id(c))
        }
    }

    /** A highlight without a note (PDF). */
    internal suspend fun highlight(doc: OpenDoc, anchor: DocSelection) {
        val page = anchor.page ?: return
        if (anchor.quads.isEmpty()) return
        val by = authorName()
        val argb = AppGraph.settings.get(highlightColor)
        changePdf(doc, page) { pdf -> PdfComments.addHighlight(pdf, page, anchor.quads, null, by, argb) }
    }

    override suspend fun reply(doc: OpenDoc, commentId: String, text: String, author: String?): Comment {
        val by = author ?: authorName()
        val body = text.trim()
        require(body.isNotEmpty()) { "A reply needs text." }
        if (doc.ref.kind == DocKind.PDF) return changePdfComment(doc, commentId) { pdf, item -> PdfComments.reply(pdf, item, body, by) }
        return changeMd(doc, commentId) { st, i ->
            val c = st.comments[i]
            c.replies = c.replies + MdReply(by, body, MdCommentsFormat.now())
        }
    }

    override suspend fun setResolved(doc: OpenDoc, commentId: String, resolved: Boolean, author: String?): Comment {
        val by = author ?: authorName()
        if (doc.ref.kind == DocKind.PDF) return changePdfComment(doc, commentId) { pdf, item -> PdfComments.setResolved(pdf, item, resolved, by) }
        return changeMd(doc, commentId) { st, i -> st.comments[i].resolved = resolved }
    }

    override suspend fun delete(doc: OpenDoc, commentId: String) {
        if (doc.ref.kind == DocKind.PDF) {
            changePdf(doc, null) { pdf ->
                val item = PdfComments.load(pdf).firstOrNull { it.id == commentId && it.inReplyTo < 0 }
                    ?: error("This comment is no longer there.")
                PdfComments.delete(pdf, item)
            }
            return
        }
        changeMd(doc, commentId) { st, i -> st.comments.removeAt(i) }
    }

    /** Changes a comment's text; returns it (a PDF comment's id follows its text). */
    internal suspend fun edit(doc: OpenDoc, commentId: String, text: String): Comment {
        val body = text.trim()
        require(body.isNotEmpty()) { "A comment needs text." }
        if (doc.ref.kind == DocKind.PDF) {
            var objNum = 0
            changePdf(doc, null) { pdf ->
                val item = PdfComments.load(pdf).firstOrNull { it.id == commentId && it.inReplyTo < 0 }
                    ?: error("This comment is no longer there.")
                objNum = item.objNum
                PdfComments.setText(pdf, item, body)
            }
            val s = state(doc)
            val id = s.allPdf.firstOrNull { it.objNum == objNum && it.inReplyTo < 0 }?.id
            return s.all.firstOrNull { it.id == id } ?: error("This comment is no longer there.")
        }
        return changeMd(doc, commentId) { st, i -> st.comments[i].text = body }
    }

    /** Hides the comment at once and deletes it a few seconds later unless [undo] is called first. */
    internal fun deleteLater(doc: OpenDoc, commentId: String): () -> Unit {
        val s = state(doc)
        s.hidden.value = s.hidden.value + commentId
        s.publish()
        val job = AppGraph.scope.launch {
            delay(6000)
            try { delete(doc, commentId) } catch (t: Throwable) { Log.w(TAG, "delete failed", t) }
            s.hidden.value = s.hidden.value - commentId
            s.publish()
        }
        return {
            if (AppGraph.isDebugBuild) Log.d(TAG, "undo delete $commentId active=${job.isActive}")
            job.cancel()
            s.hidden.value = s.hidden.value - commentId
            s.publish()
        }
    }

    override fun composeComment(doc: OpenDoc, anchor: DocSelection) {
        composing.value = ComposeRequest(doc, anchor)
    }

    override suspend fun newVersion(doc: OpenDoc, carry: String): DocVersion {
        val v = Versions.create(doc, carry)
        reload(state(doc))
        return v
    }

    override suspend fun versions(ref: DocRef): List<DocVersion> = Versions.list(ref)

    /** PDF-only helper for Versions: removes comments that [keep] rejects, through the open session. */
    internal suspend fun stripPdf(doc: OpenDoc, keep: (PdfItem) -> Boolean) {
        val s = state(doc)
        val session = session(doc)
        s.mutex.withLock {
            val changed = session.usePdf { pdf ->
                val doomed = PdfComments.load(pdf).filter { it.inReplyTo < 0 && !keep(it) }
                for (item in doomed.reversed()) PdfComments.delete(pdf, item)
                doomed.isNotEmpty()
            } ?: false
            if (changed) { saveFresh(session); session.invalidate() }
            loadPdf(s)
        }
    }
}
