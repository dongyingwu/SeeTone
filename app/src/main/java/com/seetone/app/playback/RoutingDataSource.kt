package com.seetone.app.playback

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import com.seetone.app.model.AppConstants

/**
 * Routes Media3 requests between:
 * - seetone-smb:// -> [SmbDataSource]
 * - everything else (content://, file://, http(s)://) -> [DefaultDataSource]
 */
@OptIn(UnstableApi::class)
class RoutingDataSource(
    context: Context
) : DataSource {

    private val defaultSource = DefaultDataSource.Factory(context).createDataSource()
    private val smbSource = SmbDataSource(context)
    private val listeners = mutableListOf<TransferListener>()
    private var activeSource: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        listeners.add(transferListener)
        defaultSource.addTransferListener(transferListener)
        smbSource.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val target = when (dataSpec.uri.scheme) {
            AppConstants.SCHEME_SMB -> smbSource
            else -> defaultSource
        }
        activeSource = target
        return target.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        return activeSource?.read(buffer, offset, length)
            ?: throw IllegalStateException("DataSource not opened")
    }

    override fun getUri(): Uri? = activeSource?.uri

    override fun getResponseHeaders(): Map<String, List<String>> {
        return activeSource?.responseHeaders ?: emptyMap()
    }

    override fun close() {
        val source = activeSource
        activeSource = null
        source?.close()
    }

    class Factory(private val context: Context) : DataSource.Factory {
        override fun createDataSource(): DataSource = RoutingDataSource(context.applicationContext)
    }
}
