package com.intuition.shenzhenpdf.review

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.ui.LocalEink
import com.intuition.shenzhenpdf.core.ui.LocalSzPdf
import com.intuition.shenzhenpdf.core.ui.SzPdfTextStyles
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DayStyle
import java.util.Locale

/* Small pieces the comment sheets and panels share (DESIGN.md § 15). */

private val avatarColours = listOf(
    Color(0xFF1A6AE6), Color(0xFFC2185B), Color(0xFF7B3FC4), Color(0xFFD9480F),
    Color(0xFF00838F), Color(0xFF6D4C41), Color(0xFF3949AB), Color(0xFFAD1457),
)

/** A person's initial on a colour that comes from their name, so the same person always looks the same. */
@Composable
internal fun Avatar(name: String, size: Dp = 32.dp) {
    val eink = LocalEink.current
    val bg = if (eink) Color.Black else avatarColours[Math.floorMod(name.trim().lowercase().hashCode(), avatarColours.size)]
    Box(Modifier.size(size).background(bg, CircleShape), contentAlignment = Alignment.Center) {
        Text(
            name.trim().firstOrNull()?.uppercase() ?: "?",
            color = Color.White,
            fontSize = (size.value * 0.44f).sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

private fun local(iso: String): OffsetDateTime? =
    runCatching { OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).toOffsetDateTime() }.getOrNull()

private fun clock(t: OffsetDateTime): String =
    if (DateFormat.is24HourFormat(AppGraph.context)) t.format(DateTimeFormatter.ofPattern("HH:mm"))
    else t.format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))

private fun day(t: OffsetDateTime): String {
    val today = LocalDate.now()
    val d = t.toLocalDate()
    return when {
        d == today -> "Today"
        d == today.minusDays(1) -> "Yesterday"
        d.isAfter(today.minusDays(7)) -> d.dayOfWeek.getDisplayName(DayStyle.SHORT, Locale.getDefault())
        d.year == today.year -> t.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
        else -> t.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()))
    }
}

/** For lists: "14:02" today, then "Yesterday", "Tue", "2 Dec". */
internal fun shortWhen(iso: String): String {
    val t = local(iso) ?: return ""
    return if (t.toLocalDate() == LocalDate.now()) clock(t) else day(t)
}

/** For a thread: "Today 14:02", "Yesterday 09:15", "Tue 18:40", "2 Dec, 14:02". */
internal fun longWhen(iso: String): String {
    val t = local(iso) ?: return ""
    val d = day(t)
    return if (d.first().isDigit()) "$d, ${clock(t)}" else "$d ${clock(t)}"
}

/** The quoted passage, with the commented words in weight 600 when the passage around them is known. */
internal fun quoteText(quote: String, before: String = "", after: String = ""): AnnotatedString = buildAnnotatedString {
    val b = before.trim(); val a = after.trim()
    if (b.isNotEmpty()) append(if (b.length > 80) "… " + b.takeLast(80).substringAfter(' ') + " " else "$b ")
    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(quote) }
    if (a.isNotEmpty()) append((if (a.first().isLetterOrDigit()) " " else "") + if (a.length > 60) a.take(60).substringBeforeLast(' ') + " …" else a)
}

/** A quote with the 3 dp amber bar on its left. [bold]: in `onSurface` (the Comments panel, where it is all bold). */
@Composable
internal fun QuoteBlock(text: AnnotatedString, maxLines: Int, modifier: Modifier = Modifier, bold: Boolean = false) {
    val extras = LocalSzPdf.current
    Row(modifier.height(IntrinsicSize.Min)) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(extras.commentPin, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(12.dp))
        Text(
            text,
            style = SzPdfTextStyles.quote,
            color = if (bold) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
