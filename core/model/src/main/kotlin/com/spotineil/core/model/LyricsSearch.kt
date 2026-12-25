package com.spotineil.core.model

/** Search words cleaned up: trimmed, lower-case, runs of spaces collapsed. Shorter than 2 = "". */
fun normalizeLyricsSearch(query: String): String {
    val q = query.trim().lowercase().replace(Regex("\\s+"), " ")
    return if (q.length < 2) "" else q
}

/**
 * The first line of [text] that contains [query], trimmed to at most [maxChars] characters around
 * the match (with "…" where it was cut). Null when no line matches.
 */
fun lyricsSnippet(text: String, query: String, maxChars: Int = 80): String? {
    val q = normalizeLyricsSearch(query)
    if (q.isEmpty()) return null
    val line = text.lineSequence().map { it.trim() }.firstOrNull { it.lowercase().contains(q) } ?: return null
    if (line.length <= maxChars) return line
    val matchAt = line.lowercase().indexOf(q).coerceAtLeast(0)
    val start = (matchAt - (maxChars - q.length).coerceAtLeast(0) / 2)
        .coerceIn(0, (line.length - maxChars).coerceAtLeast(0))
    val end = (start + maxChars).coerceAtMost(line.length)
    val cut = line.substring(start, end).trim()
    return (if (start > 0) "…" else "") + cut + (if (end < line.length) "…" else "")
}
