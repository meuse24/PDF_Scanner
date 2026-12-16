package info.meuse24.pdf_scanner.ui.annotate

import info.meuse24.pdf_scanner.domain.usecase.AnnotationStroke
import info.meuse24.pdf_scanner.domain.usecase.AnnotationTextStyle
import info.meuse24.pdf_scanner.domain.usecase.StrokeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnotationHistoryTest {
    private val note = AnnotationTextDraft(0, .9f, .99f, "ABC", .04f, -1,
        AnnotationTextStyle(true, true, true)).fitOnPage()
    private val empty = AnnotationElementState(emptyList(), emptyList(), emptyList(), emptyList())

    @Test
    fun sessionCommitsOncePerDragAndPreservesRedoOnNoOp() {
        val session = AnnotationSession(0, AnnotationHistory())
        session.addNote(note)
        val initial = session.state
        val target = checkNotNull(session.selection)
        session.preview(moveSelectionBy(target, -.1f, 0f, initial), target)
        session.preview(moveSelectionBy(target, -.2f, 0f, initial), target)
        session.finishGesture(initial)
        val moved = session.state
        session.restore(redo = false)
        assertEquals(initial, session.state)
        session.select(target)
        session.color(note.color)
        assertTrue(session.canRedo)
        session.restore(redo = true)
        assertEquals(moved, session.state)
        session.select(target)
        session.duplicate()
        session.delete()
        assertEquals(moved, session.state)
        session.restore(redo = false)
        assertEquals(2, session.state.comments.size)
        session.clearAll()
        assertEquals(empty, session.state)
        session.restore(redo = false)
        assertEquals(2, session.state.comments.size)
    }

    @Test
    fun savedElementsRestoreMixedTypesAndEmptyLists() {
        val arrow = AnnotationStroke(listOf(.1f to .2f, .8f to .6f), 0, kind = StrokeKind.ARROW)
        val state = empty.copy(strokes = listOf(arrow), comments = listOf(note))
        val scope = androidx.compose.runtime.saveable.SaverScope { true }
        val saved = with(elementSaver) { scope.save(state) }
        assertEquals(state, elementSaver.restore(checkNotNull(saved)))
    }

    @Test
    fun duplicateKeepsStyleAndMovesAwayFromPageEdge() {
        val state = empty.copy(comments = listOf(note))
        val (next, selection) = state.duplicate(AnnotationSelection(AnnotationHistoryKind.COMMENT, 0))
        assertEquals(1, selection.index)
        assertEquals(note, next.comments.first())
        val copy = next.comments.last()
        assertTrue(copy.anchorX < note.anchorX && copy.anchorY < note.anchorY)
        assertEquals(note, copy.copy(anchorX = note.anchorX, anchorY = note.anchorY))
    }

    @Test
    fun newEditsOnlyInvalidateRedoOnTheirPage() {
        val history = AnnotationHistory()
        val first = empty.copy(comments = listOf(note))
        val other = note.copy(pageIndex = 1)
        history.record(0, empty)
        history.record(1, first)
        val both = first.copy(comments = listOf(note, other))
        val second = history.restore(0, both, redo = false)
        assertEquals(listOf(other), second.comments)
        assertEquals(empty, history.restore(1, second, redo = false))
        history.record(1, empty)
        assertFalse(history.canRedo(1))
        assertTrue(history.canRedo(0))
        assertEquals(first, history.restore(0, empty, redo = true))
    }

    @Test
    fun verticalArrowCanReverseDirectionWithoutMovingTip() {
        val arrow = AnnotationStroke(listOf(.4f to .7f, .4f to .3f), 0, kind = StrokeKind.ARROW)
        val state = empty.copy(strokes = listOf(arrow))
        val selection = AnnotationSelection(AnnotationHistoryKind.STROKE, 0)
        val frame = selectionFrame(selection, state)!!
        val handle = frame.cornerAt(arrow.points.first(), 300f, 600f, 30f)!!
        val moved = resizeSelectionBy(selection, handle, 0f, -.9f, state).strokes.single()
        assertEquals(listOf(.4f to 0f, .4f to .3f), moved.points)
        assertEquals(StrokeKind.ARROW, moved.kind)
    }
}
