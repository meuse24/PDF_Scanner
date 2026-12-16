package info.meuse24.pdf_scanner.domain.usecase

import info.meuse24.pdf_scanner.domain.gateway.DispatcherProvider
import info.meuse24.pdf_scanner.domain.model.Document
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class CalculateSha256UseCase @Inject constructor(
    private val dispatcherProvider: DispatcherProvider
) {
    suspend operator fun invoke(document: Document): String =
        withContext(dispatcherProvider.io) {
            val file = File(document.filepath)
            file.sha256().toLowerHex()
        }

    private fun ByteArray.toLowerHex(): String = buildString(size * 2) {
        for (byte in this@toLowerHex) {
            val value = byte.toInt() and 0xff
            append(HEX_DIGITS[value ushr 4])
            append(HEX_DIGITS[value and 0x0f])
        }
    }

    private companion object {
        const val HEX_DIGITS = "0123456789abcdef"
    }
}

class FileHashUnreadableException(
    cause: Throwable? = null
) : IOException(cause)

internal suspend fun File.sha256(): ByteArray {
    if (!exists() || !isFile) {
        throw FileNotFoundException(path)
    }
    if (!canRead()) {
        throw FileHashUnreadableException()
    }

    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    try {
        inputStream().use { input ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val bytesRead = input.read(buffer)
                if (bytesRead == -1) break
                digest.update(buffer, 0, bytesRead)
            }
        }
    } catch (exception: FileNotFoundException) {
        if (exists()) {
            throw FileHashUnreadableException(exception)
        }
        throw exception
    } catch (exception: IOException) {
        throw FileHashUnreadableException(exception)
    } catch (exception: SecurityException) {
        throw FileHashUnreadableException(exception)
    }
    return digest.digest()
}
