package info.meuse24.pdf_scanner.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import info.meuse24.pdf_scanner.domain.model.Document
import java.io.File
import java.io.InputStream

internal fun fileProviderAuthority(context: Context): String = "${context.packageName}.fileprovider"

fun pdfContentUri(context: Context, record: Document): Uri? {
    val file = File(record.filepath)
    if (!file.exists()) return null
    return FileProvider.getUriForFile(
        context,
        fileProviderAuthority(context),
        file
    )
}

fun buildPdfViewIntent(context: Context, record: Document): Intent? {
    val uri = pdfContentUri(context, record) ?: return null
    return Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/pdf")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

fun buildPdfShareIntent(context: Context, records: List<Document>): Intent? {
    val uris = ArrayList(records.mapNotNull { pdfContentUri(context, it) })
    if (uris.isEmpty()) return null
    return if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uris[0])
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "application/pdf"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}

fun openPdfExternally(context: Context, record: Document): Boolean {
    val intent = buildPdfViewIntent(context, record) ?: return false
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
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
    val path = file.toPath()
    val sharedRoot = root.toPath()
    return file.takeIf {
        path.startsWith(sharedRoot) &&
            !path.startsWith(sharedRoot.resolve("Android/data")) &&
            !path.startsWith(sharedRoot.resolve("Android/obb"))
    }
}
