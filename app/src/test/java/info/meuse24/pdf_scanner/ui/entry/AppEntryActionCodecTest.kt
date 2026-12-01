package info.meuse24.pdf_scanner.ui.entry

import android.content.ClipData
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import org.mockito.Mockito.`when`
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock

class AppEntryActionCodecTest {
    private val sourceContext = mock(Context::class.java).also {
        `when`(it.packageName).thenReturn("info.meuse24.pdf_scanner")
        `when`(it.contentResolver).thenReturn(mock(ContentResolver::class.java))
    }


    @Test
    fun `parses shared pdf from extra stream single uri`() {
        val uri = mockUri("shared_document.pdf")
        val intent = mockSendIntent(type = "application/pdf")
        stubSingleExtraStream(intent, uri)

        val action = AppEntryActionCodec.fromIntent(sourceContext, intent)

        assertEquals(AppEntryAction.SharePdf(uri), action)
    }

    @Test
    fun `parses multiple shared images from extra stream array list`() {
        val first = mockUri("photo_1.jpg")
        val second = mockUri("photo_2.png")
        val intent = mockSendMultipleIntent(type = "image/*")
        stubArrayListExtraStream(intent, arrayListOf(first, second))

        val action = AppEntryActionCodec.fromIntent(sourceContext, intent)

        assertEquals(AppEntryAction.ShareImages(listOf(first, second)), action)
    }

    @Test
    fun `parses shared pdf from clip data when extra stream is missing`() {
        val uri = mockUri("shared_document.pdf")
        val mockedClipData = mockClipData(uris = arrayOf(uri), mimeTypes = arrayOf("application/pdf"))
        val intent = mockSendIntent(type = "application/pdf").apply {
            `when`(clipData).thenReturn(mockedClipData)
        }

        val action = AppEntryActionCodec.fromIntent(sourceContext, intent)

        assertEquals(AppEntryAction.SharePdf(uri), action)
    }

    @Test
    fun `parses multiple shared images from clip data without mime type`() {
        val first = mockUri("photo_1.jpg")
        val second = mockUri("photo_2.png")
        val mockedClipData = mockClipData(uris = arrayOf(first, second))
        val intent = mockSendMultipleIntent(type = null).apply {
            `when`(clipData).thenReturn(mockedClipData)
        }

        val action = AppEntryActionCodec.fromIntent(sourceContext, intent)

        assertEquals(AppEntryAction.ShareImages(listOf(first, second)), action)
    }

    @Test
    fun `parses open with pdf via extension when type is absent`() {
        val uri = mockUri("invoice_2026.pdf")
        val intent = mockViewIntent(type = null, data = uri)

        val action = AppEntryActionCodec.fromIntent(sourceContext, intent)

        assertEquals(AppEntryAction.OpenPdf(uri), action)
    }

    @Test
    fun `parses open with image via extension when type is absent`() {
        val uri = mockUri("camera_import.heic")
        val intent = mockViewIntent(type = null, data = uri)

        val action = AppEntryActionCodec.fromIntent(sourceContext, intent)

        assertEquals(AppEntryAction.ShareImages(listOf(uri)), action)
    }

    @Test
    fun `parses content uri using content resolver mime type when uri has no extension`() {
        val uri = mockUri("document%3A5678")
        val context = mockContextWithResolvedType(uri, "application/pdf")
        val intent = mockViewIntent(type = null, data = uri)

        val action = AppEntryActionCodec.fromIntent(context, intent)

        assertEquals(AppEntryAction.OpenPdf(uri), action)
    }

    @Test
    fun `accepts application x pdf mime type variant`() {
        val uri = mockUri("legacy_provider_entry")
        val intent = mockSendIntent(type = "application/x-pdf")
        stubSingleExtraStream(intent, uri)

        val action = AppEntryActionCodec.fromIntent(sourceContext, intent)

        assertEquals(AppEntryAction.SharePdf(uri), action)
    }

    @Test
    fun `send multiple pdf payloads stay unsupported`() {
        val first = mockUri("one.pdf")
        val second = mockUri("two.pdf")
        val intent = mockSendMultipleIntent(type = "application/pdf")
        stubArrayListExtraStream(intent, arrayListOf(first, second))

        val action = AppEntryActionCodec.fromIntent(sourceContext, intent)

        assertNull(action)
    }

    @Test
    fun `ignores unsupported share payloads`() {
        val uri = mockUri("notes.txt")
        val intent = mockSendIntent(type = "text/plain")
        stubSingleExtraStream(intent, uri)

        val action = AppEntryActionCodec.fromIntent(sourceContext, intent)

        assertNull(action)
    }

    @Test
    fun `external view rejects own provider even when the sender sets the read grant flag`() {
        val uri = mockUri("archive.pdf")
        `when`(uri.authority).thenReturn("10@info.meuse24.pdf_scanner.fileprovider")
        val context = mockContextWithResolvedType(uri, "application/pdf")
        `when`(context.packageName).thenReturn("info.meuse24.pdf_scanner")
        val intent = mockViewIntent("application/pdf", uri)
        `when`(intent.flags).thenReturn(Intent.FLAG_GRANT_READ_URI_PERMISSION)

        assertNull(AppEntryActionCodec.fromIntent(context, intent))
    }

    @Test
    fun `external share also rejects own provider`() {
        val uri = mockUri("archive.pdf")
        `when`(uri.authority).thenReturn("info.meuse24.pdf_scanner.fileprovider")
        val context = mockContextWithResolvedType(uri, "application/pdf")
        `when`(context.packageName).thenReturn("info.meuse24.pdf_scanner")
        val intent = mockSendIntent("application/pdf")
        stubSingleExtraStream(intent, uri)

        assertNull(AppEntryActionCodec.fromIntent(context, intent))
    }

    @Test
    fun `only an initial activity launch closes the activity when leaving the reader`() {
        val uri = mockUri("external.pdf")
        val intent = mockViewIntent("application/pdf", uri)
        val viewModel = AppEntryActionViewModel()

        viewModel.offerIntent(sourceContext, intent, launchedActivity = true)
        viewModel.offerIntent(sourceContext, intent)

        assertEquals(
            listOf(AppEntryAction.OpenPdf(uri, closeOnBack = true), AppEntryAction.OpenPdf(uri)),
            viewModel.pendingActions.value.map { it.action }
        )
    }

    @Test
    fun `identical queued actions advance separately without consuming a later entry`() {
        val viewModel = AppEntryActionViewModel()
        val openPdf = AppEntryAction.OpenPdf(mockUri("external.pdf"))
        viewModel.offer(openPdf)
        viewModel.offer(openPdf.copy())
        viewModel.offer(AppEntryAction.OpenTrash)
        val (first, second, later) = viewModel.pendingActions.value

        assertEquals(first.action, second.action)
        assertNotSame(first, second)
        viewModel.consume(first)
        assertSame(second, viewModel.pendingActions.value.first())
        viewModel.consume(first)
        assertSame(second, viewModel.pendingActions.value.first())
        viewModel.consume(second)
        assertEquals(listOf(later), viewModel.pendingActions.value)
    }

    private fun mockSendIntent(type: String?): Intent = mock(Intent::class.java).also { intent ->
        `when`(intent.getStringExtra(AppEntryActionCodec.EXTRA_KEY)).thenReturn(null)
        `when`(intent.action).thenReturn(Intent.ACTION_SEND)
        `when`(intent.type).thenReturn(type)
        `when`(intent.clipData).thenReturn(null)
        `when`(intent.data).thenReturn(null)
        stubSingleExtraStream(intent, null)
        stubArrayListExtraStream(intent, null)
    }

    private fun mockSendMultipleIntent(type: String?): Intent = mock(Intent::class.java).also { intent ->
        `when`(intent.getStringExtra(AppEntryActionCodec.EXTRA_KEY)).thenReturn(null)
        `when`(intent.action).thenReturn(Intent.ACTION_SEND_MULTIPLE)
        `when`(intent.type).thenReturn(type)
        `when`(intent.clipData).thenReturn(null)
        `when`(intent.data).thenReturn(null)
        stubSingleExtraStream(intent, null)
        stubArrayListExtraStream(intent, null)
    }

    private fun mockViewIntent(type: String?, data: Uri?): Intent = mock(Intent::class.java).also { intent ->
        `when`(intent.getStringExtra(AppEntryActionCodec.EXTRA_KEY)).thenReturn(null)
        `when`(intent.action).thenReturn(Intent.ACTION_VIEW)
        `when`(intent.type).thenReturn(type)
        `when`(intent.data).thenReturn(data)
        `when`(intent.clipData).thenReturn(null)
        stubSingleExtraStream(intent, null)
        stubArrayListExtraStream(intent, null)
    }

    @Suppress("DEPRECATION")
    private fun stubSingleExtraStream(intent: Intent, uri: Uri?) {
        `when`(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)).thenReturn(uri)
        `when`(intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)).thenReturn(uri)
    }

    @Suppress("DEPRECATION")
    private fun stubArrayListExtraStream(intent: Intent, uris: ArrayList<Uri>?) {
        `when`(intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)).thenReturn(uris)
        `when`(intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)).thenReturn(uris)
    }

    private fun mockUri(lastPathSegment: String): Uri = mock(Uri::class.java).also { uri ->
        `when`(uri.lastPathSegment).thenReturn(lastPathSegment)
        `when`(uri.scheme).thenReturn("content")
        `when`(uri.authority).thenReturn("other.documents")
    }

    private fun mockContextWithResolvedType(uri: Uri, mimeType: String): Context {
        val resolver = mock(ContentResolver::class.java)
        `when`(resolver.getType(uri)).thenReturn(mimeType)
        return mock(Context::class.java).also { context ->
            `when`(context.contentResolver).thenReturn(resolver)
        }
    }

    private fun mockClipData(
        uris: Array<Uri>,
        mimeTypes: Array<String> = emptyArray()
    ): ClipData {
        val clipData = mock(ClipData::class.java)
        val description = mock(android.content.ClipDescription::class.java)
        `when`(clipData.itemCount).thenReturn(uris.size)
        `when`(clipData.description).thenReturn(description)
        `when`(description.mimeTypeCount).thenReturn(mimeTypes.size)
        mimeTypes.forEachIndexed { index, mimeType ->
            `when`(description.getMimeType(index)).thenReturn(mimeType)
        }
        uris.forEachIndexed { index, uri ->
            val item = mock(ClipData.Item::class.java)
            `when`(item.uri).thenReturn(uri)
            `when`(clipData.getItemAt(index)).thenReturn(item)
        }
        return clipData
    }
}
