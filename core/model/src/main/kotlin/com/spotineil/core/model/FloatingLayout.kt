package com.spotineil.core.model

/**
 * A rectangle in pixels, used to keep the floating widgets (the mini player and the Home
 * microphone) from resting on top of each other. Pure math, so it can be unit-tested.
 */
data class FloatRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height

    fun overlaps(other: FloatRect): Boolean =
        left < other.right && right > other.left && top < other.bottom && bottom > other.top

    /** This rect moved so it sits fully inside a [boundsWidth] x [boundsHeight] area. */
    fun clampedTo(boundsWidth: Float, boundsHeight: Float): FloatRect = FloatRect(
        left = left.coerceIn(0f, (boundsWidth - width).coerceAtLeast(0f)),
        top = top.coerceIn(0f, (boundsHeight - height).coerceAtLeast(0f)),
        width = width,
        height = height,
    )
}

/**
 * Where [moved] should rest so it no longer overlaps [fixed]: the smallest shift out along
 * any edge wins, and the result is clamped inside the bounds. With a null [fixed], no
 * overlap, or a [moved] that already fits, the (clamped) rect comes back unchanged.
 */
fun resolveFloatingOverlap(
    moved: FloatRect,
    fixed: FloatRect?,
    boundsWidth: Float,
    boundsHeight: Float,
): FloatRect {
    val clamped = moved.clampedTo(boundsWidth, boundsHeight)
    if (fixed == null || !clamped.overlaps(fixed)) return clamped

    val candidates = listOf(
        clamped.copy(left = fixed.left - clamped.width),
        clamped.copy(left = fixed.right),
        clamped.copy(top = fixed.top - clamped.height),
        clamped.copy(top = fixed.bottom),
    )
    fun distance(from: FloatRect, to: FloatRect): Float =
        kotlin.math.abs(to.left - from.left) + kotlin.math.abs(to.top - from.top)

    val fits = candidates
        .map { it.clampedTo(boundsWidth, boundsHeight) }
        .filter { !it.overlaps(fixed) }
    val best = (fits.ifEmpty { candidates.map { it.clampedTo(boundsWidth, boundsHeight) } })
        .minByOrNull { distance(clamped, it) }
    return best ?: clamped
}
