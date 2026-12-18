package info.meuse24.pdf_scanner.ui.reader

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.core.content.edit
import info.meuse24.pdf_scanner.R
import info.meuse24.pdf_scanner.ui.home.queryDisplayName
import info.meuse24.pdf_scanner.util.fileProviderAuthority
import info.meuse24.pdf_scanner.util.openReaderSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PdfReaderScreen(uri: Uri, initialPage: Int, onClose: () -> Unit, onArchive: ((Boolean) -> Unit)?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val missingFileMessage = stringResource(R.string.pdf_viewer_file_missing)
    val chooserTitle = stringResource(R.string.share_pdf_title)
    val fallbackTitle = stringResource(R.string.reader_pdf_title)
    val noLinkHandler = stringResource(R.string.reader_link_unavailable)
    val historyCleared = stringResource(R.string.reader_history_cleared)
    val name by produceState(uri.lastPathSegment?.substringAfterLast('/') ?: fallbackTitle, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching { queryDisplayName(context, uri) }.getOrNull() ?: value
        }
    }
    var error by remember(uri) { mutableStateOf(false) }
    var attempt by remember(uri) { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    var webView by remember { mutableStateOf<WebView?>(null) }
    val preferences = remember { context.getSharedPreferences("reader", Context.MODE_PRIVATE) }
    var palette by remember {
        val saved = preferences.getString("palette", null)
        mutableStateOf(ReaderPalette.entries.firstOrNull { it.name == saved } ?: ReaderPalette.ORIGINAL)
    }
    var keepAwake by remember { mutableStateOf(preferences.getBoolean("keepAwake", false)) }
    var fullscreen by remember(uri, attempt) { mutableStateOf(false) }
    var ready by remember(uri, attempt) { mutableStateOf<WebView?>(null) }
    LaunchedEffect(ready, palette, fullscreen) {
        ready?.evaluateJavascript("window.setReaderAppearance?.('${palette.name}', $fullscreen)", null)
    }
    val navigateBack: () -> Unit = {
        val view = ready
        if (view == null) {
            onClose()
        } else {
            view.evaluateJavascript("window.dismissReaderPanel?.()") { handled ->
                if (view === webView && handled != "true") {
                    if (fullscreen) fullscreen = false else onClose()
                }
            }
        }
    }
    BackHandler(onBack = navigateBack)
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            if (!fullscreen) TopAppBar(
                title = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = navigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_navigate_back))
                    }
                },
                actions = {
                    IconButton(onClick = {
                        scope.launch {
                            try {
                                val shareUri = if (uri.scheme == "content") uri else withContext(Dispatchers.IO) {
                                    val dir = File(context.cacheDir, "reader-share").apply { mkdirs() }
                                    dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86_400_000 }
                                        ?.forEach { it.delete() }
                                    val file = File.createTempFile("document-", ".pdf", dir)
                                    try {
                                        requireNotNull(openReaderSource(context, uri)).use { input ->
                                            file.outputStream().use { input.copyTo(it) }
                                        }
                                    } catch (e: Exception) {
                                        file.delete()
                                        throw e
                                    }
                                    FileProvider.getUriForFile(context, fileProviderAuthority(context), file, name)
                                }
                                val intent = Intent(Intent.ACTION_SEND).setType("application/pdf")
                                    .putExtra(Intent.EXTRA_STREAM, shareUri)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                intent.clipData = ClipData.newRawUri(name, shareUri)
                                context.startActivity(Intent.createChooser(intent, chooserTitle))
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                snackbar.showSnackbar(missingFileMessage)
                            }
                        }
                    }) { Icon(Icons.Default.Share, stringResource(R.string.cd_share)) }
                    if (onArchive != null || webView != null) {
                        var expanded by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { expanded = true }) {
                                Icon(Icons.Default.MoreVert, stringResource(R.string.pdf_viewer_more_actions))
                            }
                            DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                                ReaderOptions(palette, keepAwake, onPalette = {
                                    palette = it
                                    preferences.edit { putString("palette", it.name) }
                                }, onKeepAwake = {
                                    keepAwake = it
                                    preferences.edit { putBoolean("keepAwake", it) }
                                })
                                HorizontalDivider()
                                if (onArchive != null) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.reader_archive)) },
                                        onClick = { expanded = false; onArchive(false) })
                                    DropdownMenuItem(text = { Text(stringResource(R.string.reader_edit_copy)) },
                                        onClick = { expanded = false; onArchive(true) })
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.reader_clear_history)) },
                                    enabled = webView != null,
                                    onClick = {
                                        expanded = false
                                        webView?.evaluateJavascript(
                                            "(() => { if (window.PDFViewerApplication) " +
                                                "window.PDFViewerApplication.store = null; " +
                                                "localStorage.removeItem('pdfjs.history'); return true; })()"
                                        ) { cleared ->
                                            if (cleared == "true") {
                                                scope.launch { snackbar.showSnackbar(historyCleared) }
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
            if (error) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.pdf_viewer_renderer_failed))
                    TextButton(onClick = { error = false; attempt++ }) {
                        Text(stringResource(R.string.pdf_viewer_retry))
                    }
                }
            } else key(uri, attempt) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { activity ->
                        WebView(activity).apply {
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true // PDF.js restores the position by document fingerprint.
                                allowFileAccess = false
                                allowContentAccess = false
                                blockNetworkLoads = true
                                cacheMode = WebSettings.LOAD_NO_CACHE
                            }
                            webViewClient = ReaderClient(
                                context = activity,
                                source = uri,
                                title = name,
                                onReady = { if (webView === it) ready = it },
                                onToggleControls = { fullscreen = !fullscreen },
                                onError = { error = true },
                                onLinkUnavailable = { scope.launch { snackbar.showSnackbar(noLinkHandler) } }
                            )
                            webView = this
                            loadUrl(if (initialPage > 0) "$READER_URL#page=$initialPage" else READER_URL)
                        }
                    },
                    update = { it.keepScreenOn = keepAwake },
                    onRelease = {
                        if (ready === it) ready = null
                        if (webView === it) webView = null
                        it.stopLoading()
                        it.destroy()
                    }
                )
            }
        }
    }
}

private enum class ReaderPalette(val label: Int) {
    ORIGINAL(R.string.reader_original), DARK(R.string.reader_dark), SEPIA(R.string.reader_sepia)
}

@Composable
private fun ReaderOptions(
    palette: ReaderPalette,
    keepAwake: Boolean,
    onPalette: (ReaderPalette) -> Unit,
    onKeepAwake: (Boolean) -> Unit
) {
    ReaderPalette.entries.forEach { option ->
        DropdownMenuItem(
            text = { Text(stringResource(option.label)) },
            leadingIcon = { RadioButton(selected = palette == option, onClick = null) },
            onClick = { onPalette(option) }
        )
    }
    DropdownMenuItem(
        text = { Text(stringResource(R.string.reader_keep_awake)) },
        trailingIcon = { Switch(checked = keepAwake, onCheckedChange = null) },
        onClick = { onKeepAwake(!keepAwake) }
    )
}
