package com.seetone.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.seetone.app.model.AppConstants
import com.seetone.app.model.FolderEntry
import com.seetone.app.model.FolderSourceType
import com.seetone.app.model.MediaFormats
import com.seetone.app.playback.PlaybackCoordinator
import com.seetone.app.ui.theme.SeeToneColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: MainUiState,
    onToggleLanguage: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenAddSource: () -> Unit,
    onOpenFolder: (FolderEntry) -> Unit,
    onEditFolder: (FolderEntry) -> Unit,
    onClearMemory: (FolderEntry) -> Unit,
    onRemoveFolder: (FolderEntry) -> Unit,
    onToggleFolderPlayPause: (FolderEntry) -> Unit
) {
    val s = LocalAppStrings.current
    var pendingDelete by remember { mutableStateOf<FolderEntry?>(null) }
    val activePlayingFolderId by PlaybackCoordinator.activeFolderId.collectAsState()
    val canAddMore = state.folders.size < AppConstants.MAX_FOLDERS

    // Only pin a folder to the top slot when it is actually active in the current playback session.
    // When no folder is playing/active, the top slot remains cleanly empty.
    val activeFolder = activePlayingFolderId?.let { id ->
        state.folders.firstOrNull { it.id == id }
    }
    val remainingFolders = remember(state.folders, activeFolder?.id) {
        if (activeFolder == null) state.folders
        else state.folders.filterNot { it.id == activeFolder.id }
    }

    Scaffold(
        containerColor = SeeToneColors.Background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = SeeToneColors.Background,
                    titleContentColor = SeeToneColors.TextPrimary
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(SeeToneColors.AccentDim),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = SeeToneColors.Accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = s.appName,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = SeeToneColors.TextPrimary
                        )
                    }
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
                            .padding(end = 12.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(onClick = onToggleLanguage),
                        color = SeeToneColors.SurfaceVariant,
                        border = BorderStroke(1.dp, SeeToneColors.Border)
                    ) {
                        Text(
                            text = state.language.toggleLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = SeeToneColors.Accent,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            if (canAddMore) {
                ExtendedFloatingActionButton(
                    onClick = onOpenAddSource,
                    containerColor = SeeToneColors.Accent,
                    contentColor = SeeToneColors.OnAccent,
                    icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                    text = { Text(s.addFolder, fontWeight = FontWeight.SemiBold) }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            // Segmented bar showing how many of the 12 folder slots are filled (no text clutter)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (slot in 0 until AppConstants.MAX_FOLDERS) {
                    val filled = slot < state.folders.size
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (filled) SeeToneColors.Accent else SeeToneColors.SurfaceVariant)
                    )
                }
            }

            if (state.folders.isEmpty()) {
                EmptyHomePlaceholder(
                    modifier = Modifier.weight(1f)
                )
            } else {
                // Dedicated top slot for the currently played folder:
                // - When active: displays card with Play/Pause, breathing room, and a jewel divider line.
                // - When nothing is playing: keeps the space cleanly empty.
                if (activeFolder != null) {
                    Spacer(Modifier.height(4.dp))
                    FolderCard(
                        folder = activeFolder,
                        isActive = true,
                        isPlaying = state.isPlaying,
                        showPlayPause = true,
                        onClick = { onOpenFolder(activeFolder) },
                        onTogglePlayPause = { onToggleFolderPlayPause(activeFolder) },
                        onEdit = { onEditFolder(activeFolder) },
                        onClearMemory = { onClearMemory(activeFolder) },
                        onDelete = { pendingDelete = activeFolder }
                    )
                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider(
                        modifier = Modifier.fillMaxWidth(),
                        thickness = 1.dp,
                        color = SeeToneColors.Divider
                    )
                    Spacer(Modifier.height(16.dp))
                } else {
                    Spacer(Modifier.height(76.dp))
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(remainingFolders, key = { it.id }) { folder ->
                        FolderCard(
                            folder = folder,
                            isActive = false,
                            isPlaying = false,
                            showPlayPause = false,
                            onClick = { onOpenFolder(folder) },
                            onTogglePlayPause = { onToggleFolderPlayPause(folder) },
                            onEdit = { onEditFolder(folder) },
                            onClearMemory = { onClearMemory(folder) },
                            onDelete = { pendingDelete = folder }
                        )
                    }
                }
            }
        }
    }

    pendingDelete?.let { folder ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = SeeToneColors.Surface,
            title = { Text(s.deleteConfirmTitle, fontWeight = FontWeight.SemiBold) },
            text = { Text(s.deleteConfirmBody(folder.displayName)) },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(s.cancel)
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = SeeToneColors.Danger),
                    onClick = {
                        onRemoveFolder(folder)
                        pendingDelete = null
                    }
                ) {
                    Text(s.remove)
                }
            }
        )
    }
}

@Composable
private fun EmptyHomePlaceholder(
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(SeeToneColors.SurfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.MusicNote,
                contentDescription = null,
                tint = SeeToneColors.Accent,
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = s.emptyFoldersTitle,
            style = MaterialTheme.typography.titleMedium,
            color = SeeToneColors.TextPrimary,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = s.emptyFoldersSubtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = SeeToneColors.TextSecondary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun FolderCard(
    folder: FolderEntry,
    isActive: Boolean,
    isPlaying: Boolean,
    showPlayPause: Boolean,
    onClick: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onEdit: () -> Unit,
    onClearMemory: () -> Unit,
    onDelete: () -> Unit
) {
    val s = LocalAppStrings.current
    var menuExpanded by remember { mutableStateOf(false) }

    val (sourceIcon, sourceTint, sourceLabel) = when (folder.type) {
        FolderSourceType.LOCAL -> Triple(Icons.Outlined.FolderOpen, SeeToneColors.LocalBadge, s.sourceFileBrowserBadge)
        FolderSourceType.SMB -> Triple(Icons.Outlined.Dns, SeeToneColors.SmbBadge, s.sourceSmbBadge)
        FolderSourceType.RADIO -> Triple(Icons.Outlined.Radio, SeeToneColors.RadioBadge, s.radioLiveBadge)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (isActive) SeeToneColors.SurfaceHighlight else SeeToneColors.Surface,
        border = BorderStroke(1.dp, if (isActive) SeeToneColors.Accent.copy(alpha = 0.6f) else SeeToneColors.Border)
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(sourceTint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.GraphicEq else sourceIcon,
                    contentDescription = null,
                    tint = sourceTint,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = folder.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = SeeToneColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = sourceTint.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = sourceLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = sourceTint,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = folder.subtitleSummary(),
                        style = MaterialTheme.typography.bodySmall,
                        color = SeeToneColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (folder.type != FolderSourceType.RADIO) {
                        folder.cachedTrackCount?.let { count ->
                            Text(
                                text = "· ${s.tracksCount(count)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = SeeToneColors.TextMuted
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                val mem = folder.memory
                if (folder.type == FolderSourceType.RADIO) {
                    Text(
                        text = s.radioLiveStreamLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = SeeToneColors.RadioBadge
                    )
                } else if (mem != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.History,
                            contentDescription = null,
                            tint = SeeToneColors.Accent,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = s.resumeLabel(
                                mem.lastTrackName,
                                MediaFormats.formatDuration(mem.positionMs)
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = SeeToneColors.Accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Text(
                        text = s.noSavedPosition,
                        style = MaterialTheme.typography.labelSmall,
                        color = SeeToneColors.TextMuted
                    )
                }
            }

            if (showPlayPause) {
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(SeeToneColors.Accent)
                        .clickable(onClick = onTogglePlayPause),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) s.pause else s.play,
                        tint = SeeToneColors.OnAccent,
                        modifier = Modifier.size(25.dp)
                    )
                }
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = null,
                        tint = SeeToneColors.TextSecondary
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = SeeToneColors.SurfaceVariant
                ) {
                    if (folder.type == FolderSourceType.SMB) {
                        DropdownMenuItem(
                            text = { Text(s.editFolder) },
                            leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onEdit()
                            }
                        )
                    }
                    if (folder.memory != null) {
                        DropdownMenuItem(
                            text = { Text(s.clearMemory) },
                            leadingIcon = { Icon(Icons.Outlined.History, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onClearMemory()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(s.removeFolder, color = SeeToneColors.Danger) },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                tint = SeeToneColors.Danger
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}
