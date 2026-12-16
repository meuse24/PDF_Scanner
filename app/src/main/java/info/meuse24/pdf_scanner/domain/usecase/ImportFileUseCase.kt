package info.meuse24.pdf_scanner.domain.usecase

import info.meuse24.pdf_scanner.domain.gateway.DocumentFileStore
import info.meuse24.pdf_scanner.domain.gateway.ResourceProvider
import info.meuse24.pdf_scanner.domain.gateway.StringResource
import info.meuse24.pdf_scanner.domain.model.Document
import info.meuse24.pdf_scanner.domain.pdf.PdfRenderingOps
import info.meuse24.pdf_scanner.domain.pdf.PdfSecurityOps
import info.meuse24.pdf_scanner.domain.repository.DocumentRepository
import kotlinx.coroutines.flow.first
import java.io.IOException
import java.io.File
import javax.inject.Inject

class ImportFileUseCase @Inject constructor(
    private val fileUtil: DocumentFileStore,
    private val pdfEditor: PdfSecurityOps,
    private val repository: DocumentRepository,
    private val resourceProvider: ResourceProvider,
    private val pdfRenderingOps: PdfRenderingOps = pdfEditor as PdfRenderingOps
) {
    private suspend fun findDuplicate(file: File): Document? {
        val size = file.length()
        var hash: ByteArray? = null
        return repository.getAllScansForList().first().firstOrNull { candidate ->
            if (candidate.fileSize != size) return@firstOrNull false
            val incoming = hash ?: file.sha256().also { hash = it }
            try {
                incoming.contentEquals(File(candidate.filepath).sha256())
            } catch (_: IOException) {
                // A missing archive file must not prevent a new import.
                false
            }
        }
    }

    // Automated imports and explicit editing copies never require a user decision.
    suspend operator fun invoke(pdfUri: Any, filename: String): Document =
        checkNotNull(importFile(pdfUri, filename, null))

    suspend fun importFile(
        pdfUri: Any,
        filename: String,
        confirmDuplicate: (suspend (String) -> Boolean)?
    ): Document? {
        val savedFile = fileUtil.savePdf(pdfUri, filename)
        val thumbnailFile = File(savedFile.parentFile, "${savedFile.nameWithoutExtension}.jpg")

        var committed = false
        var attemptedThumbnail = false
        try {
            if (confirmDuplicate != null) {
                val duplicate = findDuplicate(savedFile)
                if (duplicate != null && !confirmDuplicate(duplicate.filename)) return null
            }
            val isEncrypted = try {
                pdfEditor.isPdfEncrypted(savedFile)
            } catch (e: Exception) {
                throw IllegalStateException(resourceProvider.getString(StringResource.ErrorPdfInvalid), e)
            }
            val pageCount = pdfRenderingOps.getPageCount(savedFile)
            if (pageCount == 0 && !isEncrypted) {
                throw IllegalStateException(resourceProvider.getString(StringResource.ErrorPdfInvalid))
            }

            attemptedThumbnail = pageCount > 0
            val thumbnailPath = if (attemptedThumbnail && pdfRenderingOps.generateThumbnail(savedFile, thumbnailFile)) {
                thumbnailFile.absolutePath
            } else {
                if (attemptedThumbnail) thumbnailFile.delete()
                null
            }

            val record = Document(
                filename = savedFile.nameWithoutExtension,
                filepath = savedFile.absolutePath,
                timestamp = System.currentTimeMillis(),
                pageCount = pageCount,
                fileSize = savedFile.length(),
                thumbnailPath = thumbnailPath,
                isSearchable = false,
                isEncrypted = isEncrypted,
                extractedText = null,
                tags = null
            )
            val id = repository.saveScan(record)
            committed = true
            return record.copy(id = id)
        } finally {
            if (!committed) {
                savedFile.delete()
                if (attemptedThumbnail) thumbnailFile.delete()
            }
        }
    }
}

