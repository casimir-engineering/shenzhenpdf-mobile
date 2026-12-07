package com.intuition.shenzhenpdf.agents

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import com.intuition.shenzhenpdf.core.feature.LocalNavigator
import com.intuition.shenzhenpdf.core.ui.LocalEink
import com.intuition.shenzhenpdf.core.ui.LocalSzPdf

/** Drawn above every screen: the approval sheet when an app asks, plus snackbars. */
@Composable
internal fun AgentsOverlay() {
    val nav = LocalNavigator.current
    val activity = LocalContext.current.findActivity()
    val pending by Approvals.pending.collectAsState()
    DisposableEffect(activity, nav) {
        UiBridge.activity = activity; UiBridge.navigator = nav
        onDispose { if (UiBridge.activity === activity) { UiBridge.activity = null; UiBridge.navigator = null } }
    }
    LaunchedEffect(Unit) {
        Approvals.messages.collect { (text, allowed) ->
            if (allowed) nav.showMessage(text, "Show") { nav.openSettings(AgentsFeature.PAGE_ID) } else nav.showMessage(text)
        }
    }
    pending.firstOrNull()?.let { req -> key(req.id) { ApprovalSheet(req) } }
}

internal val isEink: Boolean @Composable get() = LocalEink.current

/** DESIGN.md `caution`: the "can change documents" colour. */
internal val cautionColor: Color
    @Composable get() = LocalSzPdf.current.caution

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Asks for the screen lock (or a strong biometric); runs [onOk] only on success. No lock set: nothing to confirm. */
internal fun confirmWithScreenLock(context: Context, title: String, onOk: () -> Unit) {
    val km = context.getSystemService(KeyguardManager::class.java)
    if (!km.isDeviceSecure) return onOk()
    val b = BiometricPrompt.Builder(context).setTitle(title)
    if (Build.VERSION.SDK_INT >= 30) {
        b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
    } else {
        @Suppress("DEPRECATION") b.setDeviceCredentialAllowed(true)
    }
    b.build().authenticate(CancellationSignal(), context.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = onOk()
    })
}

internal fun needsScreenLock(context: Context, write: Boolean, openOnly: Boolean): Boolean =
    (write || !openOnly) && context.getSystemService(KeyguardManager::class.java).isDeviceSecure

internal fun scopeLabel(openOnly: Boolean): String =
    if (openOnly) "Documents open in ShenzhenPDF" else "All your documents"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ApprovalSheet(req: ApprovalRequest) {
    val activity = LocalContext.current.findActivity()
    val deny = { Approvals.answer(req, null) }
    // Anti-tapjacking: no other app's overlay may sit above this window while the sheet is up.
    DisposableEffect(activity) {
        if (Build.VERSION.SDK_INT >= 31) activity?.window?.setHideOverlayWindows(true)
        onDispose { if (Build.VERSION.SDK_INT >= 31) activity?.window?.setHideOverlayWindows(false) }
    }
    val eink = isEink
    if (LocalConfiguration.current.screenWidthDp >= 600) {
        Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
            BackHandler { deny() }
            Surface(
                Modifier.width(480.dp).then(if (eink) Modifier.border(2.dp, Color.Black, MaterialTheme.shapes.extraLarge) else Modifier),
                shape = MaterialTheme.shapes.extraLarge, color = LocalSzPdf.current.dialog,
                tonalElevation = 0.dp, shadowElevation = 0.dp,
            ) { SheetContent(req, shown = true, onDeny = deny) }
        }
    } else {
        val state = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { it != SheetValue.Hidden })
        ModalBottomSheet(
            onDismissRequest = {},
            sheetState = state,
            sheetGesturesEnabled = false,
            dragHandle = null,
            properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
            containerColor = LocalSzPdf.current.dialog,
            tonalElevation = 0.dp,
            modifier = if (eink) Modifier.border(2.dp, Color.Black, MaterialTheme.shapes.extraLarge) else Modifier,
        ) {
            BackHandler { deny() }
            SheetContent(req, shown = state.currentValue == SheetValue.Expanded, onDeny = deny)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetContent(req: ApprovalRequest, shown: Boolean, onDeny: () -> Unit) {
    val ctx = LocalContext.current
    // Every touch in this window is dropped while another window covers it.
    val view = LocalView.current
    DisposableEffect(view) {
        view.filterTouchesWhenObscured = true
        (view.rootView ?: view).filterTouchesWhenObscured = true
        onDispose {}
    }
    var write by remember { mutableStateOf(req.initialWrite) }
    var openOnly by remember { mutableStateOf(false) }
    var untilRemoved by remember { mutableStateOf(false) }
    val lock = needsScreenLock(ctx, write, openOnly)
    val friendsHere = remember { com.intuition.shenzhenpdf.core.AppGraph.features.docActions().any { it.id == "friends.send" } }
    val cs = MaterialTheme.colorScheme

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 24.dp)
            .navigationBarsPadding(),
    ) {
        Row {
            Box(Modifier.size(56.dp).clip(CircleShape).background(cs.primaryContainer), contentAlignment = Alignment.Center) {
                val icon = remember(req.packageName) {
                    req.packageName?.let { runCatching { ctx.packageManager.getApplicationIcon(it).toBitmap(112, 112).asImageBitmap() }.getOrNull() }
                }
                if (icon != null) Image(icon, null, Modifier.size(40.dp))
                else Icon(Icons.Outlined.SmartToy, null, Modifier.size(28.dp), tint = cs.onPrimaryContainer)
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(req.name) }
                        append(" wants to use your documents")
                    },
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(Modifier.height(4.dp))
                Text(req.how, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                if (!req.nameChecked) Text("ShenzhenPDF can't confirm this name.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                req.warning?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = cautionColor, fontWeight = FontWeight.Medium)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        Surface(color = cs.surfaceContainerLow, shape = MaterialTheme.shapes.large, tonalElevation = 0.dp,
            modifier = if (isEink) Modifier.border(1.dp, Color.Black, MaterialTheme.shapes.large) else Modifier) {
            Column(Modifier.padding(vertical = 8.dp)) {
                PermissionRow(Icons.Outlined.Visibility, cs.onSurfaceVariant, "Read documents", scopeLabel(openOnly))
                if (write) PermissionRow(Icons.Outlined.Edit, cautionColor, "Change documents", "Add comments, drawings and form entries, save versions")
                if (write && friendsHere) PermissionRow(Icons.AutoMirrored.Outlined.Send, LocalSzPdf.current.friends, "Send documents to friends", "You pick who gets each one")
            }
        }
        if (req.askedWrite) {
            Spacer(Modifier.height(16.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(!write, { write = false }, SegmentedButtonDefaults.itemShape(0, 2), colors = segColors()) { Text("Read only") }
                SegmentedButton(write, { write = true }, SegmentedButtonDefaults.itemShape(1, 2), colors = segColors()) { Text("Read and change") }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Which documents", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(!openOnly, { openOnly = false }, SegmentedButtonDefaults.itemShape(0, 2), colors = segColors()) { Text("All") }
            SegmentedButton(openOnly, { openOnly = true }, SegmentedButtonDefaults.itemShape(1, 2), colors = segColors()) { Text("Ones I have open") }
        }
        Spacer(Modifier.height(16.dp))
        Text("How long", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(!untilRemoved, { untilRemoved = false }, SegmentedButtonDefaults.itemShape(0, 2), colors = segColors()) { Text("This time") }
            SegmentedButton(untilRemoved, { untilRemoved = true }, SegmentedButtonDefaults.itemShape(1, 2), colors = segColors()) { Text("Until I remove it") }
        }
        Spacer(Modifier.height(8.dp))
        Text("You can remove it any time in Settings › AI access.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onDeny, modifier = Modifier.weight(1f).height(48.dp),
                border = if (isEink) androidx.compose.foundation.BorderStroke(2.dp, Color.Black) else ButtonDefaults.outlinedButtonBorder(true),
            ) { Text("Deny") }
            AllowButton(shown, Modifier.weight(1f)) {
                val d = Decision(write, openOnly, untilRemoved)
                if (lock) confirmWithScreenLock(ctx, "Allow ${req.name}") { Approvals.answer(req, d) } else Approvals.answer(req, d)
            }
        }
        if (lock) {
            Spacer(Modifier.height(12.dp))
            Text("You'll confirm with your screen lock.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** E-ink: the chosen segment inverted (black fill, white text). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun segColors() = if (isEink) SegmentedButtonDefaults.colors(
    activeContainerColor = Color.Black, activeContentColor = Color.White, activeBorderColor = Color.Black,
    inactiveBorderColor = Color.Black,
) else SegmentedButtonDefaults.colors()

/** Allow stays inactive for 1 s after the sheet is fully shown; a fill shows the second passing. */
@Composable
private fun AllowButton(shown: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(shown) { if (shown) progress.animateTo(1f, tween(1000, easing = LinearEasing)) }
    val ready = progress.value >= 1f
    val fill = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
    val eink = isEink
    Button(
        onClick = onClick, enabled = ready,
        modifier = modifier.height(48.dp).clip(CircleShape).drawBehind {
            if (!ready && !eink) drawRect(fill, size = Size(size.width * progress.value, size.height))
        },
    ) { Text(if (eink && !ready) "Allow (1)" else "Allow") }
}

@Composable
private fun PermissionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, title: String, detail: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(24.dp), tint = tint)
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
