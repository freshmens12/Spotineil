package com.spotineil.feature.settings

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spotineil.core.designsystem.component.CoverImage
import com.spotineil.core.designsystem.theme.menuContainer
import com.spotineil.core.data.panel.PanelRepository
import com.spotineil.core.data.panel.PanelSignIn
import com.spotineil.core.data.panel.SignInResult
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * "Sign in with Google": opens Google's account picker inside the app or falls back to an in-app
 * Chrome Custom Tab, then shows the signed-in email on this row.
 */
@HiltViewModel
class PanelAccountViewModel @Inject constructor(
    private val panel: PanelRepository,
    private val google: PanelSignIn,
) : ViewModel() {

    val account = panel.account

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    /**
     * Watches the saved account for a short while after Google's page opens. The page finishes in
     * the browser, so the new email can land a moment later; this shows it without the person
     * touching the screen.
     */
    private var watchJob: Job? = null

    private fun watchSavedAccount() {
        watchJob?.cancel()
        watchJob = viewModelScope.launch {
            repeat(60) {
                delay(1_000)
                runCatching { panel.refreshAccount() }
            }
        }
    }

    fun signIn(context: Context, onMessage: (String) -> Unit) {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            try {
                // A failure inside the sign-in helper must not stop the app: report it on the row.
                when (val result = runCatching { google.signIn(context) }.getOrElse { SignInResult.Failed }) {
                    is SignInResult.Done ->
                        onMessage(context.getString(R.string.settings_google_signed_in, result.account.email))
                    SignInResult.BrowserOpened -> watchSavedAccount()
                    SignInResult.Cancelled -> Unit
                    SignInResult.Failed -> onMessage(context.getString(R.string.settings_google_failed))
                    SignInResult.NotAvailable -> onMessage(
                        context.getString(
                            if (panel.isConfigured) R.string.settings_google_no_browser
                            else R.string.settings_google_off,
                        ),
                    )
                }
            } finally {
                _busy.value = false
            }
        }
    }

    /**
     * Switches to another Google account. This runs the same sign in again: [PanelSignIn.signIn]
     * first saves this phone's library to the account signed in now, then offers every account
     * on the phone, so cancelling the picker leaves the current account untouched.
     */
    fun switchAccount(context: Context, onMessage: (String) -> Unit) = signIn(context, onMessage)

    /** Coming back from Google's page: show the account saved on the phone at once. */
    fun refreshAccount() = runCatching { panel.refreshAccount() }

    /** Saves this phone's library to the account, then forgets the account on this phone. */
    fun signOut(context: Context, onMessage: (String) -> Unit) {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            try {
                runCatching { panel.saveAccountNow() }
                runCatching { panel.signOut() }
                watchJob?.cancel()
                onMessage(context.getString(R.string.settings_google_signed_out))
            } finally {
                _busy.value = false
            }
        }
    }
}

@Composable
fun PanelAccountRow(onMessage: (String) -> Unit, viewModel: PanelAccountViewModel = hiltViewModel()) {
    // Plain collectAsState on purpose: collectAsStateWithLifecycle pauses while Google's picker
    // or the browser tab covers this screen, and the row could come back stale (still showing
    // "Sign in with Google") until the user navigated away and back.
    val account by viewModel.account.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val context = LocalContext.current
    val signedIn = account
    var menuOpen by remember { mutableStateOf(false) }

    // The browser was on top while Google signed in; re-read when the app comes back so the new
    // email shows here without leaving the screen and returning.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        viewModel.refreshAccount()
        onPauseOrDispose { }
    }

    // Never leave the menu open over a sign in, switch or sign out already running.
    LaunchedEffect(busy) {
        if (busy) menuOpen = false
    }

    ListItem(
        headlineContent = {
            Text(
                if (signedIn == null) stringResource(R.string.settings_google_sign_in)
                else stringResource(R.string.settings_google_signed_in, signedIn.email),
            )
        },
        supportingContent = {
            Text(
                when {
                    signedIn?.name != null -> signedIn.name.orEmpty()
                    signedIn != null -> stringResource(R.string.settings_google_saved)
                    else -> stringResource(R.string.settings_google_desc)
                },
            )
        },
        leadingContent = {
            val picture = signedIn?.pictureUrl
            when {
                busy && signedIn == null -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                // The Google picture when there is one, the old account circle otherwise.
                !picture.isNullOrBlank() -> CoverImage(
                    url = picture,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    shape = CircleShape,
                )
                else -> Icon(Icons.Rounded.AccountCircle, contentDescription = null)
            }
        },
        // Signed in: the dropdown beside the account holds Switch account and Sign out.
        trailingContent = when {
            busy && signedIn != null -> {
                { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
            }
            signedIn != null -> {
                {
                    Box {
                        IconButton(
                            onClick = { menuOpen = true },
                            enabled = !busy,
                            modifier = Modifier.testTag("google_account_options"),
                        ) {
                            Icon(
                                Icons.Rounded.ArrowDropDown,
                                stringResource(R.string.settings_google_account_options),
                            )
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            containerColor = menuContainer(),
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.settings_google_switch_account)) },
                                onClick = {
                                    menuOpen = false
                                    viewModel.switchAccount(context, onMessage)
                                },
                                modifier = Modifier.testTag("google_account_switch"),
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.settings_google_sign_out)) },
                                onClick = {
                                    menuOpen = false
                                    viewModel.signOut(context, onMessage)
                                },
                                modifier = Modifier.testTag("google_account_sign_out"),
                            )
                        }
                    }
                }
            }
            else -> null
        },
        modifier = if (signedIn == null) {
            Modifier.clickable(enabled = !busy) { viewModel.signIn(context, onMessage) }
        } else {
            Modifier
        },
    )
}
