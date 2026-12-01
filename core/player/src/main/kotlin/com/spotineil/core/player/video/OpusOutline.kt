package com.spotineil.core.player.video

import android.media.MediaExtractor
import android.media.MediaFormat
import io.github.jaredmdobson.concentus.OpusDecoder
import io.github.jaredmdobson.concentus.OpusException
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/**
 * Makes a [SoundtrackOutline] straight from Opus packets, without Android's decoder: that one is
 * handed each 1/50 s of sound separately, which can take minutes for a song. Only good enough to
 * compare (one channel, up to 12 kHz), never to listen to.
 */
internal class OpusOutline {
    private val decoder = OpusDecoder(SAMPLE_RATE, 1)
    private val outline = SoundtrackOutline(SAMPLE_RATE, 1)
    private val pcm = ShortArray(MAX_PACKET_SAMPLES)

    /** Adds the next packet. Throws when it can't be read. */
    fun add(packet: ByteArray, length: Int, offset: Int = 0) {
        val samples = try {
            decoder.decode(packet, offset, length, pcm, 0, MAX_PACKET_SAMPLES, false)
        } catch (e: OpusException) {
            throw IOException("Unreadable Opus sound", e)
        } catch (e: RuntimeException) {
            // It can also fail like this on damaged sound.
            throw IOException("Unreadable Opus sound", e)
        }
        if (samples <= 0) throw IOException("Empty Opus sound")
        outline.add(pcm, samples)
    }

    fun result(): FloatArray = outline.result()

    companion object {
        const val SAMPLE_RATE = 24_000

        /** A packet holds at most 120 ms. */
        private const val MAX_PACKET_SAMPLES = SAMPLE_RATE * 120 / 1000

        /** The outline of [file], or null when its sound isn't ordinary (mono or stereo) Opus. */
        fun read(file: File, checkCancelled: () -> Unit): FloatArray? {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(file.path)
                val track = (0 until extractor.trackCount).firstOrNull {
                    val format = extractor.getTrackFormat(it)
                    format.getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_OPUS &&
                        format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) <= 2
                } ?: return null
                extractor.selectTrack(track)
                val reader = OpusOutline()
                val buffer = ByteBuffer.allocate(64 * 1024)
                var packets = 0
                while (true) {
                    checkCancelled()
                    buffer.clear()
                    val length = extractor.readSampleData(buffer, 0)
                    if (length < 0) break
                    reader.add(buffer.array(), length)
                    packets++
                    if (!extractor.advance()) break
                }
                return if (packets > 0) reader.result() else null
            } finally {
                extractor.release()
            }
        }
    }
}
