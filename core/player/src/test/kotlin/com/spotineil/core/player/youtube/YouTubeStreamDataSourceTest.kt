package com.spotineil.core.player.youtube

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.spotineil.core.data.innertube.InnerTubeCatalogRepository
import com.spotineil.core.data.innertube.ResolvedYouTubeStream
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

/**
 * ExoPlayer tries again after a connection problem (an IOException), but any other error stops the
 * song, and then the queue skips it. So a failed connection must never turn into another error.
 */
@OptIn(UnstableApi::class)
class YouTubeStreamDataSourceTest {

    private val uri = mockk<Uri> {
        every { pathSegments } returns listOf("songId")
        every { scheme } returns "ytmusic"
    }

    /** Uses the DataSpec like ExoPlayer's own bandwidth meter does. */
    private class Meter : TransferListener {
        var started = 0
        var ended = 0
        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) { started++ }
        override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) = Unit
        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
            dataSpec.isFlagSet(DataSpec.FLAG_ALLOW_GZIP)
            ended++
        }
    }

    @Before @After fun clearCache() = ResolvedStreamCache.clear()

    private fun offline() = mockk<InnerTubeCatalogRepository> { coEvery { resolveStream(any(), any()) } throws IOException("no connection") }

    @Test
    fun `closing after a connection that failed is safe`() {
        val meter = Meter()
        val source = YouTubeStreamDataSource(offline()).apply { addTransferListener(meter) }
        assertThrows(IOException::class.java) { source.open(DataSpec(uri)) }
        source.close()
        source.close()
        assertEquals(0, meter.started)
        assertEquals(0, meter.ended)
    }

    @Test
    fun `the player's own source can be closed after a failure too`() {
        val meter = Meter()
        val factory = RoutingDataSourceFactory({ mockk(relaxed = true) }, { YouTubeStreamDataSource(offline()) })
        val source = factory.createDataSource().apply { addTransferListener(meter) }
        // As ExoPlayer does it: the first problem must be the one it sees.
        val seen = assertThrows(IOException::class.java) {
            try {
                source.open(DataSpec(uri))
            } finally {
                source.close()
            }
        }
        assertEquals("no connection", seen.message)
    }

    @Test
    fun `a connection that worked is reported exactly once, and the source can be used again`() {
        ResolvedStreamCache.put(
            ResolvedYouTubeStream("songId", null, emptyMap(), null, 3L) { flowOf(byteArrayOf(1, 2, 3)) },
        )
        val meter = Meter()
        val source = YouTubeStreamDataSource(offline()).apply { addTransferListener(meter) }
        repeat(2) { round ->
            assertEquals(3L, source.open(DataSpec(uri)))
            assertEquals(3, source.read(ByteArray(8), 0, 8))
            source.close()
            source.close()
            assertEquals(round + 1, meter.started)
            assertEquals(round + 1, meter.ended)
        }
    }
}
