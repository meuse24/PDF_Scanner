package info.meuse24.pdf_scanner.ui.home

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import info.meuse24.pdf_scanner.R
import info.meuse24.pdf_scanner.domain.model.Document
import info.meuse24.pdf_scanner.ui.components.ScanAction
import info.meuse24.pdf_scanner.ui.components.PrintPageSizeWarningDialog
import info.meuse24.pdf_scanner.ui.entry.PendingAppEntryAction
import info.meuse24.pdf_scanner.ui.home.components.HomeArchiveContent
import info.meuse24.pdf_scanner.ui.home.components.HomeDocxOcrPromptDialog
import info.meuse24.pdf_scanner.ui.home.components.HomeErrorDialog
import info.meuse24.pdf_scanner.ui.home.components.HomeHashOverlay
import info.meuse24.pdf_scanner.ui.home.components.HomeLoadingDialog
import info.meuse24.pdf_scanner.ui.ocr.buildOcrLanguageOptions
import info.meuse24.pdf_scanner.ui.ocr.buildSearchablePdfLanguageOptions
import info.meuse24.pdf_scanner.ui.ocr.searchablePdfLanguageOrAuto
import info.meuse24.pdf_scanner.util.PdfPrintHelper
import info.meuse24.pdf_scanner.util.buildPdfShareIntent
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    addActionTrigger: Boolean = false,
    onAddActionTriggered: () -> Unit = {},
    onSelectionModeChange: (Boolean) -> Unit = {},
    isLandscapeCompact: Boolean = false,
    pendingAppEntryAction: PendingAppEntryAction? = null,
    onConsumeAppEntryAction: (PendingAppEntryAction) -> Unit = {},
    navigation: HomeNavigationCallbacks = HomeNavigationCallbacks(),
    viewModel: HomeViewModel = hiltViewModel()
) {
    val archiveUiState by viewModel.archiveUiState.collectAsStateWithLifecycle()
    val duplicateImport by viewModel.duplicateImport.collectAsStateWithLifecycle()
    val operationUiState by viewModel.operationUiState.collectAsStateWithLifecycle()
    val messageUiState by viewModel.messageUiState.collectAsStateWithLifecycle()
    val hashUiState by viewModel.hashUiState.collectAsStateWithLifecycle()
    val addedDocumentScrollRequest by
        viewModel.addedDocumentScrollRequest.collectAsStateWithLifecycle()
    val selectedIds by viewModel.selectedIds.collectAsStateWithLifecycle()
    val pendingPrintDocument by viewModel.pendingPrintDocument.collectAsStateWithLifecycle()
    val pendingAiPrompt by viewModel.pendingAiPrompt.collectAsStateWithLifecycle()
    val aiPromptToCopy by viewModel.aiPromptToCopy.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val resources = LocalResources.current
    val clipboard = LocalClipboard.current
    val haptic = LocalHapticFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val sharePdfTitle = stringResource(R.string.share_pdf_title)
    val hashCopiedMessage = stringResource(R.string.hash_copied)
    val aiPromptCopiedMessage = stringResource(R.string.ocr_ai_prompt_copied)
    val undoLabel = stringResource(R.string.action_undo)
    val errorDeviceUnsupported = stringResource(R.string.error_device_unsupported)
    val errorScannerUnavailable = stringResource(R.string.error_scanner_unavailable)
    val displayLocale = resources.configuration.locales[0]
    val ocrAutoLabel = stringResource(R.string.ocr_language_auto)
    val ocrLanguages = remember(displayLocale, ocrAutoLabel) {
        buildOcrLanguageOptions(ocrAutoLabel, displayLocale)
    }
    val searchablePdfLanguages = remember(displayLocale, ocrAutoLabel) {
        buildSearchablePdfLanguageOptions(ocrAutoLabel, displayLocale)
    }

    fun printRecord(record: Document) {
        PdfPrintHelper.print(
            context = context,
            pdf = File(record.filepath),
            jobName = record.filename,
            pageCount = record.pageCount
        )
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.copiesToEdit.collect { navigation.onEditCopy(it) }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.printRequests.collect(::printRecord)
    }

    LaunchedEffect(aiPromptToCopy) {
        aiPromptToCopy?.let { request ->
            clipboard.setClipEntry(ClipData.newPlainText("", request.prompt).toClipEntry())
            viewModel.onAiPromptCopied()
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, request.chatbotUrl.toUri()))
            }
            snackbarHostState.showSnackbar(aiPromptCopiedMessage)
        }
    }

    if (pendingPrintDocument != null) {
        PrintPageSizeWarningDialog(
            onConfirm = viewModel::confirmPrintWarning,
            onDismiss = viewModel::dismissPrintWarning
        )
    }

    var pendingImport by remember { mutableStateOf<PendingImport?>(null) }
    var showAddSheet by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var filenameInput by rememberSaveable { mutableStateOf("") }
    var makeSearchable by rememberSaveable { mutableStateOf(archiveUiState.settings.defaultMakeSearchable) }
    var selectedLang by rememberSaveable { mutableStateOf(archiveUiState.settings.defaultOcrLanguage) }
    var langMenuExpanded by remember { mutableStateOf(false) }

    val isSelectionMode = selectedIds.isNotEmpty()
    var pendingDeleteRecord by remember { mutableStateOf<Document?>(null) }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }

    var showMergeDialog by remember { mutableStateOf(false) }
    var mergeFilenameInput by rememberSaveable { mutableStateOf("") }

    var recordToRename by remember { mutableStateOf<Document?>(null) }
    var renameInput by rememberSaveable { mutableStateOf("") }

    var showBulkLangDialog by remember { mutableStateOf(false) }
    var bulkLangForSearchable by remember { mutableStateOf(false) }
    var selectedBulkLang by rememberSaveable { mutableStateOf(archiveUiState.settings.defaultOcrLanguage) }
    var bulkLangMenuExpanded by remember { mutableStateOf(false) }
    var selectedDocxOcrLang by rememberSaveable { mutableStateOf(archiveUiState.settings.defaultOcrLanguage) }
    var docxOcrLangMenuExpanded by remember { mutableStateOf(false) }
    var showFolderPicker by remember { mutableStateOf(false) }

    fun preparePdfImport(uri: Uri, editCopy: Boolean = false) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Share targets and some providers only grant a transient session permission.
        }

        val displayName = queryDisplayName(context, uri)
            ?: uri.lastPathSegment
            ?: resources.getString(
                R.string.import_filename_default,
                SimpleDateFormat("yyyyMMdd_HHmmss", displayLocale).format(Date())
            )
        pendingImport = PendingImport.File(uri, displayName, editCopy)
        filenameInput = suggestedFilenameFromDisplayName(displayName).ifBlank {
            resources.getString(
                R.string.import_filename_default,
                SimpleDateFormat("yyyyMMdd_HHmmss", displayLocale).format(Date())
            )
        }
        makeSearchable = archiveUiState.settings.defaultMakeSearchable
        selectedLang = archiveUiState.settings.defaultOcrLanguage
        showSaveDialog = true
    }

    val launchers = rememberHomeScreenLaunchers(
        context = context,
        viewModel = viewModel,
        errorDeviceUnsupported = errorDeviceUnsupported,
        errorScannerUnavailable = errorScannerUnavailable,
        onScanImported = { result ->
            pendingImport = PendingImport.Scan(result)
            filenameInput = resources.getString(
                R.string.scan_filename_default,
                SimpleDateFormat("yyyyMMdd_HHmmss", displayLocale).format(Date())
            )
            makeSearchable = archiveUiState.settings.defaultMakeSearchable
            selectedLang = searchablePdfLanguageOrAuto(archiveUiState.settings.defaultOcrLanguage)
            showSaveDialog = true
        },
        onPdfImported = { preparePdfImport(it) },
        onNavigateToImagesToPdf = navigation.onImagesToPdf
    )

    val actionNavigator = HomeScanActionNavigator(
        onSplit = navigation.onSplit,
        onReorder = navigation.onReorder,
        onRotate = navigation.onRotate,
        onDeletePages = navigation.onDeletePages,
        onExtractPages = navigation.onExtractPages,
        onAppendPages = navigation.onAppendPages,
        onDuplicatePages = navigation.onDuplicatePages,
        onPageNumbers = navigation.onPageNumbers,
        onTextWatermark = navigation.onTextWatermark,
        onCompressPdf = navigation.onCompressPdf,
        onProtectPdf = navigation.onProtectPdf,
        onUnlockPdf = navigation.onUnlockPdf,
        onSignature = navigation.onSignature,
        onRemoveTextLayer = navigation.onRemoveTextLayer,
        onRemovePassword = navigation.onRemovePassword,
        onRestrictUsage = navigation.onRestrictUsage,
        onAnnotate = navigation.onAnnotate,
        onRedact = navigation.onRedact,
        onGrayscale = navigation.onGrayscale,
        onPdfMetadata = navigation.onPdfMetadata,
        onQrScan = navigation.onQrScan,
        onBusinessCard = navigation.onBusinessCard,
        onTranslateText = navigation.onTranslation,
        onExportTableCsv = navigation.onExportTableCsv,
        onExportAsJpg = viewModel::exportAsJpg,
        onExportDocx = viewModel::exportDocx,
        onExportOcrText = viewModel::exportOcrText,
        onCopyAiPrompt = viewModel::requestAiPrompt,
        onPrint = viewModel::requestPrint,
        onRename = { record ->
            renameInput = record.filename
            recordToRename = record
        },
        onCalculateSha256 = viewModel::calculateSha256
    )

    HandleHomeAddActionEffect(
        addActionTrigger = addActionTrigger,
        onAddActionTriggered = onAddActionTriggered,
        onOpenSheet = { showAddSheet = true }
    )
    HandleHomeAppEntryActionEffect(
        pendingAppEntryAction = pendingAppEntryAction,
        onConsume = onConsumeAppEntryAction,
        onLaunchScanner = launchers.launchScanner,
        onLaunchImportImages = launchers.launchImageImport,
        onImportSharedPdf = ::preparePdfImport,
        onImportSharedImages = { uris ->
            viewModel.setPendingImageUris(uris)
            navigation.onImagesToPdf()
        }
    )
    HandleHomeSuccessEffect(
        success = messageUiState.success,
        haptic = haptic,
        onConsumed = viewModel::clearSuccess
    )
    HandleHomeTrashEffect(
        trashMessage = messageUiState.trashMessage,
        trashUndoSnackbarSeconds = archiveUiState.settings.trashUndoSnackbarSeconds,
        snackbarHostState = snackbarHostState,
        undoLabel = undoLabel,
        onUndo = viewModel::restoreLastTrashed,
        onConsumed = viewModel::clearTrashMessage
    )
    HandleHomeOcrReviewEffect(
        ocrReviewRequestId = operationUiState.ocrReviewRequestId,
        onNavigateToOcrReview = navigation.onOcrReview,
        onConsumed = viewModel::clearOcrReviewRequest
    )
    HandleHomePlayReviewEffect(
        playReviewRequestId = operationUiState.playReviewRequestId,
        context = context,
        onLaunchReview = viewModel::launchPlayReview,
        onConsumed = viewModel::clearPlayReviewRequest
    )
    HandleHomeListHaptics(listState = listState, haptic = haptic)

    LaunchedEffect(
        addedDocumentScrollRequest,
        archiveUiState.filteredScans,
        archiveUiState.searchQuery,
        archiveUiState.favoritesFilter,
        archiveUiState.currentTagKey,
        archiveUiState.currentFolderId
    ) {
        val request = addedDocumentScrollRequest ?: return@LaunchedEffect
        when {
            !request.matchesArchiveContext(archiveUiState) -> {
                viewModel.consumeAddedDocumentScrollRequest(request)
            }
            archiveUiState.filteredScans.any { it.id == request.documentId } -> {
                listState.scrollToItem(0)
                viewModel.consumeAddedDocumentScrollRequest(request)
            }
        }
    }

    BackHandler(enabled = isSelectionMode) { viewModel.clearSelectedIds() }

    androidx.compose.runtime.LaunchedEffect(isSelectionMode) {
        onSelectionModeChange(isSelectionMode)
    }

    val selectedRecords = archiveUiState.scans.filter { it.id in selectedIds }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (isSelectionMode && isLandscapeCompact) {
                LandscapeSelectionTopBar(
                    selectedRecords = selectedRecords,
                    totalCount = archiveUiState.filteredScans.size,
                    onClearSelection = viewModel::clearSelectedIds,
                    onSelectAll = { viewModel.setSelectedIds(archiveUiState.filteredScans.map { it.id }.toSet()) },
                    onShare = {
                        buildPdfShareIntent(context, selectedRecords)?.let { intent ->
                            context.startActivity(Intent.createChooser(intent, sharePdfTitle))
                        }
                    },
                    onExport = {
                        selectedRecords.forEach(viewModel::exportScan)
                        viewModel.clearSelectedIds()
                    },
                    onExportDocx = {
                        viewModel.exportDocxs(selectedRecords)
                        viewModel.clearSelectedIds()
                    },
                    onExportOcrText = {
                        viewModel.exportOcrTexts(selectedRecords)
                        viewModel.clearSelectedIds()
                    },
                    onExtractTexts = {
                        selectedBulkLang = archiveUiState.settings.defaultOcrLanguage
                        bulkLangForSearchable = false
                        showBulkLangDialog = true
                    },
                    onMakeSearchable = {
                        if (selectedRecords.none { !it.isSearchable || it.extractedText == null }) {
                            viewModel.reportError(resources.getString(R.string.searchable_nothing_to_do))
                        } else {
                            selectedBulkLang =
                                searchablePdfLanguageOrAuto(archiveUiState.settings.defaultOcrLanguage)
                            bulkLangForSearchable = true
                            showBulkLangDialog = true
                        }
                    },
                    onMerge = {
                        mergeFilenameInput = resources.getString(
                            R.string.merge_filename_default,
                            SimpleDateFormat("ddMMyyyy", displayLocale).format(Date())
                        )
                        showMergeDialog = true
                    },
                    onMoveToFolder = { showFolderPicker = true },
                    onDelete = {
                        if (selectedRecords.size == 1) {
                            pendingDeleteRecord = selectedRecords.first()
                        } else {
                            showBulkDeleteConfirm = true
                        }
                    }
                )
            }
            HomeArchiveContent(
                scans = archiveUiState.scans,
                filteredScans = archiveUiState.filteredScans,
                folders = archiveUiState.folders,
                currentFolder = archiveUiState.currentFolder,
                favoritesFilter = archiveUiState.favoritesFilter,
                currentTagKey = archiveUiState.currentTagKey,
                availableTagKeys = archiveUiState.availableTagKeys,
                searchQuery = archiveUiState.searchQuery,
                sortOrder = archiveUiState.sortOrder,
                selectedIds = selectedIds,
                isSelectionMode = isSelectionMode,
                isLandscapeCompact = isLandscapeCompact,
                listState = listState,
                onSearchQueryChange = viewModel::updateSearchQuery,
                onSortOrderSelected = viewModel::setSortOrder,
                onShowAllDocuments = viewModel::showAllDocuments,
                onTagSelected = viewModel::showTag,
                onClearSelection = viewModel::clearSelectedIds,
                onSelectAll = { viewModel.setSelectedIds(archiveUiState.filteredScans.map { it.id }.toSet()) },
                onSelectionToggle = { record ->
                    viewModel.toggleSelectedId(record.id)
                },
                onOpenRecord = { record -> navigation.onViewer(record.id) },
                onToggleFavorite = viewModel::toggleFavorite,
                onAction = { record, action ->
                    dispatchHomeScanAction(record, action, actionNavigator)
                },
                modifier = Modifier.weight(1f)
            )
        }

        if (isSelectionMode && !isLandscapeCompact) {
            HomeSelectionBar(
                selectedRecords = selectedRecords,
                onShare = {
                    buildPdfShareIntent(context, selectedRecords)?.let { intent ->
                        context.startActivity(Intent.createChooser(intent, sharePdfTitle))
                    }
                },
                onExport = {
                    selectedRecords.forEach(viewModel::exportScan)
                    viewModel.clearSelectedIds()
                },
                onExportDocx = {
                    viewModel.exportDocxs(selectedRecords)
                    viewModel.clearSelectedIds()
                },
                onExportOcrText = {
                    viewModel.exportOcrTexts(selectedRecords)
                    viewModel.clearSelectedIds()
                },
                onExtractTexts = {
                    selectedBulkLang = archiveUiState.settings.defaultOcrLanguage
                    bulkLangForSearchable = false
                    showBulkLangDialog = true
                },
                onMakeSearchable = {
                    if (selectedRecords.none { !it.isSearchable || it.extractedText == null }) {
                        viewModel.reportError(resources.getString(R.string.searchable_nothing_to_do))
                    } else {
                        selectedBulkLang =
                            searchablePdfLanguageOrAuto(archiveUiState.settings.defaultOcrLanguage)
                        bulkLangForSearchable = true
                        showBulkLangDialog = true
                    }
                },
                onMerge = {
                    mergeFilenameInput = resources.getString(
                        R.string.merge_filename_default,
                        SimpleDateFormat("ddMMyyyy", displayLocale).format(Date())
                    )
                    showMergeDialog = true
                },
                onMoveToFolder = { showFolderPicker = true },
                onDelete = {
                    if (selectedRecords.size == 1) {
                        pendingDeleteRecord = selectedRecords.first()
                    } else {
                        showBulkDeleteConfirm = true
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(
                    horizontal = 16.dp,
                    vertical = if (isSelectionMode && !isLandscapeCompact) 84.dp else 16.dp
                )
        )
    }

    HomeBulkOverlays(
        scans = archiveUiState.scans,
        selectedIds = selectedIds,
        onSelectedIdsChange = viewModel::setSelectedIds,
        pendingDeleteRecord = pendingDeleteRecord,
        onPendingDeleteRecordChange = { pendingDeleteRecord = it },
        showBulkDeleteConfirm = showBulkDeleteConfirm,
        onShowBulkDeleteConfirmChange = { showBulkDeleteConfirm = it },
        showMergeDialog = showMergeDialog,
        onShowMergeDialogChange = { showMergeDialog = it },
        mergeFilenameInput = mergeFilenameInput,
        onMergeFilenameInputChange = { mergeFilenameInput = it },
        recordToRename = recordToRename,
        onRecordToRenameChange = { recordToRename = it },
        renameInput = renameInput,
        onRenameInputChange = { renameInput = it },
        showFolderPicker = showFolderPicker,
        onShowFolderPickerChange = { showFolderPicker = it },
        folders = archiveUiState.folders,
        showBulkLangDialog = showBulkLangDialog,
        onShowBulkLangDialogChange = { showBulkLangDialog = it },
        bulkLangMenuExpanded = bulkLangMenuExpanded,
        onBulkLangMenuExpandedChange = { bulkLangMenuExpanded = it },
        selectedBulkLang = selectedBulkLang,
        onSelectedBulkLangChange = { selectedBulkLang = it },
        bulkLangForSearchable = bulkLangForSearchable,
        ocrLanguages = if (bulkLangForSearchable) searchablePdfLanguages else ocrLanguages,
        viewModel = viewModel
    )

    HomeImportOverlays(
        duplicateImport = duplicateImport,
        showAddSheet = showAddSheet,
        onShowAddSheetChange = { showAddSheet = it },
        showSaveDialog = showSaveDialog,
        onShowSaveDialogChange = { showSaveDialog = it },
        pendingImport = pendingImport,
        onPendingImportChange = { pendingImport = it },
        filenameInput = filenameInput,
        onFilenameInputChange = { filenameInput = it },
        makeSearchable = makeSearchable,
        onMakeSearchableChange = { makeSearchable = it },
        selectedLang = selectedLang,
        onSelectedLangChange = { selectedLang = it },
        langMenuExpanded = langMenuExpanded,
        onLangMenuExpandedChange = { langMenuExpanded = it },
        settings = archiveUiState.settings,
        ocrLanguages = searchablePdfLanguages,
        ocrText = operationUiState.ocrText,
        clipboard = clipboard,
        haptic = haptic,
        resources = resources,
        onLaunchScanner = launchers.launchScanner,
        onLaunchImportPdf = launchers.launchPdfImport,
        onLaunchImportImages = launchers.launchImageImport,
        onClearOcrText = viewModel::clearOcrText,
        viewModel = viewModel
    )

    if (operationUiState.ocrLoading) {
        HomeLoadingDialog(
            statusText = operationUiState.ocrStatusText ?: operationUiState.ocrProgress?.let { progress ->
                resources.getString(
                    R.string.searchable_progress,
                    progress.currentPage,
                    progress.totalPages
                )
            }
        )
    }

    if (operationUiState.aiPromptLoading) {
        HomeLoadingDialog(statusText = stringResource(R.string.ocr_ai_prompt_preparing))
    } else if (operationUiState.editLoading && duplicateImport == null) {
        HomeLoadingDialog()
    }

    operationUiState.docxOcrPrompt?.let { prompt ->
        HomeDocxOcrPromptDialog(
            documentCount = prompt.documentIds.size,
            expanded = docxOcrLangMenuExpanded,
            languageCode = selectedDocxOcrLang,
            languages = ocrLanguages,
            onExpandedChange = { docxOcrLangMenuExpanded = it },
            onLanguageSelected = {
                selectedDocxOcrLang = it
                docxOcrLangMenuExpanded = false
            },
            onConfirm = {
                docxOcrLangMenuExpanded = false
                viewModel.startDocxOcrPrompt(selectedDocxOcrLang)
            },
            onDismiss = {
                docxOcrLangMenuExpanded = false
                viewModel.dismissDocxOcrPrompt()
            }
        )
    }

    HomeHashOverlay(
        state = hashUiState,
        onDismiss = viewModel::dismissHashResult,
        onCopy = { hash ->
            viewModel.dismissHashResult()
            coroutineScope.launch {
                clipboard.setClipEntry(ClipData.newPlainText("", hash).toClipEntry())
                snackbarHostState.showSnackbar(hashCopiedMessage)
            }
        }
    )

    pendingAiPrompt?.let {
        val targets = archiveUiState.settings.customAiChatbotTargets
        var selectedTarget by remember { mutableStateOf(targets.first()) }
        var consentAccepted by remember { mutableStateOf(archiveUiState.settings.aiPromptNoticeAccepted) }
        var chatbotMenuExpanded by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = viewModel::dismissAiPrompt,
            title = { Text(stringResource(R.string.ocr_ai_prompt_dialog_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.ocr_ai_prompt_dialog_message))
                    ExposedDropdownMenuBox(
                        expanded = chatbotMenuExpanded,
                        onExpandedChange = { chatbotMenuExpanded = it }
                    ) {
                        OutlinedTextField(
                            value = selectedTarget.name,
                            onValueChange = {},
                            readOnly = true,
                            modifier = Modifier.menuAnchor().fillMaxWidth(),
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(chatbotMenuExpanded) }
                        )
                        ExposedDropdownMenu(
                            expanded = chatbotMenuExpanded,
                            onDismissRequest = { chatbotMenuExpanded = false }
                        ) {
                            targets.forEach { target ->
                                DropdownMenuItem(
                                    text = { Text(target.name) },
                                    onClick = {
                                        selectedTarget = target
                                        chatbotMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    if (!archiveUiState.settings.aiPromptNoticeAccepted) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = consentAccepted, onCheckedChange = { consentAccepted = it })
                            Text(stringResource(R.string.ocr_ai_prompt_hint))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmAiPrompt(selectedTarget, consentAccepted) }) {
                    Text(stringResource(R.string.ocr_ai_prompt_copy_and_open))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissAiPrompt) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    messageUiState.error?.let { message ->
        HomeErrorDialog(message = message, onDismiss = viewModel::clearError)
    }
}
