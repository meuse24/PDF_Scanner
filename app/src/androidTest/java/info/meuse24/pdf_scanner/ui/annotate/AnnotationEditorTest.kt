package info.meuse24.pdf_scanner.ui.annotate

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.platform.app.InstrumentationRegistry
import info.meuse24.pdf_scanner.R
import info.meuse24.pdf_scanner.domain.model.Document
import info.meuse24.pdf_scanner.domain.usecase.AnnotationRect
import info.meuse24.pdf_scanner.domain.usecase.AnnotationText
import info.meuse24.pdf_scanner.domain.usecase.AnnotationTextStyle
import info.meuse24.pdf_scanner.ui.documentaction.DocumentEditUiState
import info.meuse24.pdf_scanner.ui.documentaction.DocumentPagePreviewUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import info.meuse24.pdf_scanner.domain.usecase.AnnotationStroke
import info.meuse24.pdf_scanner.domain.usecase.StrokeKind
import org.junit.Rule
import org.junit.Test

class AnnotationEditorTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun arrowEndpointsDuplicateRedoAndDate() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val document = Document(1, "example", "example.pdf", 0, 1, 100)
        val bitmap = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)
        var strokes = emptyList<AnnotationStroke>()
        var notes = emptyList<AnnotationText>()
        compose.setContent {
            MaterialTheme {
                AnnotationEditor(
                    DocumentEditUiState(record = document), DocumentPagePreviewUiState(bitmap),
                    loadPage = {}, onApply = { lines, _, _, text -> strokes = lines; notes = text }, clearError = {}
                )
            }
        }
        fun text(id: Int) = compose.onNodeWithText(context.getString(id))
        fun button(id: Int) = compose.onNodeWithContentDescription(context.getString(id))
        text(R.string.annotate_tool_mark).performClick()
        text(R.string.annotate_tool_arrow).performClick()
        val page = compose.onNodeWithContentDescription(context.getString(R.string.annotate_page_content_description, 1))
        page.performTouchInput {
            val side = minOf(width, height)
            swipe(center - Offset(.3f * side, 0f), center + Offset(.3f * side, 0f))
        }
        page.performTouchInput {
            val side = minOf(width, height)
            swipe(center + Offset(.3f * side, 0f), center + Offset(.3f * side, .2f * side))
        }
        button(R.string.annotate_duplicate).performClick()
        button(R.string.annotate_action_undo).performClick()
        button(R.string.pdf_viewer_more_actions).performClick()
        text(R.string.annotate_redo).performClick()
        text(R.string.annotate_tool_arrow).performClick()
        text(R.string.annotate_tool_date).performClick()
        page.performTouchInput { click(center - Offset(0f, .25f * minOf(width, height))) }
        button(R.string.annotate_apply).performClick()
        compose.runOnIdle {
            assertEquals(2, strokes.size)
            assertEquals(StrokeKind.ARROW, strokes.first().kind)
            assertEquals(.7f, strokes.first().points.last().second, .01f)
            assertEquals(.75f, strokes.last().points.last().second, .01f)
            assertTrue(notes.single().text.isNotBlank())
        }
    }

    @Test
    fun formatAndResizeANote() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val document = Document(1, "example", "example.pdf", 0, 1, 100)
        val bitmap = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(-1) }
        var saved = emptyList<AnnotationText>()
        compose.setContent {
            MaterialTheme {
                AnnotationEditor(
                    DocumentEditUiState(record = document), DocumentPagePreviewUiState(bitmap),
                    loadPage = {}, onApply = { _, _, _, notes -> saved = notes }, clearError = {}
                )
            }
        }
        fun text(id: Int) = compose.onNodeWithText(context.getString(id))
        fun button(id: Int) = compose.onNodeWithContentDescription(context.getString(id))
        text(R.string.annotate_tool_mark).performClick()
        text(R.string.annotate_tool_text).performClick()
        val page = compose.onNodeWithContentDescription(context.getString(R.string.annotate_page_content_description, 1))
        page.performTouchInput { click(center) }
        compose.onNode(hasSetTextAction()).performTextInput("Hello")
        text(R.string.annotate_comment_add).performClick()
        button(R.string.annotate_text_format).performClick()
        text(R.string.annotate_text_bold).performClick()
        text(R.string.annotate_text_italic).performClick()
        text(R.string.annotate_text_underline).performClick()
        androidx.test.espresso.Espresso.pressBack()
        page.performTouchInput {
            val side = minOf(width, height)
            swipe(center + Offset(.085f * side, .01f * side), center + Offset(.23f * side, .08f * side))
        }
        button(R.string.annotate_apply).performClick()
        compose.runOnIdle {
            val note = saved.single()
            assertEquals("Hello", note.text)
            assertEquals(AnnotationTextStyle(true, true, true), note.style)
            assertTrue(note.fontSizeFraction > .05f)
        }
    }

    @Test
    fun resizeReselectedRectangleThenMoveAndSave() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val document = Document(1, "example", "example.pdf", 0, 2, 100, isSearchable = true)
        val bitmap = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(-1) }
        var saved = emptyList<AnnotationRect>()
        compose.setContent {
            MaterialTheme {
                AnnotationEditor(
                    DocumentEditUiState(record = document), DocumentPagePreviewUiState(bitmap),
                    loadPage = {}, onApply = { _, rects, _, _ -> saved = rects }, clearError = {}
                )
            }
        }
        compose.onNodeWithText(context.getString(R.string.annotate_tool_mark)).performClick()
        compose.onNodeWithText(context.getString(R.string.annotate_tool_rect_frame)).performClick()
        val page = compose.onNodeWithContentDescription(context.getString(R.string.annotate_page_content_description, 1))
        val before = page.fetchSemanticsNode().boundsInRoot
        val side = minOf(before.width, before.height)
        fun point(x: Float, y: Float) = Offset(before.width / 2 + (x - .5f) * side, before.height / 2 + (y - .5f) * side)
        page.performTouchInput { swipe(point(.2f, .2f), point(.6f, .6f)) }
        compose.onNodeWithContentDescription(context.getString(R.string.annotate_selected_clear)).performClick()
        page.performTouchInput { down(point(.4f, .4f)); up() }
        assertEquals(before, page.fetchSemanticsNode().boundsInRoot)
        page.performTouchInput { swipe(point(.6f, .6f), point(.8f, .7f)) }
        page.performTouchInput { swipe(point(.8f, .7f), point(.7f, .5f)) }
        compose.onNodeWithContentDescription(context.getString(R.string.annotate_action_undo)).performClick()
        page.performTouchInput { swipe(point(.5f, .45f), point(.6f, .55f)) }
        compose.onNodeWithContentDescription(context.getString(R.string.annotate_apply)).performClick()
        compose.runOnIdle {
            assertTrue(saved.size == 1)
            val rect = saved.single()
            assertEquals(.3f, rect.left, .01f)
            assertEquals(.3f, rect.top, .01f)
            assertEquals(.9f, rect.right, .01f)
            assertEquals(.8f, rect.bottom, .01f)
        }
    }
}
