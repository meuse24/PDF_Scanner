package info.meuse24.pdf_scanner.util

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import info.meuse24.pdf_scanner.testutil.FakeResourceProvider
import info.meuse24.pdf_scanner.testutil.TestStorageProvider
import java.io.ByteArrayInputStream
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

class FileUtilTest {

    @get:Rule
    val tmpFolder = TemporaryFolder()

    @Test
    fun `parallel imports reserve distinct files before opening either source`() = runBlocking {
        val resolver = mock(ContentResolver::class.java)
        val context = mock(Context::class.java)
        `when`(context.contentResolver).thenReturn(resolver)
        val storage = TestStorageProvider(tmpFolder.root)
        val existing = storage.scansDir().resolve("scan.pdf").apply { writeText("original") }
        val store = FileUtil(context, storage, FakeResourceProvider())
        val barrier = CyclicBarrier(2)
        val sources = listOf("first", "second").map { content ->
            val uri = mock(Uri::class.java)
            `when`(resolver.openInputStream(uri)).thenAnswer {
                barrier.await(10, TimeUnit.SECONDS)
                content.byteInputStream()
            }
            uri
        }
        val files = sources.map { async(Dispatchers.IO) { store.savePdf(it, "scan") } }.awaitAll()
        assertEquals(setOf("scan_2.pdf", "scan_3.pdf"), files.map { it.name }.toSet())
        assertEquals(listOf("first", "second"), files.map { it.readText() })
        assertEquals("original", existing.readText())
    }

    @Test
    fun `savePdf sanitizes external filename and keeps file in scans directory`() {
        val uri = mock(Uri::class.java)
        val resolver = mock(ContentResolver::class.java)
        val context = mock(Context::class.java)
        val bytes = byteArrayOf(1, 2, 3, 4)
        `when`(context.contentResolver).thenReturn(resolver)
        `when`(resolver.openInputStream(uri)).thenReturn(ByteArrayInputStream(bytes))
        val storageProvider = TestStorageProvider(tmpFolder.root)
        val fileUtil = FileUtil(context, storageProvider, FakeResourceProvider())

        val result = fileUtil.savePdf(uri, "../../outside")

        assertEquals(storageProvider.scansDir().canonicalFile, result.parentFile?.canonicalFile)
        assertEquals("_.._outside.pdf", result.name)
        assertArrayEquals(bytes, result.readBytes())
    }
}
