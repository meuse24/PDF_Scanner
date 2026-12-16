package info.meuse24.pdf_scanner.ui.annotate

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import info.meuse24.pdf_scanner.R
import info.meuse24.pdf_scanner.domain.usecase.AnnotationTextStyle
import info.meuse24.pdf_scanner.ui.shared.formatZoomScale

@Composable
internal fun AnnotateToolbar(
    isZoomTool: Boolean,
    selectedTool: AnnotateTool,
    selectedDrawSpec: AnnotateToolSpec,
    isSearchable: Boolean,
    isSnapMode: Boolean,
    selectedColor: Int,
    showOpaqueColorPreview: Boolean,
    selectedWidthFraction: Float,
    widthLabelRes: Int,
    textStyle: AnnotationTextStyle?,
    onTextStyle: (AnnotationTextStyle) -> Unit,
    zoomResetEnabled: Boolean,
    onToolSelected: (AnnotateTool) -> Unit,
    onOpenZoom: () -> Unit,
    onExitZoom: () -> Unit,
    onResetZoom: () -> Unit,
    onSnapModeChanged: (Boolean) -> Unit,
    onColorSelected: (Int) -> Unit,
    onWidthSelected: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isZoomTool) {
            Text(
                stringResource(R.string.annotate_mode_zoom_title),
                modifier = Modifier.weight(1f).padding(start = 12.dp),
                maxLines = 1
            )
            AnnotationToolbarIconButton(selectedDrawSpec.icon, R.string.annotate_mode_edit_back, onClick = onExitZoom)
            AnnotationToolbarIconButton(
                Icons.Default.Refresh, R.string.highlight_zoom_reset_button,
                enabled = zoomResetEnabled, onClick = onResetZoom
            )
        } else {
            AnnotationToolDropdown(selectedTool, onToolSelected, Modifier.weight(1f))
            AnnotationAttributeBar(
                selectedColor, showOpaqueColorPreview, selectedWidthFraction, widthLabelRes,
                onColorSelected, onWidthSelected, textStyle, onTextStyle
            )
            if (isSearchable && selectedTool == AnnotateTool.MARK) {
                IconToggleButton(checked = isSnapMode, onCheckedChange = onSnapModeChanged) {
                    Icon(Icons.Default.TextFields, stringResource(R.string.highlight_mode_snap))
                }
            }
            AnnotationToolbarIconButton(Icons.Default.ZoomIn, R.string.annotate_tool_zoom, onClick = onOpenZoom)
        }
    }
}

@Composable
internal fun AnnotateFooter(
    selectedPageIndex: Int,
    pageCount: Int,
    onPageSelected: (Int) -> Unit,
    zoomScale: Float,
    isZoomTool: Boolean,
    hasPageAnnotations: Boolean,
    hasAnyAnnotations: Boolean,
    selectionLabelRes: Int?,
    showEditText: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    redoEnabled: Boolean,
    onDuplicate: () -> Unit,
    onClearPage: () -> Unit,
    onResetAll: () -> Unit,
    onEditText: () -> Unit,
    onDelete: () -> Unit,
    onClearSelection: () -> Unit,
    undoEnabled: Boolean,
    onHelp: () -> Unit,
    saveEnabled: Boolean,
    onSave: () -> Unit
) {
    var more by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selectionLabelRes != null && !isZoomTool) {
            AnnotationToolbarIconButton(Icons.Default.Close, R.string.annotate_selected_clear, onClick = onClearSelection)
            if (showEditText) {
                AnnotationToolbarIconButton(Icons.Default.Edit, R.string.annotate_selected_edit_text, onClick = onEditText)
            }
            if (!showEditText) {
                AnnotationToolbarIconButton(Icons.Default.ContentCopy, R.string.annotate_duplicate, onClick = onDuplicate)
            }
            AnnotationToolbarIconButton(Icons.Default.Delete, R.string.annotate_selected_delete, onClick = onDelete)
        } else if (pageCount > 1) {
            AnnotationToolbarIconButton(
                Icons.AutoMirrored.Filled.KeyboardArrowLeft, R.string.annotate_page_previous_short,
                enabled = selectedPageIndex > 0, onClick = { onPageSelected(selectedPageIndex - 1) }
            )
            val pageDescription = stringResource(R.string.annotate_page_indicator, selectedPageIndex + 1, pageCount)
            Text(
                "${selectedPageIndex + 1}/$pageCount",
                style = MaterialTheme.typography.labelMedium, maxLines = 1,
                modifier = Modifier.semantics { contentDescription = pageDescription }
            )
            AnnotationToolbarIconButton(
                Icons.AutoMirrored.Filled.KeyboardArrowRight, R.string.annotate_page_next_short,
                enabled = selectedPageIndex < pageCount - 1, onClick = { onPageSelected(selectedPageIndex + 1) }
            )
        }
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            val label = when {
                isZoomTool -> "${formatZoomScale(zoomScale)}×"
                selectionLabelRes != null -> stringResource(selectionLabelRes)
                pageCount == 1 -> stringResource(R.string.annotate_page_content_description, 1)
                else -> ""
            }
            Text(label, maxLines = 1, style = MaterialTheme.typography.labelMedium)
        }
        if (!isZoomTool) {
            AnnotationToolbarIconButton(
                Icons.AutoMirrored.Filled.Undo, R.string.annotate_action_undo,
                enabled = undoEnabled, onClick = onUndo
            )
        }
        Box {
            AnnotationToolbarIconButton(Icons.Default.MoreVert, R.string.pdf_viewer_more_actions, onClick = { more = true })
            DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                if (showEditText && !isZoomTool) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.annotate_duplicate)) },
                        leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                        onClick = { more = false; onDuplicate() }
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.annotate_redo)) },
                    enabled = redoEnabled, onClick = { more = false; onRedo() }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.help_screen_title)) },
                    onClick = { more = false; onHelp() }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.annotate_action_clear_page)) },
                    enabled = hasPageAnnotations, onClick = { more = false; onClearPage() }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.annotate_action_clear_all)) },
                    enabled = hasAnyAnnotations, onClick = { more = false; onResetAll() }
                )
            }
        }
        FilledIconButton(onClick = onSave, enabled = saveEnabled) {
            Icon(Icons.Default.Check, stringResource(R.string.annotate_apply))
        }
    }
}

@Composable
internal fun AnnotateDialogs(
    showInstructionsDialog: Boolean,
    onDismissInstructions: () -> Unit,
    showCommentDialog: Boolean,
    isEditing: Boolean,
    commentDialogText: String,
    onCommentTextChanged: (String) -> Unit,
    onDismissComment: () -> Unit,
    onConfirmComment: () -> Unit,
    onDeleteComment: () -> Unit,
    editLoading: Boolean,
    error: String?,
    clearError: () -> Unit
) {
    if (showInstructionsDialog) {
        AlertDialog(
            onDismissRequest = onDismissInstructions,
            title = { Text(stringResource(R.string.annotate_description)) },
            text = { Text(stringResource(R.string.annotate_details), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = onDismissInstructions) {
                    Text(stringResource(R.string.action_ok))
                }
            }
        )
    }

    if (showCommentDialog) {
        AlertDialog(
            onDismissRequest = onDismissComment,
            title = { Text(stringResource(if (isEditing) R.string.annotate_comment_edit_title else R.string.annotate_comment_title)) },
            text = {
                OutlinedTextField(
                    value = commentDialogText,
                    onValueChange = onCommentTextChanged,
                    label = { Text(stringResource(R.string.annotate_comment_hint)) },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = onConfirmComment) {
                    Text(stringResource(R.string.annotate_comment_add))
                }
            },
            dismissButton = {
                Row {
                    if (isEditing) {
                        TextButton(onClick = onDeleteComment) {
                            Text(stringResource(R.string.annotate_comment_delete))
                        }
                    }
                    TextButton(onClick = onDismissComment) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            }
        )
    }

    if (editLoading) {
        AlertDialog(
            onDismissRequest = {},
            title = null,
            text = {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            },
            confirmButton = {}
        )
    }

    error?.let { message ->
        AlertDialog(
            onDismissRequest = clearError,
            title = { Text(stringResource(R.string.error_title)) },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = clearError) {
                    Text(stringResource(R.string.action_ok))
                }
            }
        )
    }
}
