package com.intuition.shenzhenpdf.friends

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.svg.SvgDecoder
import com.intuition.shenzhenpdf.core.feature.Navigator
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.ui.LocalSzPdf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

/** Friends' jade, as the theme's tertiary colour. */
@Composable
internal fun jade() = MaterialTheme.colorScheme.tertiary

/** A friend's avatar as the list draws it: their animal, their photo, or initials on their colour. */
@Composable
internal fun Avatar(avatar: JSONObject?, size: Dp, ring: Boolean = false) {
    val context = LocalContext.current
    val color = runCatching { Color(android.graphics.Color.parseColor(avatar?.optString("color"))) }.getOrDefault(Color(0xFF7A8C92))
    val ringMod = if (ring) Modifier.border(1.5.dp, jade(), CircleShape).padding(3.dp) else Modifier
    Box(ringMod.size(size)) {
        Box(Modifier.size(if (ring) size - 6.dp else size).clip(CircleShape).background(color.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
            val kind = avatar?.optString("kind")
            val svg = remember(avatar?.toString()) {
                if (kind == "animal") Animals.svg(avatar!!.optInt("set"), avatar.optInt("index"))?.toByteArray() else null
            }
            when {
                svg != null -> AsyncImage(
                    model = ImageRequest.Builder(context).data(svg).decoderFactory(SvgDecoder.Factory()).build(),
                    contentDescription = null, modifier = Modifier.size(size * 0.8f),
                )
                kind == "image" && File(avatar!!.optString("path")).isFile -> AsyncImage(
                    model = File(avatar.optString("path")), contentDescription = null,
                    modifier = Modifier.size(size).clip(CircleShape),
                )
                else -> Text(avatar?.optString("initials").orEmpty(), style = MaterialTheme.typography.labelLarge, color = color)
            }
        }
    }
}

/** Send to a friend: who receives the open document (the person's own devices first), then Other apps. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SendSheet(doc: OpenDoc, nav: Navigator, otherApps: () -> Unit, onDone: () -> Unit) {
    val people by Friends.people.collectAsState()
    val ready by FriendsHost.ready.collectAsState()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val who = people.filter { it.takesFiles }
    ModalBottomSheet(
        onDismissRequest = onDone, sheetState = state,
        containerColor = LocalSzPdf.current.dialog, tonalElevation = 0.dp,
    ) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            Text(
                "Send \u201c${doc.ref.name}\u201d",
                style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
            )
            Text(
                "Friends and your devices",
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
            if (who.isEmpty()) {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                    Text(
                        if (ready) "Add friends to send them documents." else "Starting Friends…",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (ready) TextButton(onClick = { onDone(); nav.openPanel("friends") }, contentPadding = PaddingValues(0.dp)) {
                        Text("Open Friends", color = jade())
                    }
                }
            } else LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(who, key = { it.id }) { p ->
                    Column(
                        Modifier.width(80.dp).clip(MaterialTheme.shapes.medium).clickable {
                            onDone()
                            // Not the sheet's scope: closing the sheet would cancel the send.
                            AppGraph.scope.launch {
                                try {
                                    val file = Friends.stage(doc)
                                    Friends.send(p.id, listOf(file))
                                    withContext(Dispatchers.Main) {
                                        nav.showMessage(
                                            (if (p.you) "Sending to your devices" else "Sending to ${p.name}") +
                                                if (p.reachable) "" else " when they're back online",
                                            "Show",
                                        ) { nav.openScreen("friends/panel", "open:${p.id}") }
                                    }
                                } catch (e: Exception) {
                                    withContext(Dispatchers.Main) {
                                        nav.showMessage(
                                            if ((e as? FriendsException)?.code == "not_ready") "Friends is still starting. Try again in a moment."
                                            else e.message ?: "Couldn't send ${doc.ref.name}",
                                        )
                                    }
                                }
                            }
                        }.padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Avatar(p.avatar, 64.dp, ring = p.reachable)
                        Spacer(Modifier.height(4.dp))
                        Text(if (p.you) "Your devices" else p.name, style = MaterialTheme.typography.labelMedium,
                            maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            ListItem(
                headlineContent = { Text("Other apps") },
                leadingContent = { Icon(Icons.Rounded.Share, null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { onDone(); otherApps() },
            )
        }
    }
}
