package com.kindledrop.app.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kindledrop.app.data.ConfigStore
import com.kindledrop.app.data.ConnectionTestResult
import com.kindledrop.app.data.DiscoveredDevice
import com.kindledrop.app.data.KindleConfig
import com.kindledrop.app.data.QueuedBook
import com.kindledrop.app.data.TransferHistoryItem
import com.kindledrop.app.data.TransferStatus
import com.kindledrop.app.network.KindleScanner
import com.kindledrop.app.network.KindleUploader
import com.kindledrop.app.network.PathUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

data class KindleDropUiState(
    val config: KindleConfig = KindleConfig(),
    val queue: List<QueuedBook> = emptyList(),
    val history: List<TransferHistoryItem> = emptyList(),
    val isUploading: Boolean = false,
    val isScanning: Boolean = false,
    val scanScanned: Int = 0,
    val scanTotal: Int = 0,
    val discoveredDevices: List<DiscoveredDevice> = emptyList(),
    val scanMessage: String? = null,
    val isTestingConnection: Boolean = false,
    val testResult: ConnectionTestResult? = null,
    val statusBanner: String? = null,
    val showSettings: Boolean = false,
    val showHelp: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val store = ConfigStore(application)
    private val uploader = KindleUploader()

    private val _uiState = MutableStateFlow(
        KindleDropUiState(
            config = store.loadConfig(),
            history = store.loadHistory()
        )
    )
    val uiState: StateFlow<KindleDropUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null

    fun setShowSettings(show: Boolean) {
        _uiState.update { it.copy(showSettings = show) }
    }

    fun setShowHelp(show: Boolean) {
        _uiState.update { it.copy(showHelp = show) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    fun clearTestResult() {
        _uiState.update { it.copy(testResult = null) }
    }

    fun saveConfig(newConfig: KindleConfig) {
        val cleaned = newConfig.copy(
            host = newConfig.host.trim(),
            username = newConfig.username.trim().ifEmpty { KindleConfig.DEFAULT_USERNAME },
            remoteDir = PathUtils.normalizeRemoteDir(newConfig.remoteDir)
        )
        store.saveConfig(cleaned)
        _uiState.update {
            it.copy(
                config = cleaned,
                testResult = null,
                statusBanner = "Saved settings"
            )
        }
    }

    fun selectDiscoveredDevice(device: DiscoveredDevice) {
        val updated = _uiState.value.config.copy(host = device.ip, port = device.port)
        store.saveConfig(updated)
        _uiState.update {
            it.copy(
                config = updated,
                testResult = null,
                scanMessage = null,
                statusBanner = "Selected Kindle at ${device.ip}:${device.port}"
            )
        }
    }

    fun importPrivateKey(uri: Uri): Pair<String, String>? {
        return runCatching {
            val context = getApplication<Application>()
            val (name, _) = queryFileMetadata(uri)
            val keyFile = File(context.filesDir, "kindle_ssh_key")
            context.contentResolver.openInputStream(uri)?.use { input ->
                keyFile.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
            keyFile.absolutePath to name
        }.getOrNull()
    }

    fun startScan() {
        if (_uiState.value.isScanning) {
            scanJob?.cancel()
            _uiState.update { it.copy(isScanning = false, scanMessage = "Scan stopped.") }
            return
        }

        val port = _uiState.value.config.port
        _uiState.update {
            it.copy(
                isScanning = true,
                scanScanned = 0,
                scanTotal = 0,
                discoveredDevices = emptyList(),
                scanMessage = "Scanning your hotspot / Wi-Fi on port $port…"
            )
        }

        scanJob = viewModelScope.launch {
            val devices = KindleScanner.scanForKindle(
                port = port,
                onProgress = { scanned, total ->
                    _uiState.update {
                        it.copy(scanScanned = scanned, scanTotal = total)
                    }
                },
                onFound = { device ->
                    _uiState.update { state ->
                        if (state.discoveredDevices.any { it.ip == device.ip }) state
                        else state.copy(discoveredDevices = state.discoveredDevices + device)
                    }
                }
            )

            _uiState.update { state ->
                val message = when {
                    devices.isEmpty() ->
                        "No SSH server found on port $port. Wake your Kindle, connect it to your hotspot, and enable SSH server in KOReader."
                    devices.size == 1 ->
                        "Found ${devices.first().ip} — selected automatically!"
                    else ->
                        "Found ${devices.size} devices. Tap your Kindle below."
                }

                val updatedConfig = if (devices.size == 1) {
                    state.config.copy(host = devices.first().ip, port = devices.first().port)
                        .also { store.saveConfig(it) }
                } else {
                    state.config
                }

                state.copy(
                    config = updatedConfig,
                    isScanning = false,
                    discoveredDevices = devices,
                    scanMessage = message
                )
            }
        }
    }

    fun testConnection(configOverride: KindleConfig? = null) {
        val target = configOverride ?: _uiState.value.config
        if (_uiState.value.isTestingConnection) return

        _uiState.update { it.copy(isTestingConnection = true, testResult = null) }
        viewModelScope.launch {
            val result = uploader.testConnection(target)
            _uiState.update { state ->
                val updatedConfig = if (result.success) {
                    target.copy(
                        lastHostFingerprint = result.fingerprint.ifEmpty { target.lastHostFingerprint },
                        lastConnectedAt = System.currentTimeMillis()
                    ).also {
                        if (configOverride == null) store.saveConfig(it)
                    }
                } else {
                    state.config
                }
                state.copy(
                    config = if (configOverride == null) updatedConfig else state.config,
                    isTestingConnection = false,
                    testResult = result
                )
            }
        }
    }

    fun addFiles(uris: List<Uri>, fromShareIntent: Boolean = false) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val newBooks = uris.mapNotNull { uri ->
                val (name, size) = queryFileMetadata(uri)
                val mime = getApplication<Application>().contentResolver.getType(uri)
                QueuedBook(
                    id = UUID.randomUUID().toString(),
                    uriString = uri.toString(),
                    displayName = name,
                    sizeBytes = size,
                    mimeType = mime
                )
            }

            _uiState.update { state ->
                val existingUris = state.queue
                    .filter { it.status == TransferStatus.PENDING || it.status == TransferStatus.UPLOADING }
                    .map { it.uriString }
                    .toSet()
                val deduped = newBooks.filter { it.uriString !in existingUris }
                state.copy(
                    queue = state.queue + deduped,
                    statusBanner = if (deduped.isNotEmpty()) {
                        "Added ${deduped.size} ${if (deduped.size == 1) "file" else "files"} to queue"
                    } else null
                )
            }

            if (fromShareIntent && _uiState.value.config.autoSendShared && _uiState.value.config.isConfigured) {
                sendQueuedBooks()
            }
        }
    }

    fun removeFromQueue(id: String) {
        _uiState.update { state ->
            state.copy(queue = state.queue.filterNot { it.id == id && it.status != TransferStatus.UPLOADING })
        }
    }

    fun retryItem(id: String) {
        _uiState.update { state ->
            state.copy(
                queue = state.queue.map {
                    if (it.id == id) it.copy(status = TransferStatus.PENDING, progress = 0f, errorMessage = null)
                    else it
                }
            )
        }
        sendQueuedBooks()
    }

    fun clearCompleted() {
        _uiState.update { state ->
            state.copy(queue = state.queue.filter { it.status != TransferStatus.SENT })
        }
    }

    fun clearAllQueue() {
        _uiState.update { state ->
            if (state.isUploading) state else state.copy(queue = emptyList())
        }
    }

    fun clearHistory() {
        store.clearHistory()
        _uiState.update { it.copy(history = emptyList()) }
    }

    fun sendQueuedBooks() {
        val state = _uiState.value
        if (state.isUploading) return

        val pending = state.queue.filter {
            it.status == TransferStatus.PENDING || it.status == TransferStatus.FAILED
        }
        if (pending.isEmpty()) return

        if (!state.config.isConfigured) {
            _uiState.update {
                it.copy(
                    statusBanner = "Tap \"Find Kindle\" or enter your Kindle IP in Settings first."
                )
            }
            return
        }

        _uiState.update { s ->
            s.copy(
                isUploading = true,
                queue = s.queue.map { item ->
                    if (pending.any { p -> p.id == item.id }) {
                        item.copy(status = TransferStatus.PENDING, progress = 0f, errorMessage = null)
                    } else item
                }
            )
        }

        val batch = pending.map { book ->
            Triple(book.id, Uri.parse(book.uriString), book.displayName to book.sizeBytes)
        }
        val config = state.config
        val contentResolver = getApplication<Application>().contentResolver

        viewModelScope.launch {
            var sentCount = 0
            var failCount = 0

            uploader.uploadBatch(
                config = config,
                contentResolver = contentResolver,
                items = batch,
                onItemStart = { id ->
                    _uiState.update { s ->
                        s.copy(
                            queue = s.queue.map {
                                if (it.id == id) it.copy(status = TransferStatus.UPLOADING, progress = 0f)
                                else it
                            }
                        )
                    }
                },
                onItemProgress = { id, progress ->
                    _uiState.update { s ->
                        s.copy(
                            queue = s.queue.map {
                                if (it.id == id) it.copy(progress = progress) else it
                            }
                        )
                    }
                },
                onItemSuccess = { id, result ->
                    sentCount++
                    val book = _uiState.value.queue.find { it.id == id }
                    if (book != null) {
                        store.addHistory(
                            TransferHistoryItem(
                                displayName = book.displayName,
                                sizeBytes = book.sizeBytes,
                                remotePath = result.remotePath,
                                method = result.methodUsed,
                                timestamp = System.currentTimeMillis(),
                                success = true
                            )
                        )
                    }
                    val updatedConfig = config.copy(lastConnectedAt = System.currentTimeMillis())
                    store.saveConfig(updatedConfig)

                    _uiState.update { s ->
                        s.copy(
                            config = updatedConfig,
                            history = store.loadHistory(),
                            queue = s.queue.map {
                                if (it.id == id) it.copy(
                                    status = TransferStatus.SENT,
                                    progress = 1f,
                                    methodUsed = result.methodUsed,
                                    errorMessage = null
                                ) else it
                            }
                        )
                    }
                },
                onItemError = { id, error ->
                    failCount++
                    val book = _uiState.value.queue.find { it.id == id }
                    if (book != null) {
                        store.addHistory(
                            TransferHistoryItem(
                                displayName = book.displayName,
                                sizeBytes = book.sizeBytes,
                                remotePath = PathUtils.normalizeRemoteDir(config.remoteDir),
                                method = "-",
                                timestamp = System.currentTimeMillis(),
                                success = false,
                                errorMessage = error
                            )
                        )
                    }
                    _uiState.update { s ->
                        s.copy(
                            history = store.loadHistory(),
                            queue = s.queue.map {
                                if (it.id == id) it.copy(
                                    status = TransferStatus.FAILED,
                                    errorMessage = error
                                ) else it
                            }
                        )
                    }
                }
            )

            _uiState.update { s ->
                val banner = when {
                    failCount == 0 -> "Sent $sentCount ${if (sentCount == 1) "book" else "books"} to ${config.remoteDir}"
                    sentCount == 0 -> "Transfer failed — check your Kindle connection."
                    else -> "Sent $sentCount, failed $failCount."
                }
                s.copy(isUploading = false, statusBanner = banner)
            }
        }
    }

    private fun queryFileMetadata(uri: Uri): Pair<String, Long> {
        var name: String? = null
        var size = -1L

        runCatching {
            getApplication<Application>().contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        name = cursor.getString(nameIdx)
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx)
                    }
                }
            }
        }

        val fallbackName = uri.lastPathSegment?.substringAfterLast('/') ?: "ebook"
        return PathUtils.sanitizeFileName(name ?: fallbackName) to size.coerceAtLeast(0L)
    }
}
