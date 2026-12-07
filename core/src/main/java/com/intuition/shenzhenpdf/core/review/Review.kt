package com.intuition.shenzhenpdf.core.review

import com.intuition.shenzhenpdf.core.doc.DocRef
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.viewer.DocSelection
import kotlinx.coroutines.flow.StateFlow

/**
 * Comments and versions, in the desktop ShenzhenPDF's formats so a document moved between Mac and phone keeps them:
 * a Markdown document's comments live in "<name> - comments.md" beside it; a PDF's are annotations inside it
 * (Text/Highlight, replies with /IRT, resolved as the review state Acrobat writes). Implemented by `:review`;
 * reached through [com.intuition.shenzhenpdf.core.AppGraph.review] (a no-op until `:review` registers).
 */
interface ReviewService {
    /** The comments of an open document, kept current (file changes on disk included). */
    fun comments(doc: OpenDoc): StateFlow<List<Comment>>

    /** Adds a comment on [anchor] (a selection), signed with the person's name unless [author] is given. */
    suspend fun add(doc: OpenDoc, anchor: DocSelection, text: String, author: String? = null): Comment

    suspend fun reply(doc: OpenDoc, commentId: String, text: String, author: String? = null): Comment
    suspend fun setResolved(doc: OpenDoc, commentId: String, resolved: Boolean, author: String? = null): Comment
    suspend fun delete(doc: OpenDoc, commentId: String)

    /** Opens the sheet where the person types a comment on [anchor] (the viewers call this from a selection). */
    fun composeComment(doc: OpenDoc, anchor: DocSelection)

    /** Freezes the current text as "<name> vN.<ext>" beside it with its comments; [carry]: "open", "all", "none". */
    suspend fun newVersion(doc: OpenDoc, carry: String = "open"): DocVersion

    /** Oldest first, the current file last. */
    suspend fun versions(ref: DocRef): List<DocVersion>
}

data class Comment(
    /** Desktop-compatible id: "m" + 8 hex digits for Markdown, PDF ids likewise stable while the comment lives. */
    val id: String,
    val author: String,
    /** ISO 8601 with time zone. */
    val date: String,
    val text: String,
    /** The commented words as the reader shows them; empty for a page note. */
    val quote: String = "",
    val page: Int? = null,
    val line: Int? = null,
    val headingPath: List<String> = emptyList(),
    val resolved: Boolean = false,
    val replies: List<CommentReply> = emptyList(),
    /** False when its words are no longer in the document (shown under "Unplaced"). */
    val placed: Boolean = true,
)

data class CommentReply(val author: String, val date: String, val text: String)

data class DocVersion(
    /** 1, 2, 3…; the current file has the next number and [current] = true. */
    val number: Int,
    val name: String,
    val path: String,
    /** The Markdown comments file of this version, if any. */
    val commentsPath: String? = null,
    /** ISO 8601. */
    val date: String,
    val current: Boolean,
)
