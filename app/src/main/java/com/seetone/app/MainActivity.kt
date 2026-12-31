package com.seetone.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seetone.app.model.FolderEntry
import com.seetone.app.model.FolderSourceType
import com.seetone.app.ui.AddSourcePickerDialog
import com.seetone.app.ui.FolderListScreen
import com.seetone.app.ui.HomeScreen
import com.seetone.app.ui.LocalAppStrings
import com.seetone.app.ui.MainViewModel
import com.seetone.app.ui.NowPlayingScreen
import com.seetone.app.ui.RadioSearchDialog
import com.seetone.app.ui.SleepTimerDialog
import com.seetone.app.ui.SmbBrowserDialog
import com.seetone.app.ui.stringsFor
import com.seetone.app.ui.theme.SeeToneTheme
import com.seetone.app.ui.theme.paletteFor

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val notificationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Optional: playback still works without notifications */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val darkBar = Color(0xFF0D1117).toArgb()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(darkBar),
            navigationBarStyle = SystemBarStyle.dark(darkBar)
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val strings = remember(state.language) { stringsFor(state.language) }
            val activePalette = remember(state.themeOption) { paletteFor(state.themeOption) }

            LaunchedEffect(state.themeOption) {
                val barColor = activePalette.background.toArgb()
                val style = if (state.themeOption.isDark) {
                    SystemBarStyle.dark(barColor)
                } else {
                    SystemBarStyle.light(barColor, barColor)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            var showSourcePicker by remember { mutableStateOf(false) }
            var showSmbDialog by remember { mutableStateOf(false) }
            var editingSmb by remember { mutableStateOf<FolderEntry?>(null) }
            var showRadioDialog by remember { mutableStateOf(false) }
            var showSleepDialog by remember { mutableStateOf(false) }

            val fileBrowserPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree()
            ) { uri ->
                if (uri != null) {
                    val added = viewModel.addLocalFolder(uri)
                    if (!added) {
                        Toast.makeText(this, strings.maxFoldersReached, Toast.LENGTH_SHORT).show()
                    }
                }
            }

            CompositionLocalProvider(LocalAppStrings provides strings) {
                SeeToneTheme(themeOption = state.themeOption) {
                    val selectedFolder = remember(state.folders, state.selectedFolderId) {
                        state.folders.firstOrNull { it.id == state.selectedFolderId }
                    }

                    if (selectedFolder != null) {
                        if (state.showNowPlayingScreen || selectedFolder.type == FolderSourceType.RADIO) {
                            BackHandler {
                                viewModel.closeNowPlayingScreen()
                            }
                            NowPlayingScreen(
                                folder = selectedFolder,
                                state = state,
                                onBack = { viewModel.closeNowPlayingScreen() },
                                onToggleTheme = { viewModel.toggleTheme() },
                                onToggleLanguage = { viewModel.toggleLanguage() },
                                onTogglePlayPause = { viewModel.togglePlayPause() },
                                onPrevious = { viewModel.skipPrevious() },
                                onNext = { viewModel.skipNext() },
                                onSeekTo = { viewModel.seekTo(it) },
                                onToggleShuffle = { viewModel.toggleShuffle() },
                                onToggleRepeat = { viewModel.toggleRepeatMode() },
                                onOpenSleepTimer = { showSleepDialog = true }
                            )
                        } else {
                            BackHandler {
                                viewModel.closeFolderScreen()
                            }
                            FolderListScreen(
                                folder = selectedFolder,
                                state = state,
                                onBack = { viewModel.closeFolderScreen() },
                                onRefresh = { viewModel.openFolder(selectedFolder.id, forceRefresh = true) },
                                onToggleTheme = { viewModel.toggleTheme() },
                                onToggleLanguage = { viewModel.toggleLanguage() },
                                onPlayTrack = { viewModel.playTrack(it) },
                                onTogglePlayPause = { viewModel.togglePlayPause() },
                                onOpenNowPlaying = { viewModel.openNowPlayingScreen() }
                            )
                        }
                    } else {
                        HomeScreen(
                            state = state,
                            onToggleLanguage = { viewModel.toggleLanguage() },
                            onToggleTheme = { viewModel.toggleTheme() },
                            onOpenAddSource = { showSourcePicker = true },
                            onOpenFolder = { viewModel.openFolder(it.id) },
                            onEditFolder = { folder ->
                                if (folder.type == FolderSourceType.SMB) {
                                    editingSmb = folder
                                    showSmbDialog = true
                                }
                            },
                            onClearMemory = { viewModel.clearFolderMemory(it.id) },
                            onRemoveFolder = { viewModel.removeFolder(it.id) },
                            onToggleFolderPlayPause = { viewModel.toggleFolderPlayPause(it.id) }
                        )
                    }

                    if (showSourcePicker) {
                        AddSourcePickerDialog(
                            onDismiss = { showSourcePicker = false },
                            onPickFileBrowser = { fileBrowserPicker.launch(null) },
                            onPickSmb = {
                                editingSmb = null
                                showSmbDialog = true
                            },
                            onPickRadio = {
                                showRadioDialog = true
                            }
                        )
                    }

                    if (showRadioDialog) {
                        RadioSearchDialog(
                            onSearch = { q -> viewModel.searchRadioStations(q) },
                            onDismiss = { showRadioDialog = false },
                            onAddStation = { name, cfg ->
                                val added = viewModel.addRadioStation(name, cfg)
                                if (!added) {
                                    Toast.makeText(this, strings.maxFoldersReached, Toast.LENGTH_SHORT).show()
                                }
                                showRadioDialog = false
                            }
                        )
                    }

                    if (showSmbDialog) {
                        val existingPw = editingSmb?.let { viewModel.getSmbPassword(it.id) }.orEmpty()
                        SmbBrowserDialog(
                            editing = editingSmb,
                            existingPassword = existingPw,
                            onGetSavedHost = { h -> viewModel.getSavedSmbHost(h) },
                            onGetSavedPassword = { h -> viewModel.getSavedSmbPassword(h) },
                            onDiscover = { viewModel.discoverSmbServers() },
                            onListShares = { host, port, guest, user, pw, domain, preferSmb1 ->
                                viewModel.listSmbShares(host, port, guest, user, pw, domain, preferSmb1)
                            },
                            onBrowse = { cfg, pw ->
                                viewModel.browseSmbDirectory(cfg, pw)
                            },
                            onDismiss = {
                                showSmbDialog = false
                                editingSmb = null
                            },
                            onSave = { name, cfg, pw, keepExisting ->
                                viewModel.saveSmbFolder(editingSmb?.id, name, cfg, pw, keepExisting)
                                showSmbDialog = false
                                editingSmb = null
                            }
                        )
                    }

                    if (showSleepDialog) {
                        SleepTimerDialog(
                            current = state.sleepTimer.option,
                            onDismiss = { showSleepDialog = false },
                            onSelect = { viewModel.setSleepTimer(it) }
                        )
                    }
                }
            }
        }
    }
}
