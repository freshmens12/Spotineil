package com.spotineil.core.data.innertube

import com.metrolist.innertubex.InnerTubeHttpException
import com.spotineil.core.model.SpotineilException
import io.ktor.http.HttpStatusCode
import java.net.SocketTimeoutException
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class InnerTubeErrorsTest {

    @Test
    fun `an HTTP failure becomes a server error with its code`() {
        val mapped = InnerTubeHttpException("search", HttpStatusCode.BadRequest).asSpotineilFailure()
        assertTrue(mapped is SpotineilException.Server)
        assertEquals(400, (mapped as SpotineilException.Server).code)
        assertTrue(
            InnerTubeHttpException("browse", HttpStatusCode.ServiceUnavailable).asSpotineilFailure()
                is SpotineilException.Server,
        )
    }

    @Test
    fun `a missing page is not found`() {
        val mapped = InnerTubeHttpException("browse", HttpStatusCode.NotFound).asSpotineilFailure()
        assertTrue(mapped is SpotineilException.NotFound)
    }

    @Test
    fun `timeouts and broken connections count as offline`() = runTest {
        assertTrue(SocketTimeoutException("timed out").asSpotineilFailure() is SpotineilException.Network)
        val timeout = runCatching { withTimeout(20) { delay(5_000) } }.exceptionOrNull()
        assertTrue(timeout!!.asSpotineilFailure() is SpotineilException.Network)
    }

    @Test
    fun `domain errors are left alone`() {
        val notFound = SpotineilException.NotFound()
        assertSame(notFound, notFound.asSpotineilFailure())
    }
}
