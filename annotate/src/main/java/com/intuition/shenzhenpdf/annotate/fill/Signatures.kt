package com.intuition.shenzhenpdf.annotate.fill

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.intuition.shenzhenpdf.core.AppGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The person's signature and initials: transparent PNGs in the app's private storage, nowhere else. */
object Signatures {
    private val dir: File get() = File(AppGraph.context.filesDir, "signatures").apply { mkdirs() }
    private fun file(initials: Boolean) = File(dir, if (initials) "initials.png" else "signature.png")

    /** Bumped when one changes, so previews refresh. */
    val version = MutableStateFlow(0)

    fun png(initials: Boolean): ByteArray? = file(initials).takeIf { it.isFile }?.readBytes()

    fun save(initials: Boolean, png: ByteArray) {
        val f = file(initials)
        val tmp = File(f.path + ".tmp")
        tmp.writeBytes(png)
        tmp.renameTo(f)
        version.value++
    }

    fun size(png: ByteArray): Pair<Int, Int> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(png, 0, png.size, o)
        return o.outWidth.coerceAtLeast(1) to o.outHeight.coerceAtLeast(1)
    }

    fun bitmap(initials: Boolean): Bitmap? = png(initials)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }

    /** Ink colour of signatures: a dark blue-black, as from a pen. */
    const val INK = 0xFF14213D.toInt()

    /** Renders strokes (pad pixels) to a cropped transparent PNG. */
    fun fromStrokes(strokes: List<List<Offset>>, strokeWidth: Float): ByteArray? {
        val pts = strokes.flatten()
        if (pts.isEmpty()) return null
        val pad = strokeWidth * 2
        val x0 = pts.minOf { it.x } - pad; val y0 = pts.minOf { it.y } - pad
        val x1 = pts.maxOf { it.x } + pad; val y1 = pts.maxOf { it.y } + pad
        val w = (x1 - x0).roundToInt().coerceAtLeast(1)
        val h = (y1 - y0).roundToInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK; style = Paint.Style.STROKE; this.strokeWidth = strokeWidth
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        for (s in strokes) {
            if (s.isEmpty()) continue
            val p = android.graphics.Path()
            p.moveTo(s[0].x - x0, s[0].y - y0)
            if (s.size == 1) p.lineTo(s[0].x - x0 + 0.1f, s[0].y - y0)
            for (i in 1 until s.size) p.lineTo(s[i].x - x0, s[i].y - y0)
            c.drawPath(p, paint)
        }
        return png(bmp)
    }

    private fun png(b: Bitmap): ByteArray = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

    /**
     * A photo of a signature on paper to transparent ink: dark strokes are kept (in [INK]), the paper becomes
     * transparent, and the result is cropped to the ink.
     */
    fun fromPhoto(uri: Uri): ByteArray? {
        val ctx = AppGraph.context
        val src = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val s = info.size
            val k = min(1.0, 1600.0 / max(s.width, s.height))
            d.setTargetSize((s.width * k).roundToInt().coerceAtLeast(1), (s.height * k).roundToInt().coerceAtLeast(1))
        }
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val lum = IntArray(px.size) { i ->
            val c = px[i]; (((c shr 16) and 255) * 299 + ((c shr 8) and 255) * 587 + (c and 255) * 114) / 1000
        }
        // Otsu's threshold between ink and paper.
        val hist = IntArray(256); for (l in lum) hist[l]++
        val total = lum.size
        var sum = 0.0; for (i in 0..255) sum += i * hist[i].toDouble()
        var sumB = 0.0; var wB = 0; var best = 0.0; var t = 128
        for (i in 0..255) {
            wB += hist[i]; if (wB == 0) continue
            val wF = total - wB; if (wF == 0) break
            sumB += i * hist[i].toDouble()
            val mB = sumB / wB; val mF = (sum - sumB) / wF
            val between = wB.toDouble() * wF * (mB - mF) * (mB - mF)
            if (between > best) { best = between; t = i }
        }
        val out = IntArray(px.size)
        var minX = w; var minY = h; var maxX = -1; var maxY = -1
        val ink = INK and 0x00FFFFFF
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val a = ((t + 12 - lum[i]) * 255 / 40).coerceIn(0, 255)
            if (a > 0) {
                out[i] = (a shl 24) or ink
                if (a > 128) { minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y) }
            }
        }
        if (maxX < 0) return null
        val m = 6
        minX = max(0, minX - m); minY = max(0, minY - m); maxX = min(w - 1, maxX + m); maxY = min(h - 1, maxY + m)
        val cw = maxX - minX + 1; val ch = maxY - minY + 1
        val bmp = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        bmp.setPixels(out, minY * w + minX, w, 0, 0, cw, ch)
        return png(bmp)
    }
}

/** Draw (pen or finger) or take from a photo the signature or initials; [onSaved] gets the PNG. */
@Composable
internal fun SignaturePad(initials: Boolean, onSaved: (ByteArray) -> Unit, onCancel: () -> Unit) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    val current = remember { mutableStateListOf<Offset>() }
    var photo by remember { mutableStateOf<ByteArray?>(null) }
    var photoFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val png = withContext(Dispatchers.Default) { runCatching { Signatures.fromPhoto(uri) }.getOrNull() }
            photo = png
            photoFailed = png == null
            if (png != null) strokes.clear()
        }
    }
    val strokePx = 7f
    val what = if (initials) "initials" else "signature"

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(16.dp), modifier = Modifier.padding(16.dp).widthIn(max = 640.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text(if (initials) "Your initials" else "Your signature", style = MaterialTheme.typography.titleLarge)
                Text(
                    when {
                        photoFailed -> "No ink found in that photo. Try one of the $what on white paper, close up."
                        photo != null -> "From your photo."
                        else -> "Sign in the box, or take it from a photo of your $what on paper."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(if (initials) 2f else 3f)
                        .background(Color.White, RoundedCornerShape(8.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                ) {
                    val p = photo
                    if (p != null) {
                        val bmp = remember(p) { BitmapFactory.decodeByteArray(p, 0, p.size).asImageBitmap() }
                        Image(bmp, null, Modifier.fillMaxSize().padding(12.dp), contentScale = ContentScale.Fit)
                    } else {
                        ComposeCanvas(
                            Modifier.fillMaxSize().pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val e = awaitPointerEvent()
                                        val c = e.changes.firstOrNull() ?: continue
                                        if (c.pressed) {
                                            c.historical.forEach { current += it.position }
                                            current += c.position
                                            c.consume()
                                        } else if (current.isNotEmpty()) {
                                            strokes += current.toList(); current.clear()
                                        }
                                    }
                                }
                            }
                        ) {
                            // A line to sign on.
                            val y = size.height * 0.75f
                            drawLine(Color(0xFFBDBDBD), Offset(size.width * 0.06f, y), Offset(size.width * 0.94f, y), 2f)
                            val ink = Color(Signatures.INK)
                            for (s in strokes + listOf(current.toList())) {
                                if (s.isEmpty()) continue
                                val path = Path().apply { moveTo(s[0].x, s[0].y); s.drop(1).forEach { lineTo(it.x, it.y) } }
                                drawPath(path, ink, style = Stroke(strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { strokes.clear(); current.clear(); photo = null; photoFailed = false }) { Text("Clear") }
                    TextButton(onClick = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) { Text("From a photo") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onCancel) { Text("Cancel") }
                    TextButton(
                        enabled = photo != null || strokes.isNotEmpty(),
                        onClick = {
                            val png = photo ?: Signatures.fromStrokes(strokes, strokePx)
                            if (png != null) {
                                Signatures.save(initials, png)
                                onSaved(png)
                            }
                        },
                    ) { Text("Save") }
                }
            }
        }
    }
}
