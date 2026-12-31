package com.seetone.app.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.seetone.app.model.FolderEntry
import com.seetone.app.model.FolderSourceType
import com.seetone.app.model.MediaFormats
import com.seetone.app.model.TrackItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Scans ONLY direct files in a folder (subfolders are strictly ignored)
 * across File Browser (SAF, including Google Drive) and SMB shares.
 * Results are always ordered using [NaturalNameComparator] (so p2 < p10).
 */
object FolderScanner {

    suspend fun scanDirectFiles(context: Context, folder: FolderEntry): Result<List<TrackItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                when (folder.type) {
                    FolderSourceType.LOCAL -> scanLocalTree(context, folder)
                    FolderSourceType.SMB -> {
                        val pw = SecretStore.getSmbPassword(context, folder.id)
                        SmbClientManager.listDirectMediaFiles(folder, pw)
                    }
                    FolderSourceType.RADIO -> {
                        val r = folder.radioConfig ?: throw IOException("Missing radio configuration")
                        listOf(
                            TrackItem(
                                key = "radio:${folder.id}",
                                displayName = folder.displayName,
                                uriString = r.streamUrl,
                                sizeBytes = 0L,
                                mimeType = if (r.isHls) "application/x-mpegURL" else "audio/*",
                                extension = r.codec.lowercase().ifEmpty { "live" },
                                isVideo = false,
                                folderId = folder.id,
                                sourceType = FolderSourceType.RADIO
                            )
                        )
                    }
                }
            }
        }

    private fun scanLocalTree(context: Context, folder: FolderEntry): List<TrackItem> {
        val treeUriStr = folder.localTreeUri ?: throw IOException("Missing local folder URI")
        val treeUri = Uri.parse(treeUriStr)
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootDocId)

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )

        val items = mutableListOf<TrackItem>()
        val cursor = context.contentResolver.query(childrenUri, projection, null, null, null)
            ?: throw IOException("Cannot read local folder (permission may have been revoked)")

        cursor.use { c ->
            val idIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

            while (c.moveToNext()) {
                val docId = if (idIdx >= 0) c.getString(idIdx) else continue
                val name = if (nameIdx >= 0) c.getString(nameIdx) else continue
                val mime = if (mimeIdx >= 0) c.getString(mimeIdx) else null
                val size = if (sizeIdx >= 0 && !c.isNull(sizeIdx)) c.getLong(sizeIdx) else 0L

                // Ignore subfolders completely
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                if (!MediaFormats.isSupportedMedia(name, mime)) continue

                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                items.add(
                    TrackItem(
                        key = "local:${folder.id}:$docId",
                        displayName = name,
                        uriString = docUri.toString(),
                        sizeBytes = size,
                        mimeType = mime,
                        extension = MediaFormats.extensionOf(name),
                        isVideo = MediaFormats.isVideoFile(name, mime),
                        folderId = folder.id,
                        sourceType = FolderSourceType.LOCAL
                    )
                )
            }
        }
        return items.sortedWith(compareBy(NaturalNameComparator) { it.displayName })
    }
}
