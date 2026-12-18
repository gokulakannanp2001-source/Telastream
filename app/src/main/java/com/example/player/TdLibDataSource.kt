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

    private data class FileSegment(
        val fileId: Int,
        val startOffset: Long,
        val endOffset: Long,
        val size: Long,
        var localPath: String?,
        var localFile: RandomAccessFile?
    )

    private var dataSpec: DataSpec? = null
    private var segments: List<FileSegment> = emptyList()
    private var currentPosition: Long = 0L
    private var bytesRemaining: Long = 0L
    private var totalFileSize: Long = -1L

    @Volatile
    private var closed = false
    private val STREAM_CHUNK_LIMIT = 24L * 1024L * 1024L

    override fun open(dataSpec: DataSpec): Long {
        this.dataSpec = dataSpec
        this.closed = false
        this.currentPosition = dataSpec.position

        val parsedId = dataSpec.uri.lastPathSegment?.toIntOrNull()
            ?: throw IOException("Invalid TDLib URI: ${dataSpec.uri}")
        val partsParam = dataSpec.uri.getQueryParameter("parts")
        val fileIds = if (!partsParam.isNullOrBlank()) {
            partsParam.split(',').mapNotNull { it.trim().toIntOrNull() }.takeIf { it.isNotEmpty() } ?: listOf(parsedId)
        } else {
            listOf(parsedId)
        }

        transferInitializing(dataSpec)

        val segs = mutableListOf<FileSegment>()
        var runningOffset = 0L

        runBlocking {
            for (id in fileIds) {
                val file = clientManager.send(TdApi.GetFile(id)).getOrNull()
                    ?: throw IOException("Unable to retrieve Telegram file metadata ($id)")
                val size = file.expectedSize.takeIf { it > 0L } ?: file.size.takeIf { it > 0L } ?: 1L
                val start = runningOffset
                val end = start + size
                runningOffset = end
                segs.add(
                    FileSegment(
                        fileId = id,
                        startOffset = start,
                        endOffset = end,
                        size = size,
                        localPath = file.local?.path?.takeIf { it.isNotBlank() },
                        localFile = null
                    )
                )

                if (file.local?.isDownloadingCompleted != true) {
                    clientManager.sendFireAndForget(
                        TdApi.DownloadFile(id, 32, 0, STREAM_CHUNK_LIMIT, false)
                    )
                }
            }
        }

        segments = segs
        totalFileSize = runningOffset

        bytesRemaining = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            totalFileSize > 0L -> (totalFileSize - currentPosition).coerceAtLeast(0L)
            else -> C.LENGTH_UNSET.toLong()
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
            val segment = segments.firstOrNull { currentPosition >= it.startOffset && currentPosition < it.endOffset }
            if (segment == null) {
                return C.RESULT_END_OF_INPUT
            }

            val localPos = currentPosition - segment.startOffset
            val maxInSegment = min(maxToRead.toLong(), segment.endOffset - currentPosition).toInt()
            if (maxInSegment <= 0) {
                return C.RESULT_END_OF_INPUT
            }

            val cached = clientManager.getCachedFileState(segment.fileId)
            if (cached?.localPath != null && segment.localPath == null) {
                segment.localPath = cached.localPath
            }

            // Try read from local disk
            val directRead = tryReadFromSegmentDisk(segment, buffer, offset, maxInSegment, localPos, cached)
            if (directRead > 0) {
                currentPosition += directRead
                if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
                    bytesRemaining -= directRead
                }
                bytesTransferred(directRead)
                return directRead
            }

            // Fallback to TdApi.ReadFilePart
            val partResult = runBlocking {
                clientManager.send(
                    TdApi.ReadFilePart(segment.fileId, localPos, maxInSegment.toLong())
                ).getOrNull()
            }
            val data = partResult?.data
            if (data != null && data.isNotEmpty()) {
                val actualRead = min(data.size, maxInSegment)
                System.arraycopy(data, 0, buffer, offset, actualRead)
                currentPosition += actualRead
                if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
                    bytesRemaining -= actualRead
                }
                bytesTransferred(actualRead)
                return actualRead
            }

            if (System.currentTimeMillis() > deadlineMs) {
                throw IOException("Timed out waiting for Telegram stream at position $currentPosition")
            }

            val now = System.currentTimeMillis()
            if (now - lastDownloadKickMs > 1_500L) {
                lastDownloadKickMs = now
                clientManager.sendFireAndForget(
                    TdApi.DownloadFile(segment.fileId, 32, localPos, STREAM_CHUNK_LIMIT, false)
                )
            }

            runBlocking {
                withTimeoutOrNull(200L) {
                    clientManager.fileUpdates
                        .filter { it.fileId == segment.fileId }
                        .firstOrNull()
                }
            }
        }

        throw IOException("TdLibDataSource interrupted")
    }

    private fun tryReadFromSegmentDisk(
        segment: FileSegment,
        buffer: ByteArray,
        offset: Int,
        maxToRead: Int,
        localPos: Long,
        cached: com.example.data.model.FileDownloadState?
    ): Int {
        val path = segment.localPath ?: return -1
        val isCompleted = cached?.isDownloadingCompleted == true
        val availableEnd = if (cached != null) {
            cached.downloadOffset + cached.downloadedPrefixSize
        } else {
            -1L
        }
        val canReadFromDisk = isCompleted ||
            (cached != null && localPos >= cached.downloadOffset && localPos < availableEnd)

        if (!canReadFromDisk) return -1

        return runCatching {
            val raf = segment.localFile ?: RandomAccessFile(path, "r").also { segment.localFile = it }
            val readableBytes = if (isCompleted) {
                maxToRead
            } else {
                min(maxToRead.toLong(), (availableEnd - localPos).coerceAtLeast(0L)).toInt()
            }
            if (readableBytes <= 0) return -1
            raf.seek(localPos)
            raf.read(buffer, offset, readableBytes)
        }.getOrDefault(-1)
    }

    override fun getUri(): Uri? = dataSpec?.uri

    override fun close() {
        closed = true
        for (seg in segments) {
            clientManager.sendFireAndForget(TdApi.CancelDownloadFile(seg.fileId, false))
            runCatching { seg.localFile?.close() }
            seg.localFile = null
        }
        segments = emptyList()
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
