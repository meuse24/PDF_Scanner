package info.meuse24.pdf_scanner.ui.annotate

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import info.meuse24.pdf_scanner.R
import info.meuse24.pdf_scanner.domain.usecase.AnnotationOval
import info.meuse24.pdf_scanner.domain.usecase.AnnotationRect
import info.meuse24.pdf_scanner.domain.usecase.AnnotationShapeStyle
import info.meuse24.pdf_scanner.domain.usecase.AnnotationStroke
import info.meuse24.pdf_scanner.domain.usecase.AnnotationText
import info.meuse24.pdf_scanner.domain.usecase.StrokeKind
import info.meuse24.pdf_scanner.ui.documentaction.DocumentEditUiState
import info.meuse24.pdf_scanner.ui.documentaction.DocumentEditViewModel
import info.meuse24.pdf_scanner.ui.documentaction.DocumentPagePreviewUiState
import info.meuse24.pdf_scanner.ui.shared.clampPanOffset
import info.meuse24.pdf_scanner.ui.shared.snapStrokeToTextLines
import kotlin.math.abs

@Composable
fun AnnotateScreen(
    onNavigateBack: () -> Unit,
    viewModel: DocumentEditViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pagePreviewUiState by viewModel.pagePreviewUiState.collectAsStateWithLifecycle()
    LaunchedEffect(uiState.success) {
        if (uiState.success) onNavigateBack()
    }
    AnnotationEditor(uiState, pagePreviewUiState, viewModel::loadDocumentPage, viewModel::applyAnnotations, viewModel::clearError)
}

@Composable
internal fun AnnotationEditor(
    uiState: DocumentEditUiState,
    pagePreviewUiState: DocumentPagePreviewUiState,
    loadPage: (Int) -> Unit,
    onApply: (List<AnnotationStroke>, List<AnnotationRect>, List<AnnotationOval>, List<AnnotationText>) -> Unit,
    clearError: () -> Unit
) {
    val record = uiState.record
    val editLoading = uiState.editLoading
    val error = uiState.error
    val pageBitmap = pagePreviewUiState.pageBitmap
    val textLines = pagePreviewUiState.textLines


    var currentStroke by rememberSaveable(stateSaver = annotatePointListSaver) { mutableStateOf(emptyList<Pair<Float, Float>>()) }

    var selectedPageIndex by rememberSaveable { mutableIntStateOf(0) }
    var textStyleFlags by rememberSaveable { mutableIntStateOf(0) }
    var textWidthPreset by rememberSaveable { mutableFloatStateOf(.025f) }
    var selectedWidthFraction by rememberSaveable { mutableFloatStateOf(0.025f) }
    var selectedMarkerColor by rememberSaveable { mutableIntStateOf(defaultAnnotationColor()) }
    var selectedOpaqueColor by rememberSaveable { mutableIntStateOf(defaultTextAnnotationColor()) }
    var selectedColor by rememberSaveable { mutableIntStateOf(defaultAnnotationColor()) }
    var selectedTool by rememberSaveable { mutableStateOf(AnnotateTool.MARK) }
    var selectedDrawTool by rememberSaveable { mutableStateOf(AnnotateTool.MARK) }
    val session = rememberAnnotationSession(selectedPageIndex)
    val selectedAnnotation = session.selection
    var isSnapMode by rememberSaveable { mutableStateOf(false) }
    var showInstructionsDialog by rememberSaveable { mutableStateOf(false) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    var zoomScale by rememberSaveable { mutableFloatStateOf(1f) }
    var zoomOffsetX by rememberSaveable { mutableFloatStateOf(0f) }
    var zoomOffsetY by rememberSaveable { mutableFloatStateOf(0f) }
    var activePointerCount by remember { mutableIntStateOf(0) }

    var currentShapeDraft by remember { mutableStateOf<AnnotationShapeDraft?>(null) }
    var showCommentDialog by remember { mutableStateOf(false) }
    var pendingCommentAnchor by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var editingCommentIndex by remember { mutableIntStateOf(-1) }
    var commentDialogText by remember { mutableStateOf("") }

    val elementStateSnapshot = session.state
    val (allStrokes, allRects, allOvals, allComments) = elementStateSnapshot

    val currentCanvasSize by rememberUpdatedState(canvasSize)
    val currentZoomScale by rememberUpdatedState(zoomScale)
    val currentZoomOffsetX by rememberUpdatedState(zoomOffsetX)
    val currentZoomOffsetY by rememberUpdatedState(zoomOffsetY)
    val currentSelectedPageIndex by rememberUpdatedState(selectedPageIndex)
    val currentSelectedWidthFraction by rememberUpdatedState(selectedWidthFraction)
    val currentSelectedColor by rememberUpdatedState(selectedColor)
    val currentTextLines by rememberUpdatedState(textLines)
    val resetZoom = {
        zoomScale = 1f
        zoomOffsetX = 0f
        zoomOffsetY = 0f
    }
    fun clearDraft() {
        currentStroke = emptyList()
        currentShapeDraft = null
    }
    val clearCurrentPage = { clearDraft(); session.clearPage() }
    val resetAllAnnotations = { clearDraft(); session.clearAll() }
    fun restore(redo: Boolean) {
        clearDraft()
        session.restore(redo)
    }
    val undoLastAnnotation = { restore(false) }

    val transformableState = rememberTransformableState { centroid, zoomChange, panChange, _ ->
        val newScale = (zoomScale * zoomChange).coerceIn(1f, 8f)
        val ratio = newScale / zoomScale
        val focus = centroid - Offset(currentCanvasSize.width / 2f, currentCanvasSize.height / 2f)
        zoomScale = newScale
        val clamped = clampPanOffset(
            canvasSize = currentCanvasSize,
            scale = newScale,
            offsetX = zoomOffsetX * ratio + focus.x * (1f - ratio) + panChange.x,
            offsetY = zoomOffsetY * ratio + focus.y * (1f - ratio) + panChange.y
        )
        zoomOffsetX = clamped.x
        zoomOffsetY = clamped.y
    }

    val currentRecord = record
    if (currentRecord == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    LaunchedEffect(currentRecord.pageCount) {
        if (selectedPageIndex >= currentRecord.pageCount) selectedPageIndex = 0
    }
    LaunchedEffect(selectedTool) {
        if (selectedTool != AnnotateTool.ZOOM) selectedDrawTool = selectedTool
        if (selectedAnnotation == null) {
            selectedColor = when {
                selectedTool == AnnotateTool.MARK -> selectedMarkerColor
                selectedTool.usesOpaqueAnnotationColor() -> selectedOpaqueColor
                else -> selectedColor
            }
        }
        currentStroke = emptyList()
        currentShapeDraft = null
    }
    LaunchedEffect(selectedAnnotation, allStrokes, allRects, allOvals, allComments) {
        selectedAnnotation?.let { selection ->
            selectionColor(selection, elementStateSnapshot)?.let { color -> selectedColor = color }
            if (selection.kind != AnnotationHistoryKind.COMMENT) {
                selectionWidthFraction(selection, elementStateSnapshot)?.let { width -> selectedWidthFraction = width }
            }
        }
    }
    LaunchedEffect(selectedPageIndex, currentRecord.id) {
        loadPage(selectedPageIndex)
        resetZoom()
        session.select(null)
        currentStroke = emptyList()
        currentShapeDraft = null
    }

    val bitmap = pageBitmap
    val aspectRatio = bitmap?.let { it.width.toFloat() / it.height.toFloat() } ?: (210f / 297f)
    val pageStrokes = allStrokes.filter { it.pageIndex == selectedPageIndex }
    val pageRects = allRects.filter { it.pageIndex == selectedPageIndex }
    val pageOvals = allOvals.filter { it.pageIndex == selectedPageIndex }
    val pageComments = allComments.filter { it.pageIndex == selectedPageIndex }
    val hasPageAnnotations = pageStrokes.isNotEmpty() || pageRects.isNotEmpty() || pageOvals.isNotEmpty() ||
        pageComments.isNotEmpty() || currentStroke.isNotEmpty() || currentShapeDraft != null
    val hasAnyAnnotations = allStrokes.isNotEmpty() || allRects.isNotEmpty() || allOvals.isNotEmpty() ||
        allComments.isNotEmpty() || currentStroke.isNotEmpty() || currentShapeDraft != null
    val isZoomTool = selectedTool == AnnotateTool.ZOOM
    val selectedDrawSpec = selectedDrawTool.spec()
    val selectedStroke = selectedAnnotation?.takeIf { it.kind == AnnotationHistoryKind.STROKE }
        ?.let { allStrokes.getOrNull(it.index) }
    val selectionLabelRes = when (selectedStroke?.kind) {
        StrokeKind.ARROW -> R.string.annotate_tool_arrow
        StrokeKind.LINE -> R.string.annotate_tool_line
        else -> selectionKindLabelRes(selectedAnnotation)
    }
    val selectionFrame = selectionFrame(selectedAnnotation, elementStateSnapshot)
    val showOpaqueColorPreview = when (selectedAnnotation?.kind) {
        AnnotationHistoryKind.RECT,
        AnnotationHistoryKind.OVAL,
        AnnotationHistoryKind.COMMENT -> true
        AnnotationHistoryKind.STROKE -> selectedStroke?.isSegment == true
        null -> selectedTool.usesOpaqueAnnotationColor()
    }
    val selectedNote = selectedAnnotation?.takeIf { it.kind == AnnotationHistoryKind.COMMENT }
    val textMode = selectedNote != null || (selectedAnnotation == null && (selectedTool == AnnotateTool.TEXT || selectedTool == AnnotateTool.DATE))
    val noteStyle = selectedNote?.let { allComments.getOrNull(it.index)?.style } ?: unpackTextStyle(textStyleFlags)
    val widthLabelRes = when (selectedAnnotation?.kind) {
        AnnotationHistoryKind.COMMENT -> R.string.annotate_text_size
        AnnotationHistoryKind.STROKE, AnnotationHistoryKind.RECT, AnnotationHistoryKind.OVAL -> R.string.highlight_stroke_width
        null -> if (textMode) R.string.annotate_text_size else R.string.highlight_stroke_width
    }
    val canvasDescription = stringResource(
        R.string.annotate_page_content_description,
        selectedPageIndex + 1
    )
    val undoActionLabel = stringResource(R.string.annotate_action_undo)
    val clearPageActionLabel = stringResource(R.string.annotate_action_clear_page)
    val clearAllActionLabel = stringResource(R.string.annotate_action_clear_all)
    val canvasAccessibilityActions = buildList {
        if (session.canUndo) {
            add(
                CustomAccessibilityAction(undoActionLabel) {
                    undoLastAnnotation()
                    true
                }
            )
        }
        if (hasPageAnnotations) {
            add(
                CustomAccessibilityAction(clearPageActionLabel) {
                    clearCurrentPage()
                    true
                }
            )
        }
        if (hasAnyAnnotations) {
            add(
                CustomAccessibilityAction(clearAllActionLabel) {
                    resetAllAnnotations()
                    true
                }
            )
        }
    }

    val (pdfOrigin, pdfSize) = remember(canvasSize, aspectRatio) {
        val cw = canvasSize.width.toFloat()
        val ch = canvasSize.height.toFloat()
        if (cw <= 0f || ch <= 0f) return@remember Offset.Zero to Size.Zero
        if (aspectRatio >= cw / ch) {
            val h = cw / aspectRatio
            Offset(0f, (ch - h) / 2f) to Size(cw, h)
        } else {
            val w = ch * aspectRatio
            Offset((cw - w) / 2f, 0f) to Size(w, ch)
        }
    }
    val currentPdfOrigin by rememberUpdatedState(pdfOrigin)
    val currentPdfSize by rememberUpdatedState(pdfSize)

    val addNote by rememberUpdatedState<(Pair<Float, Float>, String) -> Unit> { anchor, text ->
        session.addNote(AnnotationTextDraft(
            selectedPageIndex, anchor.first, anchor.second, text, commentFontSizeFromWidth(textWidthPreset),
            selectedColor.toOpaqueColor(), style = unpackTextStyle(textStyleFlags), pageAspect = aspectRatio
        ).layoutText())
    }

    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        AnnotateToolbar(
            isZoomTool = isZoomTool,
            selectedTool = selectedTool,
            selectedDrawSpec = selectedDrawSpec,
            isSearchable = currentRecord.isSearchable,
            isSnapMode = isSnapMode,
            selectedColor = selectedColor,
            showOpaqueColorPreview = showOpaqueColorPreview,
            selectedWidthFraction = selectedWidthFraction,
            widthLabelRes = widthLabelRes,
            textStyle = noteStyle.takeIf { textMode },
            onTextStyle = { style ->
                if (selectedNote == null) {
                    textStyleFlags = style.pack()
                } else {
                    val index = selectedNote.index
                    session.updateNote(index, allComments[index].copy(style = style).fitOnPage())
                }
            },
            zoomResetEnabled = zoomScale > 1f || abs(zoomOffsetX) > 0.5f || abs(zoomOffsetY) > 0.5f,
            onToolSelected = { session.select(null); selectedTool = it },
            onOpenZoom = { selectedTool = AnnotateTool.ZOOM },
            onExitZoom = { selectedTool = selectedDrawTool },
            onResetZoom = resetZoom,
            onSnapModeChanged = { isSnapMode = it },
            onColorSelected = {
                val resolvedColor = when {
                    !showOpaqueColorPreview -> it.toMarkerColor()
                    else -> it.toOpaqueColor()
                }
                selectedColor = resolvedColor
                when (selectedAnnotation?.kind) {
                    AnnotationHistoryKind.STROKE -> if (showOpaqueColorPreview) selectedOpaqueColor = resolvedColor
                        else selectedMarkerColor = resolvedColor
                    AnnotationHistoryKind.RECT,
                    AnnotationHistoryKind.OVAL,
                    AnnotationHistoryKind.COMMENT -> selectedOpaqueColor = resolvedColor
                    null -> {
                        if (selectedTool == AnnotateTool.MARK) {
                            selectedMarkerColor = resolvedColor
                        } else if (selectedTool.usesOpaqueAnnotationColor()) {
                            selectedOpaqueColor = resolvedColor
                        }
                    }
                }
                session.color(resolvedColor)
            },
            onWidthSelected = {
                if (textMode) textWidthPreset = it else selectedWidthFraction = it
                session.width(it)
            }
        )

        Box(
            modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds().background(MaterialTheme.colorScheme.surfaceContainerLow)
                .onSizeChanged { canvasSize = it }
                .semantics {
                    contentDescription = canvasDescription
                    customActions = canvasAccessibilityActions
                }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val pressedPointers = awaitPointerEvent(PointerEventPass.Initial).changes.count { it.pressed }
                            if (activePointerCount != pressedPointers) activePointerCount = pressedPointers
                        }
                    }
                }
                .transformable(
                    state = transformableState,
                    canPan = { isZoomTool || activePointerCount > 1 },
                    enabled = true
                )
                .pointerInput(selectedTool, isSnapMode, selectedPageIndex, bitmap) {
                    if (bitmap == null) return@pointerInput
                    detectAnnotationGestures(
                        tool = selectedTool,
                        page = selectedPageIndex,
                        canvasSize = { currentCanvasSize },
                        zoom = { currentZoomScale },
                        pan = { Offset(currentZoomOffsetX, currentZoomOffsetY) },
                        origin = { currentPdfOrigin },
                        pdfSize = { currentPdfSize },
                        currentState = { session.state },
                        currentSelection = { session.selection },
                        onSelect = session::select,
                        onEdit = session::preview,
                        onShapeEdited = session::finishGesture,
                        onStroke = { currentStroke = it },
                        onDraft = { currentShapeDraft = it },
                        onCommitStroke = { points ->
                            val snappedRects = if (isSnapMode) {
                                snapStrokeToTextLines(points, currentTextLines.filter { it.pageIndex == currentSelectedPageIndex }).map {
                                    AnnotationRect(it.left, it.top, it.right, it.bottom, it.pageIndex, currentSelectedColor.toMarkerColor(), AnnotationShapeStyle.FILLED, currentSelectedWidthFraction)
                                }
                            } else emptyList()
                            session.mark(
                                AnnotationStroke(points, currentSelectedPageIndex, currentSelectedWidthFraction,
                                    currentSelectedColor.toMarkerColor()),
                                snappedRects
                            )
                        },
                        onAddText = { anchor ->
                            if (selectedTool == AnnotateTool.DATE) {
                                val locale = java.util.Locale.getDefault()
                                val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "yyyyMMdd")
                                addNote(anchor, java.text.SimpleDateFormat(pattern, locale).format(java.util.Date()))
                                return@detectAnnotationGestures
                            }
                            editingCommentIndex = -1
                            pendingCommentAnchor = anchor
                            commentDialogText = ""
                            showCommentDialog = true
                        },
                        onCommitShape = { draft ->
                            session.addShape(draft.toPreviewShape(currentSelectedColor.toOpaqueColor(), currentSelectedWidthFraction))
                        },
                        onTapShape = { tool, center ->
                            val color = currentSelectedColor.toOpaqueColor()
                            val width = currentSelectedWidthFraction
                            val page = currentSelectedPageIndex
                            when (tool) {
                                AnnotateTool.LINE, AnnotateTool.ARROW -> {
                                    val x = center.first.coerceIn(.15f, .85f)
                                    session.addShape(AnnotationShapeDraft(tool, page, x - .15f to center.second,
                                        x + .15f to center.second).toPreviewShape(color, width))
                                }
                                AnnotateTool.RECT_FILLED, AnnotateTool.RECT_FRAME ->
                                    session.addShape(createTapRect(page, center, width, color, tool == AnnotateTool.RECT_FILLED))
                                AnnotateTool.OVAL_FILLED, AnnotateTool.OVAL_FRAME ->
                                    session.addShape(createTapOval(page, center, width, color, tool == AnnotateTool.OVAL_FILLED))
                                else -> Unit
                            }
                        }
                    )
                }
        ) {
            AnnotateCanvasContent(
                bitmap = bitmap,
                selectedPageIndex = selectedPageIndex,
                zoomScale = zoomScale,
                zoomOffsetX = zoomOffsetX,
                zoomOffsetY = zoomOffsetY,
                pdfOrigin = pdfOrigin,
                pdfSize = pdfSize,
                pageRects = pageRects,
                pageOvals = pageOvals,
                pageStrokes = pageStrokes,
                pageComments = pageComments,
                currentShapeDraft = currentShapeDraft,
                selectedColor = selectedColor,
                selectedWidthFraction = selectedWidthFraction,
                currentStroke = currentStroke,
                selectionFrame = selectionFrame
            )
        }

        AnnotateFooter(
            selectedPageIndex = selectedPageIndex,
            pageCount = currentRecord.pageCount,
            onPageSelected = { selectedPageIndex = it },
            zoomScale = zoomScale,
            isZoomTool = isZoomTool,
            hasPageAnnotations = hasPageAnnotations,
            hasAnyAnnotations = hasAnyAnnotations,
            selectionLabelRes = selectionLabelRes,
            showEditText = selectedAnnotation?.kind == AnnotationHistoryKind.COMMENT,
            undoEnabled = session.canUndo,
            onUndo = undoLastAnnotation,
            redoEnabled = session.canRedo,
            onRedo = { restore(true) },
            onDuplicate = session::duplicate,
            onClearPage = clearCurrentPage,
            onResetAll = resetAllAnnotations,
            onEditText = {
                val selection = selectedAnnotation
                val text = selection?.let { selectionText(it, elementStateSnapshot) }
                if (selection != null && text != null) {
                    editingCommentIndex = selection.index
                    commentDialogText = text
                    showCommentDialog = true
                }
            },
            onDelete = { session.delete() },
            onClearSelection = { session.select(null) },
            onHelp = { showInstructionsDialog = true },
            saveEnabled = hasAnyAnnotations && !editLoading,
            onSave = {
                val marker = currentStroke.takeIf { it.isNotEmpty() }?.let {
                    AnnotationStroke(it, selectedPageIndex, selectedWidthFraction, selectedColor.toMarkerColor())
                }
                val draft = currentShapeDraft?.takeIf { it.pageIndex == selectedPageIndex }
                    ?.toPreviewShape(selectedColor.toOpaqueColor(), selectedWidthFraction)
                session.export(draft, marker, onApply)
            }
        )
    }

    AnnotateDialogs(
        showInstructionsDialog = showInstructionsDialog,
        onDismissInstructions = { showInstructionsDialog = false },
        showCommentDialog = showCommentDialog,
        isEditing = editingCommentIndex >= 0,
        commentDialogText = commentDialogText,
        onCommentTextChanged = { if (it.length <= 160) commentDialogText = it },
        onDismissComment = { showCommentDialog = false; commentDialogText = ""; pendingCommentAnchor = null; editingCommentIndex = -1 },
        onConfirmComment = {
            val text = commentDialogText.trim()
            if (text.isNotEmpty()) {
                if (editingCommentIndex >= 0) {
                    val selection = AnnotationSelection(AnnotationHistoryKind.COMMENT, editingCommentIndex)
                    val edited = applySelectionText(selection, text, elementStateSnapshot)
                    session.updateNote(selection.index, edited.comments[selection.index].layoutText())
                } else {
                    pendingCommentAnchor?.let { anchor ->
                        addNote(anchor, text)
                    }
                }
            }
            showCommentDialog = false; commentDialogText = ""; pendingCommentAnchor = null; editingCommentIndex = -1
        },
        onDeleteComment = {
            if (editingCommentIndex >= 0) {
                session.delete(AnnotationSelection(AnnotationHistoryKind.COMMENT, editingCommentIndex))
            }
            showCommentDialog = false; commentDialogText = ""; pendingCommentAnchor = null; editingCommentIndex = -1
        },
        editLoading = editLoading,
        error = error,
        clearError = clearError
    )
}

@Composable
private fun AnnotateCanvasContent(
    bitmap: Bitmap?,
    selectedPageIndex: Int,
    zoomScale: Float,
    zoomOffsetX: Float,
    zoomOffsetY: Float,
    pdfOrigin: Offset,
    pdfSize: Size,
    pageRects: List<AnnotationRect>,
    pageOvals: List<AnnotationOval>,
    pageStrokes: List<AnnotationStroke>,
    pageComments: List<AnnotationTextDraft>,
    currentShapeDraft: AnnotationShapeDraft?,
    selectedColor: Int,
    selectedWidthFraction: Float,
    currentStroke: List<Pair<Float, Float>>,
    selectionFrame: AnnotationSelectionFrame?
) {
    Box(
        modifier = Modifier.fillMaxSize().graphicsLayer {
            scaleX = zoomScale
            scaleY = zoomScale
            translationX = zoomOffsetX
            translationY = zoomOffsetY
            clip = true
        }
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pdfX = pdfOrigin.x
            val pdfY = pdfOrigin.y
            val pdfWidth = pdfSize.width.coerceAtLeast(1f)
            val pdfHeight = pdfSize.height.coerceAtLeast(1f)
            pageRects.forEach { drawAnnotationRectPreview(it, pdfX, pdfY, pdfWidth, pdfHeight) }
            pageOvals.forEach { drawAnnotationOvalPreview(it, pdfX, pdfY, pdfWidth, pdfHeight) }
            pageStrokes.forEach { drawAnnotationStrokePreview(it, pdfX, pdfY, pdfWidth, pdfHeight) }
            pageComments.forEach { drawAnnotationTextPreview(it, pdfX, pdfY, pdfWidth, pdfHeight) }
            currentShapeDraft
                ?.takeIf { it.pageIndex == selectedPageIndex }
                ?.toPreviewShape(selectedColor, selectedWidthFraction)
                ?.let {
                    when (it) {
                        is AnnotationStroke -> drawAnnotationStrokePreview(it, pdfX, pdfY, pdfWidth, pdfHeight)
                        is AnnotationRect -> drawAnnotationRectPreview(it, pdfX, pdfY, pdfWidth, pdfHeight)
                        is AnnotationOval -> drawAnnotationOvalPreview(it, pdfX, pdfY, pdfWidth, pdfHeight)
                    }
                }
            if (currentStroke.isNotEmpty()) {
                drawAnnotationStrokePreview(
                    AnnotationStroke(currentStroke, selectedPageIndex, selectedWidthFraction, selectedColor),
                    pdfX,
                    pdfY,
                    pdfWidth,
                    pdfHeight
                )
            }
            selectionFrame?.let { drawSelectionFramePreview(it, pdfX, pdfY, pdfWidth, pdfHeight, zoomScale) }
        }
    }
}
