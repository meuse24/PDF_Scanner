package info.meuse24.pdf_scanner.ui.annotate

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.ui.graphics.vector.path
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import info.meuse24.pdf_scanner.domain.usecase.AnnotationTextStyle
import androidx.compose.ui.unit.dp
import info.meuse24.pdf_scanner.R

internal data class AnnotateToolSpec(
    val icon: ImageVector,
    val labelRes: Int
)

private val lineIcon = ImageVector.Builder("Line", 24.dp, 24.dp, 24f, 24f).apply {
    path(fill = androidx.compose.ui.graphics.SolidColor(androidx.compose.ui.graphics.Color.Black)) {
        moveTo(3f, 19f)
        lineTo(19f, 3f)
        lineTo(21f, 5f)
        lineTo(5f, 21f)
        close()
    }
}.build()

internal fun AnnotateTool.spec(): AnnotateToolSpec = when (this) {
    AnnotateTool.MARK -> AnnotateToolSpec(Icons.Default.Edit, R.string.annotate_tool_mark)
    AnnotateTool.TEXT -> AnnotateToolSpec(Icons.Default.Create, R.string.annotate_tool_text)
    AnnotateTool.RECT_FILLED -> AnnotateToolSpec(Icons.Default.CropSquare, R.string.annotate_tool_rect_filled)
    AnnotateTool.RECT_FRAME -> AnnotateToolSpec(Icons.Default.CropSquare, R.string.annotate_tool_rect_frame)
    AnnotateTool.OVAL_FILLED -> AnnotateToolSpec(Icons.Default.RadioButtonUnchecked, R.string.annotate_tool_oval_filled)
    AnnotateTool.OVAL_FRAME -> AnnotateToolSpec(Icons.Default.RadioButtonUnchecked, R.string.annotate_tool_oval_frame)
    AnnotateTool.DATE -> AnnotateToolSpec(Icons.Default.DateRange, R.string.annotate_tool_date)
    AnnotateTool.LINE -> AnnotateToolSpec(lineIcon, R.string.annotate_tool_line)
    AnnotateTool.ARROW -> AnnotateToolSpec(Icons.AutoMirrored.Filled.ArrowForward, R.string.annotate_tool_arrow)
    AnnotateTool.ZOOM -> AnnotateToolSpec(Icons.Default.ZoomIn, R.string.annotate_tool_zoom)
}

@Composable
internal fun AnnotationToolDropdown(
    selectedTool: AnnotateTool,
    onToolSelected: (AnnotateTool) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedSpec = selectedTool.spec()

    Box(modifier = modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
        ) {
            Icon(selectedSpec.icon, null)
            Text(
                text = stringResource(selectedSpec.labelRes),
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 8.dp),
                overflow = TextOverflow.Ellipsis, maxLines = 1
            )
            Icon(Icons.Default.ArrowDropDown, null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            AnnotateTool.entries.filterNot { it == AnnotateTool.ZOOM }.forEach { tool ->
                val spec = tool.spec()
                DropdownMenuItem(
                    text = { Text(stringResource(spec.labelRes)) },
                    leadingIcon = { Icon(spec.icon, null) },
                    onClick = {
                        expanded = false
                        onToolSelected(tool)
                    }
                )
            }
        }
    }
}

@Composable
internal fun AnnotationToolbarIconButton(
    icon: ImageVector,
    contentDescriptionRes: Int,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(icon, stringResource(contentDescriptionRes))
    }
}

@Composable
internal fun AnnotationAttributeBar(
    selectedColor: Int,
    showOpaqueColorPreview: Boolean,
    selectedWidthFraction: Float,
    widthLabelRes: Int,
    onColorSelected: (Int) -> Unit,
    onWidthSelected: (Float) -> Unit,
    textStyle: AnnotationTextStyle?,
    onTextStyle: (AnnotationTextStyle) -> Unit
) {
    var colorExpanded by remember { mutableStateOf(false) }
    var widthExpanded by remember { mutableStateOf(false) }

    val colorLabel = stringResource(R.string.annotate_attribute_color)
    val widthLabel = stringResource(widthLabelRes)
    Row {
        Box {
            IconButton(onClick = { colorExpanded = true }) {
                Box(
                    Modifier.size(24.dp).background(Color(selectedColor), CircleShape)
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        .semantics { contentDescription = colorLabel }
                )
            }
            DropdownMenu(expanded = colorExpanded, onDismissRequest = { colorExpanded = false }) {
                annotationPalette.forEach { option ->
                    val colorLabel = stringResource(option.labelRes)
                    val previewColor = if (showOpaqueColorPreview) option.color.toOpaqueColor() else option.color.toMarkerColor()
                    DropdownMenuItem(
                        text = { Text(colorLabel) },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .background(Color(previewColor), CircleShape)
                                    .border(1.dp, Color.White.copy(alpha = 0.75f), CircleShape)
                                    .semantics { contentDescription = colorLabel }
                            )
                        },
                        onClick = {
                            colorExpanded = false
                            onColorSelected(option.color)
                        }
                    )
                }
            }
        }

        if (textStyle != null) {
            NoteFormatMenu(textStyle, onTextStyle, onWidthSelected)
        } else Box {
            val selectedWidthColor = MaterialTheme.colorScheme.primary
            IconButton(onClick = { widthExpanded = true }) {
                Canvas(Modifier.size(32.dp, 24.dp).semantics { contentDescription = widthLabel }) {
                    drawWidthPreview(selectedWidthFraction, selectedWidthColor)
                }
            }
            DropdownMenu(expanded = widthExpanded, onDismissRequest = { widthExpanded = false }) {
                markerWidthOptions.forEach { option ->
                    val optionLabel = stringResource(option.labelRes)
                    val optionColor = MaterialTheme.colorScheme.onSurfaceVariant
                    DropdownMenuItem(
                        text = { Text(optionLabel) },
                        leadingIcon = {
                            Canvas(
                                modifier = Modifier
                                    .width(34.dp)
                                    .height(18.dp)
                                    .semantics { contentDescription = optionLabel }
                            ) {
                                drawWidthPreview(option.fraction, optionColor)
                            }
                        },
                        onClick = {
                            widthExpanded = false
                            onWidthSelected(option.fraction)
                        }
                    )
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawWidthPreview(
    widthFraction: Float,
    color: Color
) {
    val maxFraction = markerWidthOptions.maxOf { it.fraction }
    val normalizedFraction = if (maxFraction > 0f) widthFraction / maxFraction else 1f
    val strokeWidth = 3f + normalizedFraction.coerceIn(0f, 1f) * 7f
    drawLine(
        color = color,
        start = center.copy(x = 4.dp.toPx()),
        end = center.copy(x = size.width - 4.dp.toPx()),
        strokeWidth = strokeWidth,
        cap = StrokeCap.Round
    )
}

@Composable
private fun NoteFormatMenu(
    style: AnnotationTextStyle,
    onStyle: (AnnotationTextStyle) -> Unit,
    onSize: (Float) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val label = stringResource(R.string.annotate_text_format)
    Box {
        IconButton(onClick = { expanded = true }) {
            Text(
                "Aa", modifier = Modifier.semantics { contentDescription = label },
                fontWeight = if (style.bold) FontWeight.Bold else FontWeight.Normal,
                fontStyle = if (style.italic) FontStyle.Italic else FontStyle.Normal,
                textDecoration = if (style.underline) TextDecoration.Underline else TextDecoration.None
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Row(modifier = Modifier.padding(horizontal = 8.dp)) {
                val sizes = listOf(R.string.signature_size_small, R.string.signature_size_medium, R.string.signature_size_large)
                markerWidthOptions.forEachIndexed { index, option ->
                    val sizeLabel = stringResource(sizes[index])
                    IconButton(onClick = { onSize(option.fraction); expanded = false }) {
                        Text("A", fontSize = (14 + index * 5).sp, modifier = Modifier.semantics {
                            contentDescription = sizeLabel
                        })
                    }
                }
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.annotate_text_bold), fontWeight = FontWeight.Bold) },
                leadingIcon = { Checkbox(checked = style.bold, onCheckedChange = null) },
                onClick = { onStyle(style.copy(bold = !style.bold)) }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.annotate_text_italic), fontStyle = FontStyle.Italic) },
                leadingIcon = { Checkbox(checked = style.italic, onCheckedChange = null) },
                onClick = { onStyle(style.copy(italic = !style.italic)) }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.annotate_text_underline), textDecoration = TextDecoration.Underline) },
                leadingIcon = { Checkbox(checked = style.underline, onCheckedChange = null) },
                onClick = { onStyle(style.copy(underline = !style.underline)) }
            )
        }
    }
}
