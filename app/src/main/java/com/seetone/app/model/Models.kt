package com.seetone.app.model

import java.util.Locale

enum class FolderSourceType {
    LOCAL,
    SMB,
    RADIO
}

enum class RepeatModeOption {
    OFF,
    ALL,
    ONE
}

enum class SleepTimerOption(val minutes: Int?) {
    OFF(null),
    MIN_15(15),
    MIN_30(30),
    MIN_45(45),
    MIN_60(60),
    MIN_90(90),
    END_OF_TRACK(-1)
}

data class SmbConfig(
    val host: String,
    val port: Int = 445,
    val share: String,
    val path: String = "",
    val username: String = "",
    val domain: String = "",
    val guest: Boolean = false,
    val preferSmb1: Boolean = false
)

data class RadioStationConfig(
    val stationUuid: String,
    val streamUrl: String,
    val codec: String = "",
    val bitrate: Int = 0,
    val country: String = "",
    val tags: String = "",
    val isHls: Boolean = false
) {
    fun formatStreamBadge(): String {
        val c = codec.trim().uppercase(Locale.ROOT)
        return when {
            c.isNotEmpty() && bitrate > 0 -> "$c · ${bitrate}k"
            c.isNotEmpty() -> c
            bitrate > 0 -> "${bitrate}k"
            else -> "LIVE"
        }
    }
}

data class FolderEntry(
    val id: String,
    val displayName: String,
    val type: FolderSourceType,
    val localTreeUri: String? = null,
    val smbConfig: SmbConfig? = null,
    val radioConfig: RadioStationConfig? = null,
    val cachedTrackCount: Int? = null,
    val memory: FolderMemory? = null
) {
    fun subtitleSummary(): String = when (type) {
        FolderSourceType.LOCAL -> "File Browser"
        FolderSourceType.SMB -> smbConfig?.let {
            val cleanPath = it.path.trim('/', '\\')
            if (cleanPath.isEmpty()) "smb://${it.host}/${it.share}"
            else "smb://${it.host}/${it.share}/$cleanPath"
        } ?: "SMB"
        FolderSourceType.RADIO -> radioConfig?.let { r ->
            buildList {
                add(r.formatStreamBadge())
                if (r.country.isNotBlank()) add(r.country)
            }.joinToString(" · ")
        } ?: "Radio"
    }
}

data class FolderMemory(
    val lastTrackKey: String,
    val lastTrackName: String,
    val positionMs: Long,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatModeOption = RepeatModeOption.ALL,
    val shuffleOrderKeys: List<String> = emptyList(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class TrackItem(
    val key: String,
    val displayName: String,
    val uriString: String,
    val sizeBytes: Long,
    val mimeType: String?,
    val extension: String,
    val isVideo: Boolean,
    val folderId: String,
    val sourceType: FolderSourceType
) {
    val formatBadge: String
        get() {
            val ext = extension.uppercase(Locale.ROOT).ifEmpty {
                mimeType?.substringAfter('/')?.uppercase(Locale.ROOT) ?: "AUDIO"
            }
            return if (isVideo) "$ext · Audio" else ext
        }

    val titleWithoutExt: String
        get() = displayName.substringBeforeLast('.', displayName)
}

object MediaFormats {
    val AUDIO_EXTENSIONS = setOf(
        "flac", "mp3", "m4a", "aac", "ogg", "oga", "opus",
        "wav", "alac", "aif", "aiff", "wma", "ape", "wv", "mka", "amr", "ac3", "eac3", "dts"
    )

    val VIDEO_EXTENSIONS = setOf(
        "mp4", "mkv", "webm", "mov", "m4v", "3gp", "avi", "ts", "mts", "m2ts", "flv", "wmv"
    )

    fun extensionOf(name: String): String {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.lastIndex) return ""
        return name.substring(dot + 1).lowercase(Locale.ROOT)
    }

    fun isSupportedMedia(fileName: String, mimeType: String?): Boolean {
        val ext = extensionOf(fileName)
        if (ext in AUDIO_EXTENSIONS || ext in VIDEO_EXTENSIONS) return true
        val mime = mimeType?.lowercase(Locale.ROOT) ?: return false
        return mime.startsWith("audio/") || mime.startsWith("video/")
    }

    fun isVideoFile(fileName: String, mimeType: String?): Boolean {
        val ext = extensionOf(fileName)
        if (ext in VIDEO_EXTENSIONS) return true
        if (ext in AUDIO_EXTENSIONS) return false
        return mimeType?.lowercase(Locale.ROOT)?.startsWith("video/") == true
    }

    fun formatDuration(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%d:%02d", mins, secs)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }
}

object AppConstants {
    const val MAX_FOLDERS = 12
    const val SCHEME_SMB = "seetone-smb"
}
