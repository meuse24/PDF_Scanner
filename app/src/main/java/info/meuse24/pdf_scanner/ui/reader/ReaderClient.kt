package info.meuse24.pdf_scanner.ui.reader

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.print.PrintManager
import android.webkit.MimeTypeMap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream

private const val HOST = "appassets.androidplatform.net"
internal const val READER_URL = "https://appassets.androidplatform.net/pdfjs/web/viewer.html?file=/document.pdf"

// A reader instance can fetch one granted document and the packaged viewer assets.
internal class ReaderClient(
    private val context: Context,
    private val source: Uri,
    private val title: String,
    private val onError: () -> Unit
) : WebViewClient() {
    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
        val uri = request.url
        val path = uri.path.orEmpty()
        if (uri.scheme != "https" || uri.authority != HOST || request.method != "GET") return missing()
        return try {
            when {
                path == "/document.pdf" -> {
                    val stream = openReaderSource(context, source) ?: return missing()
                    WebResourceResponse("application/pdf", null, 200, "OK",
                        mapOf("Cache-Control" to "no-store"), stream)
                }
                path.startsWith("/pdfjs/") && path.split('/').none { it == ".." } -> {
                    val mime = when (val extension = path.substringAfterLast('.')) {
                        "mjs", "js" -> "application/javascript"
                        "wasm" -> "application/wasm"
                        "ftl" -> "text/plain"
                        "css" -> "text/css"
                        else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
                            ?: "application/octet-stream"
                    }
                    WebResourceResponse(mime, null, context.assets.open(path.drop(1)))
                }
                else -> missing()
            }
        } catch (_: Exception) {
            missing()
        }
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        if (!request.isForMainFrame) return true
        val url = request.url
        when {
            url.toString() == "reader-action:error" -> onError()
            url.toString() == "reader-action:print" -> {
                val adapter = view.createPrintDocumentAdapter(title)
                val job = context.getSystemService(PrintManager::class.java).print(title, adapter, null)
                val checkJob = object : Runnable {
                    override fun run() {
                        if (!view.isAttachedToWindow) return
                        if (job.info.state == android.print.PrintJobInfo.STATE_CREATED) {
                            view.postDelayed(this, 350)
                        } else {
                            view.evaluateJavascript("dispatchEvent(new Event('readerprintdone'))", null)
                        }
                    }
                }
                view.post(checkJob)
            }
            url.host == HOST -> return url.toString().substringBefore('#') != READER_URL
            request.hasGesture() && url.scheme in setOf("https", "http", "mailto", "tel") ->
                try {
                    val action = if (url.scheme == "tel") Intent.ACTION_DIAL else Intent.ACTION_VIEW
                    context.startActivity(Intent(action, url))
                } catch (_: android.content.ActivityNotFoundException) {
                    onError()
                }
        }
        return true
    }

    private fun missing() = WebResourceResponse("text/plain", "UTF-8", 404, "Not found",
        emptyMap(), ByteArrayInputStream(byteArrayOf()))
}

internal fun openReaderSource(context: Context, uri: Uri): InputStream? = when (uri.scheme) {
    "content" -> context.contentResolver.openInputStream(uri)
    "file" -> {
        publicReaderFile(uri)?.inputStream()
    }
    else -> null
}

internal fun publicReaderFile(uri: Uri): File? {
    val file = uri.path?.let { File(it).canonicalFile } ?: return null
    val root = Environment.getExternalStorageDirectory().canonicalFile
    return file.takeIf { it.toPath().startsWith(root.toPath()) }
}
