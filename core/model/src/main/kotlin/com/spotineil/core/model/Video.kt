package com.spotineil.core.model

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/** A song's official music video. */
@Serializable
data class MusicVideo(
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
)

/** A music video to save: which one, in which size and as which kind of file. */
@Serializable
data class VideoChoice(
    val videoId: String,
    val size: VideoSize,
    val format: VideoFileFormat,
    val durationMs: Long,
    /** The sound's size in bytes when known. */
    val soundBytes: Long? = null,
)

/** One size a video really comes in. */
@Serializable
data class VideoSize(
    val width: Int,
    val height: Int,
    /** The picture's type, e.g. video/webm (VP9) or video/mp4 (H.264 or AV1). */
    val mimeType: String,
    /** The picture's size in bytes when known (the sound is extra). */
    val bytes: Long?,
) {
    /**
     * The size people know it by: 720, 1080, 1440 (2K) or 2160 (4K). Wide films are less tall than
     * their name says (1920×804 is a 1080p video) and upright ones are turned, so both sides count.
     */
    val quality: Int
        get() {
            val lines = max(min(width, height), (max(width, height) * 9f / 16f).roundToInt())
            return STANDARD.firstOrNull { kotlin.math.abs(lines - it) <= it / 20 } ?: lines
        }

    companion object {
        private val STANDARD = listOf(144, 240, 360, 480, 720, 1080, 1440, 2160)
    }
}

/** The kinds of video file a music video can be saved as. */
@Serializable
enum class VideoFileFormat(val extension: String, val mimeType: String) {
    /** H.264 + AAC: plays almost everywhere. Converted on the phone. */
    Mp4("mp4", "video/mp4"),

    /** H.264 + AAC in Apple's QuickTime file. Converted on the phone. */
    Mov("mov", "video/quicktime"),

    /** H.264 + MP3, for older players. Converted on the phone. */
    Avi("avi", "video/x-msvideo"),

    /** The picture and sound exactly as they come: the best quality and the fastest to save. */
    Mkv("mkv", "video/x-matroska"),
    ;

    /** Whether the video has to be converted to H.264 first. */
    val needsH264: Boolean get() = this != Mkv
}

/**
 * Which moment of a music video belongs to each moment of its song. A video can start with an
 * intro or stop the song for a scene, so different parts of a song can be shifted differently.
 */
@Serializable
data class VideoTimeline(val parts: List<Part>) {
    /** From [songStartMs] on, the video is [shiftMs] ahead of the song. */
    @Serializable
    data class Part(val songStartMs: Long, val shiftMs: Long)

    /** The video's time for [songMs] (below 0 when the video hasn't started yet at that point). */
    fun videoTime(songMs: Long): Long = songMs + (parts.lastOrNull { it.songStartMs <= songMs } ?: parts.first()).shiftMs

    companion object {
        /** The song and the video are the same recording. */
        val Same = VideoTimeline(listOf(Part(0L, 0L)))
    }
}

/** A music video file on this phone. */
data class SavedVideo(
    val uri: String,
    val name: String,
    val sizeBytes: Long,
    val savedAt: Long,
    val artworkUrl: String? = null,
) {
    private val parts get() = NAME.matchEntire(name)?.groupValues

    /** It has the kind of name Spotineil gives: "Artist - Song (Music Video, 1080p).mp4". */
    val isOurs: Boolean get() = parts != null

    val title: String get() = parts?.get(1) ?: name.substringBeforeLast('.')
    val quality: Int? get() = parts?.get(2)?.toIntOrNull()
    val format: VideoFileFormat? get() = VideoFileFormat.entries.firstOrNull { it.extension == name.substringAfterLast('.', "").lowercase() }

    private companion object {
        // A second one of the same name gets a number: "… (Music Video, 1080p) (1).mp4".
        val NAME = Regex("""(.+) \(Music Video, (\d{3,4})p\)(?: ?\(\d+\))?\.(?:mp4|mov|avi|mkv)""", RegexOption.IGNORE_CASE)
    }
}
