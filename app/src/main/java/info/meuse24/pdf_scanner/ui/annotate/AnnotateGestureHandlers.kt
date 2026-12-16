package info.meuse24.pdf_scanner.ui.annotate

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.unit.IntSize
import info.meuse24.pdf_scanner.ui.shared.normalizeViewportPoint

internal suspend fun PointerInputScope.detectAnnotationGestures(
    tool: AnnotateTool,
    page: Int,
    canvasSize: () -> IntSize,
    zoom: () -> Float,
    pan: () -> Offset,
    origin: () -> Offset,
    pdfSize: () -> Size,
    currentState: () -> AnnotationElementState,
    currentSelection: () -> AnnotationSelection?,
    onSelect: (AnnotationSelection?) -> Unit,
    onEdit: (AnnotationElementState, AnnotationSelection) -> Unit,
    onShapeEdited: (AnnotationElementState) -> Unit,
    onStroke: (List<Pair<Float, Float>>) -> Unit,
    onDraft: (AnnotationShapeDraft?) -> Unit,
    onCommitStroke: (List<Pair<Float, Float>>) -> Unit,
    onAddText: (Pair<Float, Float>) -> Unit,
    onCommitShape: (AnnotationShapeDraft) -> Unit,
    onTapShape: (AnnotateTool, Pair<Float, Float>) -> Unit
) {
    if (tool == AnnotateTool.ZOOM) return
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val size = pdfSize()
        if (size.width <= 0f || size.height <= 0f || currentEvent.changes.count { it.pressed } > 1) {
            return@awaitEachGesture
        }
        val scale = zoom()
        val offset = pan()
        val local = info.meuse24.pdf_scanner.ui.shared.mapViewportOffsetToCanvasOffset(
            down.position, canvasSize(), scale, offset.x, offset.y
        ) - origin()
        val margin = 24.dp.toPx() / scale
        if (local.x !in -margin..(size.width + margin) || local.y !in -margin..(size.height + margin)) {
            return@awaitEachGesture
        }
        val start = normalizeViewportPoint(
            down.position, canvasSize(), scale, offset.x, offset.y, origin(), size
        )
        val initial = currentState()
        val active = currentSelection()
        val corner = selectionFrame(active, initial)?.cornerAt(
            start, size.width * scale, size.height * scale, 24.dp.toPx()
        )
        if (corner == null && (local.x !in 0f..size.width || local.y !in 0f..size.height)) return@awaitEachGesture
        val selection = if (corner != null) active else hitTestSelection(page, start, initial)
        if (selection != null) onSelect(selection)
        var dragging = false
        var shapeChanged = false
        var end = start
        val points = mutableListOf(start)
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id }
            if (change == null || event.changes.any { it.id != down.id && it.pressed }) {
                if (dragging && selection != null) onEdit(initial, selection)
                onStroke(emptyList())
                onDraft(null)
                return@awaitEachGesture
            }
            val delta = change.position - down.position
            if (delta.getDistance() > viewConfiguration.touchSlop) dragging = true
            if (dragging) {
                val dx = delta.x / (size.width * scale)
                val dy = delta.y / (size.height * scale)
                end = (start.first + dx).coerceIn(0f, 1f) to (start.second + dy).coerceIn(0f, 1f)
                change.consume()
                when {
                    selection != null -> {
                        // Always use the down snapshot. Pointer events can outpace recomposition.
                        val next = if (corner == null) moveSelectionBy(selection, dx, dy, initial)
                            else resizeSelectionBy(selection, corner, dx, dy, initial)
                        shapeChanged = next != initial
                        onEdit(next, selection)
                    }
                    tool == AnnotateTool.MARK -> {
                        if (points.last() != end) points.add(end)
                        onStroke(points.toList())
                    }
                    tool != AnnotateTool.TEXT && tool != AnnotateTool.DATE -> onDraft(AnnotationShapeDraft(tool, page, start, end))
                }
            }
            if (!change.pressed) break
        }
        if (selection != null && shapeChanged) {
            onShapeEdited(initial)
        } else if (selection == null) {
            onSelect(null)
            when (tool) {
                AnnotateTool.MARK -> {
                    onCommitStroke(points)
                    onStroke(emptyList())
                }
                AnnotateTool.DATE, AnnotateTool.TEXT -> if (!dragging) onAddText(start)
                else -> {
                    if (dragging) onCommitShape(AnnotationShapeDraft(tool, page, start, end))
                    else onTapShape(tool, start)
                    onDraft(null)
                }
            }
        }
    }
}
