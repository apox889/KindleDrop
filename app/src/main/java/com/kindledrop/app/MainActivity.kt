package com.kindledrop.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.kindledrop.app.ui.MainScreen
import com.kindledrop.app.ui.MainViewModel
import com.kindledrop.app.ui.SettingsBottomSheet
import com.kindledrop.app.ui.SetupHelpDialog
import com.kindledrop.app.ui.theme.KindleDropTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)

        setContent {
            KindleDropTheme {
                val state by viewModel.uiState.collectAsState()

                var draftKeyPath by remember(state.config.privateKeyPath) {
                    mutableStateOf(state.config.privateKeyPath)
                }
                var draftKeyName by remember(state.config.privateKeyName) {
                    mutableStateOf(state.config.privateKeyName)
                }

                val pickBooksLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenMultipleDocuments()
                ) { uris ->
                    if (uris.isNotEmpty()) {
                        uris.forEach { uri ->
                            runCatching {
                                contentResolver.takePersistableUriPermission(
                                    uri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                                )
                            }
                        }
                        viewModel.addFiles(uris, fromShareIntent = false)
                    }
                }

                val pickKeyLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        val imported = viewModel.importPrivateKey(uri)
                        if (imported != null) {
                            draftKeyPath = imported.first
                            draftKeyName = imported.second
                        }
                    }
                }

                MainScreen(
                    state = state,
                    onPickBooks = {
                        pickBooksLauncher.launch(arrayOf("*/*"))
                    },
                    onSendQueued = { viewModel.sendQueuedBooks() },
                    onScanKindle = { viewModel.startScan() },
                    onSelectDevice = { viewModel.selectDiscoveredDevice(it) },
                    onTestConnection = { viewModel.testConnection() },
                    onRemoveItem = { viewModel.removeFromQueue(it) },
                    onRetryItem = { viewModel.retryItem(it) },
                    onClearCompleted = { viewModel.clearCompleted() },
                    onClearHistory = { viewModel.clearHistory() },
                    onOpenSettings = {
                        draftKeyPath = state.config.privateKeyPath
                        draftKeyName = state.config.privateKeyName
                        viewModel.setShowSettings(true)
                    },
                    onOpenHelp = { viewModel.setShowHelp(true) },
                    onClearBanner = { viewModel.clearBanner() }
                )

                if (state.showSettings) {
                    SettingsBottomSheet(
                        config = state.config,
                        importedKeyPath = draftKeyPath,
                        importedKeyName = draftKeyName,
                        onPickKeyFile = { pickKeyLauncher.launch(arrayOf("*/*")) },
                        onSave = { updated -> viewModel.saveConfig(updated) },
                        onDismiss = { viewModel.setShowSettings(false) }
                    )
                }

                if (state.showHelp) {
                    SetupHelpDialog(onDismiss = { viewModel.setShowHelp(false) })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val uris = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(extractStreamUri(intent))
            Intent.ACTION_SEND_MULTIPLE -> extractStreamUriList(intent)
            else -> emptyList()
        }
        if (uris.isNotEmpty()) {
            viewModel.addFiles(uris, fromShareIntent = true)
            // Clear action so rotating screen doesn't re-add the same shared file
            intent.action = Intent.ACTION_MAIN
        }
    }

    private fun extractStreamUri(intent: Intent): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
    }

    private fun extractStreamUriList(intent: Intent): List<Uri> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
        }
    }
}
