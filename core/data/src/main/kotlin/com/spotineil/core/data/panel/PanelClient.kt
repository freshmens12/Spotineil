package com.spotineil.core.data.panel

import com.spotineil.core.common.PanelConfig
import com.spotineil.core.network.di.BaseClient
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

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

/** The Google account signed in in the panel. */
data class PanelAccount(val userId: String, val email: String, val name: String?)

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

    private fun accountFrom(answer: JsonObject?): PanelAccount? {
        val obj = answer ?: return null
        val userId = obj["user_id"]?.jsonPrimitive?.contentOrNullSafe() ?: return null
        return PanelAccount(
            userId = userId,
            email = obj["email"]?.jsonPrimitive?.contentOrNullSafe().orEmpty(),
            name = obj["name"]?.jsonPrimitive?.contentOrNullSafe(),
        )
    }
}

/** JSON null and missing keys both come back as the string "null". */
private fun kotlinx.serialization.json.JsonPrimitive.contentOrNullSafe(): String? =
    content.takeIf { it.isNotBlank() && it != "null" }
