package com.intuition.shenzhenpdf.core.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Design tokens every module draws with (docs/DESIGN.md §§ 4–6). The shell's theme provides them; feature modules
 * read them through [LocalSzPdf] and [LocalEink] next to MaterialTheme.
 */

/** Colours not in Material's ColorScheme (DESIGN.md § 4). */
@Immutable
data class SzPdfExtras(
    /** Dialogs, sheets, menus, the selection menu. */
    val dialog: Color,
    /** Behind and between pages. */
    val desk: Color,
    /** 1 dp line around each page (no shadow). */
    val pageEdge: Color,
    /** "Can change your documents", warnings. */
    val caution: Color,
    val success: Color,
    /** 2 dp marker on the active split pane. */
    val activePane: Color,
    /** Comment pins, commented words' tint (at [commentTintAlpha]). */
    val commentPin: Color,
    val onCommentPin: Color,
    val commentTintAlpha: Float,
    /** Every search match. */
    val searchMatch: Color,
    /** The current match's fill and its 2 dp outline. */
    val searchCurrent: Color,
    val searchCurrentEdge: Color,
    /** Selected text on pages. */
    val textSelection: Color,
    /** Fillable form fields' tint. */
    val formField: Color,
    /** Compare. */
    val added: Color, val addedText: Color, val removed: Color, val removedText: Color,
    /** Friends things (Send to a friend, the Friends tab): the accent, `primary`. */
    val friends: Color,
)

val SzPdfExtrasLight = SzPdfExtras(
    dialog = Color(0xFFFFFFFF), desk = Color(0xFFE6E6EA), pageEdge = Color(0x14000000),
    caution = Color(0xFF9A5B00), success = Color(0xFF1F8B57), activePane = Color(0xFF0B66D9),
    commentPin = Color(0xFFF5B83D), onCommentPin = Color(0xFF3D2800), commentTintAlpha = 0.38f,
    searchMatch = Color(0x99FFE066), searchCurrent = Color(0xB3FF9F1C), searchCurrentEdge = Color(0xFFC46A00),
    textSelection = Color(0x4D0B66D9), formField = Color(0x140B66D9),
    added = Color(0xFFDDF4E6), addedText = Color(0xFF0F5C33), removed = Color(0xFFFBE0E0), removedText = Color(0xFF7A0F16),
    friends = Color(0xFF0B66D9),
)

val SzPdfExtrasDark = SzPdfExtras(
    dialog = Color(0xFF36363A), desk = Color(0xFF111113), pageEdge = Color(0x00000000),
    caution = Color(0xFFF5B83D), success = Color(0xFF5FD49A), activePane = Color(0xFF66A8FF),
    commentPin = Color(0xFFF5B83D), onCommentPin = Color(0xFF3D2800), commentTintAlpha = 0.45f,
    searchMatch = Color(0x99FFE066), searchCurrent = Color(0xCCFF9F1C), searchCurrentEdge = Color(0xFFFFC266),
    textSelection = Color(0x6666A8FF), formField = Color(0x2966A8FF),
    added = Color(0xFF173D2A), addedText = Color(0xFFBDEFD2), removed = Color(0xFF5C1A1D), removedText = Color(0xFFFFDAD6),
    friends = Color(0xFF66A8FF),
)

/** E-ink: commented words get a 2 dp black underline, the current search match a 3 dp black box, fields a dashed box. */
val SzPdfExtrasEink = SzPdfExtras(
    dialog = Color.White, desk = Color.White, pageEdge = Color.Black,
    caution = Color.Black, success = Color.Black, activePane = Color.Black,
    commentPin = Color.Black, onCommentPin = Color.White, commentTintAlpha = 0f,
    searchMatch = Color(0x40000000), searchCurrent = Color(0x00000000), searchCurrentEdge = Color.Black,
    textSelection = Color(0x59000000), formField = Color(0x00000000),
    added = Color.White, addedText = Color.Black, removed = Color.White, removedText = Color.Black,
    friends = Color.Black,
)

val LocalSzPdf = staticCompositionLocalOf { SzPdfExtrasLight }

/** True in e-ink mode: no motion, no ripples or translucency, selected items inverted, solid black and white. */
val LocalEink = staticCompositionLocalOf { false }

/** Text styles beyond Material's scale (DESIGN.md § 5). */
object SzPdfTextStyles {
    val meta = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontFeatureSettings = "tnum")
    val tileName = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
    val pagePill = TextStyle(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")
    val quote = TextStyle(fontSize = 14.sp, lineHeight = 20.sp)
    val mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 18.sp)
}

/** Pen and highlighter colours (DESIGN.md § 4 "Document colours"), with their names for TalkBack and tooltips. */
object InkColors {
    val pens = listOf(
        "Black" to Color(0xFF1E1E22), "Blue" to Color(0xFF1A6AE6), "Red" to Color(0xFFE1292F),
        "Green" to Color(0xFF2FB26A), "Orange" to Color(0xFFF76B15), "Purple" to Color(0xFFA03AE0),
    )
    val highlighters = listOf(
        "Yellow" to Color(0xFFFFD43B), "Green" to Color(0xFF69DB7C), "Blue" to Color(0xFF4DABF7), "Pink" to Color(0xFFF783AC),
    )
}

/**
 * The phone's reading chrome (top bar, tab strip, bottom bar) and the viewer in the pane under it talk through this:
 * the viewer reports scrolling and plain taps on the page; the shell hides or shows its bars and says how much of
 * the pane they cover. Provided per pane by the shell ([LocalPageChrome]); the default does nothing.
 */
@Stable
open class PageChrome {
    /** Height the shell's bars cover at the top / bottom of the pane while shown. Viewers leave this much room
     *  above the first page and below the last, so the bars never cover the start or the end of a document, and
     *  keep the page pill above [bottomInset] while [shown]. Zero when the bars sit beside the pane. */
    var topInset: Dp by mutableStateOf(0.dp)
    var bottomInset: Dp by mutableStateOf(0.dp)

    /** Whether the bars show now. */
    var shown: Boolean by mutableStateOf(true)

    /** The person scrolled the document by [dyPx] (positive = forward, towards the end). [atStart] / [atEnd]:
     *  the view now shows the very start / end of the document. */
    open fun scrolled(dyPx: Float, atStart: Boolean, atEnd: Boolean) {}

    /** A single tap on the page that the viewer did not use (not a link, pin, selection or tool). */
    open fun tapped() {}
}

val LocalPageChrome = staticCompositionLocalOf { PageChrome() }
