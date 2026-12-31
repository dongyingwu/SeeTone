package com.seetone.app.ui

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.seetone.app.data.FolderScanner
import com.seetone.app.data.FolderStore
import com.seetone.app.data.RadioBrowserClient
import com.seetone.app.data.RadioStationResult
import com.seetone.app.data.SecretStore
import com.seetone.app.data.SmbBrowseResult
import com.seetone.app.data.SmbClientManager
import com.seetone.app.data.SmbDiscoveredServer
import com.seetone.app.data.SmbDiscovery
import com.seetone.app.data.SmbShareListResult
import com.seetone.app.model.AppConstants
import com.seetone.app.model.FolderEntry
import com.seetone.app.model.FolderSourceType
import com.seetone.app.model.RadioStationConfig
import com.seetone.app.model.RepeatModeOption
import com.seetone.app.model.SleepTimerOption
import com.seetone.app.model.SmbConfig
import com.seetone.app.model.TrackItem
import com.seetone.app.playback.PlaybackCoordinator
import com.seetone.app.playback.PlaybackService
import com.seetone.app.playback.SleepTimerState
import com.seetone.app.ui.theme.AppThemeOption
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.random.Random

data class MainUiState(
    val language: AppLanguage = AppLanguage.EN,
    val themeOption: AppThemeOption = AppThemeOption.DARK,
    val folders: List<FolderEntry> = emptyList(),
    val selectedFolderId: String? = null,
    val showNowPlayingScreen: Boolean = false,
    val isLoadingFolder: Boolean = false,
    val folderError: String? = null,
    val memoryClearedNotice: Boolean = false,
    val tracks: List<TrackItem> = emptyList(),
    val queueOrderKeys: List<String> = emptyList(),
    val currentTrackKey: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatModeOption = RepeatModeOption.ALL,
    val playbackError: String? = null,
    val liveNowPlaying: String? = null,
    val trackMetadataTitle: String? = null,
    val sleepTimer: SleepTimerState = SleepTimerState(),
    val ffmpegAvailable: Boolean? = null,
    val noticeMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val _uiState = MutableStateFlow(
        MainUiState(
            language = AppLanguage.fromCode(FolderStore.loadLanguage(appContext)),
            themeOption = AppThemeOption.fromId(FolderStore.loadTheme(appContext)),
            folders = FolderStore.loadFolders(appContext)
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var mediaController: MediaController? = null
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null

    private var currentTracksByKey: Map<String, TrackItem> = emptyMap()
    private var lastHandledSleepFiredId: Long = 0L

    private val controllerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val ctrl = mediaController
            _uiState.update {
                it.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    durationMs = ctrl?.duration?.takeIf { d -> d > 0L } ?: it.durationMs,
                    positionMs = ctrl?.currentPosition?.coerceAtLeast(0L) ?: it.positionMs
                )
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val ctrl = mediaController ?: return
            _uiState.update {
                it.copy(
                    currentTrackKey = mediaItem?.mediaId?.takeIf { id -> id.isNotBlank() },
                    positionMs = ctrl.currentPosition.coerceAtLeast(0L),
                    durationMs = ctrl.duration.takeIf { d -> d > 0L } ?: 0L,
                    liveNowPlaying = null,
                    trackMetadataTitle = null,
                    playbackError = null
                )
            }
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            val title = mediaMetadata.title?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: return
            val activeFolder = PlaybackCoordinator.activeFolderId.value?.let { id ->
                _uiState.value.folders.firstOrNull { it.id == id }
            }
            if (activeFolder?.type == FolderSourceType.RADIO) {
                _uiState.update { it.copy(liveNowPlaying = title) }
            } else {
                val track = _uiState.value.tracks.firstOrNull { it.key == _uiState.value.currentTrackKey }
                val matchesFilename = track != null && (
                    title.equals(track.titleWithoutExt, ignoreCase = true) ||
                        title.equals(track.displayName, ignoreCase = true)
                    )
                _uiState.update {
                    it.copy(trackMetadataTitle = if (matchesFilename) null else title)
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _uiState.update {
                it.copy(
                    playbackError = error.localizedMessage ?: error.errorCodeName,
                    isPlaying = false,
                    isBuffering = false
                )
            }
        }
    }

    init {
        PlaybackCoordinator.setMemoryChangedListener { folderId, memory ->
            _uiState.update { state ->
                val updated = state.folders.map { f ->
                    if (f.id == folderId) f.copy(memory = memory) else f
                }
                state.copy(folders = updated)
            }
        }

        connectController()

        viewModelScope.launch {
            PlaybackCoordinator.sleepTimer.collect { timer ->
                val strings = stringsFor(_uiState.value.language)
                val fired = timer.firedEventId > lastHandledSleepFiredId
                if (fired) {
                    lastHandledSleepFiredId = timer.firedEventId
                }
                _uiState.update {
                    it.copy(
                        sleepTimer = timer,
                        noticeMessage = if (fired) strings.sleepTimerStoppedNotice else it.noticeMessage
                    )
                }
            }
        }

        viewModelScope.launch {
            PlaybackCoordinator.ffmpegAvailable.collect { avail ->
                _uiState.update { it.copy(ffmpegAvailable = avail) }
            }
        }

        viewModelScope.launch {
            PlaybackCoordinator.embeddedTitle.collect { rawTitle ->
                val activeFolder = PlaybackCoordinator.activeFolderId.value?.let { id ->
                    _uiState.value.folders.firstOrNull { it.id == id }
                }
                if (activeFolder?.type == FolderSourceType.RADIO) {
                    if (!rawTitle.isNullOrBlank()) {
                        _uiState.update { it.copy(liveNowPlaying = rawTitle) }
                    }
                } else {
                    val track = _uiState.value.tracks.firstOrNull { it.key == _uiState.value.currentTrackKey }
                    val clean = rawTitle?.trim()?.takeIf { it.isNotEmpty() }
                    val matchesFilename = clean != null && track != null && (
                        clean.equals(track.displayName, ignoreCase = true) ||
                            clean.equals(track.titleWithoutExt, ignoreCase = true)
                        )
                    _uiState.update {
                        it.copy(trackMetadataTitle = if (clean == null || matchesFilename) null else clean)
                    }
                }
            }
        }

        // Poll playback position smoothly while playing
        viewModelScope.launch {
            while (true) {
                delay(250L)
                val ctrl = mediaController ?: continue
                if (ctrl.isPlaying || _uiState.value.selectedFolderId != null) {
                    val dur = ctrl.duration
                    val pos = ctrl.currentPosition.coerceAtLeast(0L)
                    val key = ctrl.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }
                    _uiState.update { state ->
                        if (state.positionMs == pos &&
                            (dur <= 0L || state.durationMs == dur) &&
                            state.currentTrackKey == key &&
                            state.isPlaying == ctrl.isPlaying
                        ) {
                            state
                        } else {
                            state.copy(
                                positionMs = pos,
                                durationMs = if (dur > 0L) dur else state.durationMs,
                                currentTrackKey = key,
                                isPlaying = ctrl.isPlaying
                            )
                        }
                    }
                }
            }
        }
    }

    private fun connectController() {
        val token = SessionToken(
            appContext,
            ComponentName(appContext, PlaybackService::class.java)
        )
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                val controller = runCatching { future.get() }.getOrNull() ?: return@addListener
                mediaController = controller
                controller.addListener(controllerListener)
                val activeRepeat = when (controller.repeatMode) {
                    Player.REPEAT_MODE_ONE -> RepeatModeOption.ONE
                    Player.REPEAT_MODE_ALL -> RepeatModeOption.ALL
                    else -> RepeatModeOption.OFF
                }
                _uiState.update {
                    it.copy(
                        isPlaying = controller.isPlaying,
                        currentTrackKey = controller.currentMediaItem?.mediaId?.takeIf { id -> id.isNotBlank() },
                        positionMs = controller.currentPosition.coerceAtLeast(0L),
                        durationMs = controller.duration.takeIf { d -> d > 0L } ?: 0L,
                        repeatMode = activeRepeat
                    )
                }
            },
            MoreExecutors.directExecutor()
        )
    }

    fun toggleLanguage() {
        val next = _uiState.value.language.toggled()
        FolderStore.saveLanguage(appContext, next.code)
        _uiState.update { it.copy(language = next) }
    }

    fun toggleTheme() {
        val next = _uiState.value.themeOption.toggled()
        FolderStore.saveTheme(appContext, next.id)
        _uiState.update { it.copy(themeOption = next) }
    }

    fun clearNotice() {
        _uiState.update { it.copy(noticeMessage = null, memoryClearedNotice = false) }
    }

    fun getSmbPassword(folderId: String): String {
        val byFolder = SecretStore.getSmbPassword(appContext, folderId)
        if (byFolder.isNotEmpty()) return byFolder
        val host = _uiState.value.folders.firstOrNull { it.id == folderId }?.smbConfig?.host.orEmpty()
        return if (host.isNotBlank()) SecretStore.getSmbHostPassword(appContext, host) else ""
    }

    fun getSavedSmbHost(host: String): FolderStore.SavedSmbHost? =
        FolderStore.getSavedSmbHost(appContext, host)

    fun getSavedSmbPassword(host: String): String =
        SecretStore.getSmbHostPassword(appContext, host)

    fun discoverSmbServers(): Flow<List<SmbDiscoveredServer>> =
        SmbDiscovery.discoverServers(appContext)

    suspend fun listSmbShares(
        host: String,
        port: Int,
        guest: Boolean,
        username: String,
        password: String,
        domain: String,
        preferSmb1: Boolean
    ): Result<SmbShareListResult> = withContext(Dispatchers.IO) {
        val effectivePw = if (guest) "" else password
        val result = runCatching {
            SmbClientManager.listShares(
                host = host,
                port = port,
                guest = guest,
                username = username,
                password = effectivePw,
                domain = domain,
                preferSmb1 = preferSmb1
            )
        }
        result.onSuccess { res ->
            val existing = FolderStore.getSavedSmbHost(appContext, host)
            FolderStore.saveSmbHost(
                appContext,
                FolderStore.SavedSmbHost(
                    host = host.trim(),
                    port = port,
                    username = username.trim(),
                    domain = domain.trim(),
                    guest = guest,
                    preferSmb1 = preferSmb1 || res.usedSmb1,
                    lastShare = existing?.lastShare.orEmpty(),
                    lastPath = existing?.lastPath.orEmpty()
                )
            )
            if (!guest && effectivePw.isNotEmpty()) {
                SecretStore.saveSmbHostPassword(appContext, host, effectivePw)
            } else if (guest) {
                SecretStore.saveSmbHostPassword(appContext, host, "")
            }
        }
        result
    }

    suspend fun browseSmbDirectory(config: SmbConfig, password: String): Result<SmbBrowseResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                SmbClientManager.browseDirectory(config, if (config.guest) "" else password)
            }
        }

    suspend fun searchRadioStations(query: String): Result<List<RadioStationResult>> =
        RadioBrowserClient.searchStations(query)

    fun addRadioStation(name: String, config: RadioStationConfig): Boolean {
        val current = _uiState.value.folders
        if (current.size >= AppConstants.MAX_FOLDERS) return false

        val cleanName = name.trim().ifEmpty { "Radio" }
        val existingIdx = current.indexOfFirst {
            it.type == FolderSourceType.RADIO && it.radioConfig?.streamUrl == config.streamUrl
        }
        if (existingIdx >= 0) return true

        val entry = FolderEntry(
            id = UUID.randomUUID().toString(),
            displayName = cleanName,
            type = FolderSourceType.RADIO,
            radioConfig = config
        )
        val updated = current + entry
        FolderStore.saveFolders(appContext, updated)
        _uiState.update { it.copy(folders = updated) }
        return true
    }

    fun addLocalFolder(treeUri: Uri): Boolean {
        val current = _uiState.value.folders
        if (current.size >= AppConstants.MAX_FOLDERS) return false

        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
        runCatching {
            appContext.contentResolver.takePersistableUriPermission(treeUri, flags)
        }

        val doc = DocumentFile.fromTreeUri(appContext, treeUri)
        val displayName = doc?.name?.takeIf { it.isNotBlank() }
            ?: treeUri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')
            ?: "Folder"

        // Avoid adding exact duplicate tree URI
        val existingIdx = current.indexOfFirst { it.localTreeUri == treeUri.toString() }
        if (existingIdx >= 0) {
            openFolder(current[existingIdx].id)
            return true
        }

        val entry = FolderEntry(
            id = UUID.randomUUID().toString(),
            displayName = displayName,
            type = FolderSourceType.LOCAL,
            localTreeUri = treeUri.toString()
        )
        val updated = current + entry
        FolderStore.saveFolders(appContext, updated)
        _uiState.update { it.copy(folders = updated) }
        return true
    }

    fun saveSmbFolder(
        existingId: String?,
        displayName: String,
        config: SmbConfig,
        password: String,
        keepExistingPassword: Boolean
    ): Boolean {
        val current = _uiState.value.folders
        if (existingId == null && current.size >= AppConstants.MAX_FOLDERS) return false

        val id = existingId ?: UUID.randomUUID().toString()
        val finalName = displayName.trim().ifEmpty {
            val cleanPath = config.path.trim('/', '\\')
            if (cleanPath.isEmpty()) config.share else cleanPath.substringAfterLast('/').substringAfterLast('\\')
        }

        val finalPw = when {
            config.guest -> ""
            password.isNotEmpty() -> password
            existingId != null && keepExistingPassword -> getSmbPassword(existingId)
            else -> SecretStore.getSmbHostPassword(appContext, config.host)
        }
        SecretStore.saveSmbPassword(appContext, id, finalPw)
        if (!config.guest && finalPw.isNotEmpty()) {
            SecretStore.saveSmbHostPassword(appContext, config.host, finalPw)
        }
        FolderStore.saveSmbHost(
            appContext,
            FolderStore.SavedSmbHost(
                host = config.host.trim(),
                port = config.port,
                username = config.username.trim(),
                domain = config.domain.trim(),
                guest = config.guest,
                preferSmb1 = config.preferSmb1,
                lastShare = config.share.trim(),
                lastPath = config.path.trim()
            )
        )
        SmbClientManager.invalidate(id)

        val updated = if (existingId == null) {
            current + FolderEntry(
                id = id,
                displayName = finalName,
                type = FolderSourceType.SMB,
                smbConfig = config
            )
        } else {
            current.map { f ->
                if (f.id == existingId) {
                    f.copy(displayName = finalName, smbConfig = config)
                } else f
            }
        }
        FolderStore.saveFolders(appContext, updated)
        _uiState.update { it.copy(folders = updated) }
        return true
    }

    fun removeFolder(folderId: String) {
        val current = _uiState.value.folders
        val target = current.firstOrNull { it.id == folderId } ?: return

        if (target.type == FolderSourceType.SMB) {
            SecretStore.deleteSmbPassword(appContext, folderId)
            SmbClientManager.invalidate(folderId)
        }

        if (PlaybackCoordinator.activeFolderId.value == folderId) {
            mediaController?.stop()
            mediaController?.clearMediaItems()
            PlaybackCoordinator.setSessionContext(null, false, RepeatModeOption.ALL, emptyList())
        }

        val updated = current.filterNot { it.id == folderId }
        FolderStore.saveFolders(appContext, updated)
        _uiState.update { state ->
            state.copy(
                folders = updated,
                selectedFolderId = if (state.selectedFolderId == folderId) null else state.selectedFolderId
            )
        }
    }

    fun clearFolderMemory(folderId: String) {
        PlaybackCoordinator.clearMemory(appContext, folderId)
    }

    fun toggleFolderPlayPause(folderId: String) {
        val activeId = PlaybackCoordinator.activeFolderId.value
        val ctrl = mediaController
        if (activeId == folderId && ctrl != null && ctrl.mediaItemCount > 0) {
            togglePlayPause()
            return
        }
        val candidate = _uiState.value.folders.firstOrNull { it.id == folderId } ?: return
        viewModelScope.launch {
            val result = FolderScanner.scanDirectFiles(appContext, candidate)
            result.onSuccess { tracks ->
                if (candidate.type != FolderSourceType.RADIO) {
                    FolderStore.updateFolderTrackCount(appContext, candidate.id, tracks.size)
                }
                currentTracksByKey = tracks.associateBy { it.key }
                applyScannedFolder(candidate, tracks, autoPlay = true)
            }.onFailure { err ->
                _uiState.update { it.copy(noticeMessage = err.message) }
            }
        }
    }

    fun toggleHomePlayPause() {
        val activeId = PlaybackCoordinator.activeFolderId.value
        if (activeId != null) {
            toggleFolderPlayPause(activeId)
            return
        }
        val candidate = _uiState.value.folders
            .filter { it.memory != null || it.type == FolderSourceType.RADIO }
            .maxByOrNull { it.memory?.updatedAtMs ?: 0L }
            ?: return
        toggleFolderPlayPause(candidate.id)
    }

    fun openFolder(folderId: String, forceRefresh: Boolean = false) {
        val folder = _uiState.value.folders.firstOrNull { it.id == folderId } ?: return
        val activeId = PlaybackCoordinator.activeFolderId.value

        // If returning to the already-active playing folder without requesting refresh, keep playback uninterrupted!
        if (!forceRefresh && activeId == folderId && _uiState.value.tracks.isNotEmpty() && _uiState.value.folderError == null) {
            _uiState.update {
                it.copy(
                    selectedFolderId = folderId,
                    showNowPlayingScreen = folder.type == FolderSourceType.RADIO,
                    folderError = null
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                selectedFolderId = folderId,
                showNowPlayingScreen = folder.type == FolderSourceType.RADIO,
                isLoadingFolder = true,
                folderError = null,
                playbackError = null,
                memoryClearedNotice = false
            )
        }

        viewModelScope.launch {
            val result = FolderScanner.scanDirectFiles(appContext, folder)
            result.fold(
                onSuccess = { tracks ->
                    if (folder.type != FolderSourceType.RADIO) {
                        FolderStore.updateFolderTrackCount(appContext, folder.id, tracks.size)
                    }
                    currentTracksByKey = tracks.associateBy { it.key }
                    applyScannedFolder(folder, tracks, autoPlay = folder.type == FolderSourceType.RADIO)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isLoadingFolder = false,
                            folderError = error.message ?: stringsFor(it.language).errorUnknown
                        )
                    }
                }
            )
        }
    }

    fun closeFolderScreen() {
        _uiState.update {
            it.copy(
                selectedFolderId = null,
                showNowPlayingScreen = false,
                folderError = null,
                memoryClearedNotice = false
            )
        }
    }

    fun openNowPlayingScreen() {
        _uiState.update { it.copy(showNowPlayingScreen = true) }
    }

    fun closeNowPlayingScreen() {
        val currentFolder = _uiState.value.folders.firstOrNull { it.id == _uiState.value.selectedFolderId }
        if (currentFolder?.type == FolderSourceType.RADIO) {
            closeFolderScreen()
        } else {
            _uiState.update { it.copy(showNowPlayingScreen = false) }
        }
    }

    private fun applyScannedFolder(folder: FolderEntry, tracks: List<TrackItem>, autoPlay: Boolean = false) {
        // Reload latest persisted memory from disk in case PlaybackService just updated it
        val latestFolder = FolderStore.loadFolders(appContext).firstOrNull { it.id == folder.id } ?: folder
        var memory = latestFolder.memory
        var memoryCleared = false

        val trackKeysSet = tracks.map { it.key }.toSet()

        // Core requirement: if the remembered file no longer exists, memory disappears automatically!
        if (memory != null && memory.lastTrackKey !in trackKeysSet) {
            PlaybackCoordinator.clearMemory(appContext, folder.id)
            memory = null
            memoryCleared = true
        }

        val shuffleEnabled = memory?.shuffleEnabled ?: false
        val repeatMode = memory?.repeatMode ?: RepeatModeOption.ALL

        val orderedKeys = if (tracks.isEmpty()) {
            emptyList()
        } else if (shuffleEnabled) {
            reconcileShuffleOrder(
                allKeys = tracks.map { it.key },
                savedOrder = memory?.shuffleOrderKeys.orEmpty(),
                anchorKey = memory?.lastTrackKey
            )
        } else {
            tracks.map { it.key }
        }

        val currentMem = memory
        val startKey = currentMem?.lastTrackKey ?: orderedKeys.firstOrNull()
        val startIndex = if (startKey != null) orderedKeys.indexOf(startKey).coerceAtLeast(0) else 0
        val startPosMs = currentMem?.positionMs ?: 0L

        val updatedFolders = _uiState.value.folders.map { f ->
            if (f.id == folder.id) {
                f.copy(cachedTrackCount = tracks.size, memory = memory)
            } else f
        }

        PlaybackCoordinator.setSessionContext(
            folderId = folder.id,
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode,
            shuffleOrderKeys = if (shuffleEnabled) orderedKeys else emptyList()
        )

        _uiState.update {
            it.copy(
                folders = updatedFolders,
                tracks = tracks,
                queueOrderKeys = orderedKeys,
                isLoadingFolder = false,
                folderError = null,
                memoryClearedNotice = memoryCleared,
                shuffleEnabled = shuffleEnabled,
                repeatMode = repeatMode,
                currentTrackKey = startKey,
                positionMs = startPosMs,
                durationMs = 0L,
                playbackError = null
            )
        }

        // Load queue into MediaController without auto-playing (user sees exact saved position ready to resume!)
        val orderedTracks = orderedKeys.mapNotNull { currentTracksByKey[it] }
        loadQueueIntoController(
            orderedTracks = orderedTracks,
            startIndex = startIndex,
            startPositionMs = startPosMs,
            repeatMode = repeatMode,
            autoPlay = autoPlay
        )
    }

    private fun loadQueueIntoController(
        orderedTracks: List<TrackItem>,
        startIndex: Int,
        startPositionMs: Long,
        repeatMode: RepeatModeOption,
        autoPlay: Boolean
    ) {
        val ctrl = mediaController
        if (ctrl == null) {
            // Controller may still be connecting; retry briefly once connected.
            viewModelScope.launch {
                repeat(20) {
                    delay(100L)
                    val ready = mediaController
                    if (ready != null) {
                        applyQueue(ready, orderedTracks, startIndex, startPositionMs, repeatMode, autoPlay)
                        return@launch
                    }
                }
            }
            return
        }
        applyQueue(ctrl, orderedTracks, startIndex, startPositionMs, repeatMode, autoPlay)
    }

    private fun applyQueue(
        ctrl: MediaController,
        orderedTracks: List<TrackItem>,
        startIndex: Int,
        startPositionMs: Long,
        repeatMode: RepeatModeOption,
        autoPlay: Boolean
    ) {
        if (orderedTracks.isEmpty()) {
            ctrl.stop()
            ctrl.clearMediaItems()
            return
        }
        val mediaItems = orderedTracks.map(::toMediaItem)
        val safeIdx = startIndex.coerceIn(0, mediaItems.lastIndex)
        ctrl.shuffleModeEnabled = false // We manage true Fisher-Yates order directly for gapless continuity
        ctrl.repeatMode = toPlayerRepeatMode(repeatMode)
        ctrl.setMediaItems(mediaItems, safeIdx, startPositionMs.coerceAtLeast(0L))
        ctrl.prepare()
        ctrl.playWhenReady = autoPlay
    }

    private fun toMediaItem(track: TrackItem): MediaItem {
        val folderName = _uiState.value.folders.firstOrNull { it.id == track.folderId }?.displayName ?: "SeeTone"
        val isLive = track.sourceType == FolderSourceType.RADIO
        val extras = Bundle().apply {
            putBoolean("is_live", isLive)
        }
        val metadataBuilder = MediaMetadata.Builder()
            .setDisplayTitle(track.displayName)
            .setArtist(if (isLive) "Live Radio" else folderName)
            .setAlbumTitle(if (isLive) "SeeTone · LIVE" else "SeeTone · ${track.formatBadge}")
            .setExtras(extras)
        // Leave `title` unset for local/SMB files so Media3 populates it from embedded tags
        // (ID3v2, FLAC/OGG Vorbis comments, MP4/M4A/ALAC atoms) instead of overriding them.
        if (isLive) {
            metadataBuilder.setTitle(track.displayName)
        }
        val metadata = metadataBuilder.build()
        return MediaItem.Builder()
            .setMediaId(track.key)
            .setUri(track.uriString)
            .setMediaMetadata(metadata)
            .build()
    }

    fun playTrack(track: TrackItem) {
        val ctrl = mediaController ?: return
        val order = _uiState.value.queueOrderKeys
        val idx = order.indexOf(track.key)
        if (idx >= 0 && ctrl.mediaItemCount == order.size) {
            ctrl.seekTo(idx, 0L)
            ctrl.prepare()
            ctrl.play()
        } else {
            val natural = _uiState.value.tracks
            val startIdx = natural.indexOfFirst { it.key == track.key }.coerceAtLeast(0)
            applyQueue(ctrl, natural, startIdx, 0L, _uiState.value.repeatMode, autoPlay = true)
            _uiState.update { it.copy(queueOrderKeys = natural.map { t -> t.key }) }
        }
        _uiState.update {
            it.copy(
                currentTrackKey = track.key,
                showNowPlayingScreen = true,
                trackMetadataTitle = null,
                playbackError = null
            )
        }
    }

    fun togglePlayPause() {
        val ctrl = mediaController ?: return
        if (ctrl.mediaItemCount == 0 && _uiState.value.tracks.isNotEmpty()) {
            val tracks = _uiState.value.queueOrderKeys.mapNotNull { currentTracksByKey[it] }
                .ifEmpty { _uiState.value.tracks }
            applyQueue(ctrl, tracks, 0, 0L, _uiState.value.repeatMode, autoPlay = true)
            return
        }
        if (ctrl.isPlaying) {
            ctrl.pause()
        } else {
            if (ctrl.playbackState == Player.STATE_ENDED) {
                ctrl.seekTo(0, 0L)
            }
            ctrl.prepare()
            ctrl.play()
        }
    }

    fun skipNext() {
        val ctrl = mediaController ?: return
        if (ctrl.hasNextMediaItem()) {
            ctrl.seekToNextMediaItem()
        } else if (_uiState.value.repeatMode == RepeatModeOption.ALL && ctrl.mediaItemCount > 0) {
            ctrl.seekTo(0, 0L)
        }
    }

    fun skipPrevious() {
        val ctrl = mediaController ?: return
        if (ctrl.currentPosition > 3_500L) {
            ctrl.seekTo(0L)
        } else if (ctrl.hasPreviousMediaItem()) {
            ctrl.seekToPreviousMediaItem()
        } else if (_uiState.value.repeatMode == RepeatModeOption.ALL && ctrl.mediaItemCount > 0) {
            ctrl.seekTo(ctrl.mediaItemCount - 1, 0L)
        } else {
            ctrl.seekTo(0L)
        }
    }

    fun seekTo(positionMs: Long) {
        val ctrl = mediaController ?: return
        val clamped = positionMs.coerceAtLeast(0L)
        ctrl.seekTo(clamped)
        _uiState.update { it.copy(positionMs = clamped) }
    }

    fun toggleShuffle() {
        val state = _uiState.value
        val tracks = state.tracks
        if (tracks.isEmpty()) return

        val newShuffle = !state.shuffleEnabled
        val ctrl = mediaController
        val currentKey = ctrl?.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }
            ?: state.currentTrackKey
            ?: tracks.first().key

        val newOrderKeys = if (newShuffle) {
            buildTrueShuffleOrder(tracks.map { it.key }, firstKey = currentKey)
        } else {
            tracks.map { it.key }
        }

        // Reorder live queue WITHOUT interrupting currently playing audio!
        if (ctrl != null && ctrl.mediaItemCount > 0) {
            val currentIdx = ctrl.currentMediaItemIndex
            if (currentIdx in 0 until ctrl.mediaItemCount) {
                val anchorIdxInNew = newOrderKeys.indexOf(currentKey).coerceAtLeast(0)
                val beforeItems = newOrderKeys.subList(0, anchorIdxInNew)
                    .mapNotNull { currentTracksByKey[it]?.let(::toMediaItem) }
                val afterItems = newOrderKeys.subList(anchorIdxInNew + 1, newOrderKeys.size)
                    .mapNotNull { currentTracksByKey[it]?.let(::toMediaItem) }

                // Remove everything after current first, then everything before current
                if (currentIdx + 1 < ctrl.mediaItemCount) {
                    ctrl.removeMediaItems(currentIdx + 1, ctrl.mediaItemCount)
                }
                if (currentIdx > 0) {
                    ctrl.removeMediaItems(0, currentIdx)
                }
                if (beforeItems.isNotEmpty()) {
                    ctrl.addMediaItems(0, beforeItems)
                }
                if (afterItems.isNotEmpty()) {
                    ctrl.addMediaItems(afterItems)
                }
            }
        }

        PlaybackCoordinator.updateShuffleState(
            shuffleEnabled = newShuffle,
            shuffleOrderKeys = if (newShuffle) newOrderKeys else emptyList()
        )
        _uiState.update {
            it.copy(
                shuffleEnabled = newShuffle,
                queueOrderKeys = newOrderKeys
            )
        }
        persistCurrentFolderState()
    }

    fun toggleRepeatMode() {
        val next = when (_uiState.value.repeatMode) {
            RepeatModeOption.ALL -> RepeatModeOption.ONE
            RepeatModeOption.ONE -> RepeatModeOption.OFF
            RepeatModeOption.OFF -> RepeatModeOption.ALL
        }
        mediaController?.repeatMode = toPlayerRepeatMode(next)
        PlaybackCoordinator.updateRepeatMode(next)
        _uiState.update { it.copy(repeatMode = next) }
        persistCurrentFolderState()
    }

    private fun toPlayerRepeatMode(mode: RepeatModeOption): Int = when (mode) {
        RepeatModeOption.ALL -> Player.REPEAT_MODE_ALL
        RepeatModeOption.ONE -> Player.REPEAT_MODE_ONE
        RepeatModeOption.OFF -> Player.REPEAT_MODE_OFF
    }

    fun setSleepTimer(option: SleepTimerOption) {
        // Ensure service is started if user sets timer before pressing play
        runCatching {
            val intent = Intent(appContext, PlaybackService::class.java)
            ContextCompat.startForegroundService(appContext, intent)
        }
        PlaybackCoordinator.requestSleepTimer(option)
    }

    private fun persistCurrentFolderState() {
        val folderId = PlaybackCoordinator.activeFolderId.value ?: return
        val ctrl = mediaController ?: return
        val item = ctrl.currentMediaItem ?: return
        val trackName = item.mediaMetadata.displayTitle?.toString()
            ?: item.mediaMetadata.title?.toString()
            ?: item.mediaId
        PlaybackCoordinator.persistMemory(
            context = appContext,
            folderId = folderId,
            trackKey = item.mediaId,
            trackName = trackName,
            positionMs = ctrl.currentPosition.coerceAtLeast(0L)
        )
    }

    override fun onCleared() {
        persistCurrentFolderState()
        PlaybackCoordinator.setMemoryChangedListener(null)
        mediaController?.removeListener(controllerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        mediaController = null
        super.onCleared()
    }

    companion object {
        /**
         * Fisher-Yates true shuffle with optional anchor item placed at index 0.
         * Every track appears exactly once per cycle.
         */
        fun buildTrueShuffleOrder(allKeys: List<String>, firstKey: String? = null): List<String> {
            val rest = if (firstKey != null && firstKey in allKeys) {
                allKeys.filter { it != firstKey }.toMutableList()
            } else {
                allKeys.toMutableList()
            }
            for (i in rest.lastIndex downTo 1) {
                val j = Random.nextInt(i + 1)
                val tmp = rest[i]
                rest[i] = rest[j]
                rest[j] = tmp
            }
            return if (firstKey != null && firstKey in allKeys) {
                listOf(firstKey) + rest
            } else {
                rest
            }
        }

        fun reconcileShuffleOrder(
            allKeys: List<String>,
            savedOrder: List<String>,
            anchorKey: String?
        ): List<String> {
            val allSet = allKeys.toSet()
            val preserved = savedOrder.filter { it in allSet }.distinct()
            val preservedSet = preserved.toSet()
            val newlyAdded = allKeys.filter { it !in preservedSet }
            return if (preserved.isEmpty()) {
                buildTrueShuffleOrder(allKeys, anchorKey)
            } else if (newlyAdded.isEmpty()) {
                preserved
            } else {
                preserved + buildTrueShuffleOrder(newlyAdded, null)
            }
        }
    }
}
