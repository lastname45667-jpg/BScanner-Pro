package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.BScannerDatabase
import com.example.data.local.DocumentEntity
import com.example.data.model.EnhanceFilter
import com.example.data.model.Point2D
import com.example.data.model.ScannedPage
import com.example.data.model.ScannerSettingsState
import com.example.data.preferences.ScannerPreferences
import com.example.data.repository.DocumentRepository
import com.example.scanner.DocumentProcessor
import com.example.scanner.PdfExportManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class ScanSessionState(
    val documentTitle: String = defaultScanTitle(),
    val pages: List<ScannedPage> = emptyList(),
    val currentPageIndex: Int = 0,
    val isProcessing: Boolean = false,
    val isSavingPdf: Boolean = false,
    val isComparingOriginal: Boolean = false,
    val isCropAdjustMode: Boolean = false,
    val filterThumbnails: Map<EnhanceFilter, Bitmap> = emptyMap(),
    val errorMessage: String? = null,
    val toastMessage: String? = null
) {
    val currentPage: ScannedPage?
        get() = pages.getOrNull(currentPageIndex)
}

private fun defaultScanTitle(): String {
    val fmt = SimpleDateFormat("dd-MM-yyyy HH.mm", Locale.getDefault())
    return "BScanner ${fmt.format(Date())}"
}

@OptIn(ExperimentalCoroutinesApi::class)
class BScannerViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository = DocumentRepository(BScannerDatabase.getInstance(appContext).documentDao())
    private val preferences = ScannerPreferences(appContext)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val documents: StateFlow<List<DocumentEntity>> = _searchQuery
        .flatMapLatest { query -> repository.searchDocuments(query) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allDocuments: StateFlow<List<DocumentEntity>> = repository.allDocuments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<ScannerSettingsState> = preferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ScannerSettingsState())

    private val _session = MutableStateFlow(ScanSessionState())
    val session: StateFlow<ScanSessionState> = _session.asStateFlow()

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun startFreshSessionIfEmpty() {
        if (_session.value.pages.isEmpty()) {
            _session.value = ScanSessionState(documentTitle = defaultScanTitle())
        }
    }

    fun clearSession() {
        _session.value = ScanSessionState(documentTitle = defaultScanTitle())
    }

    fun updateSessionTitle(title: String) {
        _session.update { it.copy(documentTitle = title) }
    }

    fun toggleCompareOriginal() {
        _session.update { it.copy(isComparingOriginal = !it.isComparingOriginal) }
    }

    fun setCompareOriginal(compare: Boolean) {
        _session.update { it.copy(isComparingOriginal = compare) }
    }

    fun setCropAdjustMode(enabled: Boolean) {
        _session.update { it.copy(isCropAdjustMode = enabled) }
    }

    fun clearMessages() {
        _session.update { it.copy(errorMessage = null, toastMessage = null) }
    }

    fun importPickedUris(uris: List<Uri>, appendToSession: Boolean = false, onReady: () -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val currentSettings = settings.value
            val baseSession = if (appendToSession && _session.value.pages.isNotEmpty()) {
                _session.value
            } else {
                ScanSessionState(documentTitle = defaultScanTitle())
            }
            _session.value = baseSession.copy(isProcessing = true, errorMessage = null)

            val workDir = File(appContext.filesDir, "pages").apply { mkdirs() }
            val newPages = mutableListOf<ScannedPage>()

            for (uri in uris) {
                val pageId = UUID.randomUUID().toString().take(8)
                val origFile = File(workDir, "${pageId}_orig.jpg")
                val enhFile = File(workDir, "${pageId}_enh.jpg")
                val thumbFile = File(workDir, "${pageId}_thumb.jpg")

                val copied = DocumentProcessor.importUriToWorkFile(appContext, uri, origFile)
                if (!copied) continue

                val detectedQuad = DocumentProcessor.processDocumentFull(
                    originalPath = origFile.absolutePath,
                    enhancedOutPath = enhFile.absolutePath,
                    thumbOutPath = thumbFile.absolutePath,
                    autoCropStraighten = currentSettings.autoCropStraighten,
                    autoEnhanceClarity = currentSettings.autoEnhanceClarity,
                    autoSharpenText = currentSettings.autoSharpenText,
                    filter = currentSettings.defaultFilter,
                    customQuad = null,
                    rotationDegrees = 0
                )

                newPages.add(
                    ScannedPage(
                        id = pageId,
                        originalPath = origFile.absolutePath,
                        enhancedPath = enhFile.absolutePath,
                        previewThumbPath = thumbFile.absolutePath,
                        quad = detectedQuad,
                        filter = if (currentSettings.autoEnhanceClarity) currentSettings.defaultFilter else EnhanceFilter.ORIGINAL,
                        rotationDegrees = 0,
                        autoStraightened = currentSettings.autoCropStraighten,
                        autoSharpened = currentSettings.autoSharpenText
                    )
                )
            }

            if (newPages.isEmpty()) {
                _session.update {
                    it.copy(isProcessing = false, errorMessage = "Unable to decode selected photo.")
                }
                return@launch
            }

            val combined = baseSession.pages + newPages
            val targetIdx = (combined.size - newPages.size).coerceAtLeast(0)
            _session.update {
                it.copy(
                    pages = combined,
                    currentPageIndex = targetIdx,
                    isProcessing = false,
                    isComparingOriginal = false,
                    isCropAdjustMode = false
                )
            }
            refreshFilterThumbnailsForPage(combined[targetIdx])
            onReady()
        }
    }

    fun processCapturedPhoto(capturedFile: File, appendToSession: Boolean = true, onReady: () -> Unit) {
        viewModelScope.launch {
            val currentSettings = settings.value
            val baseSession = if (appendToSession && _session.value.pages.isNotEmpty()) {
                _session.value
            } else {
                ScanSessionState(documentTitle = defaultScanTitle())
            }
            _session.value = baseSession.copy(isProcessing = true, errorMessage = null)

            val workDir = File(appContext.filesDir, "pages").apply { mkdirs() }
            val pageId = UUID.randomUUID().toString().take(8)
            val origFile = File(workDir, "${pageId}_orig.jpg")
            val enhFile = File(workDir, "${pageId}_enh.jpg")
            val thumbFile = File(workDir, "${pageId}_thumb.jpg")

            val moved = withContext(Dispatchers.IO) {
                runCatching {
                    val uri = Uri.fromFile(capturedFile)
                    val ok = DocumentProcessor.importUriToWorkFile(appContext, uri, origFile)
                    capturedFile.delete()
                    ok
                }.getOrDefault(false)
            }

            if (!moved) {
                _session.update { it.copy(isProcessing = false, errorMessage = "Failed to process captured photo.") }
                return@launch
            }

            val detectedQuad = DocumentProcessor.processDocumentFull(
                originalPath = origFile.absolutePath,
                enhancedOutPath = enhFile.absolutePath,
                thumbOutPath = thumbFile.absolutePath,
                autoCropStraighten = currentSettings.autoCropStraighten,
                autoEnhanceClarity = currentSettings.autoEnhanceClarity,
                autoSharpenText = currentSettings.autoSharpenText,
                filter = currentSettings.defaultFilter,
                customQuad = null,
                rotationDegrees = 0
            )

            val page = ScannedPage(
                id = pageId,
                originalPath = origFile.absolutePath,
                enhancedPath = enhFile.absolutePath,
                previewThumbPath = thumbFile.absolutePath,
                quad = detectedQuad,
                filter = if (currentSettings.autoEnhanceClarity) currentSettings.defaultFilter else EnhanceFilter.ORIGINAL,
                rotationDegrees = 0,
                autoStraightened = currentSettings.autoCropStraighten,
                autoSharpened = currentSettings.autoSharpenText
            )

            val combined = baseSession.pages + page
            val newIndex = combined.lastIndex
            _session.update {
                it.copy(
                    pages = combined,
                    currentPageIndex = newIndex,
                    isProcessing = false,
                    isComparingOriginal = false,
                    isCropAdjustMode = false
                )
            }
            refreshFilterThumbnailsForPage(page)
            onReady()
        }
    }

    fun selectPage(index: Int) {
        val pages = _session.value.pages
        if (index !in pages.indices) return
        _session.update {
            it.copy(
                currentPageIndex = index,
                isComparingOriginal = false,
                isCropAdjustMode = false
            )
        }
        refreshFilterThumbnailsForPage(pages[index])
    }

    fun applyFilter(filter: EnhanceFilter) {
        val current = _session.value.currentPage ?: return
        val idx = _session.value.currentPageIndex
        viewModelScope.launch {
            _session.update { it.copy(isProcessing = true, isComparingOriginal = false) }
            val currentSettings = settings.value
            val workDir = File(appContext.filesDir, "pages").apply { mkdirs() }
            val newEnhFile = File(workDir, "${current.id}_${System.currentTimeMillis()}_enh.jpg")
            val newThumbFile = File(workDir, "${current.id}_${System.currentTimeMillis()}_thumb.jpg")

            DocumentProcessor.processDocumentFull(
                originalPath = current.originalPath,
                enhancedOutPath = newEnhFile.absolutePath,
                thumbOutPath = newThumbFile.absolutePath,
                autoCropStraighten = true,
                autoEnhanceClarity = true,
                autoSharpenText = current.autoSharpened,
                filter = filter,
                customQuad = current.quad,
                rotationDegrees = current.rotationDegrees
            )

            val updatedPage = current.copy(
                enhancedPath = newEnhFile.absolutePath,
                previewThumbPath = newThumbFile.absolutePath,
                filter = filter
            )
            _session.update { state ->
                val list = state.pages.toMutableList()
                if (idx in list.indices) list[idx] = updatedPage
                state.copy(pages = list, isProcessing = false)
            }
        }
    }

    fun rotateCurrentPage() {
        val current = _session.value.currentPage ?: return
        val idx = _session.value.currentPageIndex
        val newRot = (current.rotationDegrees + 90) % 360
        viewModelScope.launch {
            _session.update { it.copy(isProcessing = true) }
            val workDir = File(appContext.filesDir, "pages").apply { mkdirs() }
            val newEnhFile = File(workDir, "${current.id}_${System.currentTimeMillis()}_enh.jpg")
            val newThumbFile = File(workDir, "${current.id}_${System.currentTimeMillis()}_thumb.jpg")

            DocumentProcessor.processDocumentFull(
                originalPath = current.originalPath,
                enhancedOutPath = newEnhFile.absolutePath,
                thumbOutPath = newThumbFile.absolutePath,
                autoCropStraighten = true,
                autoEnhanceClarity = true,
                autoSharpenText = current.autoSharpened,
                filter = current.filter,
                customQuad = current.quad,
                rotationDegrees = newRot
            )

            val updatedPage = current.copy(
                enhancedPath = newEnhFile.absolutePath,
                previewThumbPath = newThumbFile.absolutePath,
                rotationDegrees = newRot
            )
            _session.update { state ->
                val list = state.pages.toMutableList()
                if (idx in list.indices) list[idx] = updatedPage
                state.copy(pages = list, isProcessing = false)
            }
            refreshFilterThumbnailsForPage(updatedPage)
        }
    }

    fun applyCustomCropQuad(newQuad: List<Point2D>) {
        val current = _session.value.currentPage ?: return
        val idx = _session.value.currentPageIndex
        val ordered = DocumentProcessor.orderNormalizedQuad(newQuad)
        viewModelScope.launch {
            _session.update { it.copy(isProcessing = true, isCropAdjustMode = false) }
            val workDir = File(appContext.filesDir, "pages").apply { mkdirs() }
            val newEnhFile = File(workDir, "${current.id}_${System.currentTimeMillis()}_enh.jpg")
            val newThumbFile = File(workDir, "${current.id}_${System.currentTimeMillis()}_thumb.jpg")

            DocumentProcessor.processDocumentFull(
                originalPath = current.originalPath,
                enhancedOutPath = newEnhFile.absolutePath,
                thumbOutPath = newThumbFile.absolutePath,
                autoCropStraighten = true,
                autoEnhanceClarity = true,
                autoSharpenText = current.autoSharpened,
                filter = current.filter,
                customQuad = ordered,
                rotationDegrees = current.rotationDegrees
            )

            val updatedPage = current.copy(
                enhancedPath = newEnhFile.absolutePath,
                previewThumbPath = newThumbFile.absolutePath,
                quad = ordered
            )
            _session.update { state ->
                val list = state.pages.toMutableList()
                if (idx in list.indices) list[idx] = updatedPage
                state.copy(pages = list, isProcessing = false)
            }
            refreshFilterThumbnailsForPage(updatedPage)
        }
    }

    fun toggleCurrentPageSharpen() {
        val current = _session.value.currentPage ?: return
        val idx = _session.value.currentPageIndex
        val nextSharpen = !current.autoSharpened
        viewModelScope.launch {
            _session.update { it.copy(isProcessing = true, isComparingOriginal = false) }
            val workDir = File(appContext.filesDir, "pages").apply { mkdirs() }
            val newEnhFile = File(workDir, "${current.id}_${System.currentTimeMillis()}_enh.jpg")
            val newThumbFile = File(workDir, "${current.id}_${System.currentTimeMillis()}_thumb.jpg")

            DocumentProcessor.processDocumentFull(
                originalPath = current.originalPath,
                enhancedOutPath = newEnhFile.absolutePath,
                thumbOutPath = newThumbFile.absolutePath,
                autoCropStraighten = true,
                autoEnhanceClarity = true,
                autoSharpenText = nextSharpen,
                filter = current.filter,
                customQuad = current.quad,
                rotationDegrees = current.rotationDegrees
            )

            val updatedPage = current.copy(
                enhancedPath = newEnhFile.absolutePath,
                previewThumbPath = newThumbFile.absolutePath,
                autoSharpened = nextSharpen
            )
            _session.update { state ->
                val list = state.pages.toMutableList()
                if (idx in list.indices) list[idx] = updatedPage
                state.copy(pages = list, isProcessing = false)
            }
            refreshFilterThumbnailsForPage(updatedPage)
        }
    }

    fun autoDetectCurrentQuad(): List<Point2D>? {
        val current = _session.value.currentPage ?: return null
        val bmp = DocumentProcessor.decodeSampledBitmapFromFile(current.originalPath, maxDim = 1200)
            ?: return null
        val detected = DocumentProcessor.detectDocumentQuadOpenCv(bmp)
        bmp.recycle()
        return detected
    }

    fun deleteCurrentPage() {
        val pages = _session.value.pages
        val idx = _session.value.currentPageIndex
        if (idx !in pages.indices) return
        val newList = pages.toMutableList().apply { removeAt(idx) }
        val newIdx = idx.coerceAtMost((newList.size - 1).coerceAtLeast(0))
        _session.update {
            it.copy(
                pages = newList,
                currentPageIndex = newIdx,
                isCropAdjustMode = false,
                isComparingOriginal = false
            )
        }
        newList.getOrNull(newIdx)?.let { refreshFilterThumbnailsForPage(it) }
    }

    fun saveSessionAsPdf(
        title: String,
        saveToDownloads: Boolean,
        onSaved: (DocumentEntity) -> Unit
    ) {
        val currentSession = _session.value
        if (currentSession.pages.isEmpty() || currentSession.isSavingPdf) return
        val finalTitle = title.trim().ifBlank { currentSession.documentTitle }

        viewModelScope.launch {
            _session.update { it.copy(isSavingPdf = true, errorMessage = null) }
            val result = PdfExportManager.exportPagesToPdf(
                context = appContext,
                pages = currentSession.pages,
                title = finalTitle,
                highQuality = settings.value.highQualityPdf
            )
            if (result == null) {
                _session.update { it.copy(isSavingPdf = false, errorMessage = "Could not create PDF.") }
                return@launch
            }

            if (saveToDownloads) {
                PdfExportManager.savePdfToDownloads(appContext, result.pdfFile, finalTitle)
            }

            val entity = DocumentEntity(
                title = finalTitle,
                pdfPath = result.pdfFile.absolutePath,
                thumbnailPath = result.thumbnailFile.absolutePath,
                pageCount = currentSession.pages.size,
                fileSizeBytes = result.fileSizeBytes,
                filterUsed = currentSession.pages.firstOrNull()?.filter?.label ?: EnhanceFilter.MAGIC_COLOR.label
            )
            val insertedId = repository.saveDocument(entity)
            val savedEntity = entity.copy(id = insertedId)
            _session.value = ScanSessionState(
                documentTitle = defaultScanTitle(),
                toastMessage = if (saveToDownloads) "Saved PDF to Recent & Downloads" else "PDF saved"
            )
            onSaved(savedEntity)
        }
    }

    private fun refreshFilterThumbnailsForPage(page: ScannedPage) {
        viewModelScope.launch {
            val sharpen = settings.value.autoSharpenText
            val map = mutableMapOf<EnhanceFilter, Bitmap>()
            for (filter in EnhanceFilter.entries) {
                val bmp = DocumentProcessor.generateFilterThumbnail(
                    originalPath = page.originalPath,
                    quad = page.quad,
                    rotationDegrees = page.rotationDegrees,
                    filter = filter,
                    autoSharpenText = sharpen
                )
                if (bmp != null) map[filter] = bmp
            }
            _session.update { it.copy(filterThumbnails = map) }
        }
    }

    fun renameDocument(document: DocumentEntity, newTitle: String) {
        viewModelScope.launch { repository.renameDocument(document, newTitle) }
    }

    fun deleteDocument(document: DocumentEntity) {
        viewModelScope.launch { repository.deleteDocument(document) }
    }

    fun shareDocument(document: DocumentEntity) {
        PdfExportManager.sharePdf(appContext, File(document.pdfPath), document.title)
    }

    fun saveDocumentToDownloads(document: DocumentEntity, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = PdfExportManager.savePdfToDownloads(appContext, File(document.pdfPath), document.title)
            onResult(ok)
        }
    }

    fun setAutoCropStraighten(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoCropStraighten(enabled) }
    }

    fun setAutoEnhanceClarity(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoEnhanceClarity(enabled) }
    }

    fun setAutoSharpenText(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoSharpenText(enabled) }
    }

    fun setDefaultFilter(filter: EnhanceFilter) {
        viewModelScope.launch { preferences.setDefaultFilter(filter) }
    }

    fun setHighQualityPdf(enabled: Boolean) {
        viewModelScope.launch { preferences.setHighQualityPdf(enabled) }
    }
}
