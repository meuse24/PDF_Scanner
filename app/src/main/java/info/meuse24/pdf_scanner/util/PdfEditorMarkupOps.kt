package info.meuse24.pdf_scanner.util

import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import info.meuse24.pdf_scanner.domain.usecase.AnnotationOval
import info.meuse24.pdf_scanner.domain.usecase.AnnotationRect
import info.meuse24.pdf_scanner.domain.usecase.AnnotationStroke
import info.meuse24.pdf_scanner.domain.usecase.AnnotationText
import info.meuse24.pdf_scanner.domain.usecase.HIGHLIGHT_ALPHA
import info.meuse24.pdf_scanner.domain.usecase.HIGHLIGHT_COLOR_BLUE
import info.meuse24.pdf_scanner.domain.usecase.HIGHLIGHT_COLOR_GREEN
import info.meuse24.pdf_scanner.domain.usecase.HIGHLIGHT_COLOR_RED
import info.meuse24.pdf_scanner.domain.usecase.HighlightRect
import info.meuse24.pdf_scanner.domain.usecase.HighlightStroke
import java.io.File
import kotlin.math.abs

/**
 * Zeichnet gelbe Marker-Striche auf die angegebenen Seiten von [input]
 * und speichert das Ergebnis mit Suffix "_Markiert" in [outputDir].
 * [strokes] enthält normalisierte Koordinaten (0..1) pro Seite.
 */
internal fun PdfEditor.writeHighlight(
    input: File,
    outputDir: File,
    strokes: List<HighlightStroke>,
    rects: List<HighlightRect>
): File {
    require(strokes.isNotEmpty() || rects.isNotEmpty()) {
        "Mindestens eine Markierung erforderlich"
    }
    val strokesByPage = strokes.groupBy { it.pageIndex }
    val rectsByPage = rects.groupBy { it.pageIndex }
    return writeDerivedPdf(input, outputDir, "_Markiert", "Highlight") { source, result ->
        val gsStrokeHighlight = PDExtendedGraphicsState().apply {
            strokingAlphaConstant = HIGHLIGHT_ALPHA
        }
        val gsRectHighlight = PDExtendedGraphicsState().apply {
            nonStrokingAlphaConstant = HIGHLIGHT_RECT_ALPHA
        }
        repeat(source.numberOfPages) { pageIdx ->
            val page = result.importPage(source.getPage(pageIdx))
            val pageStrokes = strokesByPage[pageIdx].orEmpty()
            val pageRects = rectsByPage[pageIdx].orEmpty()
            if (pageStrokes.isNotEmpty() || pageRects.isNotEmpty()) {
                val pageWidth = page.mediaBox.width
                val pageHeight = page.mediaBox.height
                val rotation = normalizeRotation(page.rotation)
                val displayedWidth = if (rotation == 90 || rotation == 270) pageHeight else pageWidth
                PDPageContentStream(
                    result, page,
                    PDPageContentStream.AppendMode.APPEND,
                    true, true
                ).use { cs ->
                    if (pageRects.isNotEmpty()) {
                        cs.setGraphicsStateParameters(gsRectHighlight)
                        cs.setNonStrokingColor(
                            HIGHLIGHT_COLOR_RED / 255f,
                            HIGHLIGHT_COLOR_GREEN / 255f,
                            HIGHLIGHT_COLOR_BLUE / 255f
                        )
                        pageRects.forEach { rect ->
                            val topLeft = mapDisplayToPdfCoord(
                                rect.left,
                                rect.top,
                                pageWidth,
                                pageHeight,
                                rotation
                            )
                            val bottomRight = mapDisplayToPdfCoord(
                                rect.right,
                                rect.bottom,
                                pageWidth,
                                pageHeight,
                                rotation
                            )
                            val rectLeft = minOf(topLeft.first, bottomRight.first)
                            val rectBottom = minOf(topLeft.second, bottomRight.second)
                            cs.addRect(
                                rectLeft,
                                rectBottom,
                                abs(bottomRight.first - topLeft.first),
                                abs(bottomRight.second - topLeft.second)
                            )
                            cs.fill()
                        }
                    }

                    cs.setGraphicsStateParameters(gsStrokeHighlight)
                    cs.setStrokingColor(
                        HIGHLIGHT_COLOR_RED / 255f,
                        HIGHLIGHT_COLOR_GREEN / 255f,
                        HIGHLIGHT_COLOR_BLUE / 255f
                    )
                    pageStrokes.forEach { stroke ->
                        val strokeWidthPt =
                            (displayedWidth * stroke.strokeWidthFraction).coerceIn(3f, 36f)
                        cs.setLineWidth(strokeWidthPt)
                        cs.setLineCapStyle(1)
                        cs.setLineJoinStyle(1)
                        if (stroke.points.size == 1) {
                            // Einzelpunkt als winziges Segment mit runden Kappen → erscheint als Kreis
                            val (px, py) = mapDisplayToPdfCoord(
                                stroke.points[0].first, stroke.points[0].second,
                                pageWidth, pageHeight, rotation
                            )
                            cs.moveTo(px - 0.5f, py)
                            cs.lineTo(px + 0.5f, py)
                            cs.stroke()
                        } else {
                            val first = stroke.points.first()
                            val (fx, fy) = mapDisplayToPdfCoord(
                                first.first, first.second, pageWidth, pageHeight, rotation
                            )
                            cs.moveTo(fx, fy)
                            stroke.points.drop(1).forEach { (nx, ny) ->
                                val (px, py) = mapDisplayToPdfCoord(
                                    nx, ny, pageWidth, pageHeight, rotation
                                )
                                cs.lineTo(px, py)
                            }
                            cs.stroke()
                        }
                    }
                }
            }
        }
    }
}

/**
 * Schreibt Markierungen (Strokes + Rects) und Textkommentare auf die Seiten von [input]
 * und speichert das Ergebnis mit Suffix "_Annotiert" in [outputDir].
 */
internal fun PdfEditor.writeAnnotations(
    input: File,
    outputDir: File,
    strokes: List<AnnotationStroke>,
    rects: List<AnnotationRect>,
    ovals: List<AnnotationOval>,
    comments: List<AnnotationText>
): File {
    require(strokes.isNotEmpty() || rects.isNotEmpty() || ovals.isNotEmpty() || comments.isNotEmpty()) {
        "Mindestens eine Annotation erforderlich"
    }
    val strokesByPage = strokes.groupBy { it.pageIndex }
    val rectsByPage = rects.groupBy { it.pageIndex }
    val ovalsByPage = ovals.groupBy { it.pageIndex }
    val commentsByPage = comments.groupBy { it.pageIndex }
    return writeDerivedPdf(input, outputDir, "_Annotiert", "Annotate") { source, result ->
        val font by lazy(LazyThreadSafetyMode.NONE) { loadOverlayFont(result) }
        repeat(source.numberOfPages) { pageIdx ->
            val page = result.importPage(source.getPage(pageIdx))
            val pageStrokes = strokesByPage[pageIdx].orEmpty()
            val pageRects = rectsByPage[pageIdx].orEmpty()
            val pageOvals = ovalsByPage[pageIdx].orEmpty()
            val pageComments = commentsByPage[pageIdx].orEmpty()
            if (pageStrokes.isNotEmpty() || pageRects.isNotEmpty() || pageOvals.isNotEmpty() || pageComments.isNotEmpty()) {
                val pageWidth = page.mediaBox.width
                val pageHeight = page.mediaBox.height
                val rotation = normalizeRotation(page.rotation)
                val displayedWidth = if (rotation == 90 || rotation == 270) pageHeight else pageWidth
                PDPageContentStream(
                    result, page,
                    PDPageContentStream.AppendMode.APPEND,
                    true, true
                ).use { cs ->
                    pageRects.forEach { rect ->
                        appendAnnotationRect(cs, rect, displayedWidth, pageWidth, pageHeight, rotation)
                    }
                    pageOvals.forEach { oval ->
                        appendAnnotationOval(cs, oval, displayedWidth, pageWidth, pageHeight, rotation)
                    }
                    pageStrokes.forEach { stroke ->
                        appendAnnotationStroke(cs, stroke, displayedWidth, pageWidth, pageHeight, rotation)
                    }
                }
                // pageComments NACH dem use-Block schreiben, da appendTextComment selbst einen neuen Stream öffnet
                if (pageComments.isNotEmpty()) {
                    pageComments.forEach { comment ->
                        appendTextComment(page, result, font, comment, pageWidth, pageHeight, rotation, displayedWidth)
                    }
                }
            }
        }
    }
}
