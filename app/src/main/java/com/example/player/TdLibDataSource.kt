package com.example.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.example.data.telegram.TelegramClientManager
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.TdApi
import java.io.IOException
import java.io.RandomAccessFile
import kotlin.math.min

@OptIn(UnstableApi::class)
class TdLibDataSource(
    private val clientManager: TelegramClientManager
) : BaseDataSource(/* isNetwork = */ true) {

    private var dataSpec: DataSpec? = null
    private var fileId: Int = -1
    private var currentPosition: Long = 0L
    private var bytesRemaining: Long = 0L
    private var totalFileSize: Long = -1L
    private var localFile: RandomAccessFile? = null
    private var localPath: String? = null

    @Volatile
    private var closed = false
    private val STREAM_CHUNK_LIMIT = 24L * 1024L * 1024L

    override fun open(dataSpec: DataSpec): Long {
        this.dataSpec = dataSpec
        this.closed = false
        this.currentPosition = dataSpec.position

        val parsedId = dataSpec.uri.lastPathSegment?.toIntOrNull()
            ?: throw IOException("Invalid TDLib URI: ${dataSpec.uri}")
        this.fileId = parsedId

        transferInitializing(dataSpec)

        val file = runBlocking {
            clientManager.send(TdApi.GetFile(parsedId)).getOrNull()
        } ?: throw IOException("Unable to retrieve Telegram file metadata ($parsedId)")

        val resolvedSize = file.expectedSize.takeIf { it > 0L } ?: file.size
        totalFileSize = resolvedSize
        localPath = file.local?.path?.takeIf { it.isNotBlank() }

        bytesRemaining = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            totalFileSize > 0L -> (totalFileSize - currentPosition).coerceAtLeast(0L)
            else -> C.LENGTH_UNSET.toLong()
        }

        if (file.local?.isDownloadingCompleted != true) {
            clientManager.sendFireAndForget(
                TdApi.DownloadFile(parsedId, 32, currentPosition, STREAM_CHUNK_LIMIT, false)
            )
        }

        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        if (closed) throw IOException("TdLibDataSource closed")

        val maxToRead = if (bytesRemaining == C.LENGTH_UNSET.toLong()) {
            length
        } else {
            min(length.toLong(), bytesRemaining).toInt()
        }

        val deadlineMs = System.currentTimeMillis() + 30_000L
        var lastDownloadKickMs = 0L

        while (!closed) {
            val cached = clientManager.getCachedFileState(fileId)
            if (cached?.localPath != null && localPath == null) {
                localPath = cached.localPath
            }

            // Fast path: read directly from TDLib's local file when offset is available locally
            val directRead = tryReadFromLocalDisk(buffer, offset, maxToRead, cached)
            if (directRead > 0) {
                currentPosition += directRead
                if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
                    bytesRemaining -= directRead
                }
                bytesTransferred(directRead)
                return directRead
            }

            // Fallback path: TdApi.ReadFilePart
            val partResult = runBlocking {
                clientManager.send(
                    TdApi.ReadFilePart(fileId, currentPosition, maxToRead.toLong())
                ).getOrNull()
            }
            val data = partResult?.data
            if (data != null && data.isNotEmpty()) {
                val actualRead = min(data.size, maxToRead)
                System.arraycopy(data, 0, buffer, offset, actualRead)
                currentPosition += actualRead
                if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
                    bytesRemaining -= actualRead
                }
                bytesTransferred(actualRead)
                return actualRead
            }

            if (System.currentTimeMillis() > deadlineMs) {
                throw IOException("Timed out waiting for Telegram stream at offset $currentPosition")
            }

            val now = System.currentTimeMillis()
            if (now - lastDownloadKickMs > 1_500L) {
                lastDownloadKickMs = now
                clientManager.sendFireAndForget(
                    TdApi.DownloadFile(fileId, 32, currentPosition, STREAM_CHUNK_LIMIT, false)
                )
            }

            runBlocking {
                withTimeoutOrNull(200L) {
                    clientManager.fileUpdates
                        .filter { it.fileId == fileId }
                        .firstOrNull()
                }
            }
        }

        throw IOException("TdLibDataSource interrupted")
    }

    private fun tryReadFromLocalDisk(
        buffer: ByteArray,
        offset: Int,
        maxToRead: Int,
        cached: com.example.data.model.FileDownloadState?
    ): Int {
        val path = localPath ?: return -1
        val isCompleted = cached?.isDownloadingCompleted == true
        val availableEnd = if (cached != null) {
            cached.downloadOffset + cached.downloadedPrefixSize
        } else {
            -1L
        }
        val canReadFromDisk = isCompleted ||
            (cached != null && currentPosition >= cached.downloadOffset && currentPosition < availableEnd)

        if (!canReadFromDisk) return -1

        return runCatching {
            val raf = localFile ?: RandomAccessFile(path, "r").also { localFile = it }
            val readableBytes = if (isCompleted) {
                maxToRead
            } else {
                min(maxToRead.toLong(), (availableEnd - currentPosition).coerceAtLeast(0L)).toInt()
            }
            if (readableBytes <= 0) return -1
            raf.seek(currentPosition)
            raf.read(buffer, offset, readableBytes)
        }.getOrDefault(-1)
    }

    override fun getUri(): Uri? = dataSpec?.uri

    override fun close() {
        closed = true
        if (fileId > 0) {
            clientManager.sendFireAndForget(TdApi.CancelDownloadFile(fileId, false))
        }
        runCatching { localFile?.close() }
        localFile = null
        if (dataSpec != null) {
            dataSpec = null
            transferEnded()
        }
    }
}

@OptIn(UnstableApi::class)
class TdLibDataSourceFactory(
    private val clientManager: TelegramClientManager
) : DataSource.Factory {
    override fun createDataSource(): DataSource = TdLibDataSource(clientManager)
}
