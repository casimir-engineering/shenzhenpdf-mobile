package com.intuition.shenzhenpdf.friends

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import app.shenzhen.friends.plugin.FriendsSendSheet
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.feature.Navigator

/** Friends' jade, as the theme's tertiary colour. */
@Composable
internal fun jade() = MaterialTheme.colorScheme.tertiary

/** Send to a friend: who receives the open document (the person's own devices first), then Other apps. */
@Composable
internal fun SendSheet(doc: OpenDoc, nav: Navigator, otherApps: () -> Unit, onDone: () -> Unit) {
    FriendsSendSheet(
        title = "Send “${doc.ref.name}”",
        theme = pdfFriendsTheme(),
        onDismiss = onDone,
        otherApps = otherApps,
        emptyText = "Add friends to send them documents.",
        onOpenFriends = { nav.openPanel("friends") },
        onPick = { p -> Sending.send(doc, p, nav) },
    )
}
