package com.spotineil.core.player.video

import com.spotineil.core.data.innertube.StreamPiece
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import kotlinx.coroutines.flow.Flow

/** Saves a video's picture or sound into a file, carrying on where an earlier try stopped. */
internal object PieceDownload {

    /** Where to carry on: cut the file to [length] bytes and ask for the part at [timeMs]. */
    class Resume(val length: Long, val timeMs: Long)

    /** The start of the last part that may be incomplete, from the file's own index. */
    fun resumePoint(file: File): Resume {
        val size = file.length()
        if (size == 0L) return Resume(0, 0)
        val head = file.inputStream().use { input ->
            val bytes = ByteArray(minOf(size, MAX_HEADER_BYTES).toInt())
            var done = 0
            while (done < bytes.size) {
                val n = input.read(bytes, done, bytes.size - done)
                if (n < 0) break
                done += n
            }
            bytes.copyOf(done)
        }
        // Without the whole header there is nothing to go by: start again.
        val part = SegmentIndex.parse(head)?.at(size) ?: return Resume(0, 0)
        return if (part.timeMs <= 0L) Resume(0, 0) else Resume(part.offset, part.timeMs)
    }

    /**
     * Saves the whole stream into [file] ([total] bytes when known). [open] starts it at a time.
     * [onBytes] gets the file's length as it grows.
     */
    suspend fun save(file: File, total: Long?, open: (startMs: Long) -> Flow<StreamPiece>, onBytes: (Long) -> Unit) {
        if (total != null && file.length() == total) return
        val resume = if (total != null && file.length() > total) Resume(0, 0) else resumePoint(file)
        RandomAccessFile(file, "rw").use { out ->
            out.setLength(resume.length)
            out.seek(resume.length)
            var next = resume.length
            onBytes(next)
            open(resume.timeMs).collect { piece ->
                // Already there: the header, and parts before the place to carry on.
                if (piece.offset + piece.bytes.size <= next) return@collect
                if (piece.offset > next) throw IOException("A part of the video is missing")
                val skip = (next - piece.offset).toInt()
                out.write(piece.bytes, skip, piece.bytes.size - skip)
                next += piece.bytes.size - skip
                onBytes(next)
            }
            if (next == 0L || (total != null && next != total)) throw IOException("The video is incomplete")
        }
    }

    private const val MAX_HEADER_BYTES = 1L shl 20
}
