package info.meuse24.pdf_scanner.domain.usecase

import info.meuse24.pdf_scanner.domain.gateway.StorageProvider
import info.meuse24.pdf_scanner.domain.common.resolveSafeChildFile
import info.meuse24.pdf_scanner.domain.common.sanitizeFilename
import info.meuse24.pdf_scanner.domain.model.Document
import info.meuse24.pdf_scanner.domain.repository.DocumentRepository
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

sealed interface RenameDocumentResult {
    data class Success(val filename: String) : RenameDocumentResult
    data object BlankName : RenameDocumentResult
    data object TargetExists : RenameDocumentResult
    data object RenameFailed : RenameDocumentResult
}

class RenameDocumentUseCase @Inject constructor(
    private val repository: DocumentRepository,
    private val storageProvider: StorageProvider
) {
    suspend operator fun invoke(record: Document, newName: String): RenameDocumentResult {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return RenameDocumentResult.BlankName
        val safeName = sanitizeFilename(trimmed, fallback = "")
        if (safeName.isBlank()) return RenameDocumentResult.BlankName

        val targetScansDir = storageProvider.scansDir()
        val newFile = resolveSafeChildFile(targetScansDir, "$safeName.pdf")
        val oldFile = File(record.filepath)
        val oldThumb = record.thumbnailPath?.let(::File)?.takeIf { it.isFile }
        val newThumb = resolveSafeChildFile(targetScansDir, "$safeName.jpg")
        if (newFile.exists() || newThumb.exists()) return RenameDocumentResult.TargetExists

        // Keep the original paths occupied until Room commits. A concurrent import may
        // otherwise reuse a path we need for rollback. All files live in the same directory.
        return withContext(NonCancellable) {
            val created = mutableListOf<File>()
            try {
                fun stage(source: File, target: File) {
                    if (!target.createNewFile()) throw java.io.IOException("Name already in use")
                    created += target
                    source.inputStream().use { input -> target.outputStream().use { input.copyTo(it) } }
                }
                stage(oldFile, newFile)
                if (oldThumb != null) {
                    stage(oldThumb, newThumb)
                }
                repository.updateFilenameAndPath(
                    record.id, safeName, newFile.absolutePath, oldThumb?.let { newThumb.absolutePath }
                )
            } catch (failure: Exception) {
                created.forEach { it.delete() }
                if (failure is CancellationException) throw failure
                return@withContext RenameDocumentResult.RenameFailed
            }
            oldThumb?.delete()
            oldFile.delete()
            RenameDocumentResult.Success(safeName)
        }
    }
}
