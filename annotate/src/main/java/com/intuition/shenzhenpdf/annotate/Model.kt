package com.intuition.shenzhenpdf.annotate

import androidx.compose.ui.graphics.toArgb
import com.intuition.shenzhenpdf.core.settings.Setting
import com.intuition.shenzhenpdf.core.ui.InkColors

/**
 * Annotate's settings ("annotate." prefix), remembered per tool (shapes and text use the pen's). Colours are ARGB
 * ints; widths are in hundredths of a point (DataStore has no floats). The 0.1 keys "annotate.penColor",
 * "annotate.highlightColor" and "annotate.penWidth" (an int 1..8) are no longer read.
 */
object AnnotateSettings {
    val penColor = Setting.int("annotate.pen.color", PenColors[1])
    val penWidth = Setting.int("annotate.pen.width", 150)
    val highlightColor = com.intuition.shenzhenpdf.core.settings.CoreSettings.highlightColor
    val highlightWidth = Setting.int("annotate.highlighter.width", 1200)
    /** The last shape drawn with the Shapes tool (a [Tool] name). */
    val shape = Setting.string("annotate.shape", "RECT")
    /** Set the first time a stylus touches a page; until then (and unless the person chose), a finger draws. */
    val stylusUsed = Setting.bool("annotate.stylusUsed", false)
}

enum class Tool {
    PEN, HIGHLIGHTER, ERASER, LINE, ARROW, RECT, ELLIPSE, TEXT;

    val isShape get() = this == LINE || this == ARROW || this == RECT || this == ELLIPSE
}

/** Highlighter ink is drawn at this opacity (DESIGN.md § 4). */
const val HIGHLIGHT_ALPHA = 0.45f

/** Pen pressure varies a stroke between 60 % and 140 % of its width. */
fun pressureFactor(p: Float) = 0.6f + 0.8f * p.coerceIn(0f, 1f)

/** One sample of a stroke, in page points (origin top-left), with pen pressure 0..1. */
data class InkPoint(val x: Float, val y: Float, val p: Float)

/** Something drawn, in page points. Written to the PDF by [PdfWriter]. */
sealed interface Mark {
    val color: Int

    /** Free-hand ink; [width] is the nominal width in points, varied by pressure when [pressure] is true. */
    data class Ink(
        val strokes: List<List<InkPoint>>,
        override val color: Int,
        val width: Float,
        val opacity: Float = 1f,
        val pressure: Boolean = true,
    ) : Mark

    /** Highlight over text: one rectangle per line part. */
    data class Highlight(val rects: List<FloatArray>, override val color: Int) : Mark

    data class Shape(
        val kind: Tool, // LINE, ARROW, RECT, ELLIPSE
        val x0: Float, val y0: Float, val x1: Float, val y1: Float,
        override val color: Int,
        val width: Float,
    ) : Mark

    /** A text box; [x], [y] is its top-left corner. */
    data class Text(
        val text: String,
        val x: Float, val y: Float,
        val size: Float,
        override val color: Int,
    ) : Mark

    /** A picture (signature, initials) in a rectangle. */
    data class Picture(
        val png: ByteArray,
        val x0: Float, val y0: Float, val x1: Float, val y1: Float,
        override val color: Int = 0,
    ) : Mark
}

/** The colours offered in the tool bars (DESIGN.md § 4), ARGB. */
val PenColors: List<Int> = InkColors.pens.map { it.second.toArgb() }
val HighlightColors: List<Int> = InkColors.highlighters.map { it.second.toArgb() }

/** Colour names for TalkBack. */
fun colorName(c: Int): String =
    (InkColors.pens + InkColors.highlighters).firstOrNull { it.second.toArgb() == c }?.first ?: "Colour"

/** Widths in points: pen and shapes Fine · Medium · Bold; highlighter 8 · 12 · 18. */
val PenWidths = listOf(0.75f, 1.5f, 3f)
val HighlightWidths = listOf(8f, 12f, 18f)
val WidthNames = listOf("Fine", "Medium", "Bold")
