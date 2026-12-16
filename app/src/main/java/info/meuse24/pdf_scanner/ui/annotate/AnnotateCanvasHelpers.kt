package info.meuse24.pdf_scanner.ui.annotate

import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import info.meuse24.pdf_scanner.domain.usecase.AnnotationOval
import info.meuse24.pdf_scanner.domain.usecase.AnnotationRect
import info.meuse24.pdf_scanner.domain.usecase.AnnotationShapeStyle
import info.meuse24.pdf_scanner.domain.usecase.AnnotationStroke

internal fun DrawScope.drawAnnotationStrokePreview(
    stroke: AnnotationStroke,
    pdfX: Float,
    pdfY: Float,
    pdfWidth: Float,
    pdfHeight: Float
) {
    if (stroke.points.isEmpty()) return

    val strokeWidthPx = pdfWidth * stroke.strokeWidthFraction.coerceIn(0.005f, 0.1f)
    val color = Color(stroke.color)
    val first = Offset(
        x = pdfX + stroke.points.first().first * pdfWidth,
        y = pdfY + stroke.points.first().second * pdfHeight
    )
    val path = Path().apply {
        moveTo(first.x, first.y)
        stroke.points.drop(1).forEach { (x, y) ->
            lineTo(pdfX + x * pdfWidth, pdfY + y * pdfHeight)
        }
        stroke.arrowHead(pdfWidth, pdfHeight).forEachIndexed { index, (x, y) ->
            if (index == 0) moveTo(pdfX + x * pdfWidth, pdfY + y * pdfHeight)
            else lineTo(pdfX + x * pdfWidth, pdfY + y * pdfHeight)
        }
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    if (stroke.points.size == 1) {
        drawCircle(color = color, radius = strokeWidthPx / 2f, center = first)
    }
}

internal fun DrawScope.drawAnnotationRectPreview(
    rect: AnnotationRect,
    pdfX: Float,
    pdfY: Float,
    pdfWidth: Float,
    pdfHeight: Float
) {
    val topLeft = Offset(pdfX + rect.left * pdfWidth, pdfY + rect.top * pdfHeight)
    val size = Size((rect.right - rect.left) * pdfWidth, (rect.bottom - rect.top) * pdfHeight)
    val color = Color(rect.color)
    when (rect.style) {
        AnnotationShapeStyle.FILLED -> drawRect(color = color, topLeft = topLeft, size = size)
        AnnotationShapeStyle.FRAME -> drawRect(
            color = color,
            topLeft = topLeft,
            size = size,
            style = Stroke(width = (pdfWidth * rect.strokeWidthFraction).coerceIn(2f, 36f))
        )
    }
}

internal fun DrawScope.drawAnnotationOvalPreview(
    oval: AnnotationOval,
    pdfX: Float,
    pdfY: Float,
    pdfWidth: Float,
    pdfHeight: Float
) {
    val topLeft = Offset(pdfX + oval.left * pdfWidth, pdfY + oval.top * pdfHeight)
    val size = Size((oval.right - oval.left) * pdfWidth, (oval.bottom - oval.top) * pdfHeight)
    val color = Color(oval.color)
    when (oval.style) {
        AnnotationShapeStyle.FILLED -> drawOval(color = color, topLeft = topLeft, size = size, style = Fill)
        AnnotationShapeStyle.FRAME -> drawOval(
            color = color,
            topLeft = topLeft,
            size = size,
            style = Stroke(width = (pdfWidth * oval.strokeWidthFraction).coerceIn(2f, 36f))
        )
    }
}

// Measure once per text edit. Fixed line breaks keep the preview, resize frame and PDF in sync.
internal fun AnnotationTextDraft.layoutText(): AnnotationTextDraft {
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 1000f }
    val lines = mutableListOf<String>()
    val maxWidth = 1000f * (.9f / fontSizeFraction).coerceIn(12f, 35f)
    for (paragraph in text.replace("\t", "  ").lines()) {
        var rest = paragraph
        while (paint.measureText(rest) > maxWidth) {
            val count = paint.breakText(rest, true, maxWidth, null)
            if (count <= 0 || count >= rest.length) break
            val split = rest.lastIndexOf(' ', count).takeIf { it > 0 } ?: count
            lines += rest.take(split)
            rest = rest.drop(split).trimStart()
        }
        lines += rest
    }
    return copy(displayText = lines.joinToString("\n"), widthEm = lines.maxOf { paint.measureText(it) } / 1000f)
        .fitOnPage()
}

internal fun DrawScope.drawAnnotationTextPreview(
    comment: AnnotationTextDraft,
    pdfX: Float,
    pdfY: Float,
    pdfWidth: Float,
    pdfHeight: Float
) {
    val anchorX = pdfX + comment.anchorX * pdfWidth
    val anchorY = pdfY + comment.anchorY * pdfHeight
    val textSizePx = pdfWidth * comment.fontSizeFraction
    val textColor = android.graphics.Color.argb(
        255,
        android.graphics.Color.red(comment.color),
        android.graphics.Color.green(comment.color),
        android.graphics.Color.blue(comment.color)
    )
    val paint = android.graphics.Paint().apply {
        color = textColor
        textSize = textSizePx
        isFakeBoldText = comment.style.bold
        textSkewX = if (comment.style.italic) -.2f else 0f
        isUnderlineText = comment.style.underline
        isAntiAlias = true
    }
    val lines = comment.displayText.split("\n")
    val lineHeight = textSizePx * COMMENT_LINE_HEIGHT
    lines.forEachIndexed { index, line ->
        drawContext.canvas.nativeCanvas.drawText(line, anchorX, anchorY + lineHeight * index, paint)
    }
}

internal fun DrawScope.drawSelectionFramePreview(
    frame: AnnotationSelectionFrame,
    pdfX: Float,
    pdfY: Float,
    pdfWidth: Float,
    pdfHeight: Float,
    zoom: Float
) {
    val left = pdfX + frame.left * pdfWidth
    val right = pdfX + frame.right * pdfWidth
    val top = pdfY + frame.top * pdfHeight
    val bottom = pdfY + frame.bottom * pdfHeight
    val accent = Color(0xFF1565C0)
    val unit = 1.dp.toPx() / zoom
    if (frame.endpoints != null) {
        frame.endpoints.forEach { (x, y) ->
            val center = Offset(pdfX + x * pdfWidth, pdfY + y * pdfHeight)
            drawCircle(Color.White, 7 * unit, center)
            drawCircle(accent, 5 * unit, center)
        }
        return
    }
    val bounds = Size(right - left, bottom - top)
    drawRect(Color.White, Offset(left, top), bounds, style = Stroke(width = 3 * unit))
    drawRect(accent, Offset(left, top), bounds, style = Stroke(width = 1.5f * unit))
    if (frame.resizable) {
        ResizeCorner.entries.forEach { corner ->
            val center = Offset(if (corner.left) left else right, if (corner.top) top else bottom)
            drawCircle(Color.White, 7 * unit, center)
            drawCircle(accent, 5 * unit, center)
        }
    }
}
