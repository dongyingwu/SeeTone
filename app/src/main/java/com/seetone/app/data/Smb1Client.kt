package com.seetone.app.data

import com.seetone.app.model.FolderEntry
import com.seetone.app.model.FolderSourceType
import com.seetone.app.model.MediaFormats
import com.seetone.app.model.SmbConfig
import com.seetone.app.model.TrackItem
import jcifs.CIFSContext
import jcifs.config.PropertyConfiguration
import jcifs.context.BaseContext
import jcifs.smb.NtlmPasswordAuthenticator
import jcifs.smb.SmbAuthException
import jcifs.smb.SmbFile
import jcifs.smb.SmbRandomAccessFile
import java.io.IOException
import java.util.Properties

/**
 * SMB1 / CIFS client powered by jcifs-ng.
 * Handles legacy routers, older NAS devices, and Samba 3 servers using:
 * - Raw unencoded SMB paths (avoids the classic jcifs "%20" directory-not-found bug)
 * - Dual security profiles (standard NTLMv2 SMB1 + legacy NTLMv1/no-ext-security fallback)
 * - Anonymous + explicit "guest" fallback when guest access is requested
 */
object Smb1Client {

    private val standardContext: CIFSContext by lazy {
        buildBaseContext(legacyAuth = false)
    }

    private val legacyContext: CIFSContext by lazy {
        buildBaseContext(legacyAuth = true)
    }

    private fun buildBaseContext(legacyAuth: Boolean): CIFSContext {
        val props = Properties().apply {
            setProperty("jcifs.smb.client.minVersion", "SMB1")
            setProperty("jcifs.smb.client.maxVersion", "SMB1")
            setProperty("jcifs.smb.client.enableSMB2", "false")
            setProperty("jcifs.smb.client.disableSMB1", "false")
            setProperty("jcifs.smb.client.port139.enabled", "true")
            setProperty("jcifs.smb.client.dfs.disabled", "true")
            setProperty("jcifs.smb.client.ipcSigningEnforced", "false")
            setProperty("jcifs.smb.client.signingPreferred", "false")
            setProperty("jcifs.smb.client.signingEnforced", "false")
            setProperty("jcifs.smb.client.useBatching", "false")
            setProperty("jcifs.smb.client.soTimeout", "25000")
            setProperty("jcifs.smb.client.responseTimeout", "25000")
            setProperty("jcifs.smb.client.connTimeout", "10000")
            setProperty("jcifs.resolveOrder", "DNS,LMHOSTS,BCAST")
            if (legacyAuth) {
                setProperty("jcifs.smb.client.useExtendedSecurity", "false")
                setProperty("jcifs.smb.lmCompatibility", "0")
                setProperty("jcifs.smb.client.useNTLMv2", "false")
            } else {
                setProperty("jcifs.smb.client.useExtendedSecurity", "true")
                setProperty("jcifs.smb.lmCompatibility", "3")
            }
        }
        return BaseContext(PropertyConfiguration(props))
    }

    private fun candidateContexts(
        guest: Boolean,
        username: String,
        password: String,
        domain: String
    ): List<CIFSContext> {
        return if (guest) {
            listOf(
                standardContext.withAnonymousCredentials(),
                standardContext.withCredentials(NtlmPasswordAuthenticator("", "guest", "")),
                legacyContext.withAnonymousCredentials(),
                legacyContext.withCredentials(NtlmPasswordAuthenticator("", "guest", ""))
            )
        } else {
            val auth = NtlmPasswordAuthenticator(domain.trim(), username.trim(), password)
            listOf(
                standardContext.withCredentials(auth),
                legacyContext.withCredentials(auth)
            )
        }
    }

    /**
     * Builds an SMB URL preserving spaces and Unicode characters directly,
     * because jcifs-ng treats `%20` literally in file lookups.
     */
    internal fun buildSmbUrl(
        host: String,
        port: Int,
        share: String = "",
        relativePath: String = "",
        isDirectory: Boolean = true
    ): String {
        val cleanHost = host.trim()
        val hostPart = if (port > 0 && port != 445) "$cleanHost:$port" else cleanHost
        val sb = StringBuilder("smb://").append(hostPart).append("/")
        val cleanShare = share.trim().trim('/', '\\')
        if (cleanShare.isNotEmpty()) {
            sb.append(cleanShare).append("/")
        }
        val cleanPath = relativePath.trim().replace('\\', '/').trim('/')
        if (cleanPath.isNotEmpty()) {
            sb.append(cleanPath)
            if (isDirectory) sb.append("/")
        }
        return sb.toString()
    }

    private fun <T> runWithFallback(
        guest: Boolean,
        username: String,
        password: String,
        domain: String,
        block: (CIFSContext) -> T
    ): T {
        val contexts = candidateContexts(guest, username, password, domain)
        var lastError: Throwable? = null
        var authError: SmbAuthException? = null
        for (ctx in contexts) {
            try {
                return block(ctx)
            } catch (e: SmbAuthException) {
                if (authError == null) authError = e
                lastError = e
                // If user supplied credentials and failed auth on standard NTLMv2,
                // still let legacy NTLMv1 context try once before giving up.
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw (authError ?: lastError ?: IOException("SMB1 connection failed"))
    }

    fun listShares(
        host: String,
        port: Int,
        guest: Boolean,
        username: String,
        password: String,
        domain: String
    ): List<String> {
        val url = buildSmbUrl(host, port, isDirectory = true)
        return runWithFallback(guest, username, password, domain) { ctx ->
            SmbFile(url, ctx).use { root ->
                val rawNames: List<String> = runCatching {
                    root.listFiles()?.mapNotNull { it.name?.trim()?.trimEnd('/') }.orEmpty()
                }.getOrElse {
                    // Older routers occasionally fail listFiles() on root but succeed on list()
                    root.list()?.map { it.trim().trimEnd('/') }.orEmpty()
                }
                rawNames
                    .filterNot { SmbClientManager.isHiddenAdminShare(it) }
                    .distinct()
                    .sortedWith(NaturalNameComparator)
            }
        }
    }

    fun browseDirectory(cfg: SmbConfig, password: String): SmbBrowseResult {
        val url = buildSmbUrl(cfg.host, cfg.port, cfg.share, cfg.path, isDirectory = true)
        return runWithFallback(cfg.guest, cfg.username, password, cfg.domain) { ctx ->
            SmbFile(url, ctx).use { dir ->
                val entries = dir.listFiles() ?: emptyArray()
                val subdirs = mutableListOf<String>()
                var mediaCount = 0
                for (entry in entries) {
                    val rawName = entry.name ?: continue
                    val cleanName = rawName.trimEnd('/')
                    if (cleanName == "." || cleanName == ".." || cleanName.isEmpty()) continue
                    if (rawName.endsWith('/') || runCatching { entry.isDirectory }.getOrDefault(false)) {
                        subdirs.add(cleanName)
                    } else if (MediaFormats.isSupportedMedia(cleanName, null)) {
                        mediaCount++
                    }
                }
                SmbBrowseResult(
                    subdirectories = subdirs.sortedWith(NaturalNameComparator),
                    directMediaCount = mediaCount,
                    usedSmb1 = true
                )
            }
        }
    }

    fun listDirectMediaFiles(folder: FolderEntry, password: String): List<TrackItem> {
        val cfg = folder.smbConfig ?: throw IOException("Missing SMB configuration")
        val dirPath = cfg.path.trim().replace('\\', '/').trim('/')
        val url = buildSmbUrl(cfg.host, cfg.port, cfg.share, dirPath, isDirectory = true)

        return runWithFallback(cfg.guest, cfg.username, password, cfg.domain) { ctx ->
            SmbFile(url, ctx).use { dir ->
                val entries = dir.listFiles() ?: emptyArray()
                val items = ArrayList<TrackItem>(entries.size)
                for (entry in entries) {
                    val rawName = entry.name ?: continue
                    val name = rawName.trimEnd('/')
                    if (name == "." || name == ".." || name.isEmpty()) continue
                    if (rawName.endsWith('/') || runCatching { entry.isDirectory }.getOrDefault(false)) continue
                    if (!MediaFormats.isSupportedMedia(name, null)) continue

                    val relPath = if (dirPath.isEmpty()) name else "$dirPath/$name"
                    val size = runCatching { entry.length() }.getOrDefault(0L)
                    items.add(
                        TrackItem(
                            key = "smb:${folder.id}:$relPath",
                            displayName = name,
                            uriString = SmbClientManager.buildTrackUri(folder.id, relPath),
                            sizeBytes = size,
                            mimeType = null,
                            extension = MediaFormats.extensionOf(name),
                            isVideo = MediaFormats.isVideoFile(name, null),
                            folderId = folder.id,
                            sourceType = FolderSourceType.SMB
                        )
                    )
                }
                items.sortedWith(compareBy(NaturalNameComparator) { it.displayName })
            }
        }
    }

    fun openFileForRead(cfg: SmbConfig, password: String, relativePath: String): SmbReadHandle {
        val url = buildSmbUrl(cfg.host, cfg.port, cfg.share, relativePath, isDirectory = false)
        return runWithFallback(cfg.guest, cfg.username, password, cfg.domain) { ctx ->
            val smbFile = SmbFile(url, ctx)
            val size = smbFile.length()
            val raf = SmbRandomAccessFile(smbFile, "r")
            Smb1ReadHandle(smbFile, raf, size)
        }
    }

    private class Smb1ReadHandle(
        private val smbFile: SmbFile,
        private val raf: SmbRandomAccessFile,
        override val fileSize: Long
    ) : SmbReadHandle {
        private var currentPos: Long = 0L

        override fun read(buffer: ByteArray, fileOffset: Long, offset: Int, length: Int): Int {
            if (fileOffset != currentPos) {
                raf.seek(fileOffset)
                currentPos = fileOffset
            }
            val n = raf.read(buffer, offset, length)
            if (n > 0) {
                currentPos += n
            }
            return n
        }

        override fun close() {
            runCatching { raf.close() }
            runCatching { smbFile.close() }
        }
    }
}
