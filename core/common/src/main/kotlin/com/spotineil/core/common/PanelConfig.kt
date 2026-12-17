package com.spotineil.core.common

/**
 * The Spotineil panel: the web app that shows the listeners, the users and the messages.
 * [apiKey] is the same shared key that the panel has in its environment.
 * [googleClientId] is the panel's Google web client id: the app shows Google's account picker and
 * the panel checks that the account it gets belongs to that client id.
 * [partyWsUrl] is the Listen Party socket's base (`wss://<party-service>`), connected to
 * directly; blank leaves parties on REST polling only.
 */
data class PanelConfig(
    val baseUrl: String = DEFAULT_URL,
    val apiKey: String = "",
    val appVersion: String = "",
    val googleClientId: String = "",
    val partyWsUrl: String = "",
) {
    val isConfigured: Boolean get() = baseUrl.isNotBlank() && apiKey.isNotBlank()

    /** True when the app can show Google's account picker by itself, without a browser. */
    val canSignIn: Boolean get() = isConfigured && googleClientId.isNotBlank()

    /** True when a Listen Party socket can be opened (the REST poll stays as the fallback). */
    val isPartySocketConfigured: Boolean get() = isConfigured && partyWsUrl.isNotBlank()

    companion object {
        const val DEFAULT_URL = "https://spotineil.vercel.app"
    }
}
