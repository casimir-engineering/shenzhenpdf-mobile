package com.intuition.shenzhenpdf.friends

import app.shenzhen.friends.plugin.FriendsHost
import androidx.compose.ui.graphics.Color
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import com.intuition.shenzhenpdf.core.feature.Navigator
import com.intuition.shenzhenpdf.core.feature.ProgressCapsule
import com.intuition.shenzhenpdf.core.feature.ProgressCapsules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Send to a friend after the tap (DESIGN.md § 19): what the shell's progress capsule shows while the document goes
 * ("Sending to Mei · 42 %", the bar in the colours of the routes carrying it), then "Sent to Mei" or what went wrong.
 */
internal object Sending {
    private val capsule get() = ProgressCapsules.current

    private val ROUTE_COLOR = mapOf(
        "lan" to Color(0xFF22A35A), "p2p_wifi" to Color(0xFF0EA5B0), "internet" to Color(0xFF8B5CF6),
        "bluetooth" to Color(0xFFF59E0B), "relay" to Color(0xFF3983F7),
    )
    private val Jade = Color(0xFF197655)

    fun send(doc: OpenDoc, p: Person, nav: Navigator) {
        val who = if (p.you) "your devices" else p.name
        // Not the sheet's scope: closing the sheet would cancel the send.
        AppGraph.scope.launch {
            capsule.value = ProgressCapsule("Sending to $who…") { nav.openScreen("friends/panel", "open:${p.id}") }
            try {
                val file = Friends.stage(doc)
                val ids = Friends.send(p.id, listOf(file))
                follow(p, who, ids.toSet(), nav)
            } catch (e: Exception) {
                capsule.value = null
                withContext(Dispatchers.Main) {
                    nav.showMessage(
                        if ((e as? FriendsException)?.code == "not_ready") "Friends is still starting. Try again in a moment."
                        else e.message ?: "Couldn't send ${doc.ref.name}",
                    )
                }
            }
        }
    }

    /** Follows the transfers in the conversation's snapshots until they are delivered, fail, or wait for the friend. */
    private suspend fun follow(p: Person, who: String, ids: Set<String>, nav: Navigator) {
        val done = kotlinx.coroutines.CompletableDeferred<Pair<String, String?>>()
        val preview = "conversation.preview" in FriendsHost.helperCapabilities()
        var subscription: String? = null
        var queued: String? = null
        fun onSnapshot(data: JSONObject?) {
            val items = data?.optJSONArray("items") ?: return
            val mine = (0 until items.length()).mapNotNull { items.optJSONObject(it) }
                .filter { it.optString("kind") == "transfer" && it.optString("transfer_id") in ids }
            if (mine.isEmpty()) return
            val states = mine.map { it.optString("state") }
            when {
                states.all { it == "delivered" } -> done.complete("delivered" to null)
                states.any { it in setOf("failed", "declined", "cancelled", "gone", "missing") } ->
                    done.complete("failed" to mine.first { it.optString("state") !in setOf("delivered", "sending", "queued", "offered") }.optString("status_label").ifEmpty { null })
                // Nothing moves until the friend comes back or accepts: after a few seconds the capsule gives way to
                // what the conversation says ("Waiting for Mei to accept").
                states.all { it == "queued" || it == "offered" || it == "delivered" } ->
                    queued = mine.firstOrNull { it.optString("state") == "offered" }?.optString("status_label")
                        ?: mine.first().optString("status_label")
                else -> {
                    queued = null
                    val t = mine.first()
                    val progress = t.optJSONObject("progress")
                    val fraction = progress?.optDouble("fraction")?.takeIf { !it.isNaN() }?.toFloat()
                    val segs = progress?.optJSONArray("segments")
                    val segments = if (segs == null) emptyList() else (0 until segs.length()).mapNotNull { i ->
                        segs.optJSONObject(i)?.let { (ROUTE_COLOR[it.optString("method")] ?: Jade) to it.optDouble("fraction").toFloat() }
                    }
                    val label = if (fraction != null && t.optString("state") == "sending")
                        "Sending to $who · ${(fraction * 100).toInt()} %" else "Sending to $who…"
                    capsule.value = ProgressCapsule(label, fraction, segments) { nav.openScreen("friends/panel", "open:${p.id}") }
                }
            }
        }
        try {
            val routed = FriendsHost.request(
                FriendsHost.HOST,
                if (preview) "subscribe" else "open_conversation",
                if (preview) JSONObject().put("view", "conversation_preview").put("params", JSONObject().put("conversation_id", p.id))
                else JSONObject().put("conversation_id", p.id),
            )
            subscription = routed.reply.optJSONObject("result")?.optString("subscription")?.ifEmpty { null }
            subscription?.let { s -> FriendsHost.watch(s) { frame -> onSnapshot(frame.optJSONObject("data")) } }
            routed.snapshot?.let { onSnapshot(it.optJSONObject("data")) }
            AppGraph.scope.launch {
                delay(5_000)
                queued?.let { done.complete("waiting" to it.ifEmpty { null }) }
            }
            val (outcome, why) = withTimeoutOrNull(30 * 60_000L) { done.await() } ?: ("waiting" to null)
            withContext(Dispatchers.Main) {
                when (outcome) {
                    "delivered" -> nav.showMessage("Sent to $who")
                    "failed" -> nav.showMessage(why ?: "Couldn't send to $who", "Show") { nav.openScreen("friends/panel", "open:${p.id}") }
                    else -> nav.showMessage(why ?: "Sending to $who when they're back online", "Show") { nav.openScreen("friends/panel", "open:${p.id}") }
                }
            }
        } finally {
            capsule.value = null
            subscription?.let { s ->
                FriendsHost.unwatch(s)
                runCatching { FriendsHost.request(FriendsHost.HOST, "unsubscribe", JSONObject().put("subscription", s)) }
            }
        }
    }
}
