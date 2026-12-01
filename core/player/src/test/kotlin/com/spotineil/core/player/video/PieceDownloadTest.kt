package com.spotineil.core.player.video

import com.spotineil.core.data.innertube.StreamPiece
import java.io.IOException
import java.nio.ByteBuffer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PieceDownloadTest {

    @get:Rule val folder = TemporaryFolder()

    private val partSize = 1_000
    private val parts = 6

    /** An MP4 header with an index of six 5-second parts. */
    private val header: ByteArray = run {
        fun box(type: String, body: ByteArray) = ByteBuffer.allocate(8 + body.size).putInt(8 + body.size).put(type.toByteArray()).put(body).array()
        val sidx = ByteBuffer.allocate(24 + parts * 12)
        sidx.putInt(0).putInt(1).putInt(1_000).putInt(0).putInt(0).putShort(0).putShort(parts.toShort())
        repeat(parts) { sidx.putInt(partSize).putInt(5_000).putInt(0) }
        box("ftyp", ByteArray(16)) + box("moov", ByteArray(200)) + box("sidx", sidx.array())
    }
    private val whole = header + ByteArray(parts * partSize) { (it * 31).toByte() }
    private val asked = mutableListOf<Long>()

    /** Like YouTube's stream: the header first, then whole parts from the one at the asked time. */
    private fun stream(startMs: Long, stopAfter: Int = Int.MAX_VALUE, skipPart: Int = -1): Flow<StreamPiece> = flow {
        asked += startMs
        emit(StreamPiece(header, 0, true, null))
        var sent = 0
        for (part in (startMs / 5_000).toInt() until parts) {
            if (sent++ >= stopAfter) throw IOException("connection lost")
            if (part == skipPart) continue
            val from = header.size + part * partSize
            emit(StreamPiece(whole.copyOfRange(from, from + partSize), from.toLong(), false, part * 5_000L))
        }
    }

    @Test
    fun `carries on from the last complete part after the connection is lost`() = runBlocking {
        val file = folder.newFile()
        assertThrows(IOException::class.java) {
            runBlocking { PieceDownload.save(file, whole.size.toLong(), { stream(it, stopAfter = 3) }, {}) }
        }
        assertEquals(header.size + 3L * partSize, file.length())
        val lengths = mutableListOf<Long>()
        PieceDownload.save(file, whole.size.toLong(), { stream(it) }, { lengths += it })
        assertEquals(listOf(0L, 15_000L), asked)
        assertEquals(header.size + 3L * partSize, lengths.first())
        assertArrayEquals(whole, file.readBytes())
    }

    @Test
    fun `a part that was cut in the middle is fetched again`() = runBlocking {
        val file = folder.newFile().apply { writeBytes(whole.copyOf(header.size + 2 * partSize + 345)) }
        PieceDownload.save(file, whole.size.toLong(), { stream(it) }, {})
        assertEquals(listOf(10_000L), asked)
        assertArrayEquals(whole, file.readBytes())
    }

    @Test
    fun `starts again when there isn't even a whole header or the file is too long`() = runBlocking {
        for (bad in listOf(whole.copyOf(header.size - 10), whole + ByteArray(99))) {
            asked.clear()
            val file = folder.newFile().apply { writeBytes(bad) }
            PieceDownload.save(file, whole.size.toLong(), { stream(it) }, {})
            assertEquals(listOf(0L), asked)
            assertArrayEquals(whole, file.readBytes())
        }
    }

    @Test
    fun `a finished file isn't downloaded again, and missing parts are noticed`() {
        val done = folder.newFile().apply { writeBytes(whole) }
        runBlocking { PieceDownload.save(done, whole.size.toLong(), { error("not needed") }, {}) }
        for (missing in listOf(2, parts - 1)) {
            assertThrows(IOException::class.java) {
                runBlocking { PieceDownload.save(folder.newFile(), whole.size.toLong(), { stream(it, skipPart = missing) }, {}) }
            }
        }
    }
}
