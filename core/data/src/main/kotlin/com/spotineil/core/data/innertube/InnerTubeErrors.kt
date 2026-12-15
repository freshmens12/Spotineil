package com.spotineil.core.data.innertube

import com.metrolist.innertubex.InnerTubeHttpException
import com.spotineil.core.model.SpotineilException
import java.io.IOException
import kotlinx.coroutines.TimeoutCancellationException

/**
 * Turns the raw YouTube client failures into the domain errors the screens know how to
 * describe. Without this, a refused or timed-out request reaches the UI as the catch-all
 * "Something went wrong.", which tells the person nothing.
 */
internal fun Throwable.asSpotineilFailure(): Throwable = when (this) {
    is SpotineilException -> this
    is InnerTubeHttpException -> when (status.value) {
        404 -> SpotineilException.NotFound()
        else -> SpotineilException.Server(status.value)
    }
    is TimeoutCancellationException -> SpotineilException.Network(this)
    is IOException -> SpotineilException.Network(this)
    else -> this
}
