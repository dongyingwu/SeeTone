package com.seetone.app.playback

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.seetone.app.data.SmbClientManager
import com.seetone.app.data.SmbReadHandle
import java.io.IOException

/**
 * Media3 DataSource streaming files directly from SMB1/2/3 shares.
 * Supports arbitrary byte-range seeking for lossless FLAC/ALAC and gapless buffering.
 */
@OptIn(UnstableApi::class)
class SmbDataSource(
    private val context: Context
) : BaseDataSource(/* isNetwork = */ true) {

    private var activeUri: Uri? = null
    private var handle: SmbReadHandle? = null
    private var fileOffset: Long = 0L
    private var bytesRemaining: Long = 0L
    private var opened: Boolean = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val uri = dataSpec.uri
        activeUri = uri

        val openedHandle = try {
            SmbClientManager.openFileForRead(context, uri)
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("SMB open failed: ${e.message}", e)
        }

        handle = openedHandle
        fileOffset = dataSpec.position

        if (fileOffset > openedHandle.fileSize && openedHandle.fileSize >= 0L) {
            closeQuietly()
            throw IOException("Seek position $fileOffset past EOF ${openedHandle.fileSize}")
        }

        val available = (openedHandle.fileSize - fileOffset).coerceAtLeast(0L)
        bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            minOf(dataSpec.length, available)
        } else {
            available
        }

        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT

        val currentHandle = handle ?: return C.RESULT_END_OF_INPUT
        val toRead = minOf(length.toLong(), bytesRemaining).toInt()
        if (toRead <= 0) return C.RESULT_END_OF_INPUT

        val readCount = try {
            currentHandle.read(buffer, fileOffset, offset, toRead)
        } catch (e: Exception) {
            throw IOException("SMB read error: ${e.message}", e)
        }

        if (readCount <= 0) {
            return C.RESULT_END_OF_INPUT
        }

        fileOffset += readCount
        bytesRemaining -= readCount
        bytesTransferred(readCount)
        return readCount
    }

    override fun getUri(): Uri? = activeUri

    override fun close() {
        activeUri = null
        closeQuietly()
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    private fun closeQuietly() {
        val h = handle
        handle = null
        if (h != null) {
            runCatching { h.close() }
        }
    }

    class Factory(private val context: Context) : DataSource.Factory {
        override fun createDataSource(): DataSource = SmbDataSource(context.applicationContext)
    }
}
