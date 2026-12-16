package info.meuse24.pdf_scanner.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PageEditOcrTest {
    @Test
    fun pageChangesClearOcrAndFullTextIndexButKeepPdfTextLayerFlag() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.scanDao()
            for (remaining in listOf(1, 2)) {
                val original = ScanRecord(
                    filename = "scan$remaining", filepath = "/scan$remaining.pdf", timestamp = 0,
                    pageCount = 2, fileSize = 100, isSearchable = true, extractedText = "privateword",
                    tags = "invoice", ocrConfidence = 0.9f, ocrLanguage = "en",
                    ocrPageTextJson = """["privateword",""]"""
                )
                val id = dao.insert(original)
                assertEquals(id, dao.searchScansFlow("privateword").first().single().id)
                dao.updatePageMetrics(id, remaining, 80)
                assertTrue(dao.searchScansFlow("privateword").first().isEmpty())
                assertEquals(
                    original.copy(
                        id = id, pageCount = remaining, fileSize = 80, extractedText = null,
                        tags = null, ocrConfidence = null, ocrLanguage = null, ocrPageTextJson = null
                    ),
                    dao.getScansByIds(listOf(id)).single()
                )
            }
        } finally {
            db.close()
        }
    }
}
