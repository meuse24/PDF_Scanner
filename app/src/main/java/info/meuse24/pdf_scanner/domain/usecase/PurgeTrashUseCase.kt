package info.meuse24.pdf_scanner.domain.usecase

import info.meuse24.pdf_scanner.domain.model.Document
import info.meuse24.pdf_scanner.domain.repository.TrashDocumentRepository
import javax.inject.Inject
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// Shared across app startup and all screens. File deletion cannot be rolled back by Room.
internal val trashMutationMutex = Mutex()

class PurgeTrashUseCase @Inject constructor(
    private val repository: TrashDocumentRepository,
    private val deleteScansUseCase: DeleteScansUseCase
) {
    suspend fun purgeSelected(records: List<Document>): Boolean = trashMutationMutex.withLock {
        if (records.isEmpty()) return@withLock true
        val selected = records.associateBy { it.id }
        val current = repository.getScansByIds(selected.keys.toList())
        // A stale selection must not delete a restored or subsequently re-trashed document.
        if (current.size != selected.size || current.any {
                it.deletedAt == null || it.deletedAt != selected[it.id]?.deletedAt
            }
        ) return@withLock false
        deleteScansUseCase(current)
    }

    suspend fun purgeExpired(retentionMillis: Long): Int = trashMutationMutex.withLock {
        val threshold = System.currentTimeMillis() - retentionMillis
        val expired = repository.findExpiredTrash(threshold)
        expired.count { deleteScansUseCase(listOf(it)) }
    }
}

