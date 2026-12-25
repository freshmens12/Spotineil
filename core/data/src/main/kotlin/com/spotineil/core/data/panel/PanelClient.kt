package com.spotineil.core.data.panel

import com.spotineil.core.common.PanelConfig
import com.spotineil.core.network.di.BaseClient
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * One message the panel sent to this phone. [id] is the delivery id (the local key);
 * [notificationId] is the panel's own id for the message, kept as a fallback key for revokes.
 * [read] is phone-side only (the unread dot); it is never sent to the panel.
 */
data class PanelMessage(
    val id: String,
    val title: String,
    val body: String,
    val sentAt: String?,
    val notificationId: String? = null,
    val read: Boolean = false,
)

/** A message the panel unsent or deleted after this phone had already collected it. */
data class PanelRevoked(val id: String, val notificationId: String? = null)

/** One notifications poll: new [messages] plus [revoked] ones to remove on this phone. */
data class PanelNotifications(
    val messages: List<PanelMessage> = emptyList(),
    val revoked: List<PanelRevoked> = emptyList(),
)

/**
 * What the panel last said about access for this device/account. The ban fields only come back
 * when the caller actually is banned — their absence on a successful answer means not banned.
 * The admin's [reason] is deliberately not even parsed: it is internal and must never reach
 * the UI (the lock screen shows generic copy instead).
 */
data class BanInfo(
    val banned: Boolean = false,
    val expiresAt: String? = null,
    val supportUrl: String? = null,
)

internal fun banInfoFrom(obj: JsonObject?): BanInfo {
    if (obj == null) return BanInfo()
    if (obj["banned"]?.jsonPrimitive?.contentOrNullSafe() != "true") return BanInfo()
    return BanInfo(
        banned = true,
        expiresAt = obj["expires_at"]?.jsonPrimitive?.contentOrNullSafe(),
        supportUrl = obj["support_url"]?.jsonPrimitive?.contentOrNullSafe(),
    )
}

/**
 * Applies one poll to the messages already on the phone, in one step: fetched messages are
 * merged in by delivery id (keeping their read state), then every revoke is removed — by
 * delivery id first, then by notification id as a fallback. Revoking an id that is not here
 * is a silent no-op. The panel sends each revoke exactly once, so callers must run this on
 * the response right away, before discarding it.
 */
internal fun mergePanelNotifications(
    current: List<PanelMessage>,
    fetched: List<PanelMessage>,
    revoked: List<PanelRevoked>,
): List<PanelMessage> {
    val readById = current.associate { it.id to it.read }
    var merged = (fetched.map { m -> readById[m.id]?.let { m.copy(read = it) } ?: m } + current)
        .distinctBy { it.id }
    revoked.forEach { revoke ->
        merged = merged.filterNot { it.id == revoke.id }
        revoke.notificationId?.let { nid -> merged = merged.filterNot { it.notificationId == nid } }
    }
    return merged.sortedByDescending { it.sentAt.orEmpty() }
}

/**
 * Parses one notifications answer. [PanelNotifications.revoked] defaults to empty when the
 * field is missing (older server, cached answer), and malformed entries are skipped, so a
 * bad answer behaves exactly like an empty one.
 */
internal fun parseNotifications(obj: JsonObject?): PanelNotifications {
    if (obj == null) return PanelNotifications()
    val messages = runCatching {
        obj["messages"]?.jsonArray.orEmpty().mapNotNull { item ->
            val m = item.jsonObject
            val id = m["id"]?.jsonPrimitive?.contentOrNullSafe() ?: return@mapNotNull null
            PanelMessage(
                id = id,
                title = m["title"]?.jsonPrimitive?.contentOrNullSafe().orEmpty(),
                body = m["body"]?.jsonPrimitive?.contentOrNullSafe().orEmpty(),
                sentAt = m["sent_at"]?.jsonPrimitive?.contentOrNullSafe(),
                notificationId = m["notification_id"]?.jsonPrimitive?.contentOrNullSafe(),
            )
        }
    }.getOrDefault(emptyList())
    val revoked = runCatching {
        obj["revoked"]?.jsonArray.orEmpty().mapNotNull { item ->
            val r = item.jsonObject
            val id = r["id"]?.jsonPrimitive?.contentOrNullSafe() ?: return@mapNotNull null
            PanelRevoked(
                id = id,
                notificationId = r["notification_id"]?.jsonPrimitive?.contentOrNullSafe(),
            )
        }
    }.getOrDefault(emptyList())
    return PanelNotifications(messages, revoked)
}

/** One member shown in a party room. */
data class PartyMember(val name: String, val isHost: Boolean)

/** One chat message in a party room. Chat lives on the panel only while the room lives. */
data class PartyMessage(
    val id: String,
    val clientId: String?,
    val name: String,
    val text: String,
    /** True when this phone sent it. */
    val mine: Boolean,
    /** "chat" for a person's message, "system" for a join/leave notice. */
    val kind: String = "chat",
    /** The id of the message this one replies to, when any. */
    val replyTo: String? = null,
    /** The replied person's name, when the panel sent a preview. */
    val replyName: String? = null,
    /** The replied message's text (shortened by the panel), when sent. */
    val replyText: String? = null,
)

/** "Want this next" votes on one upcoming song. */
data class PartyVote(
    val mediaId: String,
    val count: Int,
    val mine: Boolean,
    val voters: List<String>,
)

/** One guest request in a party room: a song to add, or a look to change to. */
data class PartyRequest(
    val id: String,
    val name: String,
    /** The song, encoded the same way as [PartySnapshot.tracks]. Empty for a look request. */
    val track: String,
    /** pending, approved or declined. */
    val status: String,
    val mine: Boolean,
    /** song or theme. Song requests from older panels have no kind and count as songs. */
    val kind: String = "song",
    /** The requested party theme key, set when [kind] is theme. */
    val theme: String? = null,
)

/** What the panel answered to a join attempt. */
sealed interface PartyJoinAnswer {
    data class Joined(val snapshot: PartySnapshot) : PartyJoinAnswer
    data object NotFound : PartyJoinAnswer
    data object Full : PartyJoinAnswer
    data object Failed : PartyJoinAnswer
}

/** What one party poll answered: the room, that it is gone, or that the panel could not be reached. */
sealed interface PartyPollAnswer {
    data class Live(val snapshot: PartySnapshot) : PartyPollAnswer
    data object Gone : PartyPollAnswer
    data object Failed : PartyPollAnswer
}

/** One Listen Party room as the panel last reported it. [tracks] are encoded songs, in order. */
data class PartySnapshot(
    val code: String,
    val name: String,
    val hostUserId: String,
    val youAreHost: Boolean,
    val tracks: List<String>,
    val currentIndex: Int,
    val positionMs: Long,
    val isPlaying: Boolean,
    /** When the host last reported (epoch ms, server clock): guests aim at position + elapsed. */
    val serverTime: Long,
    /** The panel's clock when it answered, so a guest is not thrown off by a wrong phone clock. */
    val serverNow: Long,
    val members: List<String>,
    val memberNames: List<PartyMember>,
    val memberCount: Int,
    /** Whether the host was seen a few seconds ago. The room keeps playing when it was not. */
    val hostPresent: Boolean,
    /** The host requires approval before a guest's song joins the queue. */
    val requireApproval: Boolean,
    /** The room's party-only look (disco, neon, sunset, retro, chill, mono). */
    val theme: String,
    /** Whether anyone can find this room in the public list (no code needed to join). */
    val isPublic: Boolean,
    /**
     * The host chose the room's music video instead of the song's cover. False when the panel
     * does not send it (older panel): the room then stays on covers, exactly as before.
     */
    val video: Boolean = false,
    val messages: List<PartyMessage>,
    val requests: List<PartyRequest>,
    /**
     * True when this phone may drive the room like the host: the panel sends it for a guest
     * when the host turned approval off. Absent (false) until the panel supports it.
     */
    val canControl: Boolean = false,
    /**
     * Goes up on every accepted room change on the panel. 0 when the panel does not send it
     * (older panel): snapshots then apply unconditionally, exactly as polling always did.
     */
    val revision: Int = 0,
    /** Votes on upcoming songs, keyed by media id. Empty on an older panel. */
    val votes: List<PartyVote> = emptyList(),
    /** True when the panel sent a votes array at all (even empty); an older panel hides the vote button. */
    val hasVotes: Boolean = false,
    /** Who added each queued song, parallel to [tracks]; null entries when unknown or old panel. */
    val addedBy: List<String?> = emptyList(),
)

/** One public party in the discoverable list. [track] is the room's current song, encoded like [PartySnapshot.tracks]. */
data class PartyPublicRoom(
    val code: String,
    val name: String,
    val memberCount: Int,
    val theme: String,
    val isPlaying: Boolean,
    val track: String?,
    val currentIndex: Int,
    val positionMs: Long,
    val serverTime: Long,
    val serverNow: Long,
)

/** The Google account signed in in the panel. [pictureUrl] is null when Google gave no picture. */
data class PanelAccount(
    val userId: String,
    val email: String,
    val name: String?,
    val pictureUrl: String? = null,
)

/**
 * A playlist several phones can change, joined by a short code. [rev] goes up on every change,
 * so a phone knows its copy is behind. [tracks] are PlayableMedia JSON strings, in order.
 */
data class SharedPlaylistState(
    val code: String,
    val name: String,
    val rev: Int,
    val owner: String? = null,
    val members: List<String> = emptyList(),
    val tracks: List<String> = emptyList(),
    /** Members who touched the playlist in the last 20 s (names). Empty on an older panel. */
    val activeMembers: List<String> = emptyList(),
    /** How many members are editing now. 0 on an older panel. */
    val activeCount: Int = 0,
)

/** One comment on a song of a shared playlist. */
data class SharedComment(
    val id: String,
    val name: String,
    val text: String,
    val createdAt: String,
    val mine: Boolean,
)

/** What the phone was playing, for the panel's live list. */
data class PanelPlayback(
    val trackId: String?,
    val title: String?,
    val artist: String?,
    val artworkUrl: String?,
    val positionMs: Long,
    val isPlaying: Boolean,
    val source: String?,
)

/**
 * Talks to the panel's `/api/v1` routes. Every call is best effort: the app works the same when
 * the panel is off or the key is missing.
 */
@Singleton
class PanelClient @Inject constructor(
    @BaseClient private val http: OkHttpClient,
    private val config: PanelConfig,
    private val json: Json,
) {
    val isConfigured: Boolean get() = config.isConfigured

    private val jsonType = "application/json".toMediaType()
    private val base get() = config.baseUrl.trimEnd('/')

    /**
     * The last ban answer from any panel call (null until the first successful answer). Every
     * successful response on every endpoint refreshes it: banned fields present means banned,
     * absent means not banned — that is also how an unban or an expired temporary ban reaches
     * the phone, at its next check. Failed/offline calls leave it untouched.
     */
    private val _banInfo = kotlinx.coroutines.flow.MutableStateFlow<BanInfo?>(null)
    val banInfo: kotlinx.coroutines.flow.StateFlow<BanInfo?> = _banInfo

    private fun call(request: Request): JsonObject? {
        val obj = runCatching {
            val signed = request.newBuilder().header("x-api-key", config.apiKey).build()
            http.newCall(signed).execute().use { res ->
                if (!res.isSuccessful) null else res.body.string().takeIf { it.isNotBlank() }?.let { json.parseToJsonElement(it).jsonObject }
            }
        }.getOrNull()
        if (obj != null) _banInfo.value = banInfoFrom(obj)
        return obj
    }

    private fun get(path: String): JsonObject? = call(Request.Builder().url("$base$path").get().build())

    private fun post(path: String, body: JsonObject): JsonObject? =
        call(Request.Builder().url("$base$path").post(body.toString().toRequestBody(jsonType)).build())

    /** Says hello; the panel makes a user row for a phone it has not seen before. */
    fun register(deviceId: String, model: String, osVersion: String, appVersion: String): String? =
        post("/api/v1/device/register", buildJsonObject {
            put("device_id", deviceId)
            put("model", model)
            put("os_version", osVersion)
            put("app_version", appVersion)
        })?.get("user_id")?.jsonPrimitive?.contentOrNullSafe()

    fun heartbeat(deviceId: String, playback: PanelPlayback, appVersion: String) {
        post("/api/v1/playback/heartbeat", buildJsonObject {
            put("device_id", deviceId)
            put("track_id", playback.trackId)
            put("track_name", playback.title)
            put("artist_name", playback.artist)
            put("album_art_url", playback.artworkUrl)
            put("position_ms", playback.positionMs)
            put("is_playing", playback.isPlaying)
            put("app_version", appVersion)
            put("source", playback.source)
        })
    }

    /**
     * Messages the panel sent to this phone, plus revokes for ones already collected. The panel
     * marks each message seen as it returns it (delivered once) and sends each revoke once, so
     * the caller must apply both halves of the answer immediately.
     */
    fun notifications(deviceId: String): PanelNotifications =
        parseNotifications(get("/api/v1/notifications?device_id=$deviceId"))

    /** Saves the account's library, playlists and history on the panel. */
    fun saveBackup(deviceId: String, backupJson: String, appVersion: String): Boolean =
        post("/api/v1/account/backup", buildJsonObject {
            put("device_id", deviceId)
            put("json", backupJson)
            put("app_version", appVersion)
        })?.get("saved")?.jsonPrimitive?.contentOrNullSafe() == "true"

    /** The backup this account saved from another phone, or null. */
    fun accountBackup(deviceId: String): String? {
        // Throws when the panel cannot be read: a failed request must never look like "this account
        // has no backup", or a switch would clear the phone and upload the empty library over it.
        val request = Request.Builder().url("$base/api/v1/account/backup?device_id=$deviceId").get()
            .header("x-api-key", config.apiKey).build()
        http.newCall(request).execute().use { res ->
            if (res.code == 404) return null
            if (!res.isSuccessful) throw java.io.IOException("Account backup: HTTP ${res.code}")
            val text = res.body.string()
            if (text.isBlank()) return null
            val obj = json.parseToJsonElement(text).jsonObject
            _banInfo.value = banInfoFrom(obj)
            return obj["json"]?.jsonPrimitive?.contentOrNullSafe()
        }
    }

    /** The Google page the phone opens to sign in. */
    fun loginUrl(deviceId: String): String? =
        get("/api/v1/auth/start?device_id=$deviceId")?.get("url")?.jsonPrimitive?.contentOrNullSafe()

    /** Trades the one-time code the browser came back with for the account. */
    fun exchange(code: String, deviceId: String): PanelAccount? =
        accountFrom(
            post("/api/v1/auth/exchange", buildJsonObject {
                put("code", code)
                put("device_id", deviceId)
            }),
        )

    /** The account behind the Google ID token from the account picker inside the app. */
    fun signInWithIdToken(deviceId: String, idToken: String): PanelAccount? =
        accountFrom(
            post("/api/v1/auth/google-id", buildJsonObject {
                put("device_id", deviceId)
                put("id_token", idToken)
            }),
        )

    /** The shared playlist as it is now, or null when the code is wrong or the panel is off. */
    fun sharedPlaylist(deviceId: String, code: String): SharedPlaylistState? =
        parseShared(get("/api/v1/collab?device_id=$deviceId&code=$code"))

    /** Makes a shared playlist out of this phone's list and returns it with its new code. */
    fun sharePlaylist(deviceId: String, name: String, tracks: List<String>): SharedPlaylistState? =
        parseShared(
            post("/api/v1/collab", buildJsonObject {
                put("device_id", deviceId)
                put("name", name)
                put("tracks", JsonArray(tracks.map { JsonPrimitive(it) }))
            }),
        )

    /** Joins a code a friend sent. Null when there is no playlist with that code. */
    fun joinSharedPlaylist(deviceId: String, code: String): SharedPlaylistState? =
        parseShared(
            post("/api/v1/collab", buildJsonObject {
                put("device_id", deviceId)
                put("code", code)
            }),
        )

    /** Sends this phone's whole list for a shared playlist. Returns the new revision. */
    fun pushSharedTracks(deviceId: String, code: String, tracks: List<String>): Int? =
        post("/api/v1/collab/tracks", buildJsonObject {
            put("device_id", deviceId)
            put("code", code)
            put("tracks", JsonArray(tracks.map { JsonPrimitive(it) }))
        })?.get("rev")?.jsonPrimitive?.contentOrNullSafe()?.toIntOrNull()

    /** Adds one song to a shared playlist, at the end. */
    fun addSharedTrack(deviceId: String, code: String, track: String): Int? =
        call(
            Request.Builder().url("$base/api/v1/collab/tracks")
                .put(
                    buildJsonObject {
                        put("device_id", deviceId)
                        put("code", code)
                        put("track", track)
                    }.toString().toRequestBody(jsonType),
                )
                .build(),
        )?.get("rev")?.jsonPrimitive?.contentOrNullSafe()?.toIntOrNull()

    /** Takes one song out of a shared playlist. */
    fun removeSharedTrack(deviceId: String, code: String, mediaId: String): Int? {
        val encoded = java.net.URLEncoder.encode(mediaId, "UTF-8")
        return call(
            Request.Builder().url("$base/api/v1/collab/tracks?device_id=$deviceId&code=$code&media_id=$encoded").delete().build(),
        )?.get("rev")?.jsonPrimitive?.contentOrNullSafe()?.toIntOrNull()
    }

    private fun parseShared(obj: JsonObject?): SharedPlaylistState? {
        if (obj == null) return null
        val code = obj["code"]?.jsonPrimitive?.contentOrNullSafe() ?: return null
        val tracks = runCatching {
            obj["tracks"]?.jsonArray.orEmpty().mapNotNull { it.jsonPrimitive.contentOrNullSafe() }
        }.getOrDefault(emptyList())
        val members = runCatching {
            obj["members"]?.jsonArray.orEmpty().mapNotNull { m -> m.jsonObject["name"]?.jsonPrimitive?.contentOrNullSafe() }
        }.getOrDefault(emptyList())
        val activeMembers = runCatching {
            obj["members"]?.jsonArray.orEmpty().mapNotNull { m ->
                val o = m.jsonObject
                val active = o["active"]?.jsonPrimitive?.contentOrNullSafe().let { it == "true" || it == "1" }
                if (active) o["name"]?.jsonPrimitive?.contentOrNullSafe() else null
            }
        }.getOrDefault(emptyList())
        val activeCount = obj["active_count"]?.jsonPrimitive?.contentOrNullSafe()?.toIntOrNull() ?: 0
        return SharedPlaylistState(
            code = code,
            name = obj["name"]?.jsonPrimitive?.contentOrNullSafe().orEmpty(),
            rev = obj["rev"]?.jsonPrimitive?.contentOrNullSafe()?.toIntOrNull() ?: 1,
            owner = obj["owner"]?.jsonPrimitive?.contentOrNullSafe(),
            members = members,
            tracks = tracks,
            activeMembers = activeMembers,
            activeCount = activeCount,
        )
    }

    /** Comments on one song of a shared playlist, oldest first. Null when unavailable (old panel, offline). */
    fun sharedPlaylistComments(deviceId: String, code: String, mediaId: String): List<SharedComment>? {
        val encoded = java.net.URLEncoder.encode(mediaId, "UTF-8")
        val obj = get("/api/v1/collab/comments?device_id=$deviceId&code=$code&media_id=$encoded") ?: return null
        return runCatching {
            obj["comments"]?.jsonArray.orEmpty().mapNotNull { item -> sharedCommentOf(item.jsonObject) }
        }.getOrNull()
    }

    /** Adds a comment on a shared playlist song. Null when the panel refused. */
    fun addSharedPlaylistComment(deviceId: String, code: String, mediaId: String, text: String): SharedComment? =
        post("/api/v1/collab/comments", buildJsonObject {
            put("device_id", deviceId)
            put("code", code)
            put("media_id", mediaId)
            put("text", text)
        })?.let { obj -> runCatching { obj["comment"]?.jsonObject?.let(::sharedCommentOf) }.getOrNull() }

    /** Deletes the caller's own comment. False when the panel refused. */
    fun deleteSharedPlaylistComment(deviceId: String, code: String, id: String): Boolean {
        val encoded = java.net.URLEncoder.encode(id, "UTF-8")
        return call(
            Request.Builder().url("$base/api/v1/collab/comments?device_id=$deviceId&code=$code&id=$encoded").delete().build(),
        )?.get("ok")?.jsonPrimitive?.contentOrNullSafe() == "true"
    }

    private fun sharedCommentOf(o: JsonObject): SharedComment? {
        val id = o["id"]?.jsonPrimitive?.contentOrNullSafe() ?: return null
        return SharedComment(
            id = id,
            name = o["name"]?.jsonPrimitive?.contentOrNullSafe() ?: "Guest",
            text = o["text"]?.jsonPrimitive?.contentOrNullSafe().orEmpty(),
            createdAt = o["created_at"]?.jsonPrimitive?.contentOrNullSafe().orEmpty(),
            mine = o["mine"]?.jsonPrimitive?.contentOrNullSafe().let { it == "true" || it == "1" },
        )
    }

    // ---- Listen Party: one room, the host's music playing on everyone's phone ----

    /** Makes a party room from this phone's list. Null when the panel cannot be reached. */
    fun createParty(
        deviceId: String,
        name: String,
        tracks: List<String>,
        isPlaying: Boolean,
        positionMs: Long,
        isPublic: Boolean = false,
        memberName: String? = null,
    ): PartySnapshot? = parseParty(
        post("/api/v1/party", buildJsonObject {
            put("device_id", deviceId)
            put("name", name)
            put("tracks", JsonArray(tracks.map { JsonPrimitive(it) }))
            put("is_playing", isPlaying)
            put("position_ms", positionMs)
            put("is_public", isPublic)
            // The name everyone sees for the host. Older panels ignore it and use the account
            // name; the phone re-joins after creating to set it there too.
            memberName?.let { put("member_name", it) }
        }),
    )

    /** Joins a party room by its code, telling "no such room" from "party is full". */
    fun joinParty(deviceId: String, code: String, name: String): PartyJoinAnswer {
        val body = buildJsonObject {
            put("device_id", deviceId)
            put("code", code)
            put("name", name)
        }
        return runCatching {
            val request = Request.Builder()
                .url("$base/api/v1/party")
                .post(body.toString().toRequestBody(jsonType))
                .header("x-api-key", config.apiKey)
                .build()
            http.newCall(request).execute().use { res ->
                val text = res.body.string()
                val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
                if (obj != null) _banInfo.value = banInfoFrom(obj)
                when {
                    res.code == 409 -> PartyJoinAnswer.Full
                    res.code == 404 -> PartyJoinAnswer.NotFound
                    res.isSuccessful -> parseParty(obj)?.let(PartyJoinAnswer::Joined) ?: PartyJoinAnswer.Failed
                    else -> PartyJoinAnswer.Failed
                }
            }
        }.getOrDefault(PartyJoinAnswer.Failed)
    }

    /** The room as it is now, telling a room that ended from a panel that could not be reached. */
    fun pollParty(deviceId: String, code: String): PartyPollAnswer {
        return runCatching {
            val request = Request.Builder()
                .url("$base/api/v1/party?device_id=$deviceId&code=$code")
                .get()
                .header("x-api-key", config.apiKey)
                .build()
            http.newCall(request).execute().use { res ->
                val text = res.body.string()
                val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
                if (obj != null) _banInfo.value = banInfoFrom(obj)
                when {
                    res.code == 404 -> PartyPollAnswer.Gone
                    res.isSuccessful -> parseParty(obj)?.let(PartyPollAnswer::Live) ?: PartyPollAnswer.Failed
                    else -> PartyPollAnswer.Failed
                }
            }
        }.getOrDefault(PartyPollAnswer.Failed)
    }

    /** The host's progress report: where in the queue it is, playing or paused, and how far. */
    fun pushPartyState(deviceId: String, code: String, currentIndex: Int, isPlaying: Boolean, positionMs: Long): Long? =
        post("/api/v1/party/state", buildJsonObject {
            put("device_id", deviceId)
            put("code", code)
            put("current_index", currentIndex)
            put("is_playing", isPlaying)
            put("position_ms", positionMs)
        })?.get("server_time")?.jsonPrimitive?.contentOrNullSafe()?.toLongOrNull()

    /** Replaces the room's song list (the host's queue snapshot). */
    fun replacePartyTracks(deviceId: String, code: String, tracks: List<String>): Boolean =
        post("/api/v1/party/tracks", buildJsonObject {
            put("device_id", deviceId)
            put("code", code)
            put("tracks", JsonArray(tracks.map { JsonPrimitive(it) }))
        }) != null

    /** Adds one song to the end of the room's list. */
    fun appendPartyTrack(deviceId: String, code: String, track: String): Boolean =
        post("/api/v1/party/tracks", buildJsonObject {
            put("device_id", deviceId)
            put("code", code)
            put("track", track)
        }) != null

    /** Sends a chat message. [clientId] lets the phone recognise its own bubble after a refresh. */
    fun sendPartyMessage(deviceId: String, code: String, text: String, clientId: String, replyTo: String? = null): Boolean =
        post("/api/v1/party/chat", buildJsonObject {
            put("device_id", deviceId)
            put("code", code)
            put("text", text)
            put("client_id", clientId)
            replyTo?.let { put("reply_to", it) }
        }) != null

    /** "Want this next": a vote on an upcoming song (or taking it back). Answers with the room snapshot. */
    fun votePartyTrack(deviceId: String, code: String, mediaId: String, vote: Boolean): PartySnapshot? =
        parseParty(
            post("/api/v1/party/votes", buildJsonObject {
                put("device_id", deviceId)
                put("code", code)
                put("media_id", mediaId)
                put("vote", vote)
            }),
        )

    /** The recap of an ended party (kept 24 hours on the panel), or null when missing or old panel. */
    fun partyRecap(deviceId: String, code: String): com.spotineil.core.model.PartyRecap? {
        val text = runCatching {
            val request = Request.Builder()
                .url("$base/api/v1/party/recap?device_id=$deviceId&code=$code")
                .get()
                .header("x-api-key", config.apiKey)
                .build()
            http.newCall(request).execute().use { res ->
                if (!res.isSuccessful) return@use null
                res.body.string()
            }
        }.getOrNull() ?: return null
        return com.spotineil.core.model.decodePartyRecap(text)
    }

    /** Asks the host for a song. The panel adds it straight away when approval is off. */
    fun sendPartyRequest(deviceId: String, code: String, track: String): Boolean =
        post("/api/v1/party/requests", buildJsonObject {
            put("device_id", deviceId)
            put("code", code)
            put("track", track)
        }) != null

    /** Asks the host for a party look. The panel applies it when the host approves. */
    fun sendPartyThemeRequest(deviceId: String, code: String, theme: String): Boolean =
        post("/api/v1/party/requests", buildJsonObject {
            put("device_id", deviceId)
            put("code", code)
            put("kind", "theme")
            put("theme", theme)
        }) != null

    /** Host only: adds a requested song to the queue or turns it down. */
    fun decidePartyRequest(deviceId: String, code: String, requestId: String, approve: Boolean): Boolean =
        post("/api/v1/party/requests/decide", buildJsonObject {
            put("device_id", deviceId)
            put("code", code)
            put("request_id", requestId)
            put("approve", approve)
        }) != null

    /** Host only: the approval rule, the room's look, its name, who can find it, and video mode. */
    fun updatePartySettings(
        deviceId: String,
        code: String,
        requireApproval: Boolean?,
        theme: String?,
        name: String? = null,
        isPublic: Boolean? = null,
        video: Boolean? = null,
    ): Boolean =
        post("/api/v1/party/settings", buildJsonObject {
            put("device_id", deviceId)
            put("code", code)
            requireApproval?.let { put("require_approval", it) }
            theme?.let { put("theme", it) }
            name?.let { put("name", it) }
            isPublic?.let { put("is_public", it) }
            video?.let { put("video", it) }
        }) != null

    /**
     * The public parties anyone can join without a code. Null when the panel does not have
     * this route yet (or cannot be reached), so the setup screen simply hides the section.
     * The room code rides along for the join call; the app never shows it in the list.
     */
    fun publicParties(deviceId: String): List<PartyPublicRoom>? {
        return runCatching {
            val request = Request.Builder()
                .url("$base/api/v1/party/public?device_id=$deviceId")
                .get()
                .header("x-api-key", config.apiKey)
                .build()
            http.newCall(request).execute().use { res ->
                val text = res.body.string()
                val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
                if (obj != null) _banInfo.value = banInfoFrom(obj)
                if (!res.isSuccessful || obj == null) return@use null
                val rooms = obj["rooms"]?.jsonArray.orEmpty()
                rooms.mapNotNull { item ->
                    runCatching {
                        val room = item.jsonObject
                        fun text(key: String): String? = room[key]?.jsonPrimitive?.contentOrNullSafe()
                        fun number(key: String, fallback: Long = 0L): Long = text(key)?.toLongOrNull() ?: fallback
                        fun flag(key: String): Boolean = text(key)?.let { it == "true" || it == "1" } == true
                        val code = text("code") ?: return@runCatching null
                        PartyPublicRoom(
                            code = code,
                            name = text("name").orEmpty(),
                            memberCount = number("member_count").toInt(),
                            theme = text("theme") ?: "disco",
                            isPlaying = flag("is_playing"),
                            track = text("track"),
                            currentIndex = number("current_index").toInt(),
                            positionMs = number("position_ms"),
                            serverTime = number("server_time"),
                            serverNow = number("server_now", number("server_time")),
                        )
                    }.getOrNull()
                }
            }
        }.getOrNull()
    }

    /** Leaves the room without ending it. The host keeps the key to come back with the code. */
    fun leavePartyRoom(deviceId: String, code: String): Boolean =
        post("/api/v1/party/leave", buildJsonObject {
            put("device_id", deviceId)
            put("code", code)
        }) != null

    /** Ends the room (host only). */
    fun endParty(deviceId: String, code: String): Boolean =
        call(Request.Builder().url("$base/api/v1/party?device_id=$deviceId&code=$code").delete().build()) != null

    /**
     * Wakes the Render party service so it starts before anyone tries to create or join (a cold
     * service needs ~a minute; the probe itself is public and cheap). Asked directly on the
     * socket's own host first — no Vercel hop, no main-thread wait — and through the panel's
     * proxy path when no socket URL is set or the direct call fails. Best effort: false just
     * means "not answered yet", and a cold service may answer on a later attempt anyway.
     * Blocking: call off the main thread.
     */
    fun wakeParty(): Boolean {
        val wsBase = config.partyWsUrl.trim().trimEnd('/')
        if (wsBase.isNotBlank()) {
            val host = wsBase.substringAfter("://").substringBefore('/')
            val scheme = if (wsBase.startsWith("ws://")) "http://" else "https://"
            val direct = runCatching {
                http.newCall(Request.Builder().url("$scheme$host/api/v1/party/wake").get().build())
                    .execute().use { it.isSuccessful }
            }.getOrDefault(false)
            if (direct) return true
        }
        return get("/api/v1/party/wake") != null
    }

    /**
     * Opens the room's live socket straight to the party service (the panel's HTTP proxy carries
     * no WebSocket upgrades). The service answers every accepted room change with a fresh
     * snapshot for this phone. Null when no socket URL is configured — polling only, then.
     * [onClosed] fires once, whether the close was the service's, the network's or ours.
     */
    fun openPartySocket(
        deviceId: String,
        code: String,
        onOpen: () -> Unit,
        onSnapshot: (PartySnapshot) -> Unit,
        onClosed: () -> Unit,
    ): PartySocketHandle? {
        val wsBase = config.partyWsUrl.trim().trimEnd('/')
        if (wsBase.isBlank() || !config.isConfigured) return null
        val closedOnce = java.util.concurrent.atomic.AtomicBoolean(false)
        fun fireClosed() {
            if (closedOnce.compareAndSet(false, true)) onClosed()
        }
        val request = Request.Builder()
            .url("$wsBase/api/v1/party/ws?code=$code&device_id=$deviceId")
            .header("x-api-key", config.apiKey)
            .get()
            .build()
        val socket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                onOpen()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
                _banInfo.value = banInfoFrom(obj)
                parseParty(obj)?.let(onSnapshot)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                fireClosed()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                fireClosed()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                fireClosed()
            }
        })
        return PartySocketHandle(socket)
    }

    private fun parseParty(obj: JsonObject?): PartySnapshot? {
        if (obj == null) return null
        val code = obj["code"]?.jsonPrimitive?.contentOrNullSafe() ?: return null
        fun text(key: String): String? = obj[key]?.jsonPrimitive?.contentOrNullSafe()
        fun number(key: String, fallback: Long = 0L): Long = text(key)?.toLongOrNull() ?: fallback
        fun flag(key: String, fallback: Boolean = false): Boolean =
            text(key)?.let { it == "true" || it == "1" } ?: fallback
        val tracks = runCatching {
            obj["tracks"]?.jsonArray.orEmpty().mapNotNull { it.jsonPrimitive.contentOrNullSafe() }
        }.getOrDefault(emptyList())
        val memberNames = runCatching {
            obj["members"]?.jsonArray.orEmpty().mapNotNull { m ->
                runCatching {
                    val o = m.jsonObject
                    PartyMember(
                        name = o["name"]?.jsonPrimitive?.contentOrNullSafe()
                            ?: o["display_name"]?.jsonPrimitive?.contentOrNullSafe()
                            ?: "Guest",
                        isHost = o["is_host"]?.jsonPrimitive?.contentOrNullSafe()?.let { it == "true" || it == "1" } == true,
                    )
                }.getOrNull() ?: m.jsonPrimitive.contentOrNullSafe()?.let { PartyMember(it, false) }
            }
        }.getOrDefault(emptyList())
        val messages = runCatching {
            obj["messages"]?.jsonArray.orEmpty().mapNotNull { item ->
                runCatching {
                    val m = item.jsonObject
                    val id = m["id"]?.jsonPrimitive?.contentOrNullSafe()
                    if (id == null) {
                        null
                    } else {
                        PartyMessage(
                            id = id,
                            clientId = m["client_id"]?.jsonPrimitive?.contentOrNullSafe(),
                            name = m["name"]?.jsonPrimitive?.contentOrNullSafe().orEmpty(),
                            text = m["text"]?.jsonPrimitive?.contentOrNullSafe().orEmpty(),
                            mine = m["mine"]?.jsonPrimitive?.contentOrNullSafe().let { it == "true" || it == "1" },
                            kind = m["kind"]?.jsonPrimitive?.contentOrNullSafe() ?: "chat",
                            replyTo = m["reply_to"]?.jsonPrimitive?.contentOrNullSafe(),
                            replyName = m["reply_name"]?.jsonPrimitive?.contentOrNullSafe(),
                            replyText = m["reply_text"]?.jsonPrimitive?.contentOrNullSafe(),
                        )
                    }
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
        val requests = runCatching {
            obj["requests"]?.jsonArray.orEmpty().mapNotNull { item ->
                runCatching {
                    val r = item.jsonObject
                    val id = r["id"]?.jsonPrimitive?.contentOrNullSafe()
                    if (id == null) {
                        null
                    } else {
                        PartyRequest(
                            id = id,
                            name = r["name"]?.jsonPrimitive?.contentOrNullSafe().orEmpty(),
                            track = r["track"]?.jsonPrimitive?.contentOrNullSafe()
                                ?: r["json"]?.jsonPrimitive?.contentOrNullSafe().orEmpty(),
                            status = r["status"]?.jsonPrimitive?.contentOrNullSafe() ?: "pending",
                            mine = r["mine"]?.jsonPrimitive?.contentOrNullSafe().let { it == "true" || it == "1" },
                            kind = r["kind"]?.jsonPrimitive?.contentOrNullSafe() ?: "song",
                            theme = r["theme"]?.jsonPrimitive?.contentOrNullSafe(),
                        )
                    }
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
        val members = memberNames.map { it.name }.ifEmpty {
            runCatching {
                obj["members"]?.jsonArray.orEmpty().mapNotNull { m ->
                    m.jsonPrimitive.contentOrNullSafe()
                        ?: m.jsonObject["name"]?.jsonPrimitive?.contentOrNullSafe()
                }
            }.getOrDefault(emptyList())
        }
        val votesArray = obj["votes"] as? JsonArray
        val votes = runCatching {
            votesArray.orEmpty().mapNotNull { item ->
                runCatching {
                    val v = item.jsonObject
                    val mediaId = v["media_id"]?.jsonPrimitive?.contentOrNullSafe() ?: return@runCatching null
                    val voters = v["voters"]?.jsonArray.orEmpty().map { it.jsonPrimitive.contentOrNullSafe().orEmpty() }
                    PartyVote(
                        mediaId = mediaId,
                        count = v["count"]?.jsonPrimitive?.contentOrNullSafe()?.toIntOrNull() ?: voters.size,
                        mine = v["mine"]?.jsonPrimitive?.contentOrNullSafe().let { it == "true" || it == "1" },
                        voters = voters,
                    )
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
        val addedBy = runCatching {
            (obj["added_by"] as? JsonArray).orEmpty().map { it.jsonPrimitive.contentOrNullSafe() }
        }.getOrDefault(emptyList())
        return PartySnapshot(
            code = code,
            name = text("name").orEmpty(),
            hostUserId = text("host_user_id").orEmpty(),
            youAreHost = flag("you_are_host"),
            tracks = tracks,
            currentIndex = number("current_index").toInt(),
            positionMs = number("position_ms"),
            isPlaying = flag("is_playing"),
            serverTime = number("server_time"),
            serverNow = number("server_now", number("server_time")),
            members = members,
            memberNames = memberNames,
            memberCount = number("member_count", memberNames.size.toLong()).toInt(),
            hostPresent = flag("host_present", true),
            requireApproval = flag("require_approval", true),
            theme = text("theme") ?: "disco",
            isPublic = flag("is_public"),
            video = flag("video"),
            messages = messages,
            requests = requests,
            canControl = flag("can_control"),
            revision = number("revision").toInt(),
            votes = votes,
            hasVotes = votesArray != null,
            addedBy = addedBy,
        )
    }

    private fun accountFrom(answer: JsonObject?): PanelAccount? {
        val obj = answer ?: return null
        val userId = obj["user_id"]?.jsonPrimitive?.contentOrNullSafe() ?: return null
        fun text(key: String): String? = obj[key]?.jsonPrimitive?.contentOrNullSafe()
        return PanelAccount(
            userId = userId,
            email = text("email").orEmpty(),
            name = text("name"),
            // The panel may name it picture, picture_url or avatar_url, depending on the route.
            pictureUrl = text("picture") ?: text("picture_url") ?: text("avatar_url"),
        )
    }
}

/** A live party socket; [close] forgets it locally and tells the service this phone left. */
class PartySocketHandle internal constructor(private val socket: WebSocket) {
    fun close() {
        runCatching { socket.close(1000, "leave") }
        runCatching { socket.cancel() }
    }
}

/** JSON null and missing keys both come back as the string "null". */
private fun kotlinx.serialization.json.JsonPrimitive.contentOrNullSafe(): String? =
    content.takeIf { it.isNotBlank() && it != "null" }
