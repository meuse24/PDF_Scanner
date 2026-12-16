package info.meuse24.pdf_scanner.ui.annotate

import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.ViewModel

// Keep immutable page snapshots in memory across rotation, outside the Android saved-state bundle.
internal class AnnotationHistory : ViewModel() {
    private val past = mutableStateMapOf<Int, List<AnnotationElementState>>()
    private val future = mutableStateMapOf<Int, List<AnnotationElementState>>()

    fun canUndo(page: Int) = !past[page].isNullOrEmpty()
    fun canRedo(page: Int) = !future[page].isNullOrEmpty()

    fun record(page: Int, before: AnnotationElementState) {
        past[page] = (past[page].orEmpty() + before.page(page)).takeLast(100)
        future.remove(page)
    }

    fun restore(page: Int, current: AnnotationElementState, redo: Boolean): AnnotationElementState {
        val source = if (redo) future else past
        val destination = if (redo) past else future
        val entries = source[page].orEmpty()
        val saved = entries.lastOrNull() ?: return current
        source[page] = entries.dropLast(1)
        destination[page] = destination[page].orEmpty() + current.page(page)
        return AnnotationElementState(
            current.strokes.filterNot { it.pageIndex == page } + saved.strokes,
            current.rects.filterNot { it.pageIndex == page } + saved.rects,
            current.ovals.filterNot { it.pageIndex == page } + saved.ovals,
            current.comments.filterNot { it.pageIndex == page } + saved.comments
        )
    }

    private fun AnnotationElementState.page(page: Int) = AnnotationElementState(
        strokes.filter { it.pageIndex == page }, rects.filter { it.pageIndex == page },
        ovals.filter { it.pageIndex == page }, comments.filter { it.pageIndex == page }
    )
}

internal fun AnnotationElementState.duplicate(selection: AnnotationSelection): Pair<AnnotationElementState, AnnotationSelection> {
    val frame = selectionFrame(selection, this) ?: return this to selection
    val i = selection.index
    val copy = when (selection.kind) {
        AnnotationHistoryKind.STROKE -> copy(strokes = strokes + strokes[i]) to strokes.size
        AnnotationHistoryKind.RECT -> copy(rects = rects + rects[i]) to rects.size
        AnnotationHistoryKind.OVAL -> copy(ovals = ovals + ovals[i]) to ovals.size
        AnnotationHistoryKind.COMMENT -> copy(comments = comments + comments[i]) to comments.size
    }
    val next = selection.copy(index = copy.second)
    val dx = if (frame.right > .95f) -.05f else .05f
    val dy = if (frame.bottom > .95f) -.05f else .05f
    return moveSelectionBy(next, dx, dy, copy.first) to next
}

internal fun allAnnotatedPages(state: AnnotationElementState) = buildSet {
    state.strokes.mapTo(this) { it.pageIndex }
    state.rects.mapTo(this) { it.pageIndex }
    state.ovals.mapTo(this) { it.pageIndex }
    state.comments.mapTo(this) { it.pageIndex }
}
