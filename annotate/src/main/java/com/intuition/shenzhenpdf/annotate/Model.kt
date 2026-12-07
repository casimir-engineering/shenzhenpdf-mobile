package com.intuition.shenzhenpdf.annotate

import com.intuition.shenzhenpdf.core.settings.Setting

/** Annotate's settings ("annotate." prefix). Colours are ARGB ints. */
object AnnotateSettings {
    val penColor = Setting.int("annotate.penColor", 0xFF1A1A1A.toInt())
    val highlightColor = Setting.int("annotate.highlightColor", 0xFFFFD400.toInt())
    val penWidth = Setting.int("annotate.penWidth", 2)
}

enum class Tool { PEN, HIGHLIGHTER, ERASER, LINE, ARROW, RECT, ELLIPSE, TEXT }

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

/** The colours offered in the tool bars. */
val PenColors = listOf(
    0xFF1A1A1A.toInt(), 0xFFD32F2F.toInt(), 0xFF1E5BD8.toInt(), 0xFF2E7D32.toInt(), 0xFFF57C00.toInt(),
    0xFF7B1FA2.toInt(),
)
val HighlightColors = listOf(
    0xFFFFD400.toInt(), 0xFF7CFC6A.toInt(), 0xFF5BC8FF.toInt(), 0xFFFF7EB6.toInt(), 0xFFFFA24D.toInt(),
)
val PenWidths = listOf(1, 2, 4, 8)
