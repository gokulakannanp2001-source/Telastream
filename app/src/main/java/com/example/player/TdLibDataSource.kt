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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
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
        var localFile: RandomAccessFile?,
        var isCompleted: Boolean
    )

    private var dataSpec: DataSpec? = null
    private var segments: List<FileSegment> = emptyList()
    private var payloadBaseOffset: Long = 0L
    private var payloadTotalSize: Long = -1L
    private var currentPosition: Long = 0L // Relative to payloadBaseOffset
    private var bytesRemaining: Long = 0L
    private val prefetchedSegments = HashSet<Int>()
    private var trackedFileIds: List<Int> = emptyList()

    @Volatile
    private var closed = false

    companion object {
        private val activeReaders = ConcurrentHashMap<Int, AtomicInteger>()
    }

    override fun open(dataSpec: DataSpec): Long {
        this.dataSpec = dataSpec
        this.closed = false
        this.prefetchedSegments.clear()
        this.payloadBaseOffset = 0L
        this.payloadTotalSize = -1L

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
                val size = file.expectedSize.takeIf { it > 0L } ?: file.size.takeIf { it > 0L } ?: 0L
                if (size <= 0L) {
                    throw IOException("Telegram file size unavailable ($id)")
                }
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
                        localFile = null,
                        isCompleted = file.local?.isDownloadingCompleted == true
                    )
                )
            }
        }

        segments = segs
        trackedFileIds = segs.map { it.fileId }.distinct()
        trackedFileIds.forEach { id ->
            activeReaders.computeIfAbsent(id) { AtomicInteger(0) }.incrementAndGet()
        }
        val rawTotalSize = runningOffset

        // Detect and transparently skip uncompressed ZIP STORE / spanning headers (cached across seeks)
        val zipResult = SplitStreamHelper.resolveZipPayloadCached(fileIds, rawTotalSize) { rawOffset, length ->
            readRawBytesWithWait(rawOffset, length, timeoutMs = 15_000L)
        }
        when (zipResult) {
            is SplitStreamHelper.ZipPayloadResult.NotZip -> {
                payloadBaseOffset = 0L
                payloadTotalSize = rawTotalSize
            }
            is SplitStreamHelper.ZipPayloadResult.StoreMediaEntry -> {
                payloadBaseOffset = zipResult.dataStartOffset
                payloadTotalSize = zipResult.dataLength
            }
            is SplitStreamHelper.ZipPayloadResult.Unsupported -> {
                throw IOException(zipResult.reason)
            }
        }

        currentPosition = dataSpec.position.coerceAtLeast(0L)
        bytesRemaining = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            payloadTotalSize > 0L -> (payloadTotalSize - currentPosition).coerceAtLeast(0L)
            else -> C.LENGTH_UNSET.toLong()
        }

        // Kick off download ONLY for the segment containing the requested start position
        val rawStartPos = payloadBaseOffset + currentPosition
        val activeSegIndex = segments.indexOfFirst { rawStartPos >= it.startOffset && rawStartPos < it.endOffset }
        if (activeSegIndex >= 0) {
            val activeSeg = segments[activeSegIndex]
            if (!activeSeg.isCompleted) {
                val localStart = (rawStartPos - activeSeg.startOffset).coerceAtLeast(0L)
                clientManager.sendFireAndForget(
                    TdApi.DownloadFile(activeSeg.fileId, 32, localStart, SplitStreamHelper.STREAM_CHUNK_LIMIT_BYTES, false)
                )
            }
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

        val rawPos = payloadBaseOffset + currentPosition
        val segIndex = segments.indexOfFirst { rawPos >= it.startOffset && rawPos < it.endOffset }
        if (segIndex < 0) return C.RESULT_END_OF_INPUT

        val segment = segments[segIndex]
        val localPos = rawPos - segment.startOffset
        val maxInSegment = min(maxToRead.toLong(), segment.endOffset - rawPos).toInt()
        if (maxInSegment <= 0) return C.RESULT_END_OF_INPUT

        // Seamless part-transition prefetch: start buffering the next split part before reaching EOF of current part
        val remainingInSegment = segment.endOffset - rawPos
        if (remainingInSegment <= SplitStreamHelper.PREFETCH_THRESHOLD_BYTES && segIndex + 1 < segments.size) {
            val nextSeg = segments[segIndex + 1]
            if (!nextSeg.isCompleted && prefetchedSegments.add(nextSeg.fileId)) {
                clientManager.sendFireAndForget(
                    TdApi.DownloadFile(nextSeg.fileId, 32, 0L, SplitStreamHelper.STREAM_CHUNK_LIMIT_BYTES, false)
                )
            }
        }

        val readCount = readFromSegmentWithWait(segment, localPos, buffer, offset, maxInSegment, timeoutMs = 30_000L)
        if (readCount <= 0) {
            return C.RESULT_END_OF_INPUT
        }

        currentPosition += readCount
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
            bytesRemaining -= readCount
        }
        bytesTransferred(readCount)
        return readCount
    }

    private fun readRawBytesWithWait(rawOffset: Long, length: Int, timeoutMs: Long): ByteArray? {
        if (length <= 0) return ByteArray(0)
        val out = ByteArray(length)
        var filled = 0
        while (filled < length && !closed) {
            val pos = rawOffset + filled
            val seg = segments.firstOrNull { pos >= it.startOffset && pos < it.endOffset } ?: break
            val localPos = pos - seg.startOffset
            val want = min((length - filled).toLong(), seg.endOffset - pos).toInt()
            val n = readFromSegmentWithWait(seg, localPos, out, filled, want, timeoutMs)
            if (n <= 0) break
            filled += n
        }
        return if (filled == 0) null else if (filled == length) out else out.copyOf(filled)
    }

    private fun readFromSegmentWithWait(
        segment: FileSegment,
        localPos: Long,
        buffer: ByteArray,
        offset: Int,
        maxInSegment: Int,
        timeoutMs: Long
    ): Int {
        val deadlineMs = System.currentTimeMillis() + timeoutMs
        var lastDownloadKickMs = 0L

        while (!closed) {
            val cached = clientManager.getCachedFileState(segment.fileId)
            if (cached?.localPath != null && segment.localPath == null) {
                segment.localPath = cached.localPath
            }
            if (cached?.isDownloadingCompleted == true) {
                segment.isCompleted = true
            }

            // Fast path: direct RandomAccessFile read from TDLib's cached file
            val directRead = tryReadFromSegmentDisk(segment, buffer, offset, maxInSegment, localPos, cached)
            if (directRead > 0) return directRead

            // Fallback path: TdApi.ReadFilePart
            val partResult = runBlocking {
                clientManager.send(
                    TdApi.ReadFilePart(segment.fileId, localPos, maxInSegment.toLong())
                ).getOrNull()
            }
            val data = partResult?.data
            if (data != null && data.isNotEmpty()) {
                val actualRead = min(data.size, maxInSegment)
                System.arraycopy(data, 0, buffer, offset, actualRead)
                return actualRead
            }

            if (System.currentTimeMillis() > deadlineMs) {
                throw IOException("Timed out waiting for Telegram stream at segment ${segment.fileId} offset $localPos")
            }

            val now = System.currentTimeMillis()
            if (now - lastDownloadKickMs > 1_500L) {
                lastDownloadKickMs = now
                clientManager.sendFireAndForget(
                    TdApi.DownloadFile(segment.fileId, 32, localPos, SplitStreamHelper.STREAM_CHUNK_LIMIT_BYTES, false)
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
        val isCompleted = segment.isCompleted || cached?.isDownloadingCompleted == true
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
            runCatching { seg.localFile?.close() }
            seg.localFile = null
        }
        val toRelease = trackedFileIds
        trackedFileIds = emptyList()
        toRelease.forEach { id ->
            val count = activeReaders[id]?.decrementAndGet() ?: 0
            if (count <= 0) {
                activeReaders.remove(id)
                clientManager.sendFireAndForget(TdApi.CancelDownloadFile(id, false))
            }
        }
        segments = emptyList()
        prefetchedSegments.clear()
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
