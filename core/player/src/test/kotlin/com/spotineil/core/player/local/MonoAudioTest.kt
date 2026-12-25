package com.spotineil.core.player.local

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(UnstableApi::class)
class MonoAudioTest {

    @Test
    fun `downmix math averages left and right`() {
        val out = downmixFrames(floatArrayOf(-1f, 1f, 1f), floatArrayOf(1f, 1f, 0f), 3)
        assertArrayEquals(floatArrayOf(0f, 1f, 0.5f), out, 0.0001f)
    }

    @Test
    fun `float stereo input becomes mono`() {
        MonoAudio.enabled = true
        try {
            val p = MonoDownmixAudioProcessor()
            val format = AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT)
            val configured = p.configure(format)
            assertEquals(1, configured.channelCount)
            assertTrue(p.isActive())
            p.flush()
            val input = ByteBuffer.allocateDirect(3 * 2 * 4).order(ByteOrder.nativeOrder())
            input.putFloat(-1f).putFloat(1f)
            input.putFloat(1f).putFloat(1f)
            input.putFloat(1f).putFloat(0f)
            input.flip()
            p.queueInput(input)
            val out = p.getOutput()
            assertEquals(3 * 4, out.remaining())
            assertEquals(0f, out.getFloat(), 0.0001f)
            assertEquals(1f, out.getFloat(), 0.0001f)
            assertEquals(0.5f, out.getFloat(), 0.0001f)
        } finally {
            MonoAudio.enabled = false
        }
    }

    @Test
    fun `16 bit stereo input becomes mono`() {
        MonoAudio.enabled = true
        try {
            val p = MonoDownmixAudioProcessor()
            val format = AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT)
            assertEquals(1, p.configure(format).channelCount)
            p.flush()
            val input = ByteBuffer.allocateDirect(3 * 2 * 2).order(ByteOrder.nativeOrder())
            input.putShort((-32768).toShort()).putShort(32767)
            input.putShort(32767).putShort(32767)
            input.putShort(32767).putShort(0)
            input.flip()
            p.queueInput(input)
            val out = p.getOutput()
            assertEquals(3 * 2, out.remaining())
            assertEquals(0, out.getShort().toInt())
            assertEquals(32767, out.getShort().toInt())
            assertEquals(16383, out.getShort().toInt())
        } finally {
            MonoAudio.enabled = false
        }
    }

    @Test
    fun `other formats are not accepted`() {
        val p = MonoDownmixAudioProcessor()
        val mono = AudioFormat(48_000, 1, C.ENCODING_PCM_16BIT)
        assertEquals(AudioFormat.NOT_SET, p.configure(mono))
        val pcmAlaw = AudioFormat(48_000, 2, C.ENCODING_PCM_8BIT)
        assertEquals(AudioFormat.NOT_SET, p.configure(pcmAlaw))
    }

    @Test
    fun `inactive when the switch is off`() {
        MonoAudio.enabled = false
        val p = MonoDownmixAudioProcessor()
        p.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        assertFalse(p.isActive())
    }
}
