package info.meuse24.pdf_scanner.ui.reader

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import info.meuse24.pdf_scanner.util.openReaderSource
import android.print.PrintManager
import android.webkit.MimeTypeMap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream

private const val HOST = "appassets.androidplatform.net"
internal const val READER_URL = "https://appassets.androidplatform.net/pdfjs/web/viewer.html?file=/document.pdf"

// A reader instance can fetch one granted document and the packaged viewer assets.
internal class ReaderClient(
    private val context: Context,
    private val source: Uri,
    private val title: String,
    private val onReady: (WebView) -> Unit,
    private val onToggleControls: () -> Unit,
    private val onError: () -> Unit,
    private val onLinkUnavailable: () -> Unit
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

    override fun onPageFinished(view: WebView, url: String) {
        if (url.substringBefore('#') == READER_URL) onReady(view)
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        if (!request.isForMainFrame) return true
        val url = request.url
        when {
            url.toString() == "reader-action:toggle" && request.hasGesture() -> onToggleControls()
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
                } catch (_: ActivityNotFoundException) {
                    onLinkUnavailable()
                } catch (_: SecurityException) {
                    onLinkUnavailable()
                }
        }
        return true
    }

    private fun missing() = WebResourceResponse("text/plain", "UTF-8", 404, "Not found",
        emptyMap(), ByteArrayInputStream(byteArrayOf()))
}
