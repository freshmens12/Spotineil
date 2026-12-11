package com.spotineil.core.data.panel

import android.content.Context
import android.os.Build
import com.spotineil.core.common.PanelConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Remembers this phone's panel id and the Google account signed in, and reads the panel's
 * messages. Nothing here is needed for playback: when the panel is off, the app is unchanged.
 */
@Singleton
class PanelRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val client: PanelClient,
    private val config: PanelConfig,
    private val backup: com.spotineil.core.data.repository.BackupRepository,
) {
    private val prefs = context.getSharedPreferences("panel", Context.MODE_PRIVATE)

    /** Stays the same for the life of the install, so the panel keeps one history per phone. */
    val deviceId: String = prefs.getString(KEY_DEVICE, null) ?: UUID.randomUUID().toString().also {
        prefs.edit().putString(KEY_DEVICE, it).apply()
    }

    val isConfigured: Boolean get() = client.isConfigured

    private val _account = MutableStateFlow(readAccount())
    val account: StateFlow<PanelAccount?> = _account.asStateFlow()

    private val _messages = MutableStateFlow<List<PanelMessage>>(emptyList())
    val messages: StateFlow<List<PanelMessage>> = _messages.asStateFlow()

    private val _unread = MutableStateFlow(0)
    val unread: StateFlow<Int> = _unread.asStateFlow()

    private fun readAccount(): PanelAccount? {
        val email = prefs.getString(KEY_EMAIL, null) ?: return null
        return PanelAccount(
            userId = prefs.getString(KEY_USER, "").orEmpty(),
            email = email,
            name = prefs.getString(KEY_NAME, null),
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

    /** Reads the messages waiting for this phone. */
    suspend fun refreshMessages(): Unit = withContext(Dispatchers.IO) {
        if (!client.isConfigured) return@withContext
        val list = client.notifications(deviceId)
        _messages.value = (list + _messages.value).distinctBy { it.id }.sortedByDescending { it.sentAt.orEmpty() }
        _unread.value = list.size
    }

    fun markMessagesSeen() {
        _unread.value = 0
    }

    /** The Google page to open in the browser, or null when the panel is not set up. */
    suspend fun loginUrl(): String? = withContext(Dispatchers.IO) {
        if (!client.isConfigured) return@withContext null
        client.loginUrl(deviceId)
    }

    /** The browser came back with a code: keep the account and tell the panel who this phone is. */
    suspend fun completeLogin(code: String): PanelAccount? = withContext(Dispatchers.IO) {
        if (!client.isConfigured) return@withContext null
        val previousId = previousAccountId()
        val account = client.exchange(code, deviceId) ?: return@withContext null
        remember(account)
        runCatching { applyAccountLibrary(previousId, account) }
        account
    }

    /** Google's account picker inside the app gave an ID token: keep that account. */
    suspend fun completeGoogleSignIn(idToken: String): PanelAccount? = withContext(Dispatchers.IO) {
        if (!client.isConfigured) return@withContext null
        val previousId = previousAccountId()
        val account = client.signInWithIdToken(deviceId, idToken) ?: return@withContext null
        remember(account)
        runCatching { applyAccountLibrary(previousId, account) }
        account
    }

    /**
     * Saves this phone's library to the account that is signed in right now. Called before a
     * switch: once the new account is known, the phone no longer belongs to the old one.
     */
    suspend fun saveAccountNow(): Unit = withContext(Dispatchers.IO) {
        if (!client.isConfigured || _account.value == null) return@withContext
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
        if (_account.value == null) return@withContext false
        runCatching {
            val saved = client.accountBackup(deviceId)
            if (saved != null && !backup.hasLocalLibrary()) backup.restoreJson(saved)
            client.saveBackup(deviceId, backup.exportJson(config.appVersion), config.appVersion)
        }.isSuccess
    }

    /** Leaves the panel account, but keeps this phone's own id and history. */
    fun signOut() {
        val last = _account.value?.userId
        prefs.edit().remove(KEY_USER).remove(KEY_EMAIL).remove(KEY_NAME).apply()
        if (last != null) prefs.edit().putString(KEY_LAST_USER, last).apply()
        _account.value = null
    }

    private companion object {
        const val KEY_DEVICE = "device_id"
        const val KEY_USER = "user_id"
        const val KEY_EMAIL = "email"
        const val KEY_NAME = "name"
        const val KEY_ASKED = "asked_sign_in"
        const val KEY_LAST_USER = "last_user_id"
    }
}
