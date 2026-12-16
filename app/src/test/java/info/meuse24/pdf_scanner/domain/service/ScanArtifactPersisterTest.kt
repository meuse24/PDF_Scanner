package info.meuse24.pdf_scanner.domain.service

import info.meuse24.pdf_scanner.domain.model.Document
import info.meuse24.pdf_scanner.domain.repository.DocumentRepository
import info.meuse24.pdf_scanner.util.PdfEditor
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito.mock

class ScanArtifactPersisterTest {
    @get:Rule val tmp = TemporaryFolder()
    private val failure = IllegalStateException("database write failed")
    private val repository = object : DocumentRepository by mock(DocumentRepository::class.java) {
        override suspend fun saveScan(record: Document): Long = throw failure
        override suspend fun saveScans(records: List<Document>): Unit = throw failure
    }
    private val renderer = object : PdfEditor() {
        override fun generateThumbnail(pdfFile: File, outputFile: File): Boolean {
            outputFile.writeText("generated")
            return true
        }
    }
    private val persister = ScanArtifactPersister(renderer, repository)

    @Test
    fun `failed insert removes derived copy but preserves source files`() = runTest {
        val source = tmp.newFile("source.pdf").apply { writeText("original") }
        val thumb = tmp.newFile("source.jpg").apply { writeText("thumbnail") }
        val original = Document(1, "source", source.path, 0, 1, source.length(), thumb.path)
        val output = tmp.newFile("copy.pdf")
        val result = runCatching {
            persister.persistDerivedFrom(
                original, output, tmp.root,
                thumbnailStrategy = ScanArtifactPersister.ThumbnailStrategy.CopyFromPath(thumb.path)
            )
        }
        assertTrue(result.exceptionOrNull() is IllegalStateException)
        assertEquals(failure.message, result.exceptionOrNull()?.message)
        assertFalse(output.exists())
        assertFalse(tmp.root.resolve("copy.jpg").exists())
        assertEquals("original", source.readText())
        assertEquals("thumbnail", thumb.readText())
    }

    @Test
    fun `failed batch insert removes all outputs and only newly generated thumbnails`() = runTest {
        val files = listOf(tmp.newFile("first.pdf"), tmp.newFile("second.pdf"))
        val existing = tmp.newFile("first.jpg").apply { writeText("keep") }
        val result = runCatching { persister.persistDerivedAll(files, tmp.root, { 1 }) }
        assertTrue(result.exceptionOrNull() is IllegalStateException)
        assertEquals(failure.message, result.exceptionOrNull()?.message)
        assertEquals("keep", existing.readText())
        assertFalse(tmp.root.resolve("second.jpg").exists())
        assertFalse(files.any { it.exists() })
    }
}
