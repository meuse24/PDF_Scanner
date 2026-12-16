package info.meuse24.pdf_scanner.ui.annotate

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import info.meuse24.pdf_scanner.domain.usecase.AnnotationOval
import info.meuse24.pdf_scanner.domain.usecase.AnnotationRect
import info.meuse24.pdf_scanner.domain.usecase.AnnotationShape
import info.meuse24.pdf_scanner.domain.usecase.AnnotationStroke
import info.meuse24.pdf_scanner.domain.usecase.AnnotationText

private val emptyElements = AnnotationElementState(emptyList(), emptyList(), emptyList(), emptyList())

internal val elementSaver = listSaver<AnnotationElementState, Any>(
    save = { state ->
        listOf(
            with(annotateStrokeListSaver) { save(state.strokes) } ?: emptyList<Any>(),
            with(annotateRectListSaver) { save(state.rects) } ?: emptyList<Any>(),
            with(annotateOvalListSaver) { save(state.ovals) } ?: emptyList<Any>(),
            with(annotateCommentListSaver) { save(state.comments) } ?: emptyList<Any>()
        )
    },
    restore = {
        AnnotationElementState(
            annotateStrokeListSaver.restore(it[0]).orEmpty(),
            annotateRectListSaver.restore(it[1]).orEmpty(),
            annotateOvalListSaver.restore(it[2]).orEmpty(),
            annotateCommentListSaver.restore(it[3]).orEmpty()
        )
    }
)

@Composable
internal fun rememberAnnotationSession(page: Int): AnnotationSession {
    val history = viewModel<AnnotationHistory>()
    val elements = rememberSaveable(stateSaver = elementSaver) { mutableStateOf(emptyElements) }
    val selection = rememberSaveable(stateSaver = annotationSelectionSaver) { mutableStateOf<AnnotationSelection?>(null) }
    return remember(page, history) { AnnotationSession(page, history, elements, selection) }
}

internal class AnnotationSession(
    private val page: Int,
    private val history: AnnotationHistory,
    elements: MutableState<AnnotationElementState> = mutableStateOf(emptyElements),
    selected: MutableState<AnnotationSelection?> = mutableStateOf(null)
) {
    var state by elements
        private set
    var selection by selected
        private set
    val canUndo get() = history.canUndo(page)
    val canRedo get() = history.canRedo(page)

    fun select(value: AnnotationSelection?) {
        selection = value?.takeIf { selectionExists(it, state) }
    }

    private fun commit(next: AnnotationElementState, target: AnnotationSelection? = selection) {
        if (next != state) history.record(page, state)
        state = next
        select(target)
    }

    // A drag previews many positions but only adds one history entry on release.
    fun preview(next: AnnotationElementState, target: AnnotationSelection) {
        state = next
        select(target)
    }

    fun finishGesture(before: AnnotationElementState) {
        if (before != state) history.record(page, before)
    }

    fun restore(redo: Boolean) {
        state = history.restore(page, state, redo)
        selection = null
    }

    fun clearPage() = commit(state.copy(
        strokes = state.strokes.filterNot { it.pageIndex == page },
        rects = state.rects.filterNot { it.pageIndex == page },
        ovals = state.ovals.filterNot { it.pageIndex == page },
        comments = state.comments.filterNot { it.pageIndex == page }
    ), null)

    fun clearAll() {
        allAnnotatedPages(state).forEach { history.record(it, state) }
        state = emptyElements
        selection = null
    }

    fun addShape(shape: AnnotationShape?) {
        if (shape == null) return
        val target = when (shape) {
            is AnnotationStroke -> AnnotationSelection(AnnotationHistoryKind.STROKE, state.strokes.size)
            is AnnotationRect -> AnnotationSelection(AnnotationHistoryKind.RECT, state.rects.size)
            is AnnotationOval -> AnnotationSelection(AnnotationHistoryKind.OVAL, state.ovals.size)
        }
        commit(state.withShape(shape), target)
    }

    fun mark(stroke: AnnotationStroke, snapped: List<AnnotationRect>) {
        val next = if (snapped.isEmpty()) state.withShape(stroke) else state.copy(rects = state.rects + snapped)
        commit(next, null)
    }

    fun addNote(note: AnnotationTextDraft) {
        commit(state.copy(comments = state.comments + note), AnnotationSelection(AnnotationHistoryKind.COMMENT, state.comments.size))
    }

    fun updateNote(index: Int, note: AnnotationTextDraft) {
        val notes = state.comments.toMutableList().apply { this[index] = note }
        commit(state.copy(comments = notes), AnnotationSelection(AnnotationHistoryKind.COMMENT, index))
    }

    fun duplicate() {
        val (next, copy) = state.duplicate(selection ?: return)
        commit(next, copy)
    }

    fun delete(target: AnnotationSelection? = selection) {
        commit(deleteSelection(target ?: return, state), null)
    }

    fun color(value: Int) {
        commit(applySelectionColor(selection ?: return, value, state))
    }

    fun width(value: Float) {
        commit(applySelectionWidth(selection ?: return, value, state))
    }

    fun export(
        draft: AnnotationShape?,
        marker: AnnotationStroke?,
        apply: (List<AnnotationStroke>, List<AnnotationRect>, List<AnnotationOval>, List<AnnotationText>) -> Unit
    ) {
        val final = state.withShape(marker).withShape(draft)
        val notes = final.comments.map {
            AnnotationText(it.pageIndex, it.anchorX, it.anchorY, it.displayText, it.fontSizeFraction, it.color, it.style)
        }
        apply(final.strokes, final.rects, final.ovals, notes)
    }
}

private fun AnnotationElementState.withShape(shape: AnnotationShape?) = when (shape) {
    is AnnotationStroke -> copy(strokes = strokes + shape)
    is AnnotationRect -> copy(rects = rects + shape)
    is AnnotationOval -> copy(ovals = ovals + shape)
    null -> this
}
