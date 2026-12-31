package com.seetone.app.ui

import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.seetone.app.model.FolderEntry
import com.seetone.app.model.FolderSourceType
import com.seetone.app.model.MediaFormats
import com.seetone.app.model.RepeatModeOption
import com.seetone.app.model.SleepTimerOption
import com.seetone.app.model.TrackItem
import com.seetone.app.ui.theme.SeeToneColors
import kotlinx.coroutines.launch

/**
 * Folder Track List GUI — entered when clicking a folder on the home screen.
 * Clicking any song plays it and opens [NowPlayingScreen].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderListScreen(
    folder: FolderEntry,
    state: MainUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onToggleTheme: () -> Unit,
    onToggleLanguage: () -> Unit,
    onPlayTrack: (TrackItem) -> Unit,
    onTogglePlayPause: () -> Unit,
    onOpenNowPlaying: () -> Unit
) {
    val s = LocalAppStrings.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val currentTrack = remember(state.tracks, state.currentTrackKey) {
        state.tracks.firstOrNull { it.key == state.currentTrackKey }
    }
    val currentNaturalIndex = remember(state.tracks, state.currentTrackKey) {
        state.tracks.indexOfFirst { it.key == state.currentTrackKey }
    }
    val sourceBadge = when (folder.type) {
        FolderSourceType.LOCAL -> s.sourceFileBrowserBadge
        FolderSourceType.SMB -> s.sourceSmbBadge
        FolderSourceType.RADIO -> s.radioLiveBadge
    }

    Scaffold(
        containerColor = SeeToneColors.Background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = SeeToneColors.Background,
                    titleContentColor = SeeToneColors.TextPrimary
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = s.back,
                            tint = SeeToneColors.TextPrimary
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = folder.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = SeeToneColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$sourceBadge · ${folder.subtitleSummary()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = SeeToneColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh, enabled = !state.isLoadingFolder) {
                        Icon(
                            Icons.Outlined.Refresh,
                            contentDescription = s.refresh,
                            tint = SeeToneColors.TextPrimary
                        )
                    }
                    IconButton(onClick = onToggleTheme) {
                        Icon(
                            imageVector = if (state.themeOption.isDark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                            contentDescription = s.toggleTheme,
                            tint = SeeToneColors.Accent
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .padding(end = 10.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(onClick = onToggleLanguage),
                        color = SeeToneColors.SurfaceVariant,
                        border = BorderStroke(1.dp, SeeToneColors.Border)
                    ) {
                        Text(
                            text = state.language.toggleLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = SeeToneColors.Accent,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            )
        },
        bottomBar = {
            if (!state.isLoadingFolder && state.folderError == null && currentTrack != null) {
                val progress = if (state.durationMs > 0L) {
                    (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
                } else 0f
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = SeeToneColors.SurfaceHighlight,
                    border = BorderStroke(1.dp, SeeToneColors.Accent.copy(alpha = 0.45f))
                ) {
                    Column {
                        if (progress > 0f) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.5.dp),
                                color = SeeToneColors.Accent,
                                trackColor = SeeToneColors.SurfaceVariant
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenNowPlaying)
                                .padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.GraphicEq else Icons.Outlined.MusicNote,
                                contentDescription = null,
                                tint = SeeToneColors.Accent,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentTrack.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SeeToneColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = currentTrack.formatBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SeeToneColors.TextSecondary
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(SeeToneColors.Accent)
                                    .clickable(onClick = onTogglePlayPause),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (state.isPlaying) s.pause else s.play,
                                    tint = SeeToneColors.OnAccent,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (state.memoryClearedNotice) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = SeeToneColors.AmberDim,
                    border = BorderStroke(1.dp, SeeToneColors.Amber.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = s.memoryClearedMissing,
                        style = MaterialTheme.typography.bodySmall,
                        color = SeeToneColors.Amber,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            when {
                state.isLoadingFolder -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = SeeToneColors.Accent)
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = s.loadingFolder,
                                color = SeeToneColors.TextSecondary,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                state.folderError != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = s.folderLoadError,
                                style = MaterialTheme.typography.titleMedium,
                                color = SeeToneColors.Danger,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = state.folderError,
                                style = MaterialTheme.typography.bodySmall,
                                color = SeeToneColors.TextSecondary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(18.dp))
                            Button(onClick = onRefresh) { Text(s.retry) }
                        }
                    }
                }

                state.tracks.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Outlined.MusicNote,
                                contentDescription = null,
                                tint = SeeToneColors.TextMuted,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = s.emptyTrackListTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = SeeToneColors.TextPrimary
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = s.emptyTrackListSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = SeeToneColors.TextSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                else -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = s.directFilesHeader(state.tracks.size),
                                style = MaterialTheme.typography.labelLarge,
                                color = SeeToneColors.TextSecondary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "· ${if (state.shuffleEnabled) s.orderShuffle else s.orderNatural}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (state.shuffleEnabled) SeeToneColors.Accent else SeeToneColors.TextMuted
                            )
                        }
                        if (currentNaturalIndex >= 0) {
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        listState.animateScrollToItem(currentNaturalIndex)
                                    }
                                }
                            ) {
                                Text(s.jumpToCurrent, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = 4.dp,
                            bottom = 16.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(state.tracks, key = { _, t -> t.key }) { index, track ->
                            val isCurrent = track.key == state.currentTrackKey
                            TrackRow(
                                index = index + 1,
                                track = track,
                                isCurrent = isCurrent,
                                isPlaying = isCurrent && state.isPlaying,
                                onClick = { onPlayTrack(track) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dedicated Song / Live Radio GUI — entered when clicking a song (or directly for Internet Radio).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    folder: FolderEntry,
    state: MainUiState,
    onBack: () -> Unit,
    onToggleTheme: () -> Unit,
    onToggleLanguage: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleRepeat: () -> Unit,
    onOpenSleepTimer: () -> Unit
) {
    val s = LocalAppStrings.current
    val isRadio = folder.type == FolderSourceType.RADIO
    val currentTrack = remember(state.tracks, state.currentTrackKey) {
        state.tracks.firstOrNull { it.key == state.currentTrackKey }
    }
    val currentQueueIndex = remember(state.queueOrderKeys, state.currentTrackKey) {
        val idx = state.queueOrderKeys.indexOf(state.currentTrackKey)
        if (idx >= 0) idx + 1 else 0
    }

    Scaffold(
        containerColor = SeeToneColors.Background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = SeeToneColors.Background,
                    titleContentColor = SeeToneColors.TextPrimary
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = s.back,
                            tint = SeeToneColors.TextPrimary
                        )
                    }
                },
                title = {
                    Text(
                        text = folder.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = SeeToneColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    IconButton(onClick = onToggleTheme) {
                        Icon(
                            imageVector = if (state.themeOption.isDark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                            contentDescription = s.toggleTheme,
                            tint = SeeToneColors.Accent
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .padding(end = 10.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(onClick = onToggleLanguage),
                        color = SeeToneColors.SurfaceVariant,
                        border = BorderStroke(1.dp, SeeToneColors.Border)
                    ) {
                        Text(
                            text = state.language.toggleLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = SeeToneColors.Accent,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.Center
        ) {
            state.noticeMessage?.let { notice ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = SeeToneColors.AccentDim,
                    border = BorderStroke(1.dp, SeeToneColors.Accent.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = SeeToneColors.Accent,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            if (isRadio) {
                LiveRadioCard(
                    folder = folder,
                    state = state,
                    onTogglePlayPause = onTogglePlayPause,
                    onOpenSleepTimer = onOpenSleepTimer
                )
            } else {
                SongPlayerCard(
                    track = currentTrack,
                    queueIndex = currentQueueIndex,
                    queueTotal = state.tracks.size,
                    state = state,
                    onTogglePlayPause = onTogglePlayPause,
                    onPrevious = onPrevious,
                    onNext = onNext,
                    onSeekTo = onSeekTo,
                    onToggleShuffle = onToggleShuffle,
                    onToggleRepeat = onToggleRepeat,
                    onOpenSleepTimer = onOpenSleepTimer
                )
            }
        }
    }
}

@Composable
private fun SongPlayerCard(
    track: TrackItem?,
    queueIndex: Int,
    queueTotal: Int,
    state: MainUiState,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleRepeat: () -> Unit,
    onOpenSleepTimer: () -> Unit
) {
    val s = LocalAppStrings.current
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val durationMs = state.durationMs.coerceAtLeast(0L)
    val displayPosMs = if (isDragging && durationMs > 0L) {
        (dragFraction * durationMs).toLong()
    } else {
        state.positionMs.coerceIn(0L, if (durationMs > 0L) durationMs else Long.MAX_VALUE)
    }
    val sliderValue = if (isDragging) {
        dragFraction
    } else if (durationMs > 0L) {
        (state.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val repeatIcon = when (state.repeatMode) {
        RepeatModeOption.ONE -> Icons.Outlined.RepeatOne
        RepeatModeOption.ALL, RepeatModeOption.OFF -> Icons.Outlined.Repeat
    }
    val repeatLabel = when (state.repeatMode) {
        RepeatModeOption.ALL -> s.repeatAll
        RepeatModeOption.ONE -> s.repeatOne
        RepeatModeOption.OFF -> s.repeatOff
    }
    val repeatActive = state.repeatMode != RepeatModeOption.OFF

    val sleepActive = state.sleepTimer.option != SleepTimerOption.OFF
    val sleepLabel = when (state.sleepTimer.option) {
        SleepTimerOption.OFF -> s.sleepTimerButton
        SleepTimerOption.END_OF_TRACK -> s.sleepTimerActiveEndOfTrack
        else -> s.sleepTimerActiveMinutes(
            MediaFormats.formatDuration(state.sleepTimer.remainingSeconds * 1000L)
        )
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = SeeToneColors.Surface,
        border = BorderStroke(1.dp, SeeToneColors.Border)
    ) {
        Column(modifier = Modifier.padding(22.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusPill(text = s.gaplessBadge, color = SeeToneColors.Accent)
                    track?.let {
                        StatusPill(
                            text = it.formatBadge,
                            color = if (it.isVideo) SeeToneColors.Amber else SeeToneColors.TextSecondary
                        )
                    }
                }
                if (queueIndex > 0) {
                    Text(
                        text = s.currentTrackIndex(queueIndex, queueTotal),
                        style = MaterialTheme.typography.labelSmall,
                        color = SeeToneColors.TextMuted
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            Text(
                text = track?.displayName ?: s.noTrackSelected,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = SeeToneColors.TextPrimary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .basicMarquee(iterations = Int.MAX_VALUE)
            )

            state.trackMetadataTitle?.takeIf { it.isNotBlank() }?.let { metaTitle ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = metaTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SeeToneColors.TextMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .basicMarquee(iterations = Int.MAX_VALUE)
                )
            }

            state.playbackError?.let { err ->
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "${s.playbackErrorPrefix}$err",
                    style = MaterialTheme.typography.bodySmall,
                    color = SeeToneColors.Danger,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.height(22.dp))

            // Playback Timeline Progress Bar (continuous thin seek track with timestamps)
            Slider(
                value = sliderValue,
                onValueChange = { frac ->
                    isDragging = true
                    dragFraction = frac
                },
                onValueChangeFinished = {
                    if (durationMs > 0L) {
                        onSeekTo((dragFraction * durationMs).toLong())
                    }
                    isDragging = false
                },
                enabled = durationMs > 0L,
                colors = SliderDefaults.colors(
                    thumbColor = SeeToneColors.Accent,
                    activeTrackColor = SeeToneColors.Accent,
                    inactiveTrackColor = SeeToneColors.SurfaceVariant
                )
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = MediaFormats.formatDuration(displayPosMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = SeeToneColors.TextSecondary
                )
                Text(
                    text = if (durationMs > 0L) MediaFormats.formatDuration(durationMs) else "--:--",
                    style = MaterialTheme.typography.labelSmall,
                    color = SeeToneColors.TextMuted
                )
            }

            Spacer(Modifier.height(18.dp))

            // Transport controls: Shuffle / Prev / Play-Pause / Next / 3-state Loop
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onToggleShuffle) {
                    Icon(
                        imageVector = Icons.Outlined.Shuffle,
                        contentDescription = if (state.shuffleEnabled) s.shuffleOn else s.shuffleOff,
                        tint = if (state.shuffleEnabled) SeeToneColors.Accent else SeeToneColors.TextMuted
                    )
                }
                IconButton(onClick = onPrevious, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = s.previous,
                        tint = SeeToneColors.TextPrimary,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(SeeToneColors.Accent)
                        .clickable(onClick = onTogglePlayPause),
                    contentAlignment = Alignment.Center
                ) {
                    if (state.isBuffering && state.isPlaying) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(30.dp),
                            color = SeeToneColors.OnAccent,
                            strokeWidth = 3.dp
                        )
                    } else {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (state.isPlaying) s.pause else s.play,
                            tint = SeeToneColors.OnAccent,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }
                IconButton(onClick = onNext, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = s.next,
                        tint = SeeToneColors.TextPrimary,
                        modifier = Modifier.size(34.dp)
                    )
                }
                IconButton(onClick = onToggleRepeat) {
                    Icon(
                        imageVector = repeatIcon,
                        contentDescription = repeatLabel,
                        tint = if (repeatActive) SeeToneColors.Accent else SeeToneColors.TextMuted
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${if (state.shuffleEnabled) s.shuffleOn else s.shuffleOff} · $repeatLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = SeeToneColors.TextMuted
                )
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenSleepTimer),
                    color = if (sleepActive) SeeToneColors.AmberDim else SeeToneColors.SurfaceVariant,
                    border = BorderStroke(
                        1.dp,
                        if (sleepActive) SeeToneColors.Amber.copy(alpha = 0.6f) else SeeToneColors.Border
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Timer,
                            contentDescription = null,
                            tint = if (sleepActive) SeeToneColors.Amber else SeeToneColors.TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = sleepLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (sleepActive) SeeToneColors.Amber else SeeToneColors.TextSecondary,
                            fontWeight = if (sleepActive) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }

            Spacer(Modifier.height(22.dp))

            // Distinct stepped vertical-bar Volume capsule control
            VolumeControlPanel()
        }
    }
}

@Composable
private fun LiveRadioCard(
    folder: FolderEntry,
    state: MainUiState,
    onTogglePlayPause: () -> Unit,
    onOpenSleepTimer: () -> Unit
) {
    val s = LocalAppStrings.current
    val sleepActive = state.sleepTimer.option != SleepTimerOption.OFF
    val sleepLabel = when (state.sleepTimer.option) {
        SleepTimerOption.OFF -> s.sleepTimerButton
        SleepTimerOption.END_OF_TRACK -> s.sleepTimerActiveEndOfTrack
        else -> s.sleepTimerActiveMinutes(
            MediaFormats.formatDuration(state.sleepTimer.remainingSeconds * 1000L)
        )
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = SeeToneColors.Surface,
        border = BorderStroke(1.dp, SeeToneColors.Accent.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(text = s.radioLiveBadge, color = SeeToneColors.Accent)
                folder.radioConfig?.let { r ->
                    StatusPill(text = r.formatStreamBadge(), color = SeeToneColors.TextSecondary)
                    if (r.country.isNotBlank()) {
                        StatusPill(text = r.country, color = SeeToneColors.TextMuted)
                    }
                }
            }

            Spacer(Modifier.height(22.dp))

            Text(
                text = folder.displayName,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = SeeToneColors.TextPrimary,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = state.liveNowPlaying ?: s.radioNowPlayingIdle,
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.liveNowPlaying != null) SeeToneColors.Accent else SeeToneColors.TextSecondary,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            state.playbackError?.let { err ->
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "${s.playbackErrorPrefix}$err",
                    style = MaterialTheme.typography.bodySmall,
                    color = SeeToneColors.Danger,
                    textAlign = TextAlign.Center,
                    maxLines = 3
                )
            }

            Spacer(Modifier.height(26.dp))

            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(SeeToneColors.Accent)
                    .clickable(onClick = onTogglePlayPause),
                contentAlignment = Alignment.Center
            ) {
                if (state.isBuffering && state.isPlaying) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(32.dp),
                        color = SeeToneColors.OnAccent,
                        strokeWidth = 3.dp
                    )
                } else {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (state.isPlaying) s.pause else s.play,
                        tint = SeeToneColors.OnAccent,
                        modifier = Modifier.size(42.dp)
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenSleepTimer),
                color = if (sleepActive) SeeToneColors.AmberDim else SeeToneColors.SurfaceVariant,
                border = BorderStroke(
                    1.dp,
                    if (sleepActive) SeeToneColors.Amber.copy(alpha = 0.6f) else SeeToneColors.Border
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Timer,
                        contentDescription = null,
                        tint = if (sleepActive) SeeToneColors.Amber else SeeToneColors.TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = sleepLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (sleepActive) SeeToneColors.Amber else SeeToneColors.TextSecondary,
                        fontWeight = if (sleepActive) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }

            Spacer(Modifier.height(22.dp))

            VolumeControlPanel()
        }
    }
}

/**
 * Distinct hardware-style volume control capsule featuring:
 * - Mute/Unmute button
 * - Minus / Plus fine step buttons
 * - 15 vertical equalizer-style bars (visually unmistakable from the horizontal playback timeline!)
 * - Synced live with Android's hardware volume keys via ContentObserver.
 */
@Composable
private fun VolumeControlPanel() {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val maxVolume = remember(audioManager) {
        (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
    }
    var currentVolume by remember(audioManager) {
        mutableIntStateOf(audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: maxVolume)
    }
    var lastNonZeroVolume by remember(audioManager) {
        mutableIntStateOf(currentVolume.takeIf { it > 0 } ?: (maxVolume / 2).coerceAtLeast(1))
    }

    fun applyVolume(newVol: Int) {
        val clamped = newVol.coerceIn(0, maxVolume)
        if (clamped != currentVolume) {
            currentVolume = clamped
            if (clamped > 0) lastNonZeroVolume = clamped
            runCatching {
                audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, 0)
            }
        }
    }

    DisposableEffect(context, audioManager) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                val vol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: return
                currentVolume = vol
                if (vol > 0) lastNonZeroVolume = vol
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.System.CONTENT_URI,
            true,
            observer
        )
        onDispose {
            runCatching { context.contentResolver.unregisterContentObserver(observer) }
        }
    }

    val fraction = (currentVolume.toFloat() / maxVolume.toFloat()).coerceIn(0f, 1f)
    val percent = ((fraction * 100f) + 0.5f).toInt().coerceIn(0, 100)
    val barCount = 12
    val filledBars = if (currentVolume == 0) 0 else ((fraction * barCount) + 0.5f).toInt().coerceIn(1, barCount)
    val volumeIcon = when {
        currentVolume <= 0 -> Icons.AutoMirrored.Rounded.VolumeOff
        fraction < 0.5f -> Icons.AutoMirrored.Rounded.VolumeDown
        else -> Icons.AutoMirrored.Rounded.VolumeUp
    }
    var barWidthPx by remember { mutableIntStateOf(1) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = SeeToneColors.SurfaceVariant,
        border = BorderStroke(1.dp, SeeToneColors.Border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                onClick = {
                    if (currentVolume > 0) {
                        lastNonZeroVolume = currentVolume
                        applyVolume(0)
                    } else {
                        applyVolume(lastNonZeroVolume.coerceIn(1, maxVolume))
                    }
                },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = volumeIcon,
                    contentDescription = if (currentVolume > 0) s.volumeMute else s.volumeUnmute,
                    tint = if (currentVolume > 0) SeeToneColors.TextSecondary else SeeToneColors.Danger,
                    modifier = Modifier.size(19.dp)
                )
            }

            IconButton(
                onClick = { applyVolume(currentVolume - 1) },
                enabled = currentVolume > 0,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = null,
                    tint = if (currentVolume > 0) SeeToneColors.TextPrimary else SeeToneColors.TextMuted,
                    modifier = Modifier.size(18.dp)
                )
            }

            // Stepped ascending vertical volume bars — tap or drag across bars to set volume
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(26.dp)
                    .onSizeChanged { barWidthPx = it.width.coerceAtLeast(1) }
                    .pointerInput(maxVolume, barWidthPx) {
                        detectTapGestures { offset ->
                            val frac = (offset.x / barWidthPx.toFloat()).coerceIn(0f, 1f)
                            applyVolume(((frac * maxVolume) + 0.5f).toInt())
                        }
                    }
                    .pointerInput(maxVolume, barWidthPx) {
                        detectHorizontalDragGestures { change, _ ->
                            val frac = (change.position.x / barWidthPx.toFloat()).coerceIn(0f, 1f)
                            applyVolume(((frac * maxVolume) + 0.5f).toInt())
                        }
                    },
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                for (i in 0 until barCount) {
                    val active = i < filledBars
                    val heightFraction = 0.35f + (i.toFloat() / (barCount - 1).toFloat()) * 0.65f
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height((22f * heightFraction).dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                if (active) SeeToneColors.Amber else SeeToneColors.Border.copy(alpha = 0.55f)
                            )
                    )
                }
            }

            IconButton(
                onClick = { applyVolume(currentVolume + 1) },
                enabled = currentVolume < maxVolume,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = if (currentVolume < maxVolume) SeeToneColors.TextPrimary else SeeToneColors.TextMuted,
                    modifier = Modifier.size(18.dp)
                )
            }

            Text(
                text = "$percent%",
                style = MaterialTheme.typography.labelSmall,
                color = SeeToneColors.TextSecondary,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.End,
                modifier = Modifier
                    .width(34.dp)
                    .padding(end = 2.dp)
            )
        }
    }
}

@Composable
private fun StatusPill(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.14f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun TrackRow(
    index: Int,
    track: TrackItem,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (isCurrent) SeeToneColors.SurfaceHighlight else Color.Transparent,
        border = if (isCurrent) BorderStroke(1.dp, SeeToneColors.Accent.copy(alpha = 0.45f)) else null
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.width(30.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (isPlaying) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = SeeToneColors.Accent,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Text(
                        text = index.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isCurrent) SeeToneColors.Accent else SeeToneColors.TextMuted
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isCurrent) SeeToneColors.Accent else SeeToneColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (track.isVideo) {
                        Icon(
                            imageVector = Icons.Outlined.VideoFile,
                            contentDescription = null,
                            tint = SeeToneColors.Amber,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Text(
                        text = track.formatBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (track.isVideo) SeeToneColors.Amber else SeeToneColors.TextMuted
                    )
                    val sizeText = MediaFormats.formatFileSize(track.sizeBytes)
                    if (sizeText.isNotEmpty()) {
                        Text(
                            text = "· $sizeText",
                            style = MaterialTheme.typography.labelSmall,
                            color = SeeToneColors.TextMuted
                        )
                    }
                }
            }
        }
    }
}
