package info.meuse24.pdf_scanner.ui.annotate

import info.meuse24.pdf_scanner.domain.usecase.AnnotationOval
import info.meuse24.pdf_scanner.domain.usecase.AnnotationRect
import info.meuse24.pdf_scanner.domain.usecase.AnnotationShapeStyle
import info.meuse24.pdf_scanner.domain.usecase.AnnotationStroke
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

internal data class AnnotationSelection(
    val kind: AnnotationHistoryKind,
    val index: Int
)

internal data class AnnotationElementState(
    val strokes: List<AnnotationStroke>,
    val rects: List<AnnotationRect>,
    val ovals: List<AnnotationOval>,
    val comments: List<AnnotationTextDraft>
)

internal data class AnnotationSelectionFrame(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val handleX: Float,
    val handleY: Float,
    val resizable: Boolean = false,
    val endpoints: List<Pair<Float, Float>>? = null
)

internal enum class ResizeCorner(val left: Boolean, val top: Boolean) {
    TOP_LEFT(true, true), TOP_RIGHT(false, true), BOTTOM_LEFT(true, false), BOTTOM_RIGHT(false, false)
}

internal fun AnnotationSelectionFrame.cornerAt(
    point: Pair<Float, Float>,
    widthPx: Float,
    heightPx: Float,
    radiusPx: Float
): ResizeCorner? {
    if (!resizable) return null
    val x = point.first
    val y = point.second
    if (endpoints != null) {
        fun distance(p: Pair<Float, Float>) = kotlin.math.hypot((x - p.first) * widthPx, (y - p.second) * heightPx)
        val a = distance(endpoints.first())
        val b = distance(endpoints.last())
        // Reserve the middle third for moving short segments.
        if (min(a, b) > radiusPx || min(a, b) * 2 > max(a, b)) return null
        return if (a < b) ResizeCorner.TOP_LEFT else ResizeCorner.BOTTOM_RIGHT
    }
    val midX = (left + right) / 2
    val midY = (top + bottom) / 2
    // Keep a move target in the centre even when the four touch targets overlap.
    if (kotlin.math.abs(x - midX) < (right - left) / 4 &&
        kotlin.math.abs(y - midY) < (bottom - top) / 4) return null
    val corner = ResizeCorner.entries.first { it.left == (x < midX) && it.top == (y < midY) }
    val dx = (x - if (corner.left) left else right) * widthPx
    val dy = (y - if (corner.top) top else bottom) * heightPx
    return corner.takeIf { dx * dx + dy * dy <= radiusPx * radiusPx }
}

internal fun resizeSelectionBy(
    selection: AnnotationSelection,
    corner: ResizeCorner,
    dx: Float,
    dy: Float,
    state: AnnotationElementState
): AnnotationElementState {
    val frame = selectionFrame(selection, state) ?: return state
    if (!frame.resizable) return state
    if (frame.endpoints != null) {
        val points = frame.endpoints.toMutableList()
        val index = if (corner.left) 0 else 1
        val (x, y) = points[index]
        points[index] = (x + dx).coerceIn(0f, 1f) to (y + dy).coerceIn(0f, 1f)
        if (kotlin.math.hypot(points[0].first - points[1].first, points[0].second - points[1].second) < .01f) return state
        return state.copy(strokes = state.strokes.toMutableList().apply {
            this[selection.index] = this[selection.index].copy(points = points)
        })
    }
    if (selection.kind == AnnotationHistoryKind.COMMENT) {
        val note = state.comments[selection.index]
        // Project the drag onto the diagonal in page units, keeping the opposite corner fixed.
        val w = frame.right - frame.left
        val h = (frame.bottom - frame.top) / note.pageAspect
        val horizontal = if (corner.left) -dx else dx
        val vertical = (if (corner.top) -dy else dy) / note.pageAspect
        val factor = 1f + (horizontal * w + vertical * h) / (w * w + h * h)
        val maxWidth = if (corner.left) frame.right else 1f - frame.left
        val maxHeight = if (corner.top) frame.bottom else 1f - frame.top
        val limit = minOf(.25f, maxWidth / note.boxWidthEm, maxHeight / note.boxHeightFraction)
        val size = (note.fontSizeFraction * factor).coerceIn(min(.01f, limit), limit)
        val x = if (corner.left) frame.right - size * note.boxWidthEm else frame.left
        val y = if (corner.top) frame.bottom - size * note.boxHeightFraction else frame.top
        val resized = note.copy(fontSizeFraction = size, anchorX = x + size * TEXT_PADDING,
            anchorY = y + size * note.pageAspect)
        return state.copy(comments = state.comments.toMutableList().apply { this[selection.index] = resized })
    }
    val minWidth = min(0.02f, frame.right - frame.left)
    val minHeight = min(0.02f, frame.bottom - frame.top)
    val left = if (corner.left) (frame.left + dx).coerceIn(0f, frame.right - minWidth) else frame.left
    val top = if (corner.top) (frame.top + dy).coerceIn(0f, frame.bottom - minHeight) else frame.top
    val right = if (corner.left) frame.right else (frame.right + dx).coerceIn(frame.left + minWidth, 1f)
    val bottom = if (corner.top) frame.bottom else (frame.bottom + dy).coerceIn(frame.top + minHeight, 1f)
    val index = selection.index
    return when (selection.kind) {
        AnnotationHistoryKind.RECT -> state.copy(rects = state.rects.toMutableList().apply {
            this[index] = this[index].copy(left = left, top = top, right = right, bottom = bottom)
        })
        AnnotationHistoryKind.OVAL -> state.copy(ovals = state.ovals.toMutableList().apply {
            this[index] = this[index].copy(left = left, top = top, right = right, bottom = bottom)
        })
        else -> state
    }
}

internal fun hitTestSelection(
    pageIndex: Int,
    point: Pair<Float, Float>,
    state: AnnotationElementState
): AnnotationSelection? {
    for (index in state.comments.indices.reversed()) {
        val comment = state.comments[index]
        if (comment.pageIndex == pageIndex && isPointNearComment(point, comment)) {
            return AnnotationSelection(AnnotationHistoryKind.COMMENT, index)
        }
    }
    for (index in state.strokes.indices.reversed()) {
        val stroke = state.strokes[index]
        if (stroke.pageIndex == pageIndex && isPointNearStroke(point, stroke)) {
            return AnnotationSelection(AnnotationHistoryKind.STROKE, index)
        }
    }
    for (index in state.ovals.indices.reversed()) {
        val oval = state.ovals[index]
        if (oval.pageIndex == pageIndex && isPointInOval(point, oval)) {
            return AnnotationSelection(AnnotationHistoryKind.OVAL, index)
        }
    }
    for (index in state.rects.indices.reversed()) {
        val rect = state.rects[index]
        if (rect.pageIndex == pageIndex && isPointInRect(point, rect)) {
            return AnnotationSelection(AnnotationHistoryKind.RECT, index)
        }
    }

    return null
}

internal fun moveSelectionBy(
    selection: AnnotationSelection,
    deltaX: Float,
    deltaY: Float,
    state: AnnotationElementState
): AnnotationElementState {
    return when (selection.kind) {
        AnnotationHistoryKind.STROKE -> {
            val stroke = state.strokes[selection.index]
            val bounds = strokeBounds(stroke)
            val moveX = deltaX.coerceIn(-bounds.left, 1f - bounds.right)
            val moveY = deltaY.coerceIn(-bounds.top, 1f - bounds.bottom)
            state.copy(
                strokes = state.strokes.toMutableList().apply {
                    this[selection.index] = stroke.copy(
                        points = stroke.points.map { point ->
                            (point.first + moveX).coerceIn(0f, 1f) to (point.second + moveY).coerceIn(0f, 1f)
                        }
                    )
                }
            )
        }
        AnnotationHistoryKind.RECT -> {
            val rect = state.rects[selection.index]
            val moveX = deltaX.coerceIn(-rect.left, 1f - rect.right)
            val moveY = deltaY.coerceIn(-rect.top, 1f - rect.bottom)
            state.copy(
                rects = state.rects.toMutableList().apply {
                    this[selection.index] = rect.copy(
                        left = rect.left + moveX,
                        right = rect.right + moveX,
                        top = rect.top + moveY,
                        bottom = rect.bottom + moveY
                    )
                }
            )
        }
        AnnotationHistoryKind.OVAL -> {
            val oval = state.ovals[selection.index]
            val moveX = deltaX.coerceIn(-oval.left, 1f - oval.right)
            val moveY = deltaY.coerceIn(-oval.top, 1f - oval.bottom)
            state.copy(
                ovals = state.ovals.toMutableList().apply {
                    this[selection.index] = oval.copy(
                        left = oval.left + moveX,
                        right = oval.right + moveX,
                        top = oval.top + moveY,
                        bottom = oval.bottom + moveY
                    )
                }
            )
        }
        AnnotationHistoryKind.COMMENT -> {
            val comment = state.comments[selection.index]
            state.copy(
                comments = state.comments.toMutableList().apply {
                    this[selection.index] = comment.copy(
                        anchorX = (comment.anchorX + deltaX).coerceIn(0f, 1f),
                        anchorY = (comment.anchorY + deltaY).coerceIn(0f, 1f)
                    ).fitOnPage()
                }
            )
        }
    }
}

internal fun selectionExists(
    selection: AnnotationSelection?,
    state: AnnotationElementState
): Boolean = selectionFrame(selection, state) != null

internal fun selectionColor(
    selection: AnnotationSelection?,
    state: AnnotationElementState
): Int? {
    val safeSelection = selection ?: return null
    return when (safeSelection.kind) {
        AnnotationHistoryKind.STROKE -> state.strokes.getOrNull(safeSelection.index)?.color
        AnnotationHistoryKind.RECT -> state.rects.getOrNull(safeSelection.index)?.color
        AnnotationHistoryKind.OVAL -> state.ovals.getOrNull(safeSelection.index)?.color
        AnnotationHistoryKind.COMMENT -> state.comments.getOrNull(safeSelection.index)?.color
    }
}

internal fun selectionWidthFraction(
    selection: AnnotationSelection?,
    state: AnnotationElementState
): Float? {
    val safeSelection = selection ?: return null
    return when (safeSelection.kind) {
        AnnotationHistoryKind.STROKE -> state.strokes.getOrNull(safeSelection.index)?.strokeWidthFraction
        AnnotationHistoryKind.RECT -> state.rects.getOrNull(safeSelection.index)?.strokeWidthFraction
        AnnotationHistoryKind.OVAL -> state.ovals.getOrNull(safeSelection.index)?.strokeWidthFraction
        AnnotationHistoryKind.COMMENT -> state.comments.getOrNull(safeSelection.index)?.let {
            widthFractionFromCommentFontSize(it.fontSizeFraction)
        }
    }
}

internal fun selectionText(
    selection: AnnotationSelection?,
    state: AnnotationElementState
): String? = selection
    ?.takeIf { it.kind == AnnotationHistoryKind.COMMENT }
    ?.let { state.comments.getOrNull(it.index)?.text }

internal fun applySelectionColor(
    selection: AnnotationSelection,
    color: Int,
    state: AnnotationElementState
): AnnotationElementState = when (selection.kind) {
    AnnotationHistoryKind.STROKE -> state.copy(
        strokes = state.strokes.toMutableList().apply {
            getOrNull(selection.index)?.let { this[selection.index] = it.copy(color = if (it.isSegment) color.toOpaqueColor() else color.toMarkerColor()) }
        }
    )
    AnnotationHistoryKind.RECT -> state.copy(
        rects = state.rects.toMutableList().apply {
            getOrNull(selection.index)?.let { this[selection.index] = it.copy(color = color.toOpaqueColor()) }
        }
    )
    AnnotationHistoryKind.OVAL -> state.copy(
        ovals = state.ovals.toMutableList().apply {
            getOrNull(selection.index)?.let { this[selection.index] = it.copy(color = color.toOpaqueColor()) }
        }
    )
    AnnotationHistoryKind.COMMENT -> state.copy(
        comments = state.comments.toMutableList().apply {
            getOrNull(selection.index)?.let { this[selection.index] = it.copy(color = color.toOpaqueColor()) }
        }
    )
}

internal fun applySelectionWidth(
    selection: AnnotationSelection,
    widthFraction: Float,
    state: AnnotationElementState
): AnnotationElementState = when (selection.kind) {
    AnnotationHistoryKind.STROKE -> state.copy(
        strokes = state.strokes.toMutableList().apply {
            getOrNull(selection.index)?.let { this[selection.index] = it.copy(strokeWidthFraction = widthFraction) }
        }
    )
    AnnotationHistoryKind.RECT -> state.copy(
        rects = state.rects.toMutableList().apply {
            getOrNull(selection.index)?.let { this[selection.index] = it.copy(strokeWidthFraction = widthFraction) }
        }
    )
    AnnotationHistoryKind.OVAL -> state.copy(
        ovals = state.ovals.toMutableList().apply {
            getOrNull(selection.index)?.let { this[selection.index] = it.copy(strokeWidthFraction = widthFraction) }
        }
    )
    AnnotationHistoryKind.COMMENT -> state.copy(
        comments = state.comments.toMutableList().apply {
            getOrNull(selection.index)?.let {
                this[selection.index] = it.copy(fontSizeFraction = commentFontSizeFromWidth(widthFraction)).fitOnPage()
            }
        }
    )
}

internal fun applySelectionText(
    selection: AnnotationSelection,
    text: String,
    state: AnnotationElementState
): AnnotationElementState {
    if (selection.kind != AnnotationHistoryKind.COMMENT) return state
    return state.copy(
        comments = state.comments.toMutableList().apply {
            getOrNull(selection.index)?.let { this[selection.index] = it.copy(text = text) }
        }
    )
}

internal fun deleteSelection(
    selection: AnnotationSelection,
    state: AnnotationElementState
): AnnotationElementState = when (selection.kind) {
    AnnotationHistoryKind.STROKE -> state.copy(
        strokes = state.strokes.toMutableList().apply {
            if (selection.index in indices) removeAt(selection.index)
        }
    )
    AnnotationHistoryKind.RECT -> state.copy(
        rects = state.rects.toMutableList().apply {
            if (selection.index in indices) removeAt(selection.index)
        }
    )
    AnnotationHistoryKind.OVAL -> state.copy(
        ovals = state.ovals.toMutableList().apply {
            if (selection.index in indices) removeAt(selection.index)
        }
    )
    AnnotationHistoryKind.COMMENT -> state.copy(
        comments = state.comments.toMutableList().apply {
            if (selection.index in indices) removeAt(selection.index)
        }
    )
}

internal fun selectionFrame(
    selection: AnnotationSelection?,
    state: AnnotationElementState
): AnnotationSelectionFrame? {
    val safeSelection = selection ?: return null
    return when (safeSelection.kind) {
        AnnotationHistoryKind.STROKE -> state.strokes.getOrNull(safeSelection.index)?.let(::strokeFrame)
        AnnotationHistoryKind.RECT -> state.rects.getOrNull(safeSelection.index)?.let(::rectFrame)
        AnnotationHistoryKind.OVAL -> state.ovals.getOrNull(safeSelection.index)?.let(::ovalFrame)
        AnnotationHistoryKind.COMMENT -> state.comments.getOrNull(safeSelection.index)?.let(::commentFrame)
    }
}

internal fun selectionKindLabelRes(
    selection: AnnotationSelection?
): Int? = when (selection?.kind) {
    AnnotationHistoryKind.STROKE -> info.meuse24.pdf_scanner.R.string.annotate_selection_mark
    AnnotationHistoryKind.RECT -> info.meuse24.pdf_scanner.R.string.annotate_selection_rect
    AnnotationHistoryKind.OVAL -> info.meuse24.pdf_scanner.R.string.annotate_selection_oval
    AnnotationHistoryKind.COMMENT -> info.meuse24.pdf_scanner.R.string.annotate_selection_text
    null -> null
}

internal fun createTapStroke(
    pageIndex: Int,
    point: Pair<Float, Float>,
    widthFraction: Float,
    color: Int
): AnnotationStroke = AnnotationStroke(
    points = listOf(point),
    pageIndex = pageIndex,
    strokeWidthFraction = widthFraction,
    color = color
)

internal fun createTapRect(
    pageIndex: Int,
    center: Pair<Float, Float>,
    widthFraction: Float,
    color: Int,
    filled: Boolean
): AnnotationRect {
    val halfWidth = 0.09f
    val halfHeight = 0.055f
    val left = (center.first - halfWidth).coerceIn(0f, 1f)
    val right = (center.first + halfWidth).coerceIn(0f, 1f)
    val top = (center.second - halfHeight).coerceIn(0f, 1f)
    val bottom = (center.second + halfHeight).coerceIn(0f, 1f)
    return AnnotationRect(
        left = min(left, right),
        top = min(top, bottom),
        right = max(left, right),
        bottom = max(top, bottom),
        pageIndex = pageIndex,
        color = color,
        style = if (filled) AnnotationShapeStyle.FILLED else AnnotationShapeStyle.FRAME,
        strokeWidthFraction = widthFraction
    )
}

internal fun createTapOval(
    pageIndex: Int,
    center: Pair<Float, Float>,
    widthFraction: Float,
    color: Int,
    filled: Boolean
): AnnotationOval {
    val halfWidth = 0.09f
    val halfHeight = 0.055f
    val left = (center.first - halfWidth).coerceIn(0f, 1f)
    val right = (center.first + halfWidth).coerceIn(0f, 1f)
    val top = (center.second - halfHeight).coerceIn(0f, 1f)
    val bottom = (center.second + halfHeight).coerceIn(0f, 1f)
    return AnnotationOval(
        left = min(left, right),
        top = min(top, bottom),
        right = max(left, right),
        bottom = max(top, bottom),
        pageIndex = pageIndex,
        color = color,
        style = if (filled) AnnotationShapeStyle.FILLED else AnnotationShapeStyle.FRAME,
        strokeWidthFraction = widthFraction
    )
}

private data class StrokeBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

private fun strokeBounds(stroke: AnnotationStroke): StrokeBounds {
    val xs = stroke.points.map { it.first }
    val ys = stroke.points.map { it.second }
    return StrokeBounds(
        left = xs.minOrNull() ?: 0f,
        top = ys.minOrNull() ?: 0f,
        right = xs.maxOrNull() ?: 0f,
        bottom = ys.maxOrNull() ?: 0f
    )
}

private fun isPointNearComment(point: Pair<Float, Float>, comment: AnnotationTextDraft): Boolean {
    val bounds = commentBounds(comment)
    if (point.first in (bounds.left - 0.02f)..(bounds.right + 0.02f) &&
        point.second in (bounds.top - 0.02f)..(bounds.bottom + 0.02f)
    ) {
        return true
    }
    val dx = point.first - comment.anchorX
    val dy = point.second - comment.anchorY
    return dx * dx + dy * dy <= 0.06f * 0.06f
}

private fun isPointInRect(point: Pair<Float, Float>, rect: AnnotationRect): Boolean {
    val padding = if (rect.style == AnnotationShapeStyle.FRAME) max(0.025f, rect.strokeWidthFraction * 1.5f) else 0.025f
    return point.first in (rect.left - padding)..(rect.right + padding) &&
        point.second in (rect.top - padding)..(rect.bottom + padding)
}

private fun isPointInOval(point: Pair<Float, Float>, oval: AnnotationOval): Boolean {
    val centerX = (oval.left + oval.right) / 2f
    val centerY = (oval.top + oval.bottom) / 2f
    val radiusX = max((oval.right - oval.left) / 2f, 0.03f)
    val radiusY = max((oval.bottom - oval.top) / 2f, 0.03f)
    val normX = (point.first - centerX) / radiusX
    val normY = (point.second - centerY) / radiusY
    return normX * normX + normY * normY <= 1.35f
}

private fun isPointNearStroke(point: Pair<Float, Float>, stroke: AnnotationStroke): Boolean {
    if (stroke.points.isEmpty()) return false
    if (stroke.points.size == 1) {
        val dx = point.first - stroke.points.first().first
        val dy = point.second - stroke.points.first().second
        return dx * dx + dy * dy <= 0.03f * 0.03f
    }
    val tolerance = max(0.025f, stroke.strokeWidthFraction * 1.8f)
    return stroke.points.zipWithNext().any { (start, end) ->
        distancePointToSegment(point, start, end) <= tolerance
    }
}

private fun distancePointToSegment(
    point: Pair<Float, Float>,
    start: Pair<Float, Float>,
    end: Pair<Float, Float>
): Float {
    val vx = end.first - start.first
    val vy = end.second - start.second
    val wx = point.first - start.first
    val wy = point.second - start.second
    val lenSq = vx * vx + vy * vy
    if (lenSq <= 0.000001f) {
        val dx = point.first - start.first
        val dy = point.second - start.second
        return sqrt(dx * dx + dy * dy)
    }
    val t = ((wx * vx + wy * vy) / lenSq).coerceIn(0f, 1f)
    val projX = start.first + t * vx
    val projY = start.second + t * vy
    val dx = point.first - projX
    val dy = point.second - projY
    return sqrt(dx * dx + dy * dy)
}

private fun strokeFrame(stroke: AnnotationStroke): AnnotationSelectionFrame {
    val bounds = strokeBounds(stroke)
    return selectionFrameFromBounds(bounds.left, bounds.top, bounds.right, bounds.bottom)
        .copy(resizable = stroke.isSegment, endpoints = stroke.points.takeIf { stroke.isSegment })
}

private fun rectFrame(rect: AnnotationRect): AnnotationSelectionFrame =
    AnnotationSelectionFrame(rect.left, rect.top, rect.right, rect.bottom, rect.right, rect.top, true)

private fun ovalFrame(oval: AnnotationOval): AnnotationSelectionFrame =
    AnnotationSelectionFrame(oval.left, oval.top, oval.right, oval.bottom, oval.right, oval.top, true)

private fun commentFrame(comment: AnnotationTextDraft): AnnotationSelectionFrame {
    val bounds = commentBounds(comment)
    return AnnotationSelectionFrame(bounds.left, bounds.top, bounds.right, bounds.bottom, bounds.right, bounds.top, true)
}

private fun selectionFrameFromBounds(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float
): AnnotationSelectionFrame {
    val width = max(right - left, 0.035f)
    val height = max(bottom - top, 0.035f)
    val frameLeft = (left - ((width - (right - left)) / 2f)).coerceIn(0f, 1f)
    val frameTop = (top - ((height - (bottom - top)) / 2f)).coerceIn(0f, 1f)
    val frameRight = (frameLeft + width).coerceIn(0f, 1f)
    val frameBottom = (frameTop + height).coerceIn(0f, 1f)
    return AnnotationSelectionFrame(
        left = frameLeft,
        top = frameTop,
        right = frameRight,
        bottom = frameBottom,
        handleX = frameRight,
        handleY = frameTop
    )
}

private const val TEXT_PADDING = .14f
internal const val COMMENT_LINE_HEIGHT = 1.3f
private val AnnotationTextDraft.boxWidthEm: Float
    get() = max(1f, widthEm + 2 * TEXT_PADDING + (if (style.italic) .22f else 0f))
private val AnnotationTextDraft.boxHeightFraction: Float
    get() = (1.4f + displayText.count { it == '\n' } * COMMENT_LINE_HEIGHT) * pageAspect

internal fun AnnotationTextDraft.fitOnPage(): AnnotationTextDraft {
    val size = minOf(fontSizeFraction, 1f / boxWidthEm, 1f / boxHeightFraction)
    val left = (anchorX - size * TEXT_PADDING).coerceIn(0f, max(0f, 1f - size * boxWidthEm))
    val top = (anchorY - size * pageAspect).coerceIn(0f, max(0f, 1f - size * boxHeightFraction))
    return copy(fontSizeFraction = size, anchorX = left + size * TEXT_PADDING, anchorY = top + size * pageAspect)
}

private fun commentBounds(comment: AnnotationTextDraft): StrokeBounds {
    val size = comment.fontSizeFraction
    val left = comment.anchorX - size * TEXT_PADDING
    val top = comment.anchorY - size * comment.pageAspect
    return StrokeBounds(left, top, left + size * comment.boxWidthEm, top + size * comment.boxHeightFraction)
}
