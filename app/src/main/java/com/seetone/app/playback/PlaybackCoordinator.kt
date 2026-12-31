package com.seetone.app.playback

import android.content.Context
import com.seetone.app.data.FolderStore
import com.seetone.app.model.FolderMemory
import com.seetone.app.model.RepeatModeOption
import com.seetone.app.model.SleepTimerOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SleepTimerState(
    val option: SleepTimerOption = SleepTimerOption.OFF,
    val remainingSeconds: Long = 0L,
    val firedEventId: Long = 0L
)

/**
 * Shared in-process bridge between [PlaybackService] and the UI/ViewModel so
 * sleep timer and per-folder memory persistence continue reliably even when
 * the Activity is backgrounded or destroyed.
 */
object PlaybackCoordinator {

    private val _activeFolderId = MutableStateFlow<String?>(null)
    val activeFolderId: StateFlow<String?> = _activeFolderId.asStateFlow()

    private val _shuffleEnabled = MutableStateFlow(false)
    val shuffleEnabled: StateFlow<Boolean> = _shuffleEnabled.asStateFlow()

    private val _repeatMode = MutableStateFlow(RepeatModeOption.ALL)
    val repeatMode: StateFlow<RepeatModeOption> = _repeatMode.asStateFlow()

    private val _shuffleOrderKeys = MutableStateFlow<List<String>>(emptyList())
    val shuffleOrderKeys: StateFlow<List<String>> = _shuffleOrderKeys.asStateFlow()

    private val _sleepTimer = MutableStateFlow(SleepTimerState())
    val sleepTimer: StateFlow<SleepTimerState> = _sleepTimer.asStateFlow()

    private val _ffmpegAvailable = MutableStateFlow<Boolean?>(null)
    val ffmpegAvailable: StateFlow<Boolean?> = _ffmpegAvailable.asStateFlow()

    private val _embeddedTitle = MutableStateFlow<String?>(null)
    val embeddedTitle: StateFlow<String?> = _embeddedTitle.asStateFlow()

    private var onSleepOptionRequested: ((SleepTimerOption) -> Unit)? = null
    private var memoryChangedListener: ((folderId: String, memory: FolderMemory?) -> Unit)? = null

    fun registerServiceHooks(
        ffmpegReady: Boolean,
        onSetSleepTimer: (SleepTimerOption) -> Unit
    ) {
        _ffmpegAvailable.value = ffmpegReady
        onSleepOptionRequested = onSetSleepTimer
    }

    fun unregisterServiceHooks() {
        onSleepOptionRequested = null
    }

    fun setMemoryChangedListener(listener: ((folderId: String, memory: FolderMemory?) -> Unit)?) {
        memoryChangedListener = listener
    }

    fun setSessionContext(
        folderId: String?,
        shuffleEnabled: Boolean,
        repeatMode: RepeatModeOption,
        shuffleOrderKeys: List<String>
    ) {
        _activeFolderId.value = folderId
        _shuffleEnabled.value = shuffleEnabled
        _repeatMode.value = repeatMode
        _shuffleOrderKeys.value = shuffleOrderKeys
    }

    fun updateShuffleState(shuffleEnabled: Boolean, shuffleOrderKeys: List<String>) {
        _shuffleEnabled.value = shuffleEnabled
        _shuffleOrderKeys.value = shuffleOrderKeys
    }

    fun updateRepeatMode(repeatMode: RepeatModeOption) {
        _repeatMode.value = repeatMode
    }

    fun requestSleepTimer(option: SleepTimerOption) {
        val hook = onSleepOptionRequested
        if (hook != null) {
            hook(option)
        } else {
            _sleepTimer.value = _sleepTimer.value.copy(
                option = option,
                remainingSeconds = (option.minutes?.takeIf { it > 0 } ?: 0) * 60L
            )
        }
    }

    internal fun publishEmbeddedTitle(title: String?) {
        _embeddedTitle.value = title?.trim()?.takeIf { it.isNotEmpty() }
    }

    internal fun publishSleepTimer(option: SleepTimerOption, remainingSeconds: Long) {
        _sleepTimer.value = _sleepTimer.value.copy(
            option = option,
            remainingSeconds = remainingSeconds.coerceAtLeast(0L)
        )
    }

    internal fun publishSleepTimerFired() {
        val current = _sleepTimer.value
        _sleepTimer.value = SleepTimerState(
            option = SleepTimerOption.OFF,
            remainingSeconds = 0L,
            firedEventId = current.firedEventId + 1L
        )
    }

    fun persistMemory(
        context: Context,
        folderId: String,
        trackKey: String,
        trackName: String,
        positionMs: Long
    ) {
        val memory = FolderMemory(
            lastTrackKey = trackKey,
            lastTrackName = trackName,
            positionMs = positionMs.coerceAtLeast(0L),
            shuffleEnabled = _shuffleEnabled.value,
            repeatMode = _repeatMode.value,
            shuffleOrderKeys = _shuffleOrderKeys.value,
            updatedAtMs = System.currentTimeMillis()
        )
        FolderStore.updateFolderMemory(context, folderId, memory)
        memoryChangedListener?.invoke(folderId, memory)
    }

    fun clearMemory(context: Context, folderId: String) {
        FolderStore.clearFolderMemory(context, folderId)
        memoryChangedListener?.invoke(folderId, null)
    }
}
