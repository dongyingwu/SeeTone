package com.seetone.app

import com.seetone.app.data.RadioBrowserClient
import com.seetone.app.data.RadioStationResult
import com.seetone.app.data.Smb1Client
import com.seetone.app.data.SmbClientManager
import com.seetone.app.data.SmbDiscovery
import com.seetone.app.model.AppConstants
import com.seetone.app.model.MediaFormats
import com.seetone.app.model.RepeatModeOption
import com.seetone.app.ui.MainViewModel
import com.seetone.app.ui.theme.AppThemeOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeeToneUnitTest {

    @Test
    fun themeOptionTogglesDarkAndLightAndMaxSlotsIs12() {
        assertEquals(AppThemeOption.DARK, AppThemeOption.fromId("dark"))
        assertEquals(AppThemeOption.LIGHT, AppThemeOption.fromId("light"))
        assertEquals(AppThemeOption.DARK, AppThemeOption.fromId(null))
        assertEquals(AppThemeOption.DARK, AppThemeOption.fromId("obsidian_gold"))
        assertEquals(AppThemeOption.LIGHT, AppThemeOption.DARK.toggled())
        assertEquals(AppThemeOption.DARK, AppThemeOption.LIGHT.toggled())
        assertFalse(AppThemeOption.LIGHT.isDark)
        assertTrue(AppThemeOption.DARK.isDark)
        assertEquals(12, AppConstants.MAX_FOLDERS)
    }

    @Test
    fun radioFallbackTermsSplitChineseAndEnglish() {
        assertEquals(listOf("上海", "戏曲"), RadioBrowserClient.buildFallbackTerms("上海戏曲"))
        assertEquals(listOf("上海", "戏曲", "曲艺"), RadioBrowserClient.buildFallbackTerms("上海戏曲艺"))
        assertEquals(listOf("san", "francisco", "jazz"), RadioBrowserClient.buildFallbackTerms("san francisco jazz"))
    }

    @Test
    fun radioRankingSurfacesShanghaiOperaFirst() {
        val candidates = listOf(
            RadioStationResult("1", "上海流行音乐广播 动感101", "https://a/1", "aac", 0, "China", "CN", "pop", true, clickCount = 900),
            RadioStationResult("2", "河南戏曲广播", "https://a/2", "aac", 64, "China", "CN", "opera", true, clickCount = 500),
            RadioStationResult("3", "上海戏剧曲艺广播（HLS）", "https://a/3", "aac", 0, "China", "CN", "opera", true, clickCount = 120)
        )
        val ranked = RadioBrowserClient.rankStations("上海戏曲", candidates)
        assertEquals("上海戏剧曲艺广播（HLS）", ranked.first().name)
    }

    @Test
    fun radioStationFormatsBadgeAndConfig() {
        val result = RadioStationResult(
            stationUuid = "uuid-1",
            name = "KQED Public Radio",
            streamUrl = "https://streams.kqed.org/kqedradio",
            codec = "mp3",
            bitrate = 128,
            country = "United States",
            countryCode = "US",
            tags = "news,public radio",
            isHls = false
        )
        assertEquals("MP3 · 128k · US", result.subtitleBadge)
        assertEquals("MP3 · 128k", result.toConfig().formatStreamBadge())
        assertEquals("US", result.toConfig().country)
    }

    @Test
    fun repeatModeIncludesFolderLoopAndSongLoop() {
        assertEquals(listOf(RepeatModeOption.OFF, RepeatModeOption.ALL, RepeatModeOption.ONE), RepeatModeOption.entries)
    }

    @Test
    fun smb1UrlPreservesRawPathsAndPortsCleanly() {
        assertEquals(
            "smb://192.168.1.5/Music/My Album/track 1.flac",
            Smb1Client.buildSmbUrl("192.168.1.5", 445, "Music", "My Album/track 1.flac", isDirectory = false)
        )
        assertEquals(
            "smb://192.168.1.5/音乐/无损专辑/",
            Smb1Client.buildSmbUrl("192.168.1.5", 445, "音乐", "无损专辑", isDirectory = true)
        )
        assertEquals(
            "smb://192.168.1.5:139/Share/",
            Smb1Client.buildSmbUrl("192.168.1.5", 139, "Share", "", isDirectory = true)
        )
        assertEquals(
            "smb://192.168.1.5/",
            Smb1Client.buildSmbUrl("192.168.1.5", 445, isDirectory = true)
        )
    }

    @Test
    fun parseNetBiosNodeStatusPrefersFileServerName() {
        val header = ByteArray(56)
        val count = byteArrayOf(2)
        // Entry 1: WORKGROUP (group flag 0x8000)
        val entry1 = "WORKGROUP      ".toByteArray(Charsets.US_ASCII) + byteArrayOf(0x00, 0x80.toByte(), 0x00)
        // Entry 2: MY-NAS (file server suffix 0x20, unique)
        val entry2 = "MY-NAS         ".toByteArray(Charsets.US_ASCII) + byteArrayOf(0x20, 0x04, 0x00)
        val packet = header + count + entry1 + entry2
        assertEquals("MY-NAS", SmbDiscovery.parseNetBiosNodeStatusName(packet, packet.size))
    }

    @Test
    fun parseNetBiosNodeStatusReturnsNullOnTruncatedPacket() {
        assertNull(SmbDiscovery.parseNetBiosNodeStatusName(ByteArray(20), 20))
    }

    @Test
    fun hiddenAdminSharesFilteredOut() {
        assertTrue(SmbClientManager.isHiddenAdminShare("IPC$"))
        assertTrue(SmbClientManager.isHiddenAdminShare("ADMIN$"))
        assertTrue(SmbClientManager.isHiddenAdminShare("C$"))
        assertTrue(SmbClientManager.isHiddenAdminShare("   "))
        assertFalse(SmbClientManager.isHiddenAdminShare("Music"))
        assertFalse(SmbClientManager.isHiddenAdminShare("Media"))
    }

    @Test
    fun mediaFormatsRecognizeAudioAndVideo() {
        assertTrue(MediaFormats.isSupportedMedia("album.alac", null))
        assertTrue(MediaFormats.isSupportedMedia("song.flac", null))
        assertTrue(MediaFormats.isSupportedMedia("song.m4a", null))
        assertTrue(MediaFormats.isSupportedMedia("song.opus", null))
        assertTrue(MediaFormats.isSupportedMedia("clip.mp4", null))
        assertTrue(MediaFormats.isVideoFile("clip.mp4", null))
        assertTrue(MediaFormats.isVideoFile("concert.mkv", null))
        assertFalse(MediaFormats.isVideoFile("track.alac", null))
        assertFalse(MediaFormats.isSupportedMedia("cover.jpg", "image/jpeg"))
        assertFalse(MediaFormats.isSupportedMedia("notes.txt", "text/plain"))
    }

    @Test
    fun formatDurationFormatsMinutesAndHours() {
        assertEquals("0:05", MediaFormats.formatDuration(5_000L))
        assertEquals("3:42", MediaFormats.formatDuration(222_000L))
        assertEquals("1:05:09", MediaFormats.formatDuration(3_909_000L))
    }

    @Test
    fun trueShuffleContainsEveryTrackOnceWithAnchorFirst() {
        val keys = (1..20).map { "track_$it" }
        val shuffled = MainViewModel.buildTrueShuffleOrder(keys, firstKey = "track_7")
        assertEquals(20, shuffled.size)
        assertEquals("track_7", shuffled.first())
        assertEquals(keys.toSet(), shuffled.toSet())
    }

    @Test
    fun reconcileShuffleRemovesMissingAndAppendsNew() {
        val current = listOf("a", "b", "c", "d", "e")
        val saved = listOf("c", "deleted_track", "a", "b")
        val reconciled = MainViewModel.reconcileShuffleOrder(current, saved, anchorKey = "c")
        assertEquals(listOf("c", "a", "b"), reconciled.take(3))
        assertEquals(setOf("d", "e"), reconciled.drop(3).toSet())
        assertEquals(5, reconciled.size)
    }
}
