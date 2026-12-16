package info.meuse24.pdf_scanner.util

import android.content.Context
import android.os.StatFs
import dagger.hilt.android.qualifiers.ApplicationContext
import info.meuse24.pdf_scanner.domain.gateway.StorageProvider
import java.io.File
import javax.inject.Inject

class AndroidStorageProvider @Inject constructor(
    @param:ApplicationContext private val context: Context
) : StorageProvider {
    override fun scansDir(): File = File(context.filesDir, "scans").apply { mkdirs() }

    // The restore payload is itself cached. Count only currently available blocks.
    override fun usableSpace(directory: File): Long = StatFs(directory.absolutePath).availableBytes

    override fun tempDir(): File = File(context.cacheDir, "temp").apply { mkdirs() }
}
