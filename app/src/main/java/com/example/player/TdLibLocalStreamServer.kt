package com.example.player

import com.example.data.telegram.TelegramClientManager
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.TdApi
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min

/**
 * Localhost loopback HTTP/1.1 byte-range proxy backed by TDLib file chunks.
 * Supports single files AND seamless multi-part split archives (?parts=id1,id2,...) including ZIP STORE payload resolution,
 * allowing LibVLC (and any HTTP-capable decoder) to stream and seek with 206 Partial Content.
 */
class TdLibLocalStreamServer(
    private val clientManager: TelegramClientManager
) : Closeable {

    private data class StreamSegment(
        val fileId: Int,
        val startOffset: Long,
        val endOffset: Long,
        var localPath: String?,
        var isCompleted: Boolean
    )

    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val clientPool: ExecutorService = Executors.newCachedThreadPool()
    private val activeReaders = ConcurrentHashMap<Int, AtomicInteger>()

    @Volatile
    private var closed = false

    val port: Int
        get() = serverSocket?.localPort ?: -1

    @Synchronized
    fun start(): Int {
        val existing = serverSocket
        if (existing != null && !existing.isClosed) {
            return existing.localPort
        }
        closed = false
        val socket = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
        serverSocket = socket
        acceptThread = Thread {
            while (!closed && !socket.isClosed) {
                try {
                    val client = socket.accept()
                    clientPool.execute { handleClient(client) }
                } catch (_: IOException) {
                    if (closed) break
                }
            }
        }.apply {
            name = "TdLibLocalStreamAccept"
            isDaemon = true
            start()
        }
        return socket.localPort
    }

    fun buildStreamUrl(fileId: Int, mimeType: String? = null): String {
        return buildStreamUrl(listOf(fileId), mimeType)
    }

    fun buildStreamUrl(fileIds: List<Int>, mimeType: String? = null): String {
        val activePort = start()
        val primaryId = fileIds.firstOrNull() ?: return ""
        val ext = when {
            mimeType?.contains("matroska", ignoreCase = true) == true -> ".mkv"
            mimeType?.contains("webm", ignoreCase = true) == true -> ".webm"
            mimeType?.contains("mp4", ignoreCase = true) == true -> ".mp4"
            else -> ""
        }
        val query = if (fileIds.size > 1) "?parts=${fileIds.joinToString(",")}" else ""
        return "http://127.0.0.1:$activePort/stream/$primaryId$ext$query"
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            try {
                client.soTimeout = 15_000
                val input = BufferedInputStream(client.getInputStream())
                val output = BufferedOutputStream(client.getOutputStream())

                val requestLines = mutableListOf<String>()
                while (true) {
                    val line = readHeaderLine(input) ?: return
                    if (line.isEmpty()) break
                    requestLines.add(line)
                    if (requestLines.size > 64) return
                }
                if (requestLines.isEmpty()) return

                val parts = requestLines.first().split(" ")
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val fullTarget = parts[1]
                val path = fullTarget.substringBefore('?')
                val query = fullTarget.substringAfter('?', "")
                val rawId = path.substringAfterLast('/').substringBefore('.')
                val primaryFileId = rawId.toIntOrNull()
                if (primaryFileId == null || (method != "GET" && method != "HEAD")) {
                    writeSimpleResponse(output, "404 Not Found", "Invalid stream target")
                    return
                }

                val partsParam = query
                    .split('&')
                    .firstOrNull { it.startsWith("parts=") }
                    ?.substringAfter('=')
                val fileIds = if (!partsParam.isNullOrBlank()) {
                    partsParam.split(',').mapNotNull { it.trim().toIntOrNull() }.takeIf { it.isNotEmpty() }
                        ?: listOf(primaryFileId)
                } else {
                    listOf(primaryFileId)
                }

                val segments = mutableListOf<StreamSegment>()
                var runningOffset = 0L
                for (id in fileIds) {
                    val file = runBlocking {
                        clientManager.send(TdApi.GetFile(id)).getOrNull()
                    }
                    val size = file?.expectedSize?.takeIf { it > 0L } ?: file?.size ?: 0L
                    if (file == null || size <= 0L) {
                        writeSimpleResponse(output, "404 Not Found", "Telegram file unavailable")
                        return
                    }
                    segments.add(
                        StreamSegment(
                            fileId = id,
                            startOffset = runningOffset,
                            endOffset = runningOffset + size,
                            localPath = file.local?.path?.takeIf { it.isNotBlank() },
                            isCompleted = file.local?.isDownloadingCompleted == true
                        )
                    )
                    runningOffset += size
                }

                val rawTotalSize = runningOffset
                val rafCache = HashMap<Int, RandomAccessFile>()

                // Detect uncompressed ZIP STORE / spanning header (cached across seeks) so LibVLC receives raw MKV/MP4 bytes
                val zipResult = try {
                    SplitStreamHelper.resolveZipPayloadCached(fileIds, rawTotalSize) { rawOffset, len ->
                        readRawBytes(segments, rafCache, rawOffset, len, timeoutMs = 15_000L)
                    }
                } finally {
                    rafCache.values.forEach { runCatching { it.close() } }
                    rafCache.clear()
                }

                val payloadBaseOffset: Long
                val totalSize: Long
                when (zipResult) {
                    is SplitStreamHelper.ZipPayloadResult.NotZip -> {
                        payloadBaseOffset = 0L
                        totalSize = rawTotalSize
                    }
                    is SplitStreamHelper.ZipPayloadResult.StoreMediaEntry -> {
                        payloadBaseOffset = zipResult.dataStartOffset
                        totalSize = zipResult.dataLength
                    }
                    is SplitStreamHelper.ZipPayloadResult.Unsupported -> {
                        writeSimpleResponse(output, "415 Unsupported Media Type", zipResult.reason)
                        return
                    }
                }

                if (totalSize <= 0L) {
                    writeSimpleResponse(output, "404 Not Found", "Empty media payload")
                    return
                }

                val rangeHeader = requestLines
                    .firstOrNull { it.startsWith("Range:", ignoreCase = true) }
                    ?.substringAfter(':')
                    ?.trim()

                var startByte = 0L
                var endByte = totalSize - 1L
                var isRange = false

                if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=", ignoreCase = true)) {
                    val spec = rangeHeader.substringAfter('=').substringBefore(',').trim()
                    val dashIdx = spec.indexOf('-')
                    if (dashIdx >= 0) {
                        val startStr = spec.substring(0, dashIdx).trim()
                        val endStr = spec.substring(dashIdx + 1).trim()
                        if (startStr.isNotEmpty()) {
                            startByte = startStr.toLongOrNull()?.coerceIn(0L, totalSize - 1L) ?: 0L
                            endByte = endStr.toLongOrNull()?.coerceIn(startByte, totalSize - 1L) ?: (totalSize - 1L)
                            isRange = true
                        } else if (endStr.isNotEmpty()) {
                            val suffixLen = endStr.toLongOrNull()?.coerceAtLeast(1L) ?: 1L
                            startByte = (totalSize - suffixLen).coerceAtLeast(0L)
                            endByte = totalSize - 1L
                            isRange = true
                        }
                    }
                }

                val contentLength = (endByte - startByte + 1L).coerceAtLeast(0L)
                val statusLine = if (isRange) "HTTP/1.1 206 Partial Content" else "HTTP/1.1 200 OK"
                val headers = buildString {
                    append("$statusLine\r\n")
                    append("Accept-Ranges: bytes\r\n")
                    append("Content-Type: application/octet-stream\r\n")
                    append("Content-Length: $contentLength\r\n")
                    if (isRange) {
                        append("Content-Range: bytes $startByte-$endByte/$totalSize\r\n")
                    }
                    append("Connection: close\r\n\r\n")
                }
                output.write(headers.toByteArray(Charsets.US_ASCII))
                output.flush()

                if (method == "HEAD" || contentLength == 0L) return

                streamSegmentedRange(
                    segments = segments,
                    rawStartOffset = payloadBaseOffset + startByte,
                    length = contentLength,
                    output = output
                )
            } catch (_: IOException) {
                // Normal client disconnect / seek cancellation
            }
        }
    }

    private fun streamSegmentedRange(
        segments: List<StreamSegment>,
        rawStartOffset: Long,
        length: Long,
        output: BufferedOutputStream
    ) {
        var rawOffset = rawStartOffset
        var remaining = length
        val buffer = ByteArray(64 * 1024)
        val rafCache = HashMap<Int, RandomAccessFile>()
        val prefetched = HashSet<Int>()

        val initialIndex = segments.indexOfFirst { rawOffset >= it.startOffset && rawOffset < it.endOffset }
        if (initialIndex >= 0) {
            val initSeg = segments[initialIndex]
            if (!initSeg.isCompleted) {
                clientManager.sendFireAndForget(
                    TdApi.DownloadFile(
                        initSeg.fileId,
                        32,
                        (rawOffset - initSeg.startOffset).coerceAtLeast(0L),
                        SplitStreamHelper.STREAM_CHUNK_LIMIT_BYTES,
                        false
                    )
                )
            }
        }

        val trackedFileIds = segments.map { it.fileId }.distinct()
        trackedFileIds.forEach { id ->
            activeReaders.computeIfAbsent(id) { AtomicInteger(0) }.incrementAndGet()
        }

        try {
            while (!closed && remaining > 0L) {
                val segIndex = segments.indexOfFirst { rawOffset >= it.startOffset && rawOffset < it.endOffset }
                if (segIndex < 0) break
                val seg = segments[segIndex]
                val localOffset = rawOffset - seg.startOffset
                val maxRead = min(buffer.size.toLong(), min(remaining, seg.endOffset - rawOffset)).toInt()
                if (maxRead <= 0) break

                // Prefetch next split volume before finishing the current one
                val remainingInSeg = seg.endOffset - rawOffset
                if (remainingInSeg <= SplitStreamHelper.PREFETCH_THRESHOLD_BYTES && segIndex + 1 < segments.size) {
                    val nextSeg = segments[segIndex + 1]
                    if (!nextSeg.isCompleted && prefetched.add(nextSeg.fileId)) {
                        clientManager.sendFireAndForget(
                            TdApi.DownloadFile(nextSeg.fileId, 32, 0L, SplitStreamHelper.STREAM_CHUNK_LIMIT_BYTES, false)
                        )
                    }
                }

                val bytesRead = readSegmentChunk(seg, rafCache, localOffset, buffer, 0, maxRead, timeoutMs = 25_000L)
                if (bytesRead <= 0) break

                output.write(buffer, 0, bytesRead)
                output.flush()
                rawOffset += bytesRead
                remaining -= bytesRead
            }
        } finally {
            rafCache.values.forEach { runCatching { it.close() } }
            trackedFileIds.forEach { id ->
                val count = activeReaders[id]?.decrementAndGet() ?: 0
                if (count <= 0) {
                    activeReaders.remove(id)
                    clientManager.sendFireAndForget(TdApi.CancelDownloadFile(id, false))
                }
            }
        }
    }

    private fun readRawBytes(
        segments: List<StreamSegment>,
        rafCache: MutableMap<Int, RandomAccessFile>,
        rawOffset: Long,
        length: Int,
        timeoutMs: Long
    ): ByteArray? {
        if (length <= 0) return ByteArray(0)
        val out = ByteArray(length)
        var filled = 0
        while (filled < length && !closed) {
            val pos = rawOffset + filled
            val seg = segments.firstOrNull { pos >= it.startOffset && pos < it.endOffset } ?: break
            val localPos = pos - seg.startOffset
            val want = min((length - filled).toLong(), seg.endOffset - pos).toInt()
            val n = readSegmentChunk(seg, rafCache, localPos, out, filled, want, timeoutMs)
            if (n <= 0) break
            filled += n
        }
        return if (filled == 0) null else if (filled == length) out else out.copyOf(filled)
    }

    private fun readSegmentChunk(
        seg: StreamSegment,
        rafCache: MutableMap<Int, RandomAccessFile>,
        localOffset: Long,
        buffer: ByteArray,
        destOffset: Int,
        maxRead: Int,
        timeoutMs: Long
    ): Int {
        val deadlineMs = System.currentTimeMillis() + timeoutMs
        var lastKickMs = 0L

        while (!closed) {
            val cached = clientManager.getCachedFileState(seg.fileId)
            if (cached?.localPath != null && seg.localPath == null) {
                seg.localPath = cached.localPath
            }
            if (cached?.isDownloadingCompleted == true) {
                seg.isCompleted = true
            }

            val path = seg.localPath
            if (path != null && (seg.isCompleted || cached != null)) {
                val isCompleted = seg.isCompleted || cached?.isDownloadingCompleted == true
                val availEnd = if (cached != null) cached.downloadOffset + cached.downloadedPrefixSize else -1L
                val canReadDisk = isCompleted || (cached != null && localOffset >= cached.downloadOffset && localOffset < availEnd)
                if (canReadDisk) {
                    val diskRead = runCatching {
                        val raf = rafCache.getOrPut(seg.fileId) { RandomAccessFile(path, "r") }
                        val readable = if (isCompleted) {
                            maxRead
                        } else {
                            min(maxRead.toLong(), (availEnd - localOffset).coerceAtLeast(0L)).toInt()
                        }
                        if (readable <= 0) -1 else {
                            raf.seek(localOffset)
                            raf.read(buffer, destOffset, readable)
                        }
                    }.getOrDefault(-1)
                    if (diskRead > 0) return diskRead
                }
            }

            val part = runBlocking {
                clientManager.send(
                    TdApi.ReadFilePart(seg.fileId, localOffset, maxRead.toLong())
                ).getOrNull()
            }
            val partData = part?.data
            if (partData != null && partData.isNotEmpty()) {
                val n = min(partData.size, maxRead)
                System.arraycopy(partData, 0, buffer, destOffset, n)
                return n
            }

            if (System.currentTimeMillis() > deadlineMs) return -1

            val now = System.currentTimeMillis()
            if (now - lastKickMs > 1_500L) {
                lastKickMs = now
                clientManager.sendFireAndForget(
                    TdApi.DownloadFile(seg.fileId, 32, localOffset, SplitStreamHelper.STREAM_CHUNK_LIMIT_BYTES, false)
                )
            }
            runBlocking {
                withTimeoutOrNull(250L) {
                    clientManager.fileUpdates
                        .filter { it.fileId == seg.fileId }
                        .firstOrNull()
                }
            }
        }
        return -1
    }

    private fun readHeaderLine(input: BufferedInputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) {
                if (sb.isNotEmpty() && sb[sb.length - 1] == '\r') {
                    sb.setLength(sb.length - 1)
                }
                return sb.toString()
            }
            sb.append(b.toChar())
        }
    }

    private fun writeSimpleResponse(output: BufferedOutputStream, status: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val response = "HTTP/1.1 $status\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        output.write(response.toByteArray(Charsets.US_ASCII))
        output.write(bytes)
        output.flush()
    }

    override fun close() {
        closed = true
        runCatching { serverSocket?.close() }
        serverSocket = null
        clientPool.shutdownNow()
    }
}
