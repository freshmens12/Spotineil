package com.spotineil.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.spotineil.core.designsystem.theme.LocalDataSaver

/**
 * The sharpest version of a YouTube thumbnail that actually loads, for screens that show the
 * artwork big (Immersive). Song thumbnails are usually the small default image, which looks soft
 * stretched full-screen; YouTube serves the same picture at 1280×720 (`maxresdefault`) for most
 * videos. Each candidate is probed once per song (Coil caches the result); the given [imageUrl]
 * shows meanwhile, so there is no blank flash, and videos without a big image fall back to it.
 * With Data saver on, probing stops at `sddefault`.
 *
 * The result is keyed by [imageUrl], so a new song starts from its own artwork at once and an
 * older probe can never overwrite it (the previous song's picture used to stay in Immersive).
 */
@Composable
fun rememberHiResArtwork(imageUrl: String?): String? {
    val dataSaver = LocalDataSaver.current
    val candidates = remember(imageUrl, dataSaver) { hiResCandidates(imageUrl, dataSaver) }
    val context = LocalContext.current
    var resolved by remember(imageUrl, dataSaver) { mutableStateOf(imageUrl) }
    LaunchedEffect(candidates) {
        if (candidates.size <= 1) return@LaunchedEffect
        val loader = context.imageLoader
        for (candidate in candidates) {
            val request = ImageRequest.Builder(context).data(candidate).size(48).build()
            if (loader.execute(request) is SuccessResult) {
                resolved = candidate
                break
            }
        }
    }
    return resolved
}

/** The URLs to try for [imageUrl], sharpest first; just itself when it is not a YouTube thumbnail. */
internal fun hiResCandidates(imageUrl: String?, dataSaver: Boolean): List<String?> {
    if (imageUrl.isNullOrBlank()) return listOf(imageUrl)
    val match = Regex("""^(https://i\.ytimg\.com/vi/[^/]+/)[^/]+$""").find(imageUrl) ?: return listOf(imageUrl)
    val base = match.groupValues[1]
    val names = if (dataSaver) {
        listOf("sddefault.jpg", "hqdefault.jpg")
    } else {
        listOf("maxresdefault.jpg", "sddefault.jpg", "hqdefault.jpg")
    }
    return (names.map { base + it } + imageUrl).distinct()
}
