package com.example

import com.example.data.model.MediaKind
import com.example.data.model.TelegramMediaItem
import com.example.data.telegram.TelegramMediaRepository
import com.example.player.SplitStreamHelper
import com.example.util.MediaTitleParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SplitMovieTest {

    private fun fakeItem(
        msgId: Long,
        fileId: Int,
        fileName: String,
        size: Long = 1000L,
        date: Long = msgId,
        isDownloaded: Boolean = false
    ) = TelegramMediaItem(
        chatId = 1L,
        messageId = msgId,
        fileId = fileId,
        uniqueFileId = "u_$fileId",
        title = fileName,
        fileName = fileName,
        mimeType = MediaTitleParser.inferSplitMimeType(fileName, "application/octet-stream"),
        mediaKind = MediaKind.VIDEO,
        durationSeconds = 0,
        fileSizeBytes = size,
        isDownloaded = isDownloaded,
        dateEpochSeconds = date
    )

    private fun buildZipLocalHeader(
        entryName: String,
        method: Int,
        compressedSize: Long,
        uncompressedSize: Long,
        flags: Int = 0,
        extra: ByteArray = ByteArray(0)
    ): ByteArray {
        val nameBytes = entryName.toByteArray(Charsets.UTF_8)
        val buf = ByteBuffer.allocate(30 + nameBytes.size + extra.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(0x04034B50) // PK\x03\x04
        buf.putShort(20) // version needed
        buf.putShort(flags.toShort())
        buf.putShort(method.toShort())
        buf.putShort(0) // mod time
        buf.putShort(0) // mod date
        buf.putInt(0) // crc32
        buf.putInt(compressedSize.toInt())
        buf.putInt(uncompressedSize.toInt())
        buf.putShort(nameBytes.size.toShort())
        buf.putShort(extra.size.toShort())
        buf.put(nameBytes)
        buf.put(extra)
        return buf.array()
    }

    @Test
    fun `parses zip 001 002 003 parts and cleans title`() {
        val p1 = MediaTitleParser.parseSplitPart("Interstellar.2014.1080p.BluRay.zip.001")
        val p2 = MediaTitleParser.parseSplitPart("Interstellar.2014.1080p.BluRay.zip.002")
        val p3 = MediaTitleParser.parseSplitPart("Interstellar.2014.1080p.BluRay.zip.003")

        assertNotNull(p1)
        assertNotNull(p2)
        assertNotNull(p3)
        assertEquals(1, p1!!.partNumber)
        assertEquals(2, p2!!.partNumber)
        assertEquals(3, p3!!.partNumber)
        assertEquals(p1.groupKey, p2.groupKey)
        assertEquals(p2.groupKey, p3.groupKey)
        assertTrue(p1.isMultiPartFormat)
        assertEquals("zip", p1.innerExtension)

        val parsed = MediaTitleParser.parse("Interstellar.2014.1080p.BluRay.zip.001", "Interstellar.2014.1080p.BluRay.zip.001")
        assertNotNull(parsed)
        assertEquals("Interstellar", parsed!!.cleanTitle)
        assertEquals(2014, parsed.year)
    }

    @Test
    fun `parses mkv split and infers video mime`() {
        val p1 = MediaTitleParser.parseSplitPart("Vikram.2022.1080p.mkv.001")
        assertNotNull(p1)
        assertEquals("mkv", p1!!.innerExtension)
        assertEquals("video/x-matroska", MediaTitleParser.inferSplitMimeType("Vikram.2022.1080p.mkv.001", "application/octet-stream"))
    }

    @Test
    fun `does not misclassify normal movie titles with Part number or year`() {
        assertNull(MediaTitleParser.parseSplitPart("Dune.Part.2.2024.1080p.WEB-DL.mkv"))
        assertNull(MediaTitleParser.parseSplitPart("Harry.Potter.Part.1.1080p.BluRay.mkv"))
        assertNull(MediaTitleParser.parseSplitPart("Movie.2024"))
    }

    @Test
    fun `groups split zip parts deduplicates repeats and drops unpaired companion zip`() {
        val items = listOf(
            fakeItem(msgId = 10, fileId = 103, fileName = "Leo.2023.1080p.zip.003", size = 500, date = 103),
            fakeItem(msgId = 9, fileId = 101, fileName = "Leo.2023.1080p.zip.001", size = 1000, date = 101, isDownloaded = true),
            fakeItem(msgId = 8, fileId = 102, fileName = "Leo.2023.1080p.zip.002", size = 1000, date = 102, isDownloaded = false),
            // Duplicate forwarded part 1 (older)
            fakeItem(msgId = 1, fileId = 999, fileName = "Leo.2023.1080p.zip.001", size = 1000, date = 50),
            // Unrelated standalone subtitle zip should be dropped
            fakeItem(msgId = 7, fileId = 200, fileName = "Subtitles.zip", size = 200, date = 104)
        )

        val grouped = TelegramMediaRepository.groupSplitMediaItems(items)
        assertEquals(1, grouped.size)
        val merged = grouped.first()
        assertEquals("Leo", merged.title)
        assertEquals(listOf(101, 102, 103), merged.partFileIds)
        assertEquals(2500L, merged.fileSizeBytes)
        assertFalse(merged.isDownloaded) // Only part 1 is downloaded
        assertEquals(103L, merged.dateEpochSeconds)
    }

    @Test
    fun `groups WinZip z01 z02 zip companion with zip last and WinRAR rar r00 with rar first`() {
        val winZip = TelegramMediaRepository.groupSplitMediaItems(
            listOf(
                fakeItem(1, 10, "MovieA.zip", date = 3),
                fakeItem(2, 11, "MovieA.z02", date = 2),
                fakeItem(3, 12, "MovieA.z01", date = 1)
            )
        )
        assertEquals(1, winZip.size)
        assertEquals(listOf(12, 11, 10), winZip.first().partFileIds)

        val winRar = TelegramMediaRepository.groupSplitMediaItems(
            listOf(
                fakeItem(4, 20, "MovieB.r01", date = 6),
                fakeItem(5, 21, "MovieB.r00", date = 5),
                fakeItem(6, 22, "MovieB.rar", date = 4)
            )
        )
        assertEquals(1, winRar.size)
        assertEquals(listOf(22, 21, 20), winRar.first().partFileIds)
    }

    @Test
    fun `resolves raw non-zip stream as NotZip`() {
        val mkvHeader = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte()) + ByteArray(64)
        val res = SplitStreamHelper.resolveZipPayload(mkvHeader.size.toLong()) { off, len ->
            mkvHeader.copyOfRange(off.toInt(), minOf(mkvHeader.size, off.toInt() + len))
        }
        assertTrue(res is SplitStreamHelper.ZipPayloadResult.NotZip)
    }

    @Test
    fun `resolves STORE zip movie entry and skips preceding nfo file`() {
        val nfoContent = "info".toByteArray(Charsets.UTF_8)
        val moviePayload = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 1, 2, 3, 4, 5, 6)

        val out = ByteArrayOutputStream()
        out.write(buildZipLocalHeader("readme.nfo", method = 0, compressedSize = nfoContent.size.toLong(), uncompressedSize = nfoContent.size.toLong()))
        out.write(nfoContent)
        val movieHeader = buildZipLocalHeader("Movie.2024.mkv", method = 0, compressedSize = moviePayload.size.toLong(), uncompressedSize = moviePayload.size.toLong())
        out.write(movieHeader)
        val expectedDataOffset = out.size().toLong()
        out.write(moviePayload)
        val stream = out.toByteArray()

        val res = SplitStreamHelper.resolveZipPayload(stream.size.toLong()) { off, len ->
            stream.copyOfRange(off.toInt(), minOf(stream.size, off.toInt() + len))
        }
        assertTrue(res is SplitStreamHelper.ZipPayloadResult.StoreMediaEntry)
        val entry = res as SplitStreamHelper.ZipPayloadResult.StoreMediaEntry
        assertEquals("Movie.2024.mkv", entry.entryName)
        assertEquals(expectedDataOffset, entry.dataStartOffset)
        assertEquals(moviePayload.size.toLong(), entry.dataLength)
    }

    @Test
    fun `reports unsupported for deflated or encrypted zip entries`() {
        val deflated = buildZipLocalHeader("Movie.mkv", method = 8, compressedSize = 100, uncompressedSize = 200)
        val resDeflate = SplitStreamHelper.resolveZipPayload(500L) { off, len ->
            deflated.copyOfRange(off.toInt(), minOf(deflated.size, off.toInt() + len))
        }
        assertTrue(resDeflate is SplitStreamHelper.ZipPayloadResult.Unsupported)

        val encrypted = buildZipLocalHeader("Movie.mkv", method = 0, compressedSize = 100, uncompressedSize = 100, flags = 0x0001)
        val resEnc = SplitStreamHelper.resolveZipPayload(500L) { off, len ->
            encrypted.copyOfRange(off.toInt(), minOf(encrypted.size, off.toInt() + len))
        }
        assertTrue(resEnc is SplitStreamHelper.ZipPayloadResult.Unsupported)
    }

    @Test
    fun `skips PK 07 08 spanning signature before split zip local header`() {
        val moviePayload = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 9, 8, 7, 6)
        val out = ByteArrayOutputStream()
        // WinZip / Info-ZIP spanning signature PK\x07\x08
        out.write(byteArrayOf(0x50, 0x4B, 0x07, 0x08))
        out.write(buildZipLocalHeader("Movie.4K.mkv", method = 0, compressedSize = moviePayload.size.toLong(), uncompressedSize = moviePayload.size.toLong()))
        val expectedOffset = out.size().toLong()
        out.write(moviePayload)
        val stream = out.toByteArray()

        val res = SplitStreamHelper.resolveZipPayload(stream.size.toLong()) { off, len ->
            stream.copyOfRange(off.toInt(), minOf(stream.size, off.toInt() + len))
        }
        assertTrue(res is SplitStreamHelper.ZipPayloadResult.StoreMediaEntry)
        val entry = res as SplitStreamHelper.ZipPayloadResult.StoreMediaEntry
        assertEquals("Movie.4K.mkv", entry.entryName)
        assertEquals(expectedOffset, entry.dataStartOffset)
        assertEquals(moviePayload.size.toLong(), entry.dataLength)
    }

    @Test
    fun `reports clear unsupported errors for 7z and RAR split archives`() {
        val sevenZ = byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C, 0x00, 0x04) + ByteArray(64)
        val res7z = SplitStreamHelper.resolveZipPayload(sevenZ.size.toLong()) { off, len ->
            sevenZ.copyOfRange(off.toInt(), minOf(sevenZ.size, off.toInt() + len))
        }
        assertTrue(res7z is SplitStreamHelper.ZipPayloadResult.Unsupported)
        assertTrue(SplitStreamHelper.isPermanentArchiveError((res7z as SplitStreamHelper.ZipPayloadResult.Unsupported).reason))

        val rar = byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00) + ByteArray(64)
        val resRar = SplitStreamHelper.resolveZipPayload(rar.size.toLong()) { off, len ->
            rar.copyOfRange(off.toInt(), minOf(rar.size, off.toInt() + len))
        }
        assertTrue(resRar is SplitStreamHelper.ZipPayloadResult.Unsupported)
        assertTrue(SplitStreamHelper.isPermanentArchiveError((resRar as SplitStreamHelper.ZipPayloadResult.Unsupported).reason))
    }

    @Test
    fun `caches resolved zip payload across seeks`() {
        SplitStreamHelper.clearCache()
        val moviePayload = ByteArray(16) { it.toByte() }
        val out = ByteArrayOutputStream()
        out.write(buildZipLocalHeader("Cached.mp4", method = 0, compressedSize = 16, uncompressedSize = 16))
        out.write(moviePayload)
        val stream = out.toByteArray()

        var readCalls = 0
        val first = SplitStreamHelper.resolveZipPayloadCached(listOf(55, 56), stream.size.toLong()) { off, len ->
            readCalls++
            stream.copyOfRange(off.toInt(), minOf(stream.size, off.toInt() + len))
        }
        val callsAfterFirst = readCalls
        val second = SplitStreamHelper.resolveZipPayloadCached(listOf(55, 56), stream.size.toLong()) { off, len ->
            readCalls++
            stream.copyOfRange(off.toInt(), minOf(stream.size, off.toInt() + len))
        }
        assertTrue(first is SplitStreamHelper.ZipPayloadResult.StoreMediaEntry)
        assertEquals(first, second)
        assertEquals(callsAfterFirst, readCalls)
    }
}

