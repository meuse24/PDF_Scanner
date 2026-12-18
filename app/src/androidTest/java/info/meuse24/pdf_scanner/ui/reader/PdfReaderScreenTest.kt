package info.meuse24.pdf_scanner.ui.reader

import android.graphics.pdf.PdfDocument
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.compose.LocalActivity
import androidx.activity.findViewTreeOnBackPressedDispatcherOwner
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.core.content.FileProvider
import androidx.core.view.descendants
import androidx.test.platform.app.InstrumentationRegistry
import info.meuse24.pdf_scanner.util.fileProviderAuthority
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class PdfReaderScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun opensRequestedPageAndDismissesSearchBeforeClosing() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "reader-share").apply { mkdirs() }
        val file = File.createTempFile("reader-test", ".pdf", directory)
        try {
            val document = PdfDocument()
            try {
                for (number in 1..4) {
                    val info = PdfDocument.PageInfo.Builder(360, 720, number).create()
                    document.finishPage(document.startPage(info))
                }
                file.outputStream().use { document.writeTo(it) }
            } finally {
                document.close()
            }
            val uri = FileProvider.getUriForFile(context, fileProviderAuthority(context), file)
            lateinit var root: ViewGroup
            val closed = AtomicBoolean()
            compose.setContent {
                root = LocalActivity.current!!.window.decorView as ViewGroup
                MaterialTheme {
                    PdfReaderScreen(uri, initialPage = 3, onClose = { closed.set(true) }, onArchive = null)
                }
            }
            fun awaitScript(expression: String) {
                val passed = AtomicBoolean()
                compose.waitUntil(timeoutMillis = 15000) {
                    compose.runOnUiThread {
                        root.descendants.filterIsInstance<WebView>().firstOrNull()
                            ?.evaluateJavascript(expression) { if (it == "true") passed.set(true) }
                    }
                    passed.get()
                }
            }
            awaitScript("window.PDFViewerApplication?.pdfViewer?.currentPageNumber === 3")
            awaitScript("PDFViewerApplication.findBar.open(); PDFViewerApplication.findBar.opened")
            fun back() = compose.runOnUiThread {
                root.findViewTreeOnBackPressedDispatcherOwner()!!.onBackPressedDispatcher.onBackPressed()
            }
            back()
            awaitScript("!PDFViewerApplication.findBar.opened")
            check(!closed.get())
            back()
            compose.waitUntil(timeoutMillis = 5000) { closed.get() }
        } finally {
            file.delete()
        }
    }
}
