package com.spotineil.core.player.video

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/**
 * H.264 comes in two layouts with the same content: each piece either starts with 00 00 01 (what
 * Android gives, and AVI wants) or with its length (what MP4 and MKV want).
 */
internal object H264Bytes {

    /** The pieces (without their 00 00 01) as (start, end) pairs. */
    fun units(data: ByteArray, length: Int): List<IntRange> {
        val starts = mutableListOf<Int>() // the first byte after each 00 00 01
        var i = 0
        while (i + 2 < length) {
            if (data[i + 2].toInt() and 0xFF > 1) {
                i += 3
            } else if (data[i].toInt() == 0 && data[i + 1].toInt() == 0 && data[i + 2].toInt() == 1) {
                starts += i + 3
                i += 3
            } else {
                i++
            }
        }
        return starts.mapIndexedNotNull { n, start ->
            var end = if (n + 1 < starts.size) starts[n + 1] - 3 else length
            // Zeros before the next start belong to it (00 00 00 01); a piece never ends with one.
            while (end > start && data[end - 1].toInt() == 0) end--
            if (end > start) start until end else null
        }
    }

    /** One picture with lengths instead of 00 00 01. */
    fun withLengths(data: ByteArray, length: Int): ByteArray {
        val units = units(data, length)
        if (units.isEmpty()) throw IOException("Unknown H.264 layout")
        val out = ByteBuffer.allocate(units.sumOf { it.count() + 4 })
        for (unit in units) out.putInt(unit.count()).put(data, unit.first, unit.count())
        return out.array()
    }

    /** The settings record MP4 and MKV keep ("avcC"), from Android's two settings (SPS and PPS). */
    fun settings(sps: ByteArray, pps: ByteArray): ByteArray {
        fun list(data: ByteArray) = units(data, data.size).map { data.copyOfRange(it.first, it.last + 1) }
        val all = list(sps) + list(pps)
        val spsList = all.filter { it[0].toInt() and 0x1F == 7 }
        val ppsList = all.filter { it[0].toInt() and 0x1F == 8 }
        val first = spsList.firstOrNull()?.takeIf { it.size >= 4 } ?: throw IOException("No H.264 settings")
        if (ppsList.isEmpty()) throw IOException("No H.264 settings")
        return ByteArrayOutputStream().apply {
            write(byteArrayOf(1, first[1], first[2], first[3], 0xFF.toByte()))
            write(0xE0 or spsList.size)
            for (s in spsList) { write(s.size shr 8); write(s.size); write(s) }
            write(ppsList.size)
            for (p in ppsList) { write(p.size shr 8); write(p.size); write(p) }
        }.toByteArray()
    }
}

/**
 * Labels an MP4 file as QuickTime (.mov). The two formats have the same structure; players tell
 * them apart by the type at the very start of the file, which keeps its size.
 */
internal fun labelAsQuickTime(file: File) {
    RandomAccessFile(file, "rw").use { f ->
        val head = ByteArray(16)
        f.readFully(head)
        val size = ByteBuffer.wrap(head).int
        val type = String(head, 4, 4, Charsets.US_ASCII)
        if (type != "ftyp" || size < 16 || size % 4 != 0 || size > f.length()) throw IOException("Not an MP4 file")
        f.seek(8)
        f.write("qt  ".toByteArray(Charsets.US_ASCII))
        f.writeInt(0x20050300) // the QuickTime version this structure dates from
        // Every "also works as" entry too: some players look at those.
        repeat((size - 16) / 4) { f.write("qt  ".toByteArray(Charsets.US_ASCII)) }
    }
}
