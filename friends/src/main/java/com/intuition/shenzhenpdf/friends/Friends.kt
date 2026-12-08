package com.intuition.shenzhenpdf.friends

import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.DocKind
import com.intuition.shenzhenpdf.core.doc.DocRef
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import app.shenzhen.friends.plugin.FriendsHost
import app.shenzhen.friends.plugin.FriendsPerson

/** An intent Friends refused, with its error code and, when it gave one, the sentence to show. */
typealias FriendsException = app.shenzhen.friends.plugin.FriendsException

/** A row of the Friends list as the app's own screens use it (Send to a friend). */
typealias Person = FriendsPerson

/** What the app sends through Friends. */
object Friends {
    val people: StateFlow<List<Person>> = FriendsHost.people

    /**
     * A private copy of a document for sending, in a new folder under `noBackupFilesDir/Friends/Outgoing/` (as the
     * embedding guide stages files): what is sent is the document as it is now, even if it changes or its grant
     * lapses before the friend is reachable.
     */
    suspend fun stage(ref: DocRef, file: File? = null): File = withContext(Dispatchers.IO) {
        val source = file?.takeIf { it.isFile } ?: AppGraph.docFiles.localFile(ref)
        if (!source.isFile) throw FriendsException("file_missing", "${ref.name} isn't there anymore.")
        val name = ref.name.replace('/', '_').trim().ifEmpty { source.name }
        val target = File(FriendsHost.newOutgoingFolder(), name)
        source.copyTo(target, overwrite = true)
        target
    }

    /** Stages an open document, writing pending changes first so the friend gets what is on screen. */
    suspend fun stage(doc: OpenDoc): File {
        if (doc.dirty.value) runCatching { AppGraph.docFiles.commit(doc) }
        return stage(doc.ref, doc.file)
    }

    /** Sends staged files to a conversation (a friend, or the person's own devices); returns the transfer ids. */
    suspend fun send(conversationId: String, files: List<File>): List<String> = FriendsHost.sendFiles(conversationId, files)

    internal fun kindLabel(kind: DocKind) = when (kind) {
        DocKind.PDF -> "PDF"
        DocKind.MARKDOWN -> "Markdown"
        DocKind.TEXT -> "Text"
        DocKind.IMAGE -> "Image"
        DocKind.OTHER -> "File"
    }
}
