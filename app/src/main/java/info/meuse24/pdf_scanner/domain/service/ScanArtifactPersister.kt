package info.meuse24.pdf_scanner.domain.service

import info.meuse24.pdf_scanner.domain.model.Document
import info.meuse24.pdf_scanner.domain.pdf.PdfRenderingOps
import info.meuse24.pdf_scanner.domain.repository.DocumentRepository
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

class ScanArtifactPersister @Inject constructor(
    private val pdfRenderingOps: PdfRenderingOps,
    private val repository: DocumentRepository
) {
    suspend fun persistDerived(
        outputFile: File,
        scansDir: File,
        pageCount: Int,
        thumbnailStrategy: ThumbnailStrategy = ThumbnailStrategy.Generate,
        transform: (Document) -> Document = { it }
    ): Document = withCleanupOnFailure(listOf(outputFile)) { created ->
        val document = buildDocument(outputFile, scansDir, pageCount, thumbnailStrategy, created, transform)
        val savedId = withContext(NonCancellable) { repository.saveScan(document) }
        document.copy(id = savedId)
    }

    suspend fun persistDerivedFrom(
        sourceDocument: Document,
        outputFile: File,
        scansDir: File,
        pageCount: Int = sourceDocument.pageCount,
        thumbnailStrategy: ThumbnailStrategy = ThumbnailStrategy.Generate,
        transform: (Document) -> Document = { it }
    ): Document {
        require(outputFile.canonicalFile != File(sourceDocument.filepath).canonicalFile)
        return persistDerived(outputFile, scansDir, pageCount, thumbnailStrategy) {
            transform(it.copy(isSearchable = sourceDocument.isSearchable))
        }
    }

    suspend fun persistDerivedAll(
        outputFiles: List<File>,
        scansDir: File,
        pageCountProvider: (File) -> Int,
        transform: (Document, File) -> Document = { document, _ -> document }
    ): List<Document> = withCleanupOnFailure(outputFiles) { created ->
        val documents = outputFiles.map { outputFile ->
            buildDocument(
                outputFile = outputFile,
                scansDir = scansDir,
                pageCount = pageCountProvider(outputFile),
                thumbnailStrategy = ThumbnailStrategy.Generate,
                created = created
            ) { document ->
                transform(document, outputFile)
            }
        }
        withContext(NonCancellable) { repository.saveScans(documents) }
        documents
    }

    // The caller transfers ownership of newly generated PDFs, never the source PDF.
    private suspend fun <T> withCleanupOnFailure(
        outputs: List<File>,
        persist: suspend (MutableList<File>) -> T
    ): T {
        val created = outputs.toMutableList()
        try {
            return persist(created)
        } catch (failure: Exception) {
            for (file in created.asReversed()) {
                if (!file.delete() && file.exists()) {
                    failure.addSuppressed(IOException("Could not remove ${file.name}"))
                }
            }
            throw failure
        }
    }

    private fun buildDocument(
        outputFile: File,
        scansDir: File,
        pageCount: Int,
        thumbnailStrategy: ThumbnailStrategy,
        created: MutableList<File>,
        transform: (Document) -> Document
    ): Document {
        val thumbnailPath = persistThumbnail(
            outputFile = outputFile,
            scansDir = scansDir,
            thumbnailStrategy = thumbnailStrategy,
            created = created
        )
        return transform(
            Document(
                filename = outputFile.nameWithoutExtension,
                filepath = outputFile.absolutePath,
                timestamp = System.currentTimeMillis(),
                pageCount = pageCount,
                fileSize = outputFile.length(),
                thumbnailPath = thumbnailPath
            )
        )
    }

    private fun persistThumbnail(
        outputFile: File,
        scansDir: File,
        thumbnailStrategy: ThumbnailStrategy,
        created: MutableList<File>
    ): String? {
        val target = File(scansDir, "${outputFile.nameWithoutExtension}.jpg")
        val source = when (thumbnailStrategy) {
            is ThumbnailStrategy.CopyFromPath -> thumbnailStrategy.path?.let(::File)?.takeIf { it.isFile } ?: return null
            ThumbnailStrategy.Generate -> null
        }
        if (!target.createNewFile()) return null
        created += target
        if (source != null) {
            source.inputStream().use { input -> target.outputStream().use { input.copyTo(it) } }
            return target.absolutePath
        }
        return if (pdfRenderingOps.generateThumbnail(outputFile, target) && target.length() > 0) {
            target.absolutePath
        } else {
            if (target.delete()) created.remove(target)
            null
        }
    }

    sealed interface ThumbnailStrategy {
        data object Generate : ThumbnailStrategy
        data class CopyFromPath(val path: String?) : ThumbnailStrategy
    }
}
