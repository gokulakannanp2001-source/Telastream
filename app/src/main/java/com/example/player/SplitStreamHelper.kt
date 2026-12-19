package com.example.player

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure helper for virtual multi-part file concatenation and zero-copy ZIP STORE payload resolution.
 * Supports:
 *  - Raw split video volumes (.mkv.001/.002, .mp4.001/.002, etc.)
 *  - Split ZIP archives (.zip.001/.002/.003, .z01/.z02/.zip) using STORE (uncompressed) method,
 *    including spanning headers (PK\x07\x08 and PK00) and ZIP64 (> 4 GB movies)
 *  - Clear unsupported diagnostics for deflated/encrypted ZIP, 7z, and RAR archives
 */
object SplitStreamHelper {

    const val PREFETCH_THRESHOLD_BYTES: Long = 12L * 1024L * 1024L
    const val STREAM_CHUNK_LIMIT_BYTES: Long = 24L * 1024L * 1024L

    private const val ZIP_LOCAL_HEADER_SIG: Int = 0x04034B50   // "PK\x03\x04" little-endian
    private const val ZIP_SPANNING_SIG: Int = 0x08074B50       // "PK\x07\x08" split/spanning prefix
    private const val ZIP_SINGLE_SPAN_SIG: Int = 0x30304B50    // "PK00" non-split spanning prefix
    private const val ZIP_LOCAL_HEADER_FIXED_SIZE: Int = 30
    private const val ZIP64_EXTRA_ID: Int = 0x0001
    private const val UINT32_MAX: Long = 0xFFFFFFFFL
    private const val MAX_HEADERS_TO_SCAN: Int = 16

    private val SEVEN_Z_MAGIC = byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C)
    private val RAR_MAGIC = byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07)

    private val mediaExtensions = setOf(
        "mp4", "mkv", "webm", "mov", "avi", "m4v", "ts", "flv", "wmv", "mpg", "mpeg", "3gp", "m2ts", "mts",
        "mp3", "flac", "m4a", "aac", "ogg", "opus", "wav"
    )

    private val payloadCache = ConcurrentHashMap<String, ZipPayloadResult>()

    sealed interface ZipPayloadResult {
        data object NotZip : ZipPayloadResult
        data class StoreMediaEntry(
            val entryName: String,
            val dataStartOffset: Long,
            val dataLength: Long
        ) : ZipPayloadResult
        data class Unsupported(val reason: String) : ZipPayloadResult
    }

    /**
     * Cached wrapper around [resolveZipPayload] keyed by ordered [fileIds] + [totalRawSize],
     * so seeking inside a multi-GB movie never re-reads offset 0 of Part 1.
     */
    fun resolveZipPayloadCached(
        fileIds: List<Int>,
        totalRawSize: Long,
        readAt: (offset: Long, length: Int) -> ByteArray?
    ): ZipPayloadResult {
        val key = "${fileIds.joinToString(",")}:$totalRawSize"
        payloadCache[key]?.let { return it }
        var headerReadable = false
        val resolved = resolveZipPayload(totalRawSize) { off, len ->
            val bytes = readAt(off, len)
            if (off == 0L && bytes != null && bytes.size >= 4) headerReadable = true
            bytes
        }
        // Do not cache transient null-read fallbacks if the header bytes simply weren't available yet
        if (resolved !is ZipPayloadResult.NotZip || headerReadable) {
            payloadCache[key] = resolved
        }
        return resolved
    }

    fun clearCache() {
        payloadCache.clear()
    }

    /**
     * Inspects the start of a virtual stream using [readAt].
     * Handles ZIP spanning prefixes (PK\x07\x08 / PK00), skips directory/metadata entries,
     * resolves STORE (method 0) media entries (including ZIP64 > 4 GB), and reports clear errors
     * for encrypted/deflated ZIP, 7z, and RAR archives.
     */
    fun resolveZipPayload(
        totalRawSize: Long,
        readAt: (offset: Long, length: Int) -> ByteArray?
    ): ZipPayloadResult {
        if (totalRawSize < 8L) return ZipPayloadResult.NotZip

        val magic = readAt(0L, 8) ?: return ZipPayloadResult.NotZip
        if (startsWith(magic, SEVEN_Z_MAGIC)) {
            return ZipPayloadResult.Unsupported(
                "7z split archives cannot be streamed directly. Use uncompressed ZIP (STORE) or split MKV/MP4."
            )
        }
        if (startsWith(magic, RAR_MAGIC)) {
            return ZipPayloadResult.Unsupported(
                "RAR split archives cannot be streamed directly. Use uncompressed ZIP (STORE) or split MKV/MP4."
            )
        }

        if (totalRawSize < ZIP_LOCAL_HEADER_FIXED_SIZE) return ZipPayloadResult.NotZip

        var cursor = 0L
        if (magic.size >= 4) {
            val firstSig = ByteBuffer.wrap(magic, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int
            if (firstSig == ZIP_SPANNING_SIG || firstSig == ZIP_SINGLE_SPAN_SIG) {
                // Skip 4-byte WinZip/Info-ZIP spanning header ("PK\x07\x08" or "PK00")
                cursor = 4L
            }
        }

        var firstUnsupported: ZipPayloadResult.Unsupported? = null

        for (i in 0 until MAX_HEADERS_TO_SCAN) {
            if (cursor + ZIP_LOCAL_HEADER_FIXED_SIZE > totalRawSize) break
            val headerBytes = readAt(cursor, ZIP_LOCAL_HEADER_FIXED_SIZE) ?: break
            if (headerBytes.size < ZIP_LOCAL_HEADER_FIXED_SIZE) break

            val buf = ByteBuffer.wrap(headerBytes).order(ByteOrder.LITTLE_ENDIAN)
            val sig = buf.int
            if (sig != ZIP_LOCAL_HEADER_SIG) {
                return if (i == 0 && cursor == 0L) ZipPayloadResult.NotZip else (firstUnsupported ?: ZipPayloadResult.NotZip)
            }

            buf.short // version needed
            val flags = buf.short.toInt() and 0xFFFF
            val method = buf.short.toInt() and 0xFFFF
            buf.short // mod time
            buf.short // mod date
            buf.int // crc32
            var compressedSize = buf.int.toLong() and UINT32_MAX
            var uncompressedSize = buf.int.toLong() and UINT32_MAX
            val fileNameLen = buf.short.toInt() and 0xFFFF
            val extraLen = buf.short.toInt() and 0xFFFF

            val nameAndExtraOffset = cursor + ZIP_LOCAL_HEADER_FIXED_SIZE
            val nameAndExtraLen = fileNameLen + extraLen
            val dataOffset = nameAndExtraOffset + nameAndExtraLen
            if (dataOffset > totalRawSize) break

            var entryName = ""
            var extraBytes: ByteArray? = null
            if (nameAndExtraLen > 0) {
                val tail = readAt(nameAndExtraOffset, nameAndExtraLen)
                if (tail != null && tail.size >= fileNameLen) {
                    entryName = String(tail, 0, fileNameLen, Charsets.UTF_8).trim('\u0000', ' ', '\t')
                    if (extraLen > 0 && tail.size >= nameAndExtraLen) {
                        extraBytes = tail.copyOfRange(fileNameLen, nameAndExtraLen)
                    }
                }
            }

            // Parse ZIP64 extra field for > 4 GB movies
            if (extraBytes != null && (compressedSize == UINT32_MAX || uncompressedSize == UINT32_MAX)) {
                val zip64Sizes = parseZip64Sizes(
                    extra = extraBytes,
                    needUncompressed = uncompressedSize == UINT32_MAX,
                    needCompressed = compressedSize == UINT32_MAX
                )
                if (zip64Sizes.first != null) uncompressedSize = zip64Sizes.first!!
                if (zip64Sizes.second != null) compressedSize = zip64Sizes.second!!
            }

            val isEncrypted = (flags and 0x0001) != 0
            val hasDataDescriptor = (flags and 0x0008) != 0
            val isDirectory = entryName.endsWith("/") || entryName.endsWith("\\")
            val ext = entryName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val isMediaEntry = ext in mediaExtensions

            if (isDirectory && compressedSize == 0L) {
                cursor = dataOffset
                continue
            }

            if (isMediaEntry || (!isDirectory && i == 0 && ext.isNotEmpty() && compressedSize == 0L && hasDataDescriptor)) {
                if (isEncrypted) {
                    return ZipPayloadResult.Unsupported("Encrypted ZIP archives cannot be streamed directly.")
                }
                if (method != 0) {
                    return ZipPayloadResult.Unsupported(
                        "Compressed ZIP archives (method $method) cannot be streamed directly. Use uncompressed ZIP (STORE) or split MKV/MP4."
                    )
                }
                val knownSize = when {
                    compressedSize > 0L && compressedSize != UINT32_MAX -> compressedSize
                    uncompressedSize > 0L && uncompressedSize != UINT32_MAX -> uncompressedSize
                    else -> (totalRawSize - dataOffset).coerceAtLeast(0L)
                }
                val clampedLength = minOf(knownSize, (totalRawSize - dataOffset).coerceAtLeast(0L))
                if (clampedLength <= 0L) {
                    return ZipPayloadResult.Unsupported("Split ZIP video entry is empty.")
                }
                return ZipPayloadResult.StoreMediaEntry(
                    entryName = entryName,
                    dataStartOffset = dataOffset,
                    dataLength = clampedLength
                )
            }

            if (isEncrypted) {
                firstUnsupported = ZipPayloadResult.Unsupported("Encrypted ZIP archives cannot be streamed directly.")
            } else if (method != 0 && !isDirectory) {
                firstUnsupported = ZipPayloadResult.Unsupported(
                    "Compressed ZIP archives (method $method) cannot be streamed directly. Use uncompressed ZIP (STORE) or split MKV/MP4."
                )
            }

            // Skip small metadata entries (.nfo, .txt, .jpg, etc.) when compressed size is known
            val hasKnownNonZeroSkip = compressedSize > 0L && compressedSize != UINT32_MAX && !hasDataDescriptor
            if (hasKnownNonZeroSkip) {
                cursor = dataOffset + compressedSize
                continue
            } else {
                // Can't jump past an unknown-size entry; if it's STORE, stream from here as fallback
                if (method == 0 && !isEncrypted && !isDirectory) {
                    val remaining = (totalRawSize - dataOffset).coerceAtLeast(0L)
                    if (remaining > 0L) {
                        return ZipPayloadResult.StoreMediaEntry(
                            entryName = entryName,
                            dataStartOffset = dataOffset,
                            dataLength = remaining
                        )
                    }
                }
                return firstUnsupported ?: ZipPayloadResult.NotZip
            }
        }

        return firstUnsupported ?: ZipPayloadResult.NotZip
    }

    fun isPermanentArchiveError(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        return message.contains("cannot be streamed directly", ignoreCase = true) ||
            message.contains("Split ZIP video entry is empty", ignoreCase = true)
    }

    private fun startsWith(data: ByteArray, prefix: ByteArray): Boolean {
        if (data.size < prefix.size) return false
        for (i in prefix.indices) {
            if (data[i] != prefix[i]) return false
        }
        return true
    }

    private fun parseZip64Sizes(
        extra: ByteArray,
        needUncompressed: Boolean,
        needCompressed: Boolean
    ): Pair<Long?, Long?> {
        val buf = ByteBuffer.wrap(extra).order(ByteOrder.LITTLE_ENDIAN)
        while (buf.remaining() >= 4) {
            val headerId = buf.short.toInt() and 0xFFFF
            val dataSize = buf.short.toInt() and 0xFFFF
            if (buf.remaining() < dataSize) break
            val endPos = buf.position() + dataSize
            if (headerId == ZIP64_EXTRA_ID) {
                val uncomp = if (needUncompressed && buf.remaining() >= 8) buf.long else null
                val comp = if (needCompressed && buf.remaining() >= 8) buf.long else null
                return uncomp to comp
            }
            buf.position(endPos)
        }
        return null to null
    }
}
