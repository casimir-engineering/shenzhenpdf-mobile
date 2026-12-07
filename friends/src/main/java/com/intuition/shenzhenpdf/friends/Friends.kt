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

/** An intent Friends refused, with its error code and, when it gave one, the sentence to show. */
class FriendsException(val code: String, message: String? = null) : Exception(message)

/** A row of the Friends list as the app's own screens use it (Send to a friend). */
data class Person(
    val id: String,
    val name: String,
    val you: Boolean,
    val avatar: JSONObject?,
    /** Connected now: nearby or online. */
    val reachable: Boolean,
    /** Takes files (friends and the You row; not requests or people blocked). */
    val takesFiles: Boolean,
)

internal fun people(list: JSONObject?): List<Person> {
    val rows = list?.optJSONArray("rows") ?: return emptyList()
    val out = ArrayList<Person>()
    for (i in 0 until rows.length()) {
        val r = rows.optJSONObject(i) ?: continue
        val kind = r.optJSONObject("route")?.optString("kind")
        out += Person(
            id = r.optString("conversation_id"),
            name = r.optString("title"),
            you = r.optString("kind") == "you",
            avatar = r.optJSONObject("avatar"),
            reachable = kind == "local" || kind == "online",
            takesFiles = !r.isNull("drop_label") && !r.optBoolean("blocked"),
        )
    }
    // The person's own devices first, then friends in the list's order.
    return out.sortedBy { if (it.you) 0 else 1 }
}

/** What the app sends through Friends. */
object Friends {
    val people: StateFlow<List<Person>> =
        FriendsHost.list.map { people(it) }.stateIn(AppGraph.scope, SharingStarted.Eagerly, emptyList())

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
    suspend fun send(conversationId: String, files: List<File>): List<String> = withContext(Dispatchers.IO) {
        val objects = JSONArray()
        for (f in files) objects.put(JSONObject().put("path", f.absolutePath).put("display_name", f.name))
        val result = FriendsHost.call(
            "send_files",
            JSONObject().put("conversation_id", conversationId).put("files", objects)
                .put("client_token", java.util.UUID.randomUUID().toString()),
        )
        val ids = result.optJSONArray("transfer_ids") ?: JSONArray()
        (0 until ids.length()).map { ids.optString(it) }
    }

    internal fun kindLabel(kind: DocKind) = when (kind) {
        DocKind.PDF -> "PDF"
        DocKind.MARKDOWN -> "Markdown"
        DocKind.TEXT -> "Text"
        DocKind.IMAGE -> "Image"
        DocKind.OTHER -> "File"
    }
}
