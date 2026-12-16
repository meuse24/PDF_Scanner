package info.meuse24.pdf_scanner.domain.usecase

import info.meuse24.pdf_scanner.data.local.ScanRecord
import info.meuse24.pdf_scanner.data.mapper.toDomain
import info.meuse24.pdf_scanner.data.mapper.toEntity
import info.meuse24.pdf_scanner.domain.model.Document
import info.meuse24.pdf_scanner.data.local.TrashDao
import info.meuse24.pdf_scanner.data.repository.ScanRepository
import info.meuse24.pdf_scanner.data.repository.TrashRepository
import info.meuse24.pdf_scanner.domain.repository.FolderRepository
import info.meuse24.pdf_scanner.domain.repository.TrashDocumentRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import org.mockito.Mockito.mock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PurgeTrashUseCaseTest {
    @get:Rule
    val tmpFolder = TemporaryFolder()

    @Test
    fun `expired count excludes failed deletions`() = runTest {
        val blocked = tmpFolder.newFolder("blocked").apply { resolve("child").writeText("keep") }
        val records = listOf(scanRecord(1, blocked, 1), scanRecord(2, tmpFolder.newFile("ok.pdf"), 1))
        val dao = PurgeFakeScanDao()
        val purge = PurgeTrashUseCase(
            TrashRepository(PurgeFakeTrashDao(records)), DeleteScansUseCase(ScanRepository(dao))
        )
        assertEquals(1, purge.purgeExpired(1000))
        assertEquals(listOf(2L), dao.deletedIds)
    }

    @Test
    fun `automatic purge waits for restore and stale manual selection is rejected`() = runTest {
        val pdf = tmpFolder.newFile("restoring.pdf")
        val selected = scanRecord(8L, pdf, 1L)
        var current = selected
        val resumeRestore = CompletableDeferred<Unit>()
        val trash = object : TrashDocumentRepository by TrashRepository(PurgeFakeTrashDao(listOf(selected))) {
            override suspend fun getScansByIds(ids: List<Long>) = listOf(current)
            override suspend fun restore(ids: List<Long>) {
                resumeRestore.await()
                current = current.copy(deletedAt = null)
            }
            override suspend fun findExpiredTrash(threshold: Long) =
                listOf(current).filter { (it.deletedAt ?: Long.MAX_VALUE) < threshold }
        }
        val dao = PurgeFakeScanDao()
        val scans = ScanRepository(dao)
        val restore = RestoreScansUseCase(trash, scans, mock(FolderRepository::class.java))
        val purge = PurgeTrashUseCase(trash, DeleteScansUseCase(scans))
        val restoring = async(start = CoroutineStart.UNDISPATCHED) { restore(listOf(selected.id)) }
        val purging = async(start = CoroutineStart.UNDISPATCHED) { purge.purgeExpired(1000L) }
        resumeRestore.complete(Unit)
        restoring.await()
        assertEquals(0, purging.await())
        assertEquals(false, purge.purgeSelected(listOf(selected)))
        assertEquals(true, pdf.exists())
        assertEquals(emptyList<Long>(), dao.deletedIds)
    }

    @Test
    fun `purgeSelected delegates to delete scans use case`() = runTest {
        val pdf = tmpFolder.newFile("selected.pdf")
        val record = scanRecord(7L, pdf, System.currentTimeMillis())
        val scanDao = PurgeFakeScanDao()
        val useCase = PurgeTrashUseCase(
            repository = TrashRepository(PurgeFakeTrashDao(records = listOf(record))),
            deleteScansUseCase = DeleteScansUseCase(ScanRepository(scanDao))
        )

        val deleted = useCase.purgeSelected(listOf(record))

        assertEquals(true, deleted)
        assertEquals(listOf(7L), scanDao.deletedIds)
    }

    @Test
    fun `purgeExpired deletes only records older than threshold`() = runTest {
        val expiredPdf = tmpFolder.newFile("expired.pdf")
        val activePdf = tmpFolder.newFile("active.pdf")
        val now = System.currentTimeMillis()
        val expired = scanRecord(1L, expiredPdf, now - 4_000L)
        val active = scanRecord(2L, activePdf, now - 1_000L)
        val trashDao = PurgeFakeTrashDao(records = listOf(expired, active))
        val scanDao = PurgeFakeScanDao()
        val useCase = PurgeTrashUseCase(
            repository = TrashRepository(trashDao),
            deleteScansUseCase = DeleteScansUseCase(ScanRepository(scanDao))
        )

        val deleted = useCase.purgeExpired(retentionMillis = 2_000L)

        assertEquals(1, deleted)
        assertEquals(listOf(1L), scanDao.deletedIds)
    }
}

private fun scanRecord(id: Long, file: File, deletedAt: Long) = Document(
    id = id,
    filename = file.nameWithoutExtension,
    filepath = file.absolutePath,
    timestamp = 0L,
    pageCount = 1,
    fileSize = file.length(),
    deletedAt = deletedAt
)

private class PurgeFakeTrashDao(
    private val records: List<Document>
) : TrashDao {
    override fun getTrashedScans(): Flow<List<ScanRecord>> = flowOf(records.map { it.toEntity() })
    override suspend fun getScansByIds(ids: List<Long>): List<ScanRecord> =
        records.filter { it.id in ids }.map { it.toEntity() }
    override suspend fun softDelete(ids: List<Long>, timestamp: Long) = Unit
    override suspend fun restore(ids: List<Long>) = Unit
    override suspend fun findExpiredTrash(threshold: Long): List<ScanRecord> =
        records.filter { (it.deletedAt ?: Long.MAX_VALUE) < threshold }.map { it.toEntity() }
}

private class PurgeFakeScanDao : info.meuse24.pdf_scanner.data.local.ScanDao {
    val deletedIds = mutableListOf<Long>()

    override fun getAllScans(): Flow<List<ScanRecord>> = flowOf(emptyList())
    override fun searchScansFlow(query: String): Flow<List<ScanRecord>> = flowOf(emptyList())
    override suspend fun insert(record: ScanRecord): Long = record.id
    override suspend fun insertAll(records: List<ScanRecord>) = Unit
    override suspend fun delete(record: ScanRecord) {
        deletedIds += record.id
    }
    override suspend fun markSearchableWithContent(
        id: Long,
        fileSize: Long,
        text: String?,
        tags: String?,
        confidence: Float?,
        language: String?,
        pageTextJson: String?
    ) = Unit
    override suspend fun updateExtractedTextAndOcrStats(
        id: Long,
        text: String?,
        confidence: Float?,
        language: String?,
        pageTextJson: String?
    ) = Unit
    override suspend fun markSearchable(id: Long, fileSize: Long) = Unit
    override suspend fun updateFileSize(id: Long, fileSize: Long) = Unit
    override suspend fun updatePageMetrics(id: Long, pageCount: Int, fileSize: Long) = Unit
    override suspend fun invalidateAfterAppend(id: Long, fileSize: Long, pageCount: Int) = Unit
    override suspend fun updateFilenameAndPath(id: Long, filename: String, filepath: String, thumbnailPath: String?) = Unit
    override fun getScansInFolder(folderId: Long): Flow<List<ScanRecord>> = flowOf(emptyList())
    override fun getFavoriteScans(): Flow<List<ScanRecord>> = flowOf(emptyList())
    override suspend fun moveScans(ids: List<Long>, folderId: Long?) = Unit
    override suspend fun setFavorite(ids: List<Long>, favorite: Boolean) = Unit
    override suspend fun getScansByIds(ids: List<Long>): List<info.meuse24.pdf_scanner.data.local.ScanRecord> = emptyList()
    override fun getScansWithTag(tagKey: String): kotlinx.coroutines.flow.Flow<List<info.meuse24.pdf_scanner.data.local.ScanRecord>> = kotlinx.coroutines.flow.flowOf(emptyList())
    override suspend fun getAllSearchableWithoutTags(): List<info.meuse24.pdf_scanner.data.local.ScanRecord> = emptyList()
    override suspend fun updateTags(id: Long, tags: String) = Unit
}


