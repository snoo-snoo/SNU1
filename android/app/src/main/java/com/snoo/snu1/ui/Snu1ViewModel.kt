package com.snoo.snu1.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.snoo.snu1.data.ImportUrlResponse
import com.snoo.snu1.data.ImportedFile
import com.snoo.snu1.data.Prefs
import com.snoo.snu1.data.PrinterStatus
import com.snoo.snu1.data.SliceFromImportRequest
import com.snoo.snu1.data.SliceJobResponse
import com.snoo.snu1.data.Snu1Api
import com.snoo.snu1.data.ToolheadInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LocalModel(
    val uri: Uri,
    val filename: String,
    val sizeBytes: Long?,
)

data class Snu1UiState(
    val serverUrl: String = Prefs.DEFAULT_SERVER_URL,
    val serverReachable: Boolean = false,
    val printerStatus: PrinterStatus = PrinterStatus(
        online = false,
        toolheads = defaultToolheads(),
    ),
    val urlInput: String = "",
    val importedPackage: ImportUrlResponse? = null,
    val selectedImportedFile: ImportedFile? = null,
    val localModel: LocalModel? = null,
    val selectedToolhead: Int = 0,
    val quality: String = "standard", // fast, standard, fine
    val supports: Boolean = false,
    val infill: Int = 15,
    val copies: Int = 1,
    val autoOrient: Boolean = true,
    val isImporting: Boolean = false,
    val isSlicing: Boolean = false,
    val isSending: Boolean = false,
    val sliceJob: SliceJobResponse? = null,
    val errorMessage: String? = null,
    val successMessage: String? = null,
    val showSettingsDialog: Boolean = false,
    val showConfirmPrintDialog: Boolean = false,
) {
    val hasActiveModel: Boolean
        get() = localModel != null || selectedImportedFile != null

    val activeModelName: String?
        get() = localModel?.filename ?: selectedImportedFile?.filename
}

private fun defaultToolheads(): List<ToolheadInfo> = listOf(
    ToolheadInfo(0, "T1", loaded = true, material = "PLA", colorHex = "#222222"),
    ToolheadInfo(1, "T2", loaded = false, material = "PLA", colorHex = "#F5F5F5"),
    ToolheadInfo(2, "T3", loaded = false, material = "PLA", colorHex = "#E53935"),
    ToolheadInfo(3, "T4", loaded = false, material = "PLA", colorHex = "#1E88E5"),
)

class Snu1ViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = Prefs(application)
    val api = Snu1Api { prefs.serverUrl }

    private val _state = MutableStateFlow(Snu1UiState(serverUrl = prefs.serverUrl))
    val state: StateFlow<Snu1UiState> = _state.asStateFlow()

    init {
        refreshStatus()
        viewModelScope.launch {
            while (isActive) {
                delay(8000)
                refreshStatus(silent = true)
            }
        }
    }

    fun updateUrlInput(value: String) {
        _state.update { it.copy(urlInput = value) }
    }

    fun openSettings() {
        _state.update { it.copy(showSettingsDialog = true) }
    }

    fun closeSettings() {
        _state.update { it.copy(showSettingsDialog = false) }
    }

    fun saveServerUrl(raw: String) {
        val normalized = Prefs.normalizeUrl(raw)
        prefs.serverUrl = normalized
        _state.update { it.copy(serverUrl = normalized, showSettingsDialog = false, errorMessage = null) }
        refreshStatus()
    }

    fun clearMessages() {
        _state.update { it.copy(errorMessage = null, successMessage = null) }
    }

    fun selectToolhead(index: Int) {
        _state.update { it.copy(selectedToolhead = index, sliceJob = null) }
    }

    fun selectQuality(quality: String) {
        _state.update { it.copy(quality = quality, sliceJob = null) }
    }

    fun setSupports(enabled: Boolean) {
        _state.update { it.copy(supports = enabled, sliceJob = null) }
    }

    fun selectInfill(infill: Int) {
        _state.update { it.copy(infill = infill, sliceJob = null) }
    }

    fun adjustCopies(delta: Int) {
        _state.update {
            val next = (it.copies + delta).coerceIn(1, 20)
            it.copy(copies = next, sliceJob = null)
        }
    }

    fun selectImportedFile(file: ImportedFile) {
        _state.update {
            it.copy(
                selectedImportedFile = file,
                localModel = null,
                sliceJob = null,
                errorMessage = null,
            )
        }
    }

    fun clearModel() {
        _state.update {
            it.copy(
                localModel = null,
                importedPackage = null,
                selectedImportedFile = null,
                sliceJob = null,
                errorMessage = null,
                successMessage = null,
            )
        }
    }

    fun refreshStatus(silent: Boolean = false) {
        viewModelScope.launch {
            try {
                val status = api.getStatus()
                val toolheads = status.toolheads.ifEmpty { defaultToolheads() }
                _state.update { current ->
                    current.copy(
                        serverReachable = true,
                        printerStatus = status.copy(toolheads = toolheads),
                    )
                }
            } catch (e: Exception) {
                _state.update { current ->
                    current.copy(
                        serverReachable = false,
                        errorMessage = if (silent) current.errorMessage else "Server (${prefs.serverUrl}) nicht erreichbar: ${e.message}",
                    )
                }
            }
        }
    }

    fun importFromUrl(rawUrl: String? = null) {
        val url = (rawUrl ?: _state.value.urlInput).trim()
        if (url.isBlank()) {
            _state.update { it.copy(errorMessage = "Bitte einen Thingiverse- oder Modell-Link einfügen.") }
            return
        }
        viewModelScope.launch {
            _state.update {
                it.copy(
                    urlInput = url,
                    isImporting = true,
                    errorMessage = null,
                    successMessage = null,
                    sliceJob = null,
                )
            }
            try {
                val result = api.importUrl(url)
                _state.update {
                    it.copy(
                        isImporting = false,
                        importedPackage = result,
                        selectedImportedFile = result.files.firstOrNull(),
                        localModel = null,
                        serverReachable = true,
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isImporting = false,
                        errorMessage = e.message ?: "Link konnte nicht geladen werden.",
                    )
                }
            }
        }
    }

    fun handleLocalFileUri(uri: Uri) {
        viewModelScope.launch {
            val (filename, size) = queryFileMeta(uri)
            if (filename.lowercase().endsWith(".zip")) {
                _state.update {
                    it.copy(
                        isImporting = true,
                        errorMessage = null,
                        successMessage = null,
                        sliceJob = null,
                    )
                }
                try {
                    val bytes = readUriBytes(uri)
                    val pkg = api.uploadZip(filename, bytes)
                    _state.update {
                        it.copy(
                            isImporting = false,
                            importedPackage = pkg,
                            selectedImportedFile = pkg.files.firstOrNull(),
                            localModel = null,
                        )
                    }
                } catch (e: Exception) {
                    _state.update {
                        it.copy(
                            isImporting = false,
                            errorMessage = e.message ?: "ZIP konnte nicht entpackt werden.",
                        )
                    }
                }
            } else {
                _state.update {
                    it.copy(
                        localModel = LocalModel(uri, filename, size),
                        importedPackage = null,
                        selectedImportedFile = null,
                        sliceJob = null,
                        errorMessage = null,
                        successMessage = null,
                    )
                }
            }
        }
    }

    fun sliceCurrentModel() {
        val current = _state.value
        if (!current.hasActiveModel) return

        viewModelScope.launch {
            _state.update { it.copy(isSlicing = true, errorMessage = null, successMessage = null) }
            try {
                val supportsValue = if (current.supports) "auto" else "none"
                val job = when {
                    current.localModel != null -> {
                        val bytes = readUriBytes(current.localModel.uri)
                        api.sliceUploadedFile(
                            filename = current.localModel.filename,
                            bytes = bytes,
                            toolhead = current.selectedToolhead,
                            quality = current.quality,
                            supports = supportsValue,
                            infill = current.infill,
                            copies = current.copies,
                            autoOrient = current.autoOrient,
                        )
                    }
                    current.selectedImportedFile != null -> {
                        api.sliceImportedFile(
                            SliceFromImportRequest(
                                fileId = current.selectedImportedFile.fileId,
                                toolhead = current.selectedToolhead,
                                quality = current.quality,
                                supports = supportsValue,
                                infill = current.infill,
                                copies = current.copies,
                                autoOrient = current.autoOrient,
                            )
                        )
                    }
                    else -> error("Kein Modell ausgewählt.")
                }
                _state.update { it.copy(isSlicing = false, sliceJob = job, serverReachable = true) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isSlicing = false,
                        errorMessage = e.message ?: "Slicing fehlgeschlagen.",
                    )
                }
            }
        }
    }

    fun requestStartPrintConfirmation() {
        _state.update { it.copy(showConfirmPrintDialog = true) }
    }

    fun dismissStartPrintConfirmation() {
        _state.update { it.copy(showConfirmPrintDialog = false) }
    }

    fun sendCurrentJob(startPrint: Boolean) {
        val job = _state.value.sliceJob ?: return
        viewModelScope.launch {
            _state.update {
                it.copy(
                    showConfirmPrintDialog = false,
                    isSending = true,
                    errorMessage = null,
                    successMessage = null,
                )
            }
            try {
                val result = api.sendJob(job.jobId, start = startPrint)
                _state.update {
                    it.copy(
                        isSending = false,
                        successMessage = result.message,
                    )
                }
                refreshStatus(silent = true)
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isSending = false,
                        errorMessage = e.message ?: "Senden an Snapmaker U1 fehlgeschlagen.",
                    )
                }
            }
        }
    }

    fun controlPrinter(action: String) {
        viewModelScope.launch {
            try {
                val res = api.controlPrinter(action)
                _state.update { it.copy(successMessage = res.message, errorMessage = null) }
                refreshStatus(silent = true)
            } catch (e: Exception) {
                _state.update { it.copy(errorMessage = e.message ?: "Aktion fehlgeschlagen.") }
            }
        }
    }

    private suspend fun queryFileMeta(uri: Uri): Pair<String, Long?> = withContext(Dispatchers.IO) {
        val resolver = getApplication<Application>().contentResolver
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "model.stl"
        var size: Long? = null
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) cursor.getString(nameIdx)?.let { name = it }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        name to size
    }

    private suspend fun readUriBytes(uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        val resolver = getApplication<Application>().contentResolver
        resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Datei konnte nicht gelesen werden.")
    }
}
