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
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.min

/**
 * Localhost loopback HTTP/1.1 byte-range proxy backed by TDLib file chunks.
 * Allows LibVLC (and any HTTP-capable decoder) to stream and seek Telegram media with 206 Partial Content.
 */
class TdLibLocalStreamServer(
    private val clientManager: TelegramClientManager
) : Closeable {

    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val clientPool: ExecutorService = Executors.newCachedThreadPool()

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
        val activePort = start()
        val ext = when {
            mimeType?.contains("matroska", ignoreCase = true) == true -> ".mkv"
            mimeType?.contains("webm", ignoreCase = true) == true -> ".webm"
            mimeType?.contains("mp4", ignoreCase = true) == true -> ".mp4"
            else -> ""
        }
        return "http://127.0.0.1:$activePort/stream/$fileId$ext"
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
                val path = parts[1].substringBefore('?')
                val rawId = path.substringAfterLast('/').substringBefore('.')
                val fileId = rawId.toIntOrNull()
                if (fileId == null || (method != "GET" && method != "HEAD")) {
                    writeSimpleResponse(output, "404 Not Found", "Invalid stream target")
                    return
                }

                val file = runBlocking {
                    clientManager.send(TdApi.GetFile(fileId)).getOrNull()
                }
                val totalSize = file?.expectedSize?.takeIf { it > 0L } ?: file?.size ?: 0L
                if (file == null || totalSize <= 0L) {
                    writeSimpleResponse(output, "404 Not Found", "Telegram file unavailable")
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

                streamFileRange(
                    fileId = fileId,
                    initialLocalPath = file.local?.path?.takeIf { it.isNotBlank() },
                    startOffset = startByte,
                    length = contentLength,
                    output = output
                )
            } catch (_: IOException) {
                // Normal client disconnect / seek cancellation
            }
        }
    }

    private fun streamFileRange(
        fileId: Int,
        initialLocalPath: String?,
        startOffset: Long,
        length: Long,
        output: BufferedOutputStream
    ) {
        var offset = startOffset
        var remaining = length
        var localPath = initialLocalPath
        var raf: RandomAccessFile? = null
        val buffer = ByteArray(64 * 1024)

        val streamChunkLimit = 24L * 1024L * 1024L
        clientManager.sendFireAndForget(
            TdApi.DownloadFile(fileId, 32, offset, streamChunkLimit, false)
        )

        try {
            while (!closed && remaining > 0L) {
                val maxRead = min(buffer.size.toLong(), remaining).toInt()
                val cached = clientManager.getCachedFileState(fileId)
                if (cached?.localPath != null && localPath == null) {
                    localPath = cached.localPath
                }

                var bytesRead = -1
                if (localPath != null && cached != null) {
                    val isCompleted = cached.isDownloadingCompleted
                    val availEnd = cached.downloadOffset + cached.downloadedPrefixSize
                    val canReadDisk = isCompleted || (offset >= cached.downloadOffset && offset < availEnd)
                    if (canReadDisk) {
                        bytesRead = runCatching {
                            val fileHandle = raf ?: RandomAccessFile(localPath, "r").also { raf = it }
                            val readable = if (isCompleted) {
                                maxRead
                            } else {
                                min(maxRead.toLong(), (availEnd - offset).coerceAtLeast(0L)).toInt()
                            }
                            if (readable <= 0) -1 else {
                                fileHandle.seek(offset)
                                fileHandle.read(buffer, 0, readable)
                            }
                        }.getOrDefault(-1)
                    }
                }

                if (bytesRead > 0) {
                    output.write(buffer, 0, bytesRead)
                    output.flush()
                    offset += bytesRead
                    remaining -= bytesRead
                    continue
                }

                val part = runBlocking {
                    clientManager.send(
                        TdApi.ReadFilePart(fileId, offset, maxRead.toLong())
                    ).getOrNull()
                }
                val partData = part?.data
                if (partData != null && partData.isNotEmpty()) {
                    val n = min(partData.size, maxRead)
                    output.write(partData, 0, n)
                    output.flush()
                    offset += n
                    remaining -= n
                    continue
                }

                clientManager.sendFireAndForget(
                    TdApi.DownloadFile(fileId, 32, offset, streamChunkLimit, false)
                )
                runBlocking {
                    withTimeoutOrNull(250L) {
                        clientManager.fileUpdates
                            .filter { it.fileId == fileId }
                            .firstOrNull()
                    }
                }
            }
        } finally {
            runCatching { raf?.close() }
            clientManager.sendFireAndForget(TdApi.CancelDownloadFile(fileId, false))
        }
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
