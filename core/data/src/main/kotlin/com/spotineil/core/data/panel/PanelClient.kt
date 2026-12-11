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

/** One message the panel sent to this phone. */
data class PanelMessage(val id: String, val title: String, val body: String, val sentAt: String?)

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

    private fun call(request: Request): JsonObject? = runCatching {
        val signed = request.newBuilder().header("x-api-key", config.apiKey).build()
        http.newCall(signed).execute().use { res ->
            if (!res.isSuccessful) null else res.body.string().takeIf { it.isNotBlank() }?.let { json.parseToJsonElement(it).jsonObject }
        }
    }.getOrNull()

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

    /** Messages the panel sent to this phone; they are marked as seen by the panel. */
    fun notifications(deviceId: String): List<PanelMessage> {
        val obj = get("/api/v1/notifications?device_id=$deviceId") ?: return emptyList()
        val list = obj["messages"] ?: return emptyList()
        return runCatching {
            list.jsonArray.mapNotNull { item ->
                val m = item.jsonObject
                val id = m["id"]?.jsonPrimitive?.contentOrNullSafe() ?: return@mapNotNull null
                PanelMessage(
                    id = id,
                    title = m["title"]?.jsonPrimitive?.contentOrNullSafe().orEmpty(),
                    body = m["body"]?.jsonPrimitive?.contentOrNullSafe().orEmpty(),
                    sentAt = m["sent_at"]?.jsonPrimitive?.contentOrNullSafe(),
                )
            }
        }.getOrDefault(emptyList())
    }

    /** Saves the account's library, playlists and history on the panel. */
    fun saveBackup(deviceId: String, backupJson: String, appVersion: String): Boolean =
        post("/api/v1/account/backup", buildJsonObject {
            put("device_id", deviceId)
            put("json", backupJson)
            put("app_version", appVersion)
        })?.get("saved")?.jsonPrimitive?.contentOrNullSafe() == "true"

    /** The backup this account saved from another phone, or null. */
    fun accountBackup(deviceId: String): String? =
        get("/api/v1/account/backup?device_id=$deviceId")?.get("json")?.jsonPrimitive?.contentOrNullSafe()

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
