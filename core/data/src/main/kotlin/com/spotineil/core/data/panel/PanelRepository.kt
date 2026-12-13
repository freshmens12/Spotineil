package com.spotineil.core.data.panel

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.provider.Settings
import com.spotineil.core.common.ApplicationScope
import com.spotineil.core.common.BanGate
import com.spotineil.core.common.PanelConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Remembers this phone's panel id and the Google account signed in, and reads the panel's
 * messages. Nothing here is needed for playback: when the panel is off, the app is unchanged.
 */
@Singleton
/** What the panel last said about a ban (the admin's reason is never kept or shown). */
data class BanState(val expiresAt: String?, val supportUrl: String?, val sinceMs: Long)

/**
 * The panel's device id for this phone: a hash of the phone's ANDROID_ID, so it is the same
 * after reinstalls and clear-data (a stored random id would quietly become a new, unbanned
 * device). Null when the phone cannot give a usable ANDROID_ID (some emulators report a fixed
 * placeholder) — the caller then keeps its stored random id as a fallback.
 */
internal fun stableDeviceId(androidId: String?): String? {
    val id = androidId?.trim()?.takeIf { it.isNotBlank() && it != "9774d4536010d444" } ?: return null
    val digest = MessageDigest.getInstance("SHA-256").digest("spotineil-device:$id".encodeToByteArray())
    return digest.joinToString("") { "%02x".format(it) }
}

class PanelRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val client: PanelClient,
    private val config: PanelConfig,
    private val backup: com.spotineil.core.data.repository.BackupRepository,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val prefs = context.getSharedPreferences("panel", Context.MODE_PRIVATE)

    /**
     * Stays the same for this physical phone across reinstalls and clear-data (derived from
     * ANDROID_ID), so the panel keeps one history — and one ban — per phone. Only phones that
     * cannot provide an ANDROID_ID fall back to a stored random id.
     */
    val deviceId: String = stableDeviceId(
        runCatching { Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) }.getOrNull(),
    ) ?: prefs.getString(KEY_DEVICE, null) ?: UUID.randomUUID().toString().also {
        prefs.edit().putString(KEY_DEVICE, it).apply()
    }

    val isConfigured: Boolean get() = client.isConfigured

    private val _account = MutableStateFlow(readAccount())
    val account: StateFlow<PanelAccount?> = _account.asStateFlow()

    private val _messages = MutableStateFlow<List<PanelMessage>>(emptyList())
    val messages: StateFlow<List<PanelMessage>> = _messages.asStateFlow()

    private val _unread = MutableStateFlow(0)
    val unread: StateFlow<Int> = _unread.asStateFlow()

    /**
     * The last known ban, persisted on the phone: on cold start the lock screen can show at
     * once (even offline), and the next successful panel answer refreshes it either way.
     */
    private val _ban = MutableStateFlow<BanState?>(readPersistedBan())
    val ban: StateFlow<BanState?> = _ban.asStateFlow()

    fun isBanned(): Boolean = _ban.value != null

    /**
     * Pushes every account saved on this phone into [account]. Held in a field: the prefs keep a
     * weak reference to it, so a temporary listener would be dropped after the first write.
     */
    private val prefsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_EMAIL || key == KEY_USER || key == KEY_NAME || key == KEY_PICTURE) {
                val next = readAccount()
                if (next != _account.value) _account.value = next
            }
        }

    init {
        BanGate.setBanned(_ban.value != null)
        scope.launch {
            client.banInfo.collect { info -> if (info != null) applyBan(info) }
        }
        // Auto refresh: whoever saves an account on this phone (the Google page, the in-app
        // picker, or a background sync) updates the Settings row at once. No screen change and
        // no scroll needed.
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
    }

    private fun readPersistedBan(): BanState? =
        if (prefs.getBoolean(KEY_BANNED, false)) {
            BanState(
                expiresAt = prefs.getString(KEY_BAN_EXPIRES, null),
                supportUrl = prefs.getString(KEY_BAN_SUPPORT, null),
                sinceMs = prefs.getLong(KEY_BAN_SINCE, 0L),
            )
        } else {
            null
        }

    private fun applyBan(info: BanInfo) {
        if (info.banned) {
            val state = BanState(info.expiresAt, info.supportUrl, System.currentTimeMillis())
            _ban.value = state
            prefs.edit()
                .putBoolean(KEY_BANNED, true)
                .putString(KEY_BAN_EXPIRES, info.expiresAt)
                .putString(KEY_BAN_SUPPORT, info.supportUrl)
                .putLong(KEY_BAN_SINCE, state.sinceMs)
                .apply()
            BanGate.setBanned(true)
        } else if (_ban.value != null) {
            // A successful check that comes back not banned: an unban, or a temporary ban
            // that has expired. That is the only way the lock lifts.
            _ban.value = null
            prefs.edit().remove(KEY_BANNED).remove(KEY_BAN_EXPIRES).remove(KEY_BAN_SUPPORT).remove(KEY_BAN_SINCE).apply()
            BanGate.setBanned(false)
        }
    }

    /**
     * Re-reads the account saved on the phone. Mostly a safety net: the preference listener above
     * already pushes every saved account to [account], and this also covers a write that the
     * listener cannot see (another process).
     */
    fun refreshAccount() {
        _account.value = readAccount()
    }

    private fun readAccount(): PanelAccount? {
        val email = prefs.getString(KEY_EMAIL, null) ?: return null
        return PanelAccount(
            userId = prefs.getString(KEY_USER, "").orEmpty(),
            email = email,
            name = prefs.getString(KEY_NAME, null),
            pictureUrl = prefs.getString(KEY_PICTURE, null),
        )
    }

    /** Says hello to the panel; makes the user row for a new phone. */
    suspend fun register(): Unit = withContext(Dispatchers.IO) {
        if (!client.isConfigured) return@withContext
        client.register(deviceId, Build.MODEL, "Android ${Build.VERSION.RELEASE}", config.appVersion)
    }

    /** What is playing, so the panel's live list is real. */
    suspend fun heartbeat(playback: PanelPlayback): Unit = withContext(Dispatchers.IO) {
        if (!client.isConfigured) return@withContext
        client.heartbeat(deviceId, playback, config.appVersion)
    }

    /**
     * Reads the messages waiting for this phone and applies any revokes with them, in one step:
     * the panel sends each revoke exactly once, so [PanelNotifications.revoked] is dealt with
     * in this same update, before the answer is discarded. Messages live only in this in-memory
     * list (there is no notifications table), so the single [_messages] update is the store's
     * transaction. The app posts no system-tray notifications for panel messages, so there is
     * no tray entry to cancel on a revoke.
     */
    suspend fun refreshMessages(): Unit = withContext(Dispatchers.IO) {
        if (!client.isConfigured) return@withContext
        val result = client.notifications(deviceId)
        _messages.update { current -> mergePanelNotifications(current, result.messages, result.revoked) }
        _unread.value = _messages.value.count { !it.read }
    }

    /** Marks one message read (its dot goes away in the notifications list). */
    fun markRead(id: String) {
        _messages.update { list -> list.map { if (it.id == id) it.copy(read = true) else it } }
        _unread.value = _messages.value.count { !it.read }
    }

    /** Marks every message on the phone read. */
    fun markAllRead() {
        _messages.update { list -> list.map { if (it.read) it else it.copy(read = true) } }
        _unread.value = 0
    }

    /** The Google page to open in the browser, or null when the panel is not set up or banned. */
    suspend fun loginUrl(): String? = withContext(Dispatchers.IO) {
        if (!client.isConfigured || isBanned()) return@withContext null
        client.loginUrl(deviceId)
    }

    /** The browser came back with a code: keep the account and tell the panel who this phone is. */
    suspend fun completeLogin(code: String): PanelAccount? = withContext(Dispatchers.IO) {
        if (!client.isConfigured || isBanned()) return@withContext null
        val previousId = previousAccountId()
        val account = client.exchange(code, deviceId) ?: return@withContext null
        // The exchange itself may be the first word of a ban: sign-in must not complete.
        if (client.banInfo.value?.banned == true) return@withContext null
        remember(account)
        runCatching { applyAccountLibrary(previousId, account) }
        account
    }

    /** Google's account picker inside the app gave an ID token: keep that account. */
    suspend fun completeGoogleSignIn(idToken: String, pictureUrl: String? = null): PanelAccount? =
        withContext(Dispatchers.IO) {
            if (!client.isConfigured || isBanned()) return@withContext null
            val previousId = previousAccountId()
            val account = client.signInWithIdToken(deviceId, idToken) ?: return@withContext null
            if (client.banInfo.value?.banned == true) return@withContext null
            // The picker knows the picture even when the panel does not return one yet.
            val withPicture =
                if (account.pictureUrl.isNullOrBlank() && !pictureUrl.isNullOrBlank()) {
                    account.copy(pictureUrl = pictureUrl)
                } else {
                    account
                }
            remember(withPicture)
            runCatching { applyAccountLibrary(previousId, withPicture) }
            withPicture
        }

    /**
     * Saves this phone's library to the account that is signed in right now. Called before a
     * switch: once the new account is known, the phone no longer belongs to the old one.
     */
    suspend fun saveAccountNow(): Unit = withContext(Dispatchers.IO) {
        if (!client.isConfigured || _account.value == null || isBanned()) return@withContext
        runCatching { client.saveBackup(deviceId, backup.exportJson(config.appVersion), config.appVersion) }
    }

    /**
     * Puts the right library on this phone after a sign in.
     *
     * A different Google account replaces the library, so switching accounts shows that account's
     * songs and history, not the last one's. The first sign in keeps what is on the phone and adds
     * what the account saved on another phone.
     */
    private suspend fun applyAccountLibrary(previousId: String?, account: PanelAccount) {
        val saved = client.accountBackup(deviceId)
        val switching = previousId != null && previousId != account.userId
        if (switching) {
            if (saved != null) backup.restoreJson(saved, clearFirst = true) else backup.clearLibrary()
        } else if (saved != null) {
            backup.restoreJson(saved)
        }
        client.saveBackup(deviceId, backup.exportJson(config.appVersion), config.appVersion)
    }

    private fun remember(account: PanelAccount?): PanelAccount? {
        if (account == null) return null
        prefs.edit()
            .putString(KEY_USER, account.userId)
            .putString(KEY_EMAIL, account.email)
            .putString(KEY_NAME, account.name)
            .putString(KEY_PICTURE, account.pictureUrl)
            .apply()
        prefs.edit().remove(KEY_LAST_USER).apply()
        _account.value = account
        client.register(deviceId, Build.MODEL, "Android ${Build.VERSION.RELEASE}", config.appVersion)
        return account
    }

    /** The account that was signed in before a sign out, so a different account replaces its data. */
    private fun previousAccountId(): String? =
        _account.value?.userId ?: prefs.getString(KEY_LAST_USER, null)

    /** True until the app has offered the Google account once at start up. */
    fun askedAtStartUp(): Boolean = prefs.getBoolean(KEY_ASKED, false)

    fun markAskedAtStartUp() {
        prefs.edit().putBoolean(KEY_ASKED, true).apply()
    }

    /**
     * A phone with an empty library takes what the account saved on another phone; then this
     * phone's library is saved back to the account.
     * Returns true when something was saved.
     */
    suspend fun syncAccount(): Boolean = withContext(Dispatchers.IO) {
        if (!client.isConfigured) return@withContext false
        if (_account.value == null || isBanned()) return@withContext false
        runCatching {
            val saved = client.accountBackup(deviceId)
            if (saved != null && !backup.hasLocalLibrary()) backup.restoreJson(saved)
            client.saveBackup(deviceId, backup.exportJson(config.appVersion), config.appVersion)
        }.isSuccess
    }

    /** Leaves the panel account, but keeps this phone's own id and history. */
    fun signOut() {
        val last = _account.value?.userId
        prefs.edit().remove(KEY_USER).remove(KEY_EMAIL).remove(KEY_NAME).remove(KEY_PICTURE).apply()
        if (last != null) prefs.edit().putString(KEY_LAST_USER, last).apply()
        _account.value = null
    }

    private companion object {
        const val KEY_DEVICE = "device_id"
        const val KEY_USER = "user_id"
        const val KEY_EMAIL = "email"
        const val KEY_NAME = "name"
        const val KEY_PICTURE = "picture"
        const val KEY_ASKED = "asked_sign_in"
        const val KEY_LAST_USER = "last_user_id"
        const val KEY_BANNED = "banned"
        const val KEY_BAN_EXPIRES = "ban_expires_at"
        const val KEY_BAN_SUPPORT = "ban_support_url"
        const val KEY_BAN_SINCE = "ban_since_ms"
    }
}
