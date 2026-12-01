package info.meuse24.pdf_scanner.ui.reader

import android.annotation.SuppressLint
import android.content.ClipData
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
import info.meuse24.pdf_scanner.R
import info.meuse24.pdf_scanner.ui.home.queryDisplayName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PdfReaderScreen(uri: Uri, onClose: () -> Unit, onArchive: ((Boolean) -> Unit)?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chooserTitle = stringResource(R.string.share_pdf_title)
    val name by produceState(uri.lastPathSegment?.substringAfterLast('/') ?: "PDF", uri) {
        value = withContext(Dispatchers.IO) {
            runCatching { queryDisplayName(context, uri) }.getOrNull() ?: value
        }
    }
    var error by remember(uri) { mutableStateOf(false) }
    var attempt by remember(uri) { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    BackHandler(onBack = onClose)
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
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
                                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file, name)
                                }
                                val intent = Intent(Intent.ACTION_SEND).setType("application/pdf")
                                    .putExtra(Intent.EXTRA_STREAM, shareUri)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                intent.clipData = ClipData.newRawUri(name, shareUri)
                                context.startActivity(Intent.createChooser(intent, chooserTitle))
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                snackbar.showSnackbar(context.getString(R.string.pdf_viewer_file_missing))
                            }
                        }
                    }) { Icon(Icons.Default.Share, stringResource(R.string.cd_share)) }
                    if (onArchive != null) {
                        var expanded by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { expanded = true }) {
                                Icon(Icons.Default.MoreVert, stringResource(R.string.pdf_viewer_more_actions))
                            }
                            DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.reader_archive)) },
                                    onClick = { expanded = false; onArchive(false) })
                                DropdownMenuItem(text = { Text(stringResource(R.string.reader_edit_copy)) },
                                    onClick = { expanded = false; onArchive(true) })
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
                            webViewClient = ReaderClient(activity, uri, name) { error = true }
                            loadUrl(READER_URL)
                        }
                    },
                    onRelease = { it.stopLoading(); it.destroy() }
                )
            }
        }
    }
}
