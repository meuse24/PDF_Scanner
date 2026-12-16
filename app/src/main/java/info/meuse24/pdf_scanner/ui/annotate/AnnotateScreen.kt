package info.meuse24.pdf_scanner.ui.annotate

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.Icons
import info.meuse24.pdf_scanner.domain.usecase.StrokeKind
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import info.meuse24.pdf_scanner.R
import info.meuse24.pdf_scanner.domain.usecase.AnnotationOval
import info.meuse24.pdf_scanner.domain.usecase.AnnotationRect
import info.meuse24.pdf_scanner.domain.usecase.AnnotationShapeStyle
import info.meuse24.pdf_scanner.domain.usecase.AnnotationStroke
import info.meuse24.pdf_scanner.domain.usecase.AnnotationText
import info.meuse24.pdf_scanner.domain.usecase.AnnotationTextStyle
import info.meuse24.pdf_scanner.ui.documentaction.DocumentEditUiState
import info.meuse24.pdf_scanner.ui.documentaction.DocumentEditViewModel
import info.meuse24.pdf_scanner.ui.documentaction.DocumentPagePreviewUiState
import info.meuse24.pdf_scanner.ui.shared.clampPanOffset
import info.meuse24.pdf_scanner.ui.shared.formatZoomScale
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


    var allStrokes by rememberSaveable(stateSaver = annotateStrokeListSaver) { mutableStateOf(emptyList<AnnotationStroke>()) }
    var allRects by rememberSaveable(stateSaver = annotateRectListSaver) { mutableStateOf(emptyList<AnnotationRect>()) }
    var allOvals by rememberSaveable(stateSaver = annotateOvalListSaver) { mutableStateOf(emptyList<AnnotationOval>()) }
    var allComments by rememberSaveable(stateSaver = annotateCommentListSaver) { mutableStateOf(emptyList<AnnotationTextDraft>()) }
    val history = androidx.lifecycle.viewmodel.compose.viewModel<AnnotationHistory>()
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
    var selectedAnnotation by rememberSaveable(stateSaver = annotationSelectionSaver) { mutableStateOf<AnnotationSelection?>(null) }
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

    val elementStateSnapshot = AnnotationElementState(
        strokes = allStrokes,
        rects = allRects,
        ovals = allOvals,
        comments = allComments
    )

    val syncSelection: (AnnotationSelection?, AnnotationElementState) -> AnnotationSelection? = { selection, state ->
        selection?.takeIf { selectionExists(it, state) }
    }
    val applySelectionState: (AnnotationSelection?, AnnotationElementState) -> Unit = { selection, state ->
        val nextSelection = syncSelection(selection, state)
        selectedAnnotation = nextSelection
        nextSelection?.let {
            selectionColor(it, state)?.let { color -> selectedColor = color }
            if (it.kind != AnnotationHistoryKind.COMMENT) {
                selectionWidthFraction(it, state)?.let { width -> selectedWidthFraction = width }
            }
        }
    }
    val setElementState: (AnnotationElementState, AnnotationSelection?) -> Unit = { state, selection ->
        allStrokes = state.strokes
        allRects = state.rects
        allOvals = state.ovals
        allComments = state.comments
        applySelectionState(selection, state)
    }
    fun checkpoint(before: AnnotationElementState = elementStateSnapshot) {
        history.record(selectedPageIndex, before)
    }

    val currentCanvasSize by rememberUpdatedState(canvasSize)
    val currentZoomScale by rememberUpdatedState(zoomScale)
    val currentZoomOffsetX by rememberUpdatedState(zoomOffsetX)
    val currentZoomOffsetY by rememberUpdatedState(zoomOffsetY)
    val currentSelectedPageIndex by rememberUpdatedState(selectedPageIndex)
    val currentSelectedWidthFraction by rememberUpdatedState(selectedWidthFraction)
    val currentSelectedColor by rememberUpdatedState(selectedColor)
    val currentTextLines by rememberUpdatedState(textLines)
    val currentElementState by rememberUpdatedState(elementStateSnapshot)
    // pointerInput keeps long-lived gesture coroutines; this indirection forces selection changes
    // to resolve against the latest editor snapshot instead of the snapshot from the last tool rebuild.
    val currentSelectionSync by rememberUpdatedState<(AnnotationSelection?) -> Unit> { selection ->
        applySelectionState(selection, currentElementState)
    }

    fun addShape(shape: Any?) {
        val selection = when (shape) {
            is AnnotationStroke -> {
                allStrokes = allStrokes + shape
                AnnotationSelection(AnnotationHistoryKind.STROKE, allStrokes.lastIndex)
            }
            is AnnotationRect -> {
                allRects = allRects + shape
                AnnotationSelection(AnnotationHistoryKind.RECT, allRects.lastIndex)
            }
            is AnnotationOval -> {
                allOvals = allOvals + shape
                AnnotationSelection(AnnotationHistoryKind.OVAL, allOvals.lastIndex)
            }
            else -> return
        }
        selectedAnnotation = selection
        checkpoint(currentElementState)
    }

    val resetZoom = {
        zoomScale = 1f
        zoomOffsetX = 0f
        zoomOffsetY = 0f
    }
    val clearCurrentPage = {
        checkpoint()
        allStrokes = allStrokes.filter { it.pageIndex != selectedPageIndex }
        allRects = allRects.filter { it.pageIndex != selectedPageIndex }
        allOvals = allOvals.filter { it.pageIndex != selectedPageIndex }
        allComments = allComments.filter { it.pageIndex != selectedPageIndex }
        selectedAnnotation = null
        currentStroke = emptyList()
        currentShapeDraft = null
    }
    val resetAllAnnotations = {
        allStrokes = emptyList()
        allRects = emptyList()
        allOvals = emptyList()
        allComments = emptyList()
        val pages = allAnnotatedPages(elementStateSnapshot)
        pages.forEach { history.record(it, elementStateSnapshot) }
        selectedAnnotation = null
        currentStroke = emptyList()
        currentShapeDraft = null
    }
    fun restore(redo: Boolean) {
        currentStroke = emptyList()
        currentShapeDraft = null
        setElementState(history.restore(selectedPageIndex, elementStateSnapshot, redo), null)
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
        selectedAnnotation = null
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
        null -> if ((selectedTool == AnnotateTool.TEXT || selectedTool == AnnotateTool.DATE)) R.string.annotate_text_size else R.string.highlight_stroke_width
    }
    val canvasDescription = stringResource(
        R.string.annotate_page_content_description,
        selectedPageIndex + 1
    )
    val undoActionLabel = stringResource(R.string.annotate_action_undo)
    val clearPageActionLabel = stringResource(R.string.annotate_action_clear_page)
    val clearAllActionLabel = stringResource(R.string.annotate_action_clear_all)
    val canvasAccessibilityActions = buildList {
        if (history.canUndo(selectedPageIndex)) {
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
        checkpoint()
        allComments = allComments + AnnotationTextDraft(
            selectedPageIndex, anchor.first, anchor.second, text, commentFontSizeFromWidth(textWidthPreset),
            selectedColor.toOpaqueColor(), style = unpackTextStyle(textStyleFlags), pageAspect = aspectRatio
        ).layoutText()
        selectedAnnotation = AnnotationSelection(AnnotationHistoryKind.COMMENT, allComments.lastIndex)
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
                    checkpoint()
                    allComments = allComments.toMutableList().apply {
                        this[index] = this[index].copy(style = style).fitOnPage()
                    }
                }
            },
            zoomResetEnabled = zoomScale > 1f || abs(zoomOffsetX) > 0.5f || abs(zoomOffsetY) > 0.5f,
            onToolSelected = { selectedAnnotation = null; selectedTool = it },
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
                selectedAnnotation?.let { selection ->
                    setElementState(applySelectionColor(selection, resolvedColor, elementStateSnapshot), selection)
                    checkpoint()
                }
            },
            onWidthSelected = {
                if (textMode) textWidthPreset = it else selectedWidthFraction = it
                selectedAnnotation?.let { selection ->
                    checkpoint()
                    setElementState(applySelectionWidth(selection, it, elementStateSnapshot), selection)
                }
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
                        currentState = { currentElementState },
                        currentSelection = { selectedAnnotation },
                        onSelect = { currentSelectionSync(it) },
                        onEdit = { state, selection -> setElementState(state, selection) },
                        onShapeEdited = { checkpoint(it) },
                        onStroke = { currentStroke = it },
                        onDraft = { currentShapeDraft = it },
                        onCommitStroke = { points ->
                            checkpoint(currentElementState)
                            val snappedRects = if (isSnapMode) {
                                snapStrokeToTextLines(points, currentTextLines.filter { it.pageIndex == currentSelectedPageIndex }).map {
                                    AnnotationRect(it.left, it.top, it.right, it.bottom, it.pageIndex, currentSelectedColor.toMarkerColor(), AnnotationShapeStyle.FILLED, currentSelectedWidthFraction)
                                }
                            } else emptyList()
                            if (snappedRects.isNotEmpty()) {
                                allRects = allRects + snappedRects
                                selectedAnnotation = null
                            } else {
                                allStrokes = allStrokes + AnnotationStroke(points, currentSelectedPageIndex, currentSelectedWidthFraction, currentSelectedColor.toMarkerColor())
                                selectedAnnotation = null
                            }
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
                            addShape(draft.toPreviewShape(currentSelectedColor.toOpaqueColor(), currentSelectedWidthFraction))
                        },
                        onTapShape = { tool, center ->
                            val color = currentSelectedColor.toOpaqueColor()
                            val width = currentSelectedWidthFraction
                            val page = currentSelectedPageIndex
                            when (tool) {
                                AnnotateTool.LINE, AnnotateTool.ARROW -> {
                                    val x = center.first.coerceIn(.15f, .85f)
                                    addShape(AnnotationShapeDraft(tool, page, x - .15f to center.second,
                                        x + .15f to center.second).toPreviewShape(color, width))
                                }
                                AnnotateTool.RECT_FILLED, AnnotateTool.RECT_FRAME ->
                                    addShape(createTapRect(page, center, width, color, tool == AnnotateTool.RECT_FILLED))
                                AnnotateTool.OVAL_FILLED, AnnotateTool.OVAL_FRAME ->
                                    addShape(createTapOval(page, center, width, color, tool == AnnotateTool.OVAL_FILLED))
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
            undoEnabled = history.canUndo(selectedPageIndex),
            onUndo = undoLastAnnotation,
            redoEnabled = history.canRedo(selectedPageIndex),
            onRedo = { restore(true) },
            onDuplicate = {
                selectedAnnotation?.let {
                    checkpoint()
                    val (next, copy) = elementStateSnapshot.duplicate(it)
                    setElementState(next, copy)
                }
            },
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
            onDelete = {
                selectedAnnotation?.let { selection ->
                    setElementState(deleteSelection(selection, elementStateSnapshot), null)
                    checkpoint()
                }
            },
            onClearSelection = { selectedAnnotation = null },
            onHelp = { showInstructionsDialog = true },
            saveEnabled = hasAnyAnnotations && !editLoading,
            onSave = {
                val finalStrokes = allStrokes + if (currentStroke.isNotEmpty()) listOf(AnnotationStroke(currentStroke, selectedPageIndex, selectedWidthFraction, selectedColor.toMarkerColor())) else emptyList()
                val finalShape = currentShapeDraft?.takeIf { it.pageIndex == selectedPageIndex }
                    ?.toPreviewShape(selectedColor.toOpaqueColor(), selectedWidthFraction)
                val finalRects = when (finalShape) {
                    is AnnotationRect -> allRects + finalShape
                    else -> allRects
                }
                val finalOvals = when (finalShape) {
                    is AnnotationOval -> allOvals + finalShape
                    else -> allOvals
                }
                val finalComments = allComments.map { AnnotationText(it.pageIndex, it.anchorX, it.anchorY, it.displayText, it.fontSizeFraction, it.color, it.style) }
                onApply(if (finalShape is AnnotationStroke) finalStrokes + finalShape else finalStrokes, finalRects, finalOvals, finalComments)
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
                    allComments = edited.comments.toMutableList().apply {
                        this[selection.index] = this[selection.index].layoutText()
                    }
                    selectedAnnotation = selection
                    checkpoint()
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
                setElementState(deleteSelection(AnnotationSelection(AnnotationHistoryKind.COMMENT, editingCommentIndex), elementStateSnapshot), null)
                checkpoint()
            }
            showCommentDialog = false; commentDialogText = ""; pendingCommentAnchor = null; editingCommentIndex = -1
        },
        editLoading = editLoading,
        error = error,
        clearError = clearError
    )
}

@Composable
private fun AnnotateToolbar(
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

@Composable
private fun AnnotateFooter(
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
private fun AnnotateDialogs(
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
