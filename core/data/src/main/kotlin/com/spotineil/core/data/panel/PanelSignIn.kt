package com.spotineil.core.data.panel

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.spotineil.core.common.PanelConfig
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What happened when the user tapped "Sign in with Google". */
sealed interface SignInResult {
    data class Done(val account: PanelAccount) : SignInResult
    /** An in-app Chrome Custom Tab opened the panel's Google sign-in page. */
    data object BrowserOpened : SignInResult
    data object Cancelled : SignInResult
    /** The panel is not configured or no browser can open the sign-in tab. */
    data object NotAvailable : SignInResult
    data object Failed : SignInResult
}

/**
 * Signs in with Google without leaving Spotineil.
 *
 * First tries Google's native account picker inside the app. If the phone or build cannot show
 * the picker, it opens Google sign-in in a Chrome Custom Tab attached to Spotineil's own screen
 * (Google blocks its sign-in page inside an embedded WebView with 403 disallowed_useragent).
 * When Google finishes, the panel redirects straight back to `spotineil://panel`.
 */
@Singleton
class PanelSignIn @Inject constructor(
    private val panel: PanelRepository,
    private val config: PanelConfig,
) {
    val isConfigured: Boolean get() = panel.isConfigured

    suspend fun signIn(context: Context): SignInResult {
        if (!panel.isConfigured) return SignInResult.NotAvailable
        // Banned (device or account): sign-in must not even start. The lock screen that the
        // persisted ban state drives is what the person sees.
        if (panel.isBanned()) return SignInResult.Failed
        // Switching accounts: save what is on the phone to the account it still belongs to.
        runCatching { panel.saveAccountNow() }

        if (config.canSignIn) {
            val idToken = tryPicker(context)
            when (idToken) {
                PickerOutcome.Cancelled -> return SignInResult.Cancelled
                is PickerOutcome.Token -> {
                    val account = runCatching {
                        panel.completeGoogleSignIn(idToken.value, idToken.picture)
                    }.getOrNull() ?: return SignInResult.Failed
                    runCatching { panel.syncAccount() }
                    return SignInResult.Done(account)
                }
                PickerOutcome.Unavailable -> Unit
            }
        }

        val url = runCatching { panel.loginUrl() }.getOrNull() ?: return SignInResult.NotAvailable
        return openCustomTab(context, url)
    }

    private suspend fun tryPicker(context: Context): PickerOutcome {
        val option = GetGoogleIdOption.Builder()
            .setServerClientId(config.googleClientId)
            // Show every account on the phone, not only the ones used before.
            .setFilterByAuthorizedAccounts(false)
            .setAutoSelectEnabled(false)
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()

        val credential = try {
            withContext(Dispatchers.Main) {
                CredentialManager.create(context).getCredential(context, request).credential
            }
        } catch (_: GetCredentialCancellationException) {
            return PickerOutcome.Cancelled
        } catch (_: GetCredentialException) {
            return PickerOutcome.Unavailable
        } catch (_: Exception) {
            return PickerOutcome.Unavailable
        }

        if (credential !is CustomCredential ||
            credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            return PickerOutcome.Unavailable
        }
        val google = runCatching { GoogleIdTokenCredential.createFrom(credential.data) }.getOrNull()
            ?: return PickerOutcome.Unavailable
        // Google's account picker also hands over the profile picture; the panel may not return
        // one, so this keeps the picture working on the in-app sign-in path.
        return PickerOutcome.Token(google.idToken, google.profilePictureUri?.toString())
    }

    private suspend fun openCustomTab(context: Context, url: String): SignInResult =
        withContext(Dispatchers.Main) {
            val colors = CustomTabColorSchemeParams.Builder()
                .setToolbarColor(TOOLBAR_COLOR)
                .build()
            val tabs = CustomTabsIntent.Builder()
                .setShowTitle(true)
                .setColorScheme(CustomTabsIntent.COLOR_SCHEME_DARK)
                .setDefaultColorSchemeParams(colors)
                .setShareState(CustomTabsIntent.SHARE_STATE_OFF)
                .build()
            if (context !is Activity) {
                tabs.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val opened = runCatching { tabs.launchUrl(context, Uri.parse(url)) }.isSuccess
            if (opened) SignInResult.BrowserOpened else SignInResult.NotAvailable
        }

    private sealed interface PickerOutcome {
        data class Token(val value: String, val picture: String? = null) : PickerOutcome
        data object Cancelled : PickerOutcome
        data object Unavailable : PickerOutcome
    }

    private companion object {
        const val TOOLBAR_COLOR = 0xFF121212.toInt()
    }
}
