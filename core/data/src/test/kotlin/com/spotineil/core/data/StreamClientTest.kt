package com.spotineil.core.data

import com.spotineil.core.data.innertube.streamClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.readAvailable
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A slow connection must be able to finish a big part of a video; only one that stopped gives up. */
class StreamClientTest {

    private val server = MockWebServer()

    // Like the app's own client, but with a limit of 1 second instead of 30.
    private val base = HttpClient(OkHttp) {
        install(HttpTimeout) {
            requestTimeoutMillis = 1_000
            connectTimeoutMillis = 5_000
            socketTimeoutMillis = 5_000
        }
    }

    @Before fun start() = server.start()

    @After fun stop() {
        base.close()
        server.shutdown()
    }

    /** Reads the answer bit by bit, as the stream library does. Returns how many bytes arrived. */
    private fun read(client: HttpClient): Int = runBlocking {
        client.prepareGet(server.url("/").toString()).execute { response ->
            val channel = response.bodyAsChannel()
            val buffer = ByteArray(4 * 1024)
            var total = 0
            while (true) {
                val n = channel.readAvailable(buffer, 0, buffer.size)
                if (n < 0) break
                total += n
            }
            total
        }
    }

    private val slow get() = MockResponse().setBody(Buffer().write(ByteArray(30_000))).throttleBody(3_000, 300, TimeUnit.MILLISECONDS)

    @Test
    fun `a slow part arrives completely`() {
        server.enqueue(slow)
        assertEquals(30_000, read(streamClient(base, stalledMs = 2_000)))
    }

    @Test
    fun `other requests keep their limit`() {
        // Also shows that the test above really needs longer than the limit.
        server.enqueue(slow)
        val error = runCatching { read(base) }.exceptionOrNull()
        val causes = generateSequence(error) { it.cause }.toList()
        assertTrue("was: $causes", causes.any { it is HttpRequestTimeoutException })
    }

    @Test
    fun `a connection where nothing arrives any more gives up`() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val before = System.nanoTime()
        assertTrue(runCatching { read(streamClient(base, stalledMs = 700)) }.isFailure)
        assertTrue((System.nanoTime() - before) / 1_000_000 < 4_500)
    }
}
