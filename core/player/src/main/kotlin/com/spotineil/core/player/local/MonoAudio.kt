package com.spotineil.core.player.local

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The mono audio switch (Settings → Playback → Mono audio), shared with the audio processor. */
object MonoAudio {
    @Volatile var enabled: Boolean = false
}

/** Averages left and right into one mono value per frame (keeps headroom, no clipping). */
internal fun downmixFrames(left: FloatArray, right: FloatArray, frames: Int): FloatArray =
    FloatArray(frames) { (left[it] + right[it]) * 0.5f }

/**
 * Media3 audio processor that mixes stereo PCM down to mono (average of left and right). Only
 * stereo PCM (16-bit or float) is accepted; anything else passes through untouched. Turning the
 * switch off makes it inactive, so changes apply from the next song.
 */
@OptIn(UnstableApi::class)
internal class MonoDownmixAudioProcessor : AudioProcessor {
    private var pendingFormat = AudioFormat.NOT_SET
    private var format = AudioFormat.NOT_SET
    private var outputBuffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private var inputEnded = false

    override fun configure(inputAudioFormat: AudioFormat): AudioFormat {
        val supported = inputAudioFormat.channelCount == 2 &&
            (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT)
        pendingFormat = if (supported) AudioFormat(inputAudioFormat.sampleRate, 1, inputAudioFormat.encoding) else AudioFormat.NOT_SET
        return pendingFormat
    }

    override fun isActive(): Boolean = pendingFormat != AudioFormat.NOT_SET && MonoAudio.enabled

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining() || format == AudioFormat.NOT_SET) return
        val float = format.encoding == C.ENCODING_PCM_FLOAT
        val inputFrameBytes = 2 * (if (float) 4 else 2)
        val frames = inputBuffer.remaining() / inputFrameBytes
        if (frames <= 0) return
        val out = ByteBuffer.allocateDirect(frames * format.bytesPerFrame).order(ByteOrder.nativeOrder())
        if (float) {
            for (i in 0 until frames) {
                val l = inputBuffer.getFloat()
                val r = inputBuffer.getFloat()
                out.putFloat((l + r) * 0.5f)
            }
        } else {
            for (i in 0 until frames) {
                val l = inputBuffer.getShort().toInt()
                val r = inputBuffer.getShort().toInt()
                out.putShort(((l + r) / 2).coerceIn(-32768, 32767).toShort())
            }
        }
        out.flip()
        inputBuffer.position(inputBuffer.limit())
        outputBuffer = out
    }

    override fun queueEndOfStream() {
        inputEnded = true
    }

    override fun getOutput(): ByteBuffer {
        if (!outputBuffer.hasRemaining()) return AudioProcessor.EMPTY_BUFFER
        val out = outputBuffer
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        return out
    }

    override fun isEnded(): Boolean = inputEnded && !outputBuffer.hasRemaining()

    override fun flush() {
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        inputEnded = false
        format = pendingFormat
    }

    override fun reset() {
        flush()
        pendingFormat = AudioFormat.NOT_SET
        format = AudioFormat.NOT_SET
    }
}
