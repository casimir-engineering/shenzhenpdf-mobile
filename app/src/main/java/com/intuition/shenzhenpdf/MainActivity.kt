package com.intuition.shenzhenpdf

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.compose.runtime.withFrameNanos
import com.intuition.shenzhenpdf.core.doc.OpenDoc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import com.intuition.shenzhenpdf.core.AppGraph
import com.intuition.shenzhenpdf.core.settings.CoreSettings
import com.intuition.shenzhenpdf.docs.AppWorkspace
import com.intuition.shenzhenpdf.ui.Shell
import com.intuition.shenzhenpdf.ui.ShellState
import com.intuition.shenzhenpdf.ui.ShenzhenPdfTheme
import com.intuition.shenzhenpdf.ui.isDarkTheme
import kotlinx.coroutines.launch

private val PICK_TYPES = arrayOf("application/pdf", "text/markdown", "text/x-markdown", "text/plain", "application/octet-stream")

class MainActivity : ComponentActivity() {
    private lateinit var state: ShellState

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            // Keep access across restarts, for writing back when the provider allows it.
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }.recoverCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            state.open(uri)
        }
    }

    private var copyOf: OpenDoc? = null
    private val copyPicker = registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri: Uri? ->
        val doc = copyOf ?: return@registerForActivityResult
        copyOf = null
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    contentResolver.openOutputStream(uri, "wt")!!.use { out -> doc.file.inputStream().use { it.copyTo(out) } }
                }.isSuccess
            }
            state.showMessage(if (ok) "Copy saved." else "The copy couldn't be saved there.")
        }
    }

    fun saveCopy(doc: OpenDoc) {
        copyOf = doc
        copyPicker.launch(doc.ref.name)
    }

    fun openPicker() {
        lifecycleScope.launch {
            val intent = if (AppGraph.settings.get(AppSettings.pickWithSzFiles)) SzFilesPicker.intent(this@MainActivity, PICK_TYPES) else null
            if (intent != null) runCatching { szFilesPicker.launch(intent) }.onSuccess { return@launch }
            picker.launch(PICK_TYPES)
        }
    }

    /** SZ Files as the picker: every document it returns, by its real path when it gives one and we may use it. */
    private val szFilesPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data ?: return@registerForActivityResult
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val paths = data.getStringArrayExtra(SzFilesPicker.EXTRA_PATHS)?.filter { java.io.File(it).canRead() }
        if (!paths.isNullOrEmpty() && (AppGraph.docFiles as com.intuition.shenzhenpdf.docs.AppDocFiles).hasAllFilesAccess()) {
            paths.forEach { state.open(Uri.fromFile(java.io.File(it))) }
            return@registerForActivityResult
        }
        val uris = buildList {
            data.data?.let { add(it) }
            data.clipData?.let { c -> for (i in 0 until c.itemCount) c.getItemAt(i).uri?.let { if (it !in this) add(it) } }
        }
        val writable = data.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0
        for (uri in uris) {
            runCatching {
                contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or (if (writable) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0),
                )
            }.recoverCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            state.open(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        state = ShellState(this, lifecycleScope, SnackbarHostState(), ::openPicker, ::saveCopy)
        setContent {
            val theme by AppGraph.settings.flow(CoreSettings.theme).collectAsState("system")
            val eink by AppGraph.settings.flow(CoreSettings.einkMode).collectAsState(false)
            val dark = isDarkTheme(theme, eink)
            LaunchedEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                )
            }
            val keepOn by AppGraph.settings.flow(AppSettings.keepScreenOn).collectAsState(false)
            val active by AppGraph.workspace.active.collectAsState()
            LaunchedEffect(keepOn, active != null) {
                if (keepOn && active != null) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            LaunchedEffect(Unit) {
                withFrameNanos { }
                (application as ShenzhenPdfApp).startServices()
            }
            ShenzhenPdfTheme(theme, eink) {
                BackHandler { state.back() }
                Shell(state)
            }
        }
        lifecycleScope.launch {
            (AppGraph.workspace as AppWorkspace).restore()
            if (savedInstanceState == null) handleIntent(intent)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        lifecycleScope.launch {
            (AppGraph.workspace as AppWorkspace).restore()
            handleIntent(intent)
        }
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        when (intent.action) {
            Intent.ACTION_VIEW -> intent.data?.let { openUri(it) }
            Intent.ACTION_SEND -> streamOf(intent)?.let { state.open(it) }
            Intent.ACTION_SEND_MULTIPLE -> streamsOf(intent).forEach { state.open(it) }
        }
    }

    private fun openUri(uri: Uri) {
        when (uri.scheme) {
            "content", "file" -> state.open(uri)
            "szpdf", "shenzhenpdf" -> Links.handle(state, uri)
        }
    }

    @Suppress("DEPRECATION")
    private fun streamOf(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else intent.getParcelableExtra(Intent.EXTRA_STREAM)

    @Suppress("DEPRECATION")
    private fun streamsOf(intent: Intent): List<Uri> =
        (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)).orEmpty()

    /** Keyboard shortcuts (tablets with a keyboard, Chromebooks). */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && ::state.isInitialized && Shortcuts.handle(state, event)) return true
        return super.dispatchKeyEvent(event)
    }
}
