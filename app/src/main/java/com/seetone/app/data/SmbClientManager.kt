package com.seetone.app.data

import android.content.Context
import android.net.Uri
import com.seetone.app.model.AppConstants
import com.seetone.app.model.FolderEntry
import com.seetone.app.model.FolderSourceType
import com.seetone.app.model.MediaFormats
import com.seetone.app.model.SmbConfig
import com.seetone.app.model.TrackItem
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig as SmbjConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File
import com.rapid7.client.dcerpc.mssrvs.ServerService
import com.rapid7.client.dcerpc.transport.SMBTransportFactories
import java.io.IOException
import java.util.EnumSet
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

interface SmbReadHandle {
    val fileSize: Long
    fun read(buffer: ByteArray, fileOffset: Long, offset: Int, length: Int): Int
    fun close()
}

private class Smb2ReadHandle(
    private val file: File,
    override val fileSize: Long
) : SmbReadHandle {
    override fun read(buffer: ByteArray, fileOffset: Long, offset: Int, length: Int): Int {
        return file.read(buffer, fileOffset, offset, length)
    }

    override fun close() {
        runCatching { file.close() }
    }
}

data class SmbUriInfo(
    val folderId: String,
    val relativePath: String
)

data class SmbBrowseResult(
    val subdirectories: List<String>,
    val directMediaCount: Int,
    val usedSmb1: Boolean = false
)

data class SmbShareListResult(
    val shares: List<String>,
    val usedSmb1: Boolean
)

/**
 * Unified SMB client supporting SMB2/3 (via smbj) with automatic SMB1/CIFS fallback (via jcifs-ng).
 * Remembers SMB1 hosts in memory and honors [SmbConfig.preferSmb1] so legacy shares connect fast.
 * Uses direct-child-only listing (never recurses into subfolders).
 */
object SmbClientManager {

    private val client by lazy {
        val cfg = SmbjConfig.builder()
            .withTimeout(10, TimeUnit.SECONDS)
            .withSoTimeout(25, TimeUnit.SECONDS)
            .withReadTimeout(25, TimeUnit.SECONDS)
            .withWriteTimeout(10, TimeUnit.SECONDS)
            .withMultiProtocolNegotiate(true)
            .build()
        SMBClient(cfg)
    }

    private data class CachedShare(
        val cacheKey: String,
        val connection: Connection,
        val session: Session,
        val share: DiskShare
    ) {
        fun isAlive(): Boolean = runCatching {
            connection.isConnected && share.isConnected
        }.getOrDefault(false)

        fun closeQuietly() {
            runCatching { share.close() }
            runCatching { session.close() }
            runCatching { connection.close() }
        }
    }

    private val lock = Any()
    private val shareCache = mutableMapOf<String, CachedShare>()
    private val smb1HostCache = ConcurrentHashMap<String, Boolean>()

    private fun hostKey(host: String, port: Int): String = "${host.trim().lowercase()}:$port"

    fun isKnownSmb1Host(host: String, port: Int): Boolean = smb1HostCache[hostKey(host, port)] == true

    fun markHostAsSmb1(host: String, port: Int, isSmb1: Boolean) {
        if (isSmb1) {
            smb1HostCache[hostKey(host, port)] = true
        } else {
            smb1HostCache.remove(hostKey(host, port))
        }
    }

    private fun shouldTrySmb1First(host: String, port: Int, preferSmb1: Boolean): Boolean {
        return preferSmb1 || port == 139 || isKnownSmb1Host(host, port)
    }

    private fun isLikelyAuthError(error: Throwable): Boolean {
        var cur: Throwable? = error
        while (cur != null) {
            val msg = cur.message?.uppercase().orEmpty()
            if (msg.contains("STATUS_LOGON_FAILURE") ||
                msg.contains("STATUS_WRONG_PASSWORD") ||
                msg.contains("STATUS_ACCOUNT_LOCKED") ||
                msg.contains("STATUS_ACCESS_DENIED") ||
                msg.contains("LOGON FAILURE") ||
                msg.contains("ACCESS IS DENIED")
            ) {
                return true
            }
            cur = cur.cause
        }
        return false
    }

    fun buildTrackUri(folderId: String, relativePath: String): String {
        val normalized = relativePath.replace('\\', '/').trimStart('/')
        return Uri.Builder()
            .scheme(AppConstants.SCHEME_SMB)
            .authority(folderId)
            .appendEncodedPath(Uri.encode(normalized, "/"))
            .build()
            .toString()
    }

    fun parseTrackUri(uri: Uri): SmbUriInfo? {
        if (uri.scheme != AppConstants.SCHEME_SMB) return null
        val folderId = uri.authority?.takeIf { it.isNotBlank() } ?: return null
        val path = uri.path?.trimStart('/')?.takeIf { it.isNotBlank() } ?: return null
        return SmbUriInfo(folderId = folderId, relativePath = path)
    }

    fun normalizeSharePath(path: String): String {
        return path.trim().replace('/', '\\').trim('\\')
    }

    fun isHiddenAdminShare(shareName: String): Boolean {
        val trimmed = shareName.trim()
        return trimmed.isEmpty() || trimmed.endsWith("$")
    }

    fun listShares(
        host: String,
        port: Int = 445,
        guest: Boolean,
        username: String = "",
        password: String = "",
        domain: String = "",
        preferSmb1: Boolean = false
    ): SmbShareListResult {
        if (shouldTrySmb1First(host, port, preferSmb1)) {
            val shares = Smb1Client.listShares(host, port, guest, username, password, domain)
            markHostAsSmb1(host, port, true)
            return SmbShareListResult(shares, usedSmb1 = true)
        }

        val smb2Error: Throwable = try {
            val shares = listSharesSmb2(host, port, guest, username, password, domain)
            return SmbShareListResult(shares, usedSmb1 = false)
        } catch (e: Exception) {
            if (isLikelyAuthError(e)) throw e
            e
        }

        // Fallback to SMB1 (legacy routers / NAS / older Windows).
        // Surface the SMB1 error directly when it's an auth/permission issue instead of hiding it.
        return try {
            val shares = Smb1Client.listShares(host, port, guest, username, password, domain)
            markHostAsSmb1(host, port, true)
            SmbShareListResult(shares, usedSmb1 = true)
        } catch (smb1Error: Exception) {
            if (isLikelyAuthError(smb1Error)) throw smb1Error
            throw IOException(
                "SMB2: ${smb2Error.message ?: "failed"} | SMB1: ${smb1Error.message ?: "failed"}",
                smb1Error
            )
        }
    }

    private fun listSharesSmb2(
        host: String,
        port: Int,
        guest: Boolean,
        username: String,
        password: String,
        domain: String
    ): List<String> {
        val connection = client.connect(host.trim(), port)
        try {
            val auth = if (guest) {
                AuthenticationContext.anonymous()
            } else {
                AuthenticationContext(username.trim(), password.toCharArray(), domain.trim())
            }
            val session = connection.authenticate(auth)
            try {
                val transport = SMBTransportFactories.SRVSVC.getTransport(session)
                val serverService = ServerService(transport)
                val shares = serverService.shares0
                return shares
                    .mapNotNull { it.netName?.trim() }
                    .filterNot(::isHiddenAdminShare)
                    .distinct()
                    .sortedWith(NaturalNameComparator)
            } finally {
                runCatching { session.close() }
            }
        } finally {
            runCatching { connection.close() }
        }
    }

    fun browseDirectory(cfg: SmbConfig, password: String): SmbBrowseResult {
        if (shouldTrySmb1First(cfg.host, cfg.port, cfg.preferSmb1)) {
            val res = Smb1Client.browseDirectory(cfg, password)
            markHostAsSmb1(cfg.host, cfg.port, true)
            return res.copy(usedSmb1 = true)
        }

        val smb2Error: Throwable = try {
            return browseDirectorySmb2(cfg, password).copy(usedSmb1 = false)
        } catch (e: Exception) {
            if (isLikelyAuthError(e)) throw e
            e
        }

        return try {
            val res = Smb1Client.browseDirectory(cfg, password)
            markHostAsSmb1(cfg.host, cfg.port, true)
            res.copy(usedSmb1 = true)
        } catch (smb1Error: Exception) {
            if (isLikelyAuthError(smb1Error)) throw smb1Error
            throw IOException(
                "SMB2: ${smb2Error.message ?: "failed"} | SMB1: ${smb1Error.message ?: "failed"}",
                smb1Error
            )
        }
    }

    private fun browseDirectorySmb2(cfg: SmbConfig, password: String): SmbBrowseResult {
        val cache = openNewShare("browse_${System.nanoTime()}", cfg, password)
        return try {
            val dirPath = normalizeSharePath(cfg.path)
            val entries = cache.share.list(dirPath)
            val dirs = mutableListOf<String>()
            var mediaCount = 0
            for (info in entries) {
                val name = info.fileName ?: continue
                if (name == "." || name == "..") continue
                val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                if (isDir) {
                    dirs.add(name)
                } else if (MediaFormats.isSupportedMedia(name, null)) {
                    mediaCount++
                }
            }
            SmbBrowseResult(
                subdirectories = dirs.sortedWith(NaturalNameComparator),
                directMediaCount = mediaCount,
                usedSmb1 = false
            )
        } finally {
            cache.closeQuietly()
        }
    }

    fun listDirectMediaFiles(
        folder: FolderEntry,
        password: String
    ): List<TrackItem> {
        val cfg = folder.smbConfig ?: throw IOException("Missing SMB configuration")
        if (shouldTrySmb1First(cfg.host, cfg.port, cfg.preferSmb1)) {
            val items = Smb1Client.listDirectMediaFiles(folder, password)
            markHostAsSmb1(cfg.host, cfg.port, true)
            return items
        }

        val smb2Error: Throwable = try {
            return listDirectMediaFilesSmb2(folder, cfg, password)
        } catch (e: Exception) {
            if (isLikelyAuthError(e)) throw e
            e
        }

        return try {
            val items = Smb1Client.listDirectMediaFiles(folder, password)
            markHostAsSmb1(cfg.host, cfg.port, true)
            items
        } catch (smb1Error: Exception) {
            if (isLikelyAuthError(smb1Error)) throw smb1Error
            throw IOException(
                "SMB2: ${smb2Error.message ?: "failed"} | SMB1: ${smb1Error.message ?: "failed"}",
                smb1Error
            )
        }
    }

    private fun listDirectMediaFilesSmb2(
        folder: FolderEntry,
        cfg: SmbConfig,
        password: String
    ): List<TrackItem> {
        val share = getOrOpenShare(folder.id, cfg, password)
        val dirPath = normalizeSharePath(cfg.path)
        val entries = try {
            share.list(dirPath)
        } catch (e: Exception) {
            invalidate(folder.id)
            val fresh = getOrOpenShare(folder.id, cfg, password)
            fresh.list(dirPath)
        }

        val items = ArrayList<TrackItem>(entries.size)
        for (info in entries) {
            val name = info.fileName ?: continue
            if (name == "." || name == "..") continue
            val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
            if (isDir) continue
            if (!MediaFormats.isSupportedMedia(name, null)) continue

            val relPath = if (dirPath.isEmpty()) name else "$dirPath/$name".replace('\\', '/')
            val key = "smb:${folder.id}:$relPath"
            val ext = MediaFormats.extensionOf(name)
            items.add(
                TrackItem(
                    key = key,
                    displayName = name,
                    uriString = buildTrackUri(folder.id, relPath),
                    sizeBytes = info.endOfFile,
                    mimeType = null,
                    extension = ext,
                    isVideo = MediaFormats.isVideoFile(name, null),
                    folderId = folder.id,
                    sourceType = FolderSourceType.SMB
                )
            )
        }
        return items.sortedWith(compareBy(NaturalNameComparator) { it.displayName })
    }

    fun openFileForRead(context: Context, uri: Uri): SmbReadHandle {
        val info = parseTrackUri(uri) ?: throw IOException("Invalid SMB URI: $uri")
        val folder = FolderStore.loadFolders(context).firstOrNull { it.id == info.folderId }
            ?: throw IOException("SMB folder not found: ${info.folderId}")
        val cfg = folder.smbConfig ?: throw IOException("Missing SMB config for ${folder.displayName}")
        val password = SecretStore.getSmbPassword(context, folder.id)

        if (shouldTrySmb1First(cfg.host, cfg.port, cfg.preferSmb1)) {
            val handle = Smb1Client.openFileForRead(cfg, password, info.relativePath)
            markHostAsSmb1(cfg.host, cfg.port, true)
            return handle
        }

        val smbPath = normalizeSharePath(info.relativePath)
        val smb2Error: Throwable = try {
            return try {
                openHandleOnShare(getOrOpenShare(folder.id, cfg, password), smbPath)
            } catch (e: Exception) {
                invalidate(folder.id)
                openHandleOnShare(getOrOpenShare(folder.id, cfg, password), smbPath)
            }
        } catch (e: Exception) {
            if (isLikelyAuthError(e)) throw e
            e
        }

        return try {
            val handle = Smb1Client.openFileForRead(cfg, password, info.relativePath)
            markHostAsSmb1(cfg.host, cfg.port, true)
            handle
        } catch (smb1Error: Exception) {
            if (isLikelyAuthError(smb1Error)) throw smb1Error
            throw IOException(
                "SMB2: ${smb2Error.message ?: "failed"} | SMB1: ${smb1Error.message ?: "failed"}",
                smb1Error
            )
        }
    }

    private fun openHandleOnShare(share: DiskShare, smbPath: String): SmbReadHandle {
        val file = share.openFile(
            smbPath,
            EnumSet.of(AccessMask.FILE_READ_DATA, AccessMask.FILE_READ_ATTRIBUTES),
            null,
            EnumSet.of(SMB2ShareAccess.FILE_SHARE_READ, SMB2ShareAccess.FILE_SHARE_WRITE),
            SMB2CreateDisposition.FILE_OPEN,
            null
        )
        val size = file.fileInformation.standardInformation.endOfFile
        return Smb2ReadHandle(file = file, fileSize = size)
    }

    private fun getOrOpenShare(folderId: String, cfg: SmbConfig, password: String): DiskShare {
        val key = buildCacheKey(cfg, password)
        synchronized(lock) {
            val existing = shareCache[folderId]
            if (existing != null && existing.cacheKey == key && existing.isAlive()) {
                return existing.share
            }
            existing?.closeQuietly()
            shareCache.remove(folderId)

            val fresh = openNewShare(key, cfg, password)
            shareCache[folderId] = fresh
            return fresh.share
        }
    }

    private fun openNewShare(cacheKey: String, cfg: SmbConfig, password: String): CachedShare {
        val connection = client.connect(cfg.host.trim(), cfg.port)
        val auth = if (cfg.guest) {
            AuthenticationContext.anonymous()
        } else {
            AuthenticationContext(
                cfg.username.trim(),
                password.toCharArray(),
                cfg.domain.trim()
            )
        }
        val session = try {
            connection.authenticate(auth)
        } catch (e: Exception) {
            runCatching { connection.close() }
            throw IOException(e.message ?: "SMB authentication failed", e)
        }
        val share = try {
            val connected = session.connectShare(cfg.share.trim())
            connected as? DiskShare ?: throw IOException("Share '${cfg.share}' is not a disk share")
        } catch (e: Exception) {
            runCatching { session.close() }
            runCatching { connection.close() }
            throw IOException(e.message ?: "Failed to open SMB share '${cfg.share}'", e)
        }
        return CachedShare(cacheKey, connection, session, share)
    }

    fun invalidate(folderId: String) {
        synchronized(lock) {
            shareCache.remove(folderId)?.closeQuietly()
        }
    }

    fun closeAll() {
        synchronized(lock) {
            shareCache.values.forEach { it.closeQuietly() }
            shareCache.clear()
        }
    }

    private fun buildCacheKey(cfg: SmbConfig, password: String): String {
        return "${cfg.host}|${cfg.port}|${cfg.share}|${cfg.username}|${cfg.domain}|${cfg.guest}|${password.hashCode()}"
    }
}
