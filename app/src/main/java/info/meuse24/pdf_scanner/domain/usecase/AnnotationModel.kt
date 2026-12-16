package info.meuse24.pdf_scanner.domain.usecase

const val DEFAULT_ANNOTATION_COLOR_ARGB = 0x66FFDC00
const val DEFAULT_ANNOTATION_TEXT_COLOR_ARGB = 0xFF1E1E1E.toInt()
const val DEFAULT_ANNOTATION_STROKE_WIDTH_FRACTION = 0.025f

enum class AnnotationShapeStyle { FILLED, FRAME }

sealed interface AnnotationShape

enum class StrokeKind { MARKER, LINE, ARROW }

data class AnnotationStroke(
    val points: List<Pair<Float, Float>>,
    val pageIndex: Int,
    val strokeWidthFraction: Float = DEFAULT_ANNOTATION_STROKE_WIDTH_FRACTION,
    val color: Int = DEFAULT_ANNOTATION_COLOR_ARGB,
    val kind: StrokeKind = StrokeKind.MARKER
) : AnnotationShape {
    val isSegment get() = kind != StrokeKind.MARKER && points.size == 2

    // Build the head in display units so page aspect and rotation do not distort it.
    fun arrowHead(width: Float, height: Float): List<Pair<Float, Float>> {
        if (!isSegment || kind != StrokeKind.ARROW) return emptyList()
        val (start, tip) = points
        val dx = (tip.first - start.first) * width
        val dy = (tip.second - start.second) * height
        val length = kotlin.math.hypot(dx, dy)
        if (length == 0f) return emptyList()
        val scale = minOf(.45f, width * strokeWidthFraction * 3f / length)
        fun wing(side: Float) =
            tip.first - scale * (dx + side * dy) / width to
                tip.second - scale * (dy - side * dx) / height
        return listOf(wing(.55f), tip, wing(-.55f))
    }
}

data class AnnotationRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val pageIndex: Int,
    val color: Int = DEFAULT_ANNOTATION_COLOR_ARGB,
    // Rect defaults stay filled because text-snap currently materializes area highlights as rectangles.
    val style: AnnotationShapeStyle = AnnotationShapeStyle.FILLED,
    val strokeWidthFraction: Float = DEFAULT_ANNOTATION_STROKE_WIDTH_FRACTION
) : AnnotationShape

data class AnnotationOval(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val pageIndex: Int,
    val color: Int = DEFAULT_ANNOTATION_COLOR_ARGB,
    val style: AnnotationShapeStyle = AnnotationShapeStyle.FRAME,
    val strokeWidthFraction: Float = DEFAULT_ANNOTATION_STROKE_WIDTH_FRACTION
) : AnnotationShape

data class AnnotationTextStyle(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false
)

data class AnnotationText(
    val pageIndex: Int,
    val anchorX: Float,
    val anchorY: Float,
    val text: String,
    val fontSizeFraction: Float,
    val color: Int = DEFAULT_ANNOTATION_TEXT_COLOR_ARGB,
    val style: AnnotationTextStyle = AnnotationTextStyle()
)
