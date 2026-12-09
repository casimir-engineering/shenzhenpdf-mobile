package com.intuition.shenzhenpdf.annotate.fill

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.intuition.shenzhenpdf.annotate.ColourSwatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The signature pad (DESIGN.md § 17): full screen, draw with a pen or finger, or take the signature from a photo;
 * [onSaved] gets the PNG once it is saved for next time.
 */
@Composable
internal fun SignaturePad(initials: Boolean, onSaved: (ByteArray) -> Unit, onCancel: () -> Unit) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    val current = remember { mutableStateListOf<Offset>() }
    var ink by remember { mutableIntStateOf(Signatures.INKS[0].second) }
    var fromPhoto by remember { mutableStateOf(false) }
    var photo by remember { mutableStateOf<ByteArray?>(null) }
    var photoFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val withSzFiles by com.intuition.shenzhenpdf.core.AppGraph.settings
        .flow(com.intuition.shenzhenpdf.core.settings.CoreSettings.pickWithSzFiles).collectAsState(true)
    val picker = rememberLauncherForActivityResult(PickPhoto()) { uri ->
        if (uri == null) { if (photo == null) fromPhoto = false; return@rememberLauncherForActivityResult }
        val inkNow = ink
        scope.launch {
            val png = withContext(Dispatchers.Default) { runCatching { Signatures.fromPhoto(uri, inkNow) }.getOrNull() }
            photoFailed = png == null
            if (png != null) photo = png
            fromPhoto = photo != null
        }
    }
    val strokePx = with(LocalDensity.current) { 3.dp.toPx() }
    val tablet = LocalConfiguration.current.smallestScreenWidthDp >= 600
    val shown = if (fromPhoto) photo?.let { remember(it, ink) { Signatures.tint(it, ink) } } else null
    val ready = if (fromPhoto) shown != null else strokes.isNotEmpty()
    val c = MaterialTheme.colorScheme

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(color = c.background, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onCancel) { Icon(Icons.Rounded.Close, "Close") }
                    Text(
                        if (initials) "Your initials" else "Your signature",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f).padding(start = 12.dp),
                    )
                    TextButton(
                        onClick = {
                            if (fromPhoto) { photo = null; fromPhoto = false } else { strokes.clear(); current.clear() }
                            photoFailed = false
                        },
                        enabled = ready,
                    ) { Text("Clear") }
                    TextButton(
                        enabled = ready,
                        onClick = {
                            val png = if (fromPhoto) shown else Signatures.fromStrokes(strokes, strokePx, ink)
                            if (png != null) {
                                Signatures.save(initials, png)
                                onSaved(png)
                            }
                        },
                    ) { Text("Done") }
                }
                Column(
                    Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val shape = MaterialTheme.shapes.large
                    Box(
                        Modifier
                            .padding(top = 8.dp)
                            .widthIn(max = 720.dp)
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .aspectRatio(if (initials) 1.6f else 1.3f, matchHeightConstraintsFirst = false)
                            // White even in the dark theme, so the ink colour is true.
                            .background(Color.White, shape)
                            .border(1.dp, c.outlineVariant, shape),
                    ) {
                        val line = c.outline
                        Canvas(Modifier.fillMaxSize()) {
                            val y = size.height * 0.7f
                            val x0 = size.width * 0.06f
                            drawLine(line, Offset(x0, y), Offset(size.width * 0.94f, y), 1.dp.toPx())
                            val k = 4.dp.toPx()
                            val cx = Offset(x0 + k, y - k - 6.dp.toPx())
                            drawLine(line, cx + Offset(-k, -k), cx + Offset(k, k), 1.5.dp.toPx())
                            drawLine(line, cx + Offset(-k, k), cx + Offset(k, -k), 1.5.dp.toPx())
                        }
                        if (shown != null) {
                            val bmp = remember(shown) { BitmapFactory.decodeByteArray(shown, 0, shown.size).asImageBitmap() }
                            Image(bmp, null, Modifier.fillMaxSize().padding(24.dp), contentScale = ContentScale.Fit)
                        } else {
                            Canvas(
                                Modifier.fillMaxSize().pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            val e = awaitPointerEvent()
                                            val ch = e.changes.firstOrNull() ?: continue
                                            if (ch.pressed) {
                                                ch.historical.forEach { current += it.position }
                                                current += ch.position
                                                ch.consume()
                                            } else if (current.isNotEmpty()) {
                                                strokes += current.toList(); current.clear()
                                            }
                                        }
                                    }
                                }
                            ) {
                                val col = Color(ink)
                                for (s in strokes + listOf(current.toList())) {
                                    if (s.isEmpty()) continue
                                    val path = Path().apply { moveTo(s[0].x, s[0].y); s.drop(1).forEach { lineTo(it.x, it.y) } }
                                    if (s.size == 1) drawCircle(col, strokePx / 2, s[0])
                                    else drawPath(path, col, style = Stroke(strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                }
                            }
                        }
                    }
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((_, col) in Signatures.INKS) ColourSwatch(col, col == ink, against = c.background) { ink = col }
                    }
                    SingleChoiceSegmentedButtonRow(Modifier.padding(top = 8.dp)) {
                        SegmentedButton(
                            selected = !fromPhoto,
                            onClick = { fromPhoto = false; photoFailed = false },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                        ) { Text("Draw") }
                        SegmentedButton(
                            selected = fromPhoto,
                            onClick = {
                                fromPhoto = true
                                picker.launch(withSzFiles)
                            },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            icon = {
                                SegmentedButtonDefaults.Icon(active = fromPhoto) {
                                    Icon(Icons.Rounded.PhotoCamera, null, Modifier.size(SegmentedButtonDefaults.IconSize))
                                }
                            },
                        ) { Text("Photo") }
                    }
                    Text(
                        if (photoFailed) {
                            "No ${if (initials) "initials" else "signature"} found in that photo. Try one on white paper, close up."
                        } else if (tablet) "Kept on this tablet only." else "Kept on this phone only.",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (photoFailed) c.onSurface else c.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 12.dp, bottom = 16.dp),
                    )
                }
            }
        }
    }
}
