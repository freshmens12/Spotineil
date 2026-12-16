package com.spotineil.core.data.innertube

import com.spotineil.core.model.VideoSize
import kotlinx.coroutines.flow.Flow

/** A piece of a video's picture or sound, as it arrives. */
class StreamPiece(
    val bytes: ByteArray,
    /** Where it belongs in the whole file. */
    val offset: Long,
    /** The file's header (always the first piece, wherever the stream starts). */
    val isHeader: Boolean,
    /** The time it starts at (null for the header). */
    val startMs: Long?,
)

/** One picture file served straight over HTTP (no SABR session, so no attestation can stop it). */
class DirectVideo(
    val url: String,
    val width: Int,
    val height: Int,
    val mimeType: String,
    val bytes: Long?,
    val headers: Map<String, String>,
)

/** A video that can be streamed or saved: its picture (in any of [sizes]) and its sound are separate. */
class ResolvedYouTubeVideo(
    val videoId: String,
    val durationMs: Long,
    /** Every size it really comes in, smallest first. */
    val sizes: List<VideoSize>,
    /** The sound's type (audio/webm or audio/mp4) and its size in bytes when known. */
    val audioMimeType: String,
    val audioBytes: Long?,
    val expiresAtEpochMillis: Long?,
    /** The picture in one of [sizes], from a time on. */
    val picture: (size: VideoSize, startMs: Long) -> Flow<StreamPiece>,
    /** The sound, from a time on. */
    val sound: (startMs: Long) -> Flow<StreamPiece>,
    /** The picture as one direct file, when the extractor gave one (see [DirectVideo]). */
    val directVideo: DirectVideo? = null,
)
