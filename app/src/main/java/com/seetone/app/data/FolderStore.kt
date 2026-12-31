package com.seetone.app.data

import android.content.Context
import com.seetone.app.model.AppConstants
import com.seetone.app.model.FolderEntry
import com.seetone.app.model.FolderMemory
import com.seetone.app.model.FolderSourceType
import com.seetone.app.model.RadioStationConfig
import com.seetone.app.model.RepeatModeOption
import com.seetone.app.model.SmbConfig
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persists up to 10 folders (File Browser / SMB), per-folder playback memory,
 * and UI language preference. Uses Android's built-in org.json with zero extra deps.
 */
object FolderStore {

    private const val PREFS_NAME = "seetone_store"
    private const val KEY_FOLDERS = "folders_json"
    private const val KEY_LANGUAGE = "ui_language"
    private const val KEY_THEME = "ui_theme"
    private const val KEY_SMB_HOSTS = "smb_saved_hosts_json"

    data class SavedSmbHost(
        val host: String,
        val port: Int,
        val username: String,
        val domain: String,
        val guest: Boolean,
        val preferSmb1: Boolean,
        val lastShare: String = "",
        val lastPath: String = ""
    )

    fun saveSmbHost(context: Context, info: SavedSmbHost) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val map = runCatching {
            val raw = prefs.getString(KEY_SMB_HOSTS, null)
            if (raw.isNullOrBlank()) JSONObject() else JSONObject(raw)
        }.getOrDefault(JSONObject())
        map.put(
            info.host.trim().lowercase(),
            JSONObject().apply {
                put("host", info.host.trim())
                put("port", info.port)
                put("username", info.username.trim())
                put("domain", info.domain.trim())
                put("guest", info.guest)
                put("preferSmb1", info.preferSmb1)
                put("lastShare", info.lastShare)
                put("lastPath", info.lastPath)
            }
        )
        prefs.edit().putString(KEY_SMB_HOSTS, map.toString()).apply()
    }

    fun getSavedSmbHost(context: Context, host: String): SavedSmbHost? {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SMB_HOSTS, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw).optJSONObject(host.trim().lowercase()) ?: return@runCatching null
            SavedSmbHost(
                host = obj.optString("host", host.trim()),
                port = obj.optInt("port", 445).takeIf { it in 1..65535 } ?: 445,
                username = obj.optString("username", ""),
                domain = obj.optString("domain", ""),
                guest = obj.optBoolean("guest", false),
                preferSmb1 = obj.optBoolean("preferSmb1", false),
                lastShare = obj.optString("lastShare", ""),
                lastPath = obj.optString("lastPath", "")
            )
        }.getOrNull()
    }

    fun loadTheme(context: Context): String? {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_THEME, null)
    }

    fun saveTheme(context: Context, themeId: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME, themeId)
            .apply()
    }

    fun loadLanguage(context: Context): String? {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE, null)
    }

    fun saveLanguage(context: Context, code: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, code)
            .apply()
    }

    fun loadFolders(context: Context): List<FolderEntry> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_FOLDERS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    parseFolder(obj)?.let(::add)
                }
            }.take(AppConstants.MAX_FOLDERS)
        }.getOrDefault(emptyList())
    }

    fun saveFolders(context: Context, folders: List<FolderEntry>) {
        val arr = JSONArray()
        folders.take(AppConstants.MAX_FOLDERS).forEach { folder ->
            arr.put(serializeFolder(folder))
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FOLDERS, arr.toString())
            .apply()
    }

    @Synchronized
    fun updateFolderMemory(context: Context, folderId: String, memory: FolderMemory?) {
        val folders = loadFolders(context)
        val idx = folders.indexOfFirst { it.id == folderId }
        if (idx < 0) return
        val updated = folders.toMutableList()
        updated[idx] = updated[idx].copy(memory = memory)
        saveFolders(context, updated)
    }

    @Synchronized
    fun updateFolderTrackCount(context: Context, folderId: String, count: Int) {
        val folders = loadFolders(context)
        val idx = folders.indexOfFirst { it.id == folderId }
        if (idx < 0) return
        val updated = folders.toMutableList()
        updated[idx] = updated[idx].copy(cachedTrackCount = count)
        saveFolders(context, updated)
    }

    @Synchronized
    fun clearFolderMemory(context: Context, folderId: String) {
        updateFolderMemory(context, folderId, null)
    }

    private fun serializeFolder(f: FolderEntry): JSONObject = JSONObject().apply {
        put("id", f.id)
        put("displayName", f.displayName)
        put("type", f.type.name)
        f.localTreeUri?.let { put("localTreeUri", it) }
        f.cachedTrackCount?.let { put("cachedTrackCount", it) }
        f.smbConfig?.let { smb ->
            put(
                "smbConfig",
                JSONObject().apply {
                    put("host", smb.host)
                    put("port", smb.port)
                    put("share", smb.share)
                    put("path", smb.path)
                    put("username", smb.username)
                    put("domain", smb.domain)
                    put("guest", smb.guest)
                    put("preferSmb1", smb.preferSmb1)
                }
            )
        }
        f.radioConfig?.let { r ->
            put(
                "radioConfig",
                JSONObject().apply {
                    put("stationUuid", r.stationUuid)
                    put("streamUrl", r.streamUrl)
                    put("codec", r.codec)
                    put("bitrate", r.bitrate)
                    put("country", r.country)
                    put("tags", r.tags)
                    put("isHls", r.isHls)
                }
            )
        }
        f.memory?.let { mem ->
            put(
                "memory",
                JSONObject().apply {
                    put("lastTrackKey", mem.lastTrackKey)
                    put("lastTrackName", mem.lastTrackName)
                    put("positionMs", mem.positionMs)
                    put("shuffleEnabled", mem.shuffleEnabled)
                    put("repeatMode", mem.repeatMode.name)
                    put("updatedAtMs", mem.updatedAtMs)
                    val orderArr = JSONArray()
                    mem.shuffleOrderKeys.forEach { orderArr.put(it) }
                    put("shuffleOrderKeys", orderArr)
                }
            )
        }
    }

    private fun parseFolder(obj: JSONObject): FolderEntry? {
        val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
        val displayName = obj.optString("displayName").takeIf { it.isNotBlank() } ?: return null
        val type = runCatching {
            FolderSourceType.valueOf(obj.optString("type"))
        }.getOrNull() ?: return null

        val localTreeUri = obj.optString("localTreeUri").takeIf { it.isNotBlank() }
        val cachedCount = if (obj.has("cachedTrackCount") && !obj.isNull("cachedTrackCount")) {
            obj.optInt("cachedTrackCount")
        } else {
            null
        }

        val smbConfig = obj.optJSONObject("smbConfig")?.let { s ->
            val host = s.optString("host")
            val share = s.optString("share")
            if (host.isBlank() || share.isBlank()) null
            else SmbConfig(
                host = host,
                port = s.optInt("port", 445).takeIf { it in 1..65535 } ?: 445,
                share = share,
                path = s.optString("path", ""),
                username = s.optString("username", ""),
                domain = s.optString("domain", ""),
                guest = s.optBoolean("guest", false),
                preferSmb1 = s.optBoolean("preferSmb1", false)
            )
        }

        val radioConfig = obj.optJSONObject("radioConfig")?.let { r ->
            val streamUrl = r.optString("streamUrl")
            if (streamUrl.isBlank()) null
            else RadioStationConfig(
                stationUuid = r.optString("stationUuid", ""),
                streamUrl = streamUrl,
                codec = r.optString("codec", ""),
                bitrate = r.optInt("bitrate", 0),
                country = r.optString("country", ""),
                tags = r.optString("tags", ""),
                isHls = r.optBoolean("isHls", false)
            )
        }

        val memory = obj.optJSONObject("memory")?.let { m ->
            val lastKey = m.optString("lastTrackKey")
            val lastName = m.optString("lastTrackName")
            if (lastKey.isBlank()) null
            else {
                val repeat = runCatching {
                    RepeatModeOption.valueOf(m.optString("repeatMode", RepeatModeOption.ALL.name))
                }.getOrDefault(RepeatModeOption.ALL)
                val orderList = buildList {
                    val orderArr = m.optJSONArray("shuffleOrderKeys")
                    if (orderArr != null) {
                        for (i in 0 until orderArr.length()) {
                            orderArr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                        }
                    }
                }
                FolderMemory(
                    lastTrackKey = lastKey,
                    lastTrackName = lastName,
                    positionMs = m.optLong("positionMs", 0L).coerceAtLeast(0L),
                    shuffleEnabled = m.optBoolean("shuffleEnabled", false),
                    repeatMode = repeat,
                    shuffleOrderKeys = orderList,
                    updatedAtMs = m.optLong("updatedAtMs", System.currentTimeMillis())
                )
            }
        }

        return FolderEntry(
            id = id,
            displayName = displayName,
            type = type,
            localTreeUri = localTreeUri,
            smbConfig = smbConfig,
            radioConfig = radioConfig,
            cachedTrackCount = cachedCount,
            memory = memory
        )
    }
}
