package com.spotineil.feature.discover.free.party

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spotineil.core.data.panel.HostedParty
import com.spotineil.core.data.panel.PartyMember
import com.spotineil.core.data.panel.PartyMessage
import com.spotineil.core.data.panel.PartyPublicSeen
import com.spotineil.core.data.panel.PartyRequestSeen
import com.spotineil.core.data.panel.PartySeen
import com.spotineil.core.data.panel.PartyVote
import com.spotineil.core.designsystem.component.CoverImage
import com.spotineil.core.designsystem.component.rememberDominantColor
import com.spotineil.core.designsystem.theme.LocalReduceMotion
import com.spotineil.core.designsystem.theme.scaledSp
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.model.YouTubeVideo
import com.spotineil.core.player.video.MusicVideoState
import com.spotineil.core.ui.PartyFullScreenVideo
import com.spotineil.core.ui.PartyMusicVideo
import com.spotineil.core.ui.PartyVideoPicture
import com.spotineil.core.ui.rememberPartyMusicVideo
import com.spotineil.feature.discover.R
import com.spotineil.feature.discover.free.FreeNavigation
import java.util.Locale
import kotlin.math.abs
import kotlin.random.Random
import kotlinx.coroutines.delay

/** One party-only look. Changing it here never touches the rest of the app. */
private data class PartyTheme(
    val key: String,
    @StringRes val label: Int,
    val background: List<Color>,
    val accent: Color,
    val beam: Color,
    val sparkle: Color,
)

private val partyThemes = listOf(
    PartyTheme(
        key = "disco",
        label = R.string.party_theme_disco,
        background = listOf(Color(0xFF0B0416), Color(0xFF24062E), Color(0xFF06131F)),
        accent = Color(0xFFE040FB),
        beam = Color(0xFF00E5FF),
        sparkle = Color(0xFFFFD54F),
    ),
    PartyTheme(
        key = "neon",
        label = R.string.party_theme_neon,
        background = listOf(Color(0xFF020B12), Color(0xFF03262A), Color(0xFF0A0F24)),
        accent = Color(0xFF00FFC6),
        beam = Color(0xFF39FF14),
        sparkle = Color(0xFFFF00E1),
    ),
    PartyTheme(
        key = "sunset",
        label = R.string.party_theme_sunset,
        background = listOf(Color(0xFF1A0610), Color(0xFF3B0B27), Color(0xFF120826)),
        accent = Color(0xFFFF7A45),
        beam = Color(0xFFFFD166),
        sparkle = Color(0xFFFFB3C1),
    ),
    PartyTheme(
        key = "retro",
        label = R.string.party_theme_retro,
        background = listOf(Color(0xFF160A02), Color(0xFF2B1203), Color(0xFF0D0700)),
        accent = Color(0xFFFFB300),
        beam = Color(0xFFFF6D00),
        sparkle = Color(0xFFFFE082),
    ),
    PartyTheme(
        key = "chill",
        label = R.string.party_theme_chill,
        background = listOf(Color(0xFF02110F), Color(0xFF062A2A), Color(0xFF06101F)),
        accent = Color(0xFF4DD0E1),
        beam = Color(0xFF80CBC4),
        sparkle = Color(0xFFB2EBF2),
    ),
    PartyTheme(
        key = "mono",
        label = R.string.party_theme_mono,
        background = listOf(Color(0xFF070707), Color(0xFF1A1A1A), Color(0xFF000000)),
        accent = Color(0xFFE0E0E0),
        beam = Color(0xFF9E9E9E),
        sparkle = Color(0xFFFFFFFF),
    ),
    PartyTheme(
        key = "ocean",
        label = R.string.party_theme_ocean,
        background = listOf(Color(0xFF02131F), Color(0xFF04344D), Color(0xFF021021)),
        accent = Color(0xFF40C4FF),
        beam = Color(0xFF00E5FF),
        sparkle = Color(0xFF84FFFF),
    ),
    PartyTheme(
        key = "galaxy",
        label = R.string.party_theme_galaxy,
        background = listOf(Color(0xFF0D0221), Color(0xFF2A0A4A), Color(0xFF050510)),
        accent = Color(0xFFB388FF),
        beam = Color(0xFFEA80FC),
        sparkle = Color(0xFFFFD54F),
    ),
    PartyTheme(
        key = "forest",
        label = R.string.party_theme_forest,
        background = listOf(Color(0xFF02120A), Color(0xFF0B3D2E), Color(0xFF04140F)),
        accent = Color(0xFF69F0AE),
        beam = Color(0xFFB9F6CA),
        sparkle = Color(0xFFFFF59D),
    ),
    PartyTheme(
        key = "candy",
        label = R.string.party_theme_candy,
        background = listOf(Color(0xFF2B0A1E), Color(0xFF6A1B4D), Color(0xFF1A0B2E)),
        accent = Color(0xFFFF80AB),
        beam = Color(0xFFFF8A65),
        sparkle = Color(0xFFEA80FC),
    ),
    PartyTheme(
        key = "fire",
        label = R.string.party_theme_fire,
        background = listOf(Color(0xFF1A0500), Color(0xFF4E1300), Color(0xFF140404)),
        accent = Color(0xFFFF9100),
        beam = Color(0xFFFF5252),
        sparkle = Color(0xFFFFD740),
    ),
    PartyTheme(
        key = "aurora",
        label = R.string.party_theme_aurora,
        background = listOf(Color(0xFF01141A), Color(0xFF06332E), Color(0xFF0B1030)),
        accent = Color(0xFF64FFDA),
        beam = Color(0xFFB388FF),
        sparkle = Color(0xFF82B1FF),
    ),
)

private fun themeFor(key: String): PartyTheme =
    partyThemes.firstOrNull { it.key == key } ?: partyThemes.first()

/** The host drives the room; so does a guest when approval is off (the panel's can_control). */
private val PartySeen.controlsRoom: Boolean get() = youAreHost || canControl

// over artwork, always light
// over artwork, always light
private val white = Color.White
private val white70 = Color.White.copy(alpha = 0.70f)
private val white45 = Color.White.copy(alpha = 0.45f)
private val white12 = Color.White.copy(alpha = 0.12f)
private val white06 = Color.White.copy(alpha = 0.06f)
private const val MESSAGE_LIMIT = 300

/** The full Listen Party screen: setup when no room is joined, the live room otherwise. */
@Composable
fun PartyScreen(nav: FreeNavigation, viewModel: PartyViewModel = hiltViewModel()) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        viewModel.message.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
    val room by viewModel.room.collectAsStateWithLifecycle()
    val live by viewModel.live.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val hosted by viewModel.hosted.collectAsStateWithLifecycle()
    val publicRooms by viewModel.publicRooms.collectAsStateWithLifecycle()
    val account by viewModel.account.collectAsStateWithLifecycle()
    val signInBusy by viewModel.signInBusy.collectAsStateWithLifecycle()
    val displayName by viewModel.displayName.collectAsStateWithLifecycle()
    val recap by viewModel.recap.collectAsStateWithLifecycle()
    val joined = room
    val ended = recap
    if (ended != null) {
        PartyRecapScreen(
            recap = ended,
            onDismiss = viewModel::dismissRecap,
            onShare = { sharePartyRecap(context, ended) },
        )
        return
    }
    if (joined == null) {
        PartySetupScreen(
            busy = busy,
            hosted = hosted,
            publicRooms = publicRooms,
            signedIn = account != null,
            panelConfigured = viewModel.panelConfigured,
            signInBusy = signInBusy,
            displayName = displayName,
            onBack = nav.onBack,
            onSignIn = { viewModel.signIn(context) },
            onSaveName = viewModel::saveDisplayName,
            onCreate = viewModel::createParty,
            onJoin = viewModel::join,
            onRejoinHosted = viewModel::rejoinHosted,
            onRefreshPublic = viewModel::refreshPublic,
            onEnterSetup = viewModel::startPublicRefresh,
            onExitSetup = viewModel::stopPublicRefresh,
            onSetupVisible = viewModel::onSetupScreenVisible,
        )
    } else {
        PartyRoomScreen(live = live, roomCode = joined.code, viewModel = viewModel, onBack = nav.onBack)
    }
}

// ---------------------------------------------------------------------------------------------
// Setup
// ---------------------------------------------------------------------------------------------

@Composable
private fun PartySetupScreen(
    busy: Boolean,
    hosted: HostedParty?,
    publicRooms: List<PartyPublicSeen>?,
    signedIn: Boolean,
    panelConfigured: Boolean,
    signInBusy: Boolean,
    displayName: String,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onSaveName: (String) -> Unit,
    onCreate: (String, Boolean) -> Unit,
    onJoin: (String) -> Unit,
    onRejoinHosted: () -> Unit,
    onRefreshPublic: () -> Unit,
    onEnterSetup: () -> Unit,
    onExitSetup: () -> Unit,
    onSetupVisible: () -> Unit,
) {
    val theme = partyThemes.first()
    var code by rememberSaveable { mutableStateOf("") }
    var partyName by rememberSaveable { mutableStateOf("") }
    var isPublic by rememberSaveable { mutableStateOf(false) }
    // The name everyone sees for this phone in a party. It follows the account until the
    // person types their own here (saved on this phone, sent with every join).
    var nameEdit by remember(displayName) { mutableStateOf(displayName) }
    // Opening setup wakes the party service first, so it is starting while the person
    // decides whether to create or join (a cold service needs about a minute).
    LaunchedEffect(Unit) {
        onSetupVisible()
        onEnterSetup()
    }
    DisposableEffect(Unit) { onDispose { onExitSetup() } }
    Box(Modifier.fillMaxSize()) {
        PartyBackdrop(theme, playing = true)
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
        ) {
            SimpleTopBar(onBack)
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp)
                    .padding(vertical = 8.dp),
            ) {
                Text(
                    stringResource(R.string.party_setup_title),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Black,
                    color = white,
                )
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.party_setup_desc), style = MaterialTheme.typography.bodyLarge, color = white70)
                Spacer(Modifier.height(26.dp))
                if (!signedIn) {
                    // Listen Party is Google-only: without an account there is nothing to
                    // create or join yet, so the sign-in card replaces the setup cards.
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.party_sign_in_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = white,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            stringResource(R.string.party_sign_in_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = white70,
                        )
                        Spacer(Modifier.height(16.dp))
                        if (panelConfigured) {
                            Button(
                                onClick = onSignIn,
                                enabled = !signInBusy,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = theme.accent, contentColor = Color.Black),
                            ) {
                                if (signInBusy) {
                                    CircularProgressIndicator(Modifier.size(18.dp), color = Color.Black, strokeWidth = 2.dp)
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.party_sign_in_button), fontWeight = FontWeight.Bold)
                            }
                        } else {
                            Text(
                                stringResource(R.string.party_sign_in_unavailable),
                                style = MaterialTheme.typography.bodyMedium,
                                color = white70,
                            )
                        }
                    }
                } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = nameEdit,
                        onValueChange = { nameEdit = it.take(40) },
                        label = { Text(stringResource(R.string.party_your_name)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = darkFieldColors(theme.accent),
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { onSaveName(nameEdit) }) {
                        Text(stringResource(R.string.party_name_save), color = theme.accent, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(14.dp))
                GlassCard {
                    OutlinedTextField(
                        value = partyName,
                        onValueChange = { partyName = it.take(120) },
                        label = { Text(stringResource(R.string.party_name_label)) },
                        placeholder = { Text(stringResource(R.string.party_default_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = darkFieldColors(theme.accent),
                    )
                    Spacer(Modifier.height(14.dp))
                    VisibilityChoice(isPublic = isPublic, accent = theme.accent, onSelect = { isPublic = it })
                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = { onCreate(partyName, isPublic) },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = theme.accent, contentColor = Color.Black),
                    ) {
                        if (busy) {
                            CircularProgressIndicator(Modifier.size(18.dp), color = Color.Black, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.PlayArrow, null)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.party_start), fontWeight = FontWeight.Bold)
                    }
                }
                if (hosted != null) {
                    Spacer(Modifier.height(18.dp))
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.party_your_party),
                            style = MaterialTheme.typography.labelLarge,
                            color = theme.accent,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            hosted.name.ifBlank { stringResource(R.string.party_default_name) },
                            style = MaterialTheme.typography.titleMedium,
                            color = white,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = onRejoinHosted,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, theme.accent.copy(alpha = 0.7f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = theme.accent),
                        ) {
                            Text(stringResource(R.string.party_rejoin), fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (publicRooms != null) {
                    Spacer(Modifier.height(26.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.party_public_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = white,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onRefreshPublic) {
                            Text(stringResource(R.string.party_public_refresh), color = theme.accent)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (publicRooms.isEmpty()) {
                        EmptyPartyText(stringResource(R.string.party_public_empty))
                    } else {
                        publicRooms.forEach { room ->
                            PublicPartyCard(room = room, onClick = { onJoin(room.code) })
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                }
                Spacer(Modifier.height(22.dp))
                Text(stringResource(R.string.party_or_join), style = MaterialTheme.typography.labelLarge, color = white45)
                Spacer(Modifier.height(10.dp))
                GlassCard(Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { text ->
                            code = text.uppercase().filter { it.isLetterOrDigit() }.take(8)
                        },
                        label = { Text(stringResource(R.string.party_code_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { if (code.length >= 4) onJoin(code) }),
                        colors = darkFieldColors(theme.accent),
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { onJoin(code) },
                        enabled = code.length >= 4 && !busy,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, theme.accent.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = theme.accent),
                    ) {
                        Text(stringResource(R.string.party_join), fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    stringResource(R.string.party_setup_limit),
                    style = MaterialTheme.typography.bodySmall,
                    color = white45,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun VisibilityChoice(isPublic: Boolean, accent: Color, onSelect: (Boolean) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VisibilityOption(
            selected = !isPublic,
            title = stringResource(R.string.party_private),
            desc = stringResource(R.string.party_private_desc),
            accent = accent,
            modifier = Modifier.weight(1f),
            onClick = { onSelect(false) },
        )
        VisibilityOption(
            selected = isPublic,
            title = stringResource(R.string.party_public),
            desc = stringResource(R.string.party_public_desc),
            accent = accent,
            modifier = Modifier.weight(1f),
            onClick = { onSelect(true) },
        )
    }
}

@Composable
private fun VisibilityOption(
    selected: Boolean,
    title: String,
    desc: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) accent else white06)
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = if (selected) Color.Black else white,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            desc,
            style = MaterialTheme.typography.bodySmall,
            color = if (selected) Color.Black.copy(alpha = 0.75f) else white70,
        )
    }
}

@Composable
private fun PublicPartyCard(room: PartyPublicSeen, onClick: () -> Unit) {
    val roomTheme = themeFor(room.theme)
    GlassCard(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoverImage(room.current?.artworkUrl, null, Modifier.size(48.dp), shape = RoundedCornerShape(12.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    room.name.ifBlank { stringResource(R.string.party_default_name) },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = white,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    room.current?.title ?: stringResource(R.string.party_no_song),
                    style = MaterialTheme.typography.bodyMedium,
                    color = roomTheme.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    room.current?.artist.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = white70,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Groups, null, tint = white45, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    stringResource(R.string.party_member_count, room.memberCount),
                    color = white70,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// The live room
// ---------------------------------------------------------------------------------------------

private enum class PartyTab(@StringRes val label: Int) {
    Queue(R.string.party_tab_queue),
    Requests(R.string.party_tab_requests),
    Chat(R.string.party_tab_chat),
}

private sealed interface PartySheet {
    data object Members : PartySheet
    data object Settings : PartySheet
    data object AddSong : PartySheet
    data object Lyrics : PartySheet
    data object ThemeRequest : PartySheet
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PartyRoomScreen(live: PartySeen?, roomCode: String, viewModel: PartyViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    // Every way out of the party screen — back arrow, system Back — leaves the party first:
    // this phone drops out of the member list and the party keeps playing for everyone else.
    val leaveAndBack: () -> Unit = {
        viewModel.leave()
        Toast.makeText(context, R.string.party_left, Toast.LENGTH_SHORT).show()
        onBack()
    }
    val theme = themeFor(live?.theme ?: "disco")
    if (live == null) {
        PartyLoading(theme, roomCode, leaveAndBack, onLeave = leaveAndBack)
        return
    }
    val seen = live
    // The room's chosen Song/Video mode drives the video player on every phone while this
    // party screen is open; leaving it restores the phone's own Song/Video preference.
    val video = rememberPartyMusicVideo(seen.video)
    var tab by rememberSaveable { mutableStateOf(PartyTab.Queue) }
    var sheet by remember { mutableStateOf<PartySheet?>(null) }
    var confirmEnd by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showNameDialog by remember { mutableStateOf(false) }
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val lyricsUi by viewModel.lyricsUi.collectAsStateWithLifecycle()
    val now = rememberNow()
    LaunchedEffect(Unit) { viewModel.onPartyScreenVisible() }
    // Back leaves the party, unless a sheet or the end dialog is open: then Back closes
    // that first and the party is left untouched.
    BackHandler(enabled = sheet == null && !confirmEnd) { leaveAndBack() }
    Box(Modifier.fillMaxSize()) {
        PartyBackdrop(theme, playing = seen.isPlaying)
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding(),
        ) {
            PartyTopBar(
                live = seen,
                theme = theme,
                showMenu = showMenu,
                onShowMenu = { showMenu = it },
                onBack = leaveAndBack,
                onCopy = { viewModel.copyCode(seen.code) },
                onMembers = { sheet = PartySheet.Members },
                onSettings = { sheet = PartySheet.Settings },
                onYourName = { showNameDialog = true },
                onLeave = leaveAndBack,
                onEnd = { confirmEnd = true },
            )
            NowPlayingCard(
                live = seen,
                playback = playback,
                theme = theme,
                viewModel = viewModel,
                now = now,
                lyricsUi = lyricsUi,
                video = video,
                onLyricsClick = { sheet = PartySheet.Lyrics },
            )
            PartyTabs(
                selected = tab,
                onSelect = { tab = it },
                pending = seen.requests.count { it.status == "pending" && (seen.youAreHost || it.mine) },
                theme = theme,
            )
            when (tab) {
                PartyTab.Queue -> QueueTab(live = seen, theme = theme, viewModel = viewModel, onAdd = { sheet = PartySheet.AddSong })
                PartyTab.Requests -> RequestsTab(
                    live = seen,
                    theme = theme,
                    viewModel = viewModel,
                    onAskLook = { sheet = PartySheet.ThemeRequest },
                )
                PartyTab.Chat -> ChatTab(live = seen, theme = theme, viewModel = viewModel)
            }
        }
    }

    when (sheet) {
        PartySheet.Members -> MembersSheet(live = seen, theme = theme, onDismiss = { sheet = null })
        PartySheet.Settings -> SettingsSheet(live = seen, theme = theme, viewModel = viewModel, onDismiss = { sheet = null })
        PartySheet.ThemeRequest -> ThemeRequestSheet(live = seen, theme = theme, viewModel = viewModel, onDismiss = { sheet = null })
        PartySheet.AddSong -> AddSongSheet(
            isHost = seen.youAreHost,
            canControl = seen.canControl,
            theme = theme,
            viewModel = viewModel,
            onDismiss = { sheet = null },
        )
        PartySheet.Lyrics -> PartyLyricsScreen(
            live = seen,
            playback = playback,
            theme = theme,
            viewModel = viewModel,
            lyricsUi = lyricsUi,
            onClose = { sheet = null },
        )
        null -> Unit
    }

    if (confirmEnd) {
        AlertDialog(
            containerColor = com.spotineil.core.designsystem.theme.dialogContainer(),
            onDismissRequest = { confirmEnd = false },
            title = { Text(stringResource(R.string.party_end_for_all)) },
            text = { Text(stringResource(R.string.party_end_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmEnd = false
                    viewModel.end()
                }) {
                    Text(stringResource(R.string.party_end_for_all), color = Color(0xFFFF5252))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmEnd = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    if (showNameDialog) {
        val currentName by viewModel.displayName.collectAsStateWithLifecycle()
        var nameText by remember(currentName) { mutableStateOf(currentName) }
        AlertDialog(
            containerColor = com.spotineil.core.designsystem.theme.dialogContainer(),
            onDismissRequest = { showNameDialog = false },
            title = { Text(stringResource(R.string.party_your_name)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = nameText,
                        onValueChange = { nameText = it.take(40) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.party_your_name_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showNameDialog = false
                    viewModel.saveDisplayName(nameText)
                }) {
                    Text(stringResource(R.string.party_name_save))
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        showNameDialog = false
                        viewModel.saveDisplayName("")
                    }) {
                        Text(stringResource(R.string.party_name_clear))
                    }
                    TextButton(onClick = { showNameDialog = false }) {
                        Text(stringResource(android.R.string.cancel))
                    }
                }
            },
        )
    }
}

@Composable
private fun PartyTopBar(
    live: PartySeen,
    theme: PartyTheme,
    showMenu: Boolean,
    onShowMenu: (Boolean) -> Unit,
    onBack: () -> Unit,
    onCopy: () -> Unit,
    onMembers: () -> Unit,
    onSettings: () -> Unit,
    onYourName: () -> Unit,
    onLeave: () -> Unit,
    onEnd: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = white)
        }
        Column(Modifier.weight(1f)) {
            Text(
                live.name.ifBlank { stringResource(R.string.party_default_name) },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = white,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                CodeChip(code = live.code, accent = theme.accent, onClick = onCopy)
                Spacer(Modifier.width(8.dp))
                MembersChip(count = live.memberCount.coerceAtLeast(live.members.size), onClick = onMembers)
            }
        }
        if (live.youAreHost) {
            IconButton(onClick = onSettings) {
                Icon(
                    Icons.Rounded.Settings,
                    stringResource(R.string.party_settings),
                    tint = theme.accent,
                )
            }
        }
        Box {
            IconButton(onClick = { onShowMenu(true) }) {
                Icon(Icons.Rounded.MoreVert, null, tint = white)
            }
            DropdownMenu(expanded = showMenu, onDismissRequest = { onShowMenu(false) }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.party_your_name)) },
                    onClick = { onShowMenu(false); onYourName() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.party_leave)) },
                    onClick = { onShowMenu(false); onLeave() },
                )
                if (live.youAreHost) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.party_end_for_all), color = Color(0xFFFF5252)) },
                        onClick = { onShowMenu(false); onEnd() },
                    )
                }
            }
        }
    }
}

@Composable
private fun CodeChip(code: String, accent: Color, onClick: () -> Unit) {
    Row(
        Modifier
            .padding(top = 3.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            code,
            color = accent,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp,
            style = MaterialTheme.typography.labelMedium,
        )
        Spacer(Modifier.width(5.dp))
        Icon(Icons.Rounded.ContentCopy, null, tint = white45, modifier = Modifier.size(12.dp))
    }
}

@Composable
private fun MembersChip(count: Int, onClick: () -> Unit) {
    Row(
        Modifier
            .padding(top = 3.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Groups, null, tint = white45, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            stringResource(R.string.party_member_count, count),
            color = white70,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun NowPlayingCard(
    live: PartySeen,
    playback: com.spotineil.core.model.PlaybackState,
    theme: PartyTheme,
    viewModel: PartyViewModel,
    now: Long,
    lyricsUi: PartyLyricsUi,
    video: PartyMusicVideo?,
    onLyricsClick: () -> Unit,
) {
    val isHost = live.youAreHost
    val projection = remember(live, now) { live.projection(now) }
    val localTrack = playback.track?.media
    // This phone's player only counts as the party's while it is actually playing a room
    // song, and only the host (or a guest with open control) drives the room from here.
    // Otherwise — personal playback included — the card follows the room's own timeline.
    val localOnParty = localTrack != null && live.tracks.any { it.mediaId == localTrack.mediaId }
    val showControls = localOnParty && live.controlsRoom
    val track: PlayableMedia? = if (showControls) {
        localTrack
    } else {
        live.tracks.getOrNull(projection.index)
    }
    val position = if (showControls) playback.estimatedPosition(now) else projection.positionMs
    val playing = if (showControls) playback.isPlaying else live.isPlaying
    // The bar must match the length the player seeks within: the catalog's duration can be
    // a little longer than the real stream, and dragging to the end of that longer bar would
    // land in the stream's last moment and move on to the next song.
    val duration = (if (showControls) {
        (playback.track?.durationMs ?: 0L).takeIf { it > 0L } ?: (track?.durationMs ?: 0L)
    } else {
        track?.durationMs ?: 0L
    }).coerceAtLeast(0L)
    val fraction = if (duration > 0L) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    var drag by remember(track?.mediaId) { mutableStateOf<Float?>(null) }
    // The room's chosen Song/Video mode decides what every phone shows here; the host can
    // switch it for the whole room (PartyVideoSwitch below). The picture is composed as soon
    // as the video is ready: the player only reports it showing once a view draws it.
    val videoReady = live.video && video?.ready != null
    var fullScreen by remember { mutableStateOf(false) }
    LaunchedEffect(live.video) { if (!live.video) fullScreen = false }
    LaunchedEffect(track?.mediaId) {
        track?.let { viewModel.loadLyrics(it) }
    }
    val loadedLyrics = (lyricsUi as? PartyLyricsUi.Loaded)?.takeIf { it.mediaId == track?.mediaId }
    val lyricIndex = loadedLyrics?.lyrics?.indexAt(position) ?: -1
    val lyricLine = loadedLyrics?.lyrics?.lines?.getOrNull(lyricIndex)?.text?.takeIf { it.isNotBlank() }

    GlassCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        if (videoReady && video != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black)
                    .clickable { fullScreen = true }
                    .testTag("party_video"),
            ) {
                PartyVideoPicture(video, Modifier.matchParentSize())
                if (!video.showing) {
                    CircularProgressIndicator(
                        color = theme.accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.align(Alignment.Center).size(34.dp).testTag("party_video_loading"),
                    )
                }
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f))
                        .clickable { fullScreen = true }
                        .testTag("party_video_full_screen"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Fullscreen,
                        stringResource(com.spotineil.core.ui.R.string.ui_video_full_screen),
                        tint = white,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!videoReady) {
                Box {
                    CoverImage(
                        url = track?.artworkUrl,
                        contentDescription = null,
                        modifier = Modifier.size(82.dp),
                        shape = RoundedCornerShape(18.dp),
                    )
                    if (live.video && video?.loading == true) {
                        CircularProgressIndicator(
                            color = theme.accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.align(Alignment.Center).size(26.dp).testTag("party_video_loading"),
                        )
                    }
                    Box(
                        Modifier
                            .size(82.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .border(1.dp, theme.accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
                    )
                }
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    track?.title ?: stringResource(R.string.party_no_song),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = white,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    track?.artist.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = white70,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (lyricLine != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        lyricLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable(onClick = onLyricsClick),
                    )
                }
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (live.hostPresent || isHost) Icons.Rounded.Groups else Icons.Rounded.Star,
                        null,
                        tint = theme.accent.copy(alpha = 0.8f),
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        stringResource(
                            when {
                                isHost -> R.string.party_you_host
                                live.canControl -> R.string.party_control_you
                                live.hostPresent -> R.string.party_following_host
                                else -> R.string.party_host_away
                            },
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = white45,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onLyricsClick, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Rounded.MusicNote,
                    stringResource(R.string.party_lyrics_title),
                    tint = theme.accent,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (showControls) {
                IconButton(onClick = viewModel::previous, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, null, tint = white, modifier = Modifier.size(20.dp))
                }
                FilledIconButton(
                    onClick = viewModel::togglePlay,
                    modifier = Modifier.size(40.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = theme.accent,
                        contentColor = Color.Black,
                    ),
                ) {
                    Icon(
                        if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        null,
                        modifier = Modifier.size(22.dp),
                    )
                }
                IconButton(onClick = viewModel::next, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.SkipNext, null, tint = white, modifier = Modifier.size(20.dp))
                }
            }
        }
        // Video is on but there is no video to show (or it failed): say so instead of
        // spinning forever, and let anyone in the room try again.
        if (live.video && video != null && video.wanted && !video.loading && video.ready == null) {
            val message = when (video.state) {
                MusicVideoState.NotFound -> com.spotineil.core.ui.R.string.ui_video_none
                MusicVideoState.OutOfStep -> com.spotineil.core.ui.R.string.ui_video_out_of_step
                MusicVideoState.Failed -> com.spotineil.core.ui.R.string.ui_video_failed
                else -> null
            }
            if (message != null) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp).testTag("party_video_message"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(message),
                        style = MaterialTheme.typography.bodySmall,
                        color = white70,
                        modifier = Modifier.weight(1f),
                    )
                    if (video.state == MusicVideoState.Failed) {
                        TextButton(
                            onClick = video.retry,
                            modifier = Modifier.testTag("party_video_retry"),
                        ) {
                            Text(stringResource(R.string.party_video_retry), color = theme.accent)
                        }
                    }
                }
            }
        }
        if (isHost && video != null) {
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.party_video_mode),
                    style = MaterialTheme.typography.labelMedium,
                    color = white70,
                )
                PartyVideoSwitch(
                    video = live.video,
                    loading = live.video && video.loading,
                    accent = theme.accent,
                    onChoose = viewModel::setVideo,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        if (track != null && duration > 0L) {
            if (showControls) {
                Slider(
                    value = drag ?: fraction,
                    onValueChange = { drag = it },
                    onValueChangeFinished = {
                        drag?.let { viewModel.seek((it * duration).toLong()) }
                        drag = null
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = theme.accent,
                        activeTrackColor = theme.accent,
                        inactiveTrackColor = white12,
                    ),
                )
            } else {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)),
                    color = theme.accent,
                    trackColor = white12,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(timeText(position), style = MaterialTheme.typography.labelSmall, color = white45)
                Text(timeText(duration), style = MaterialTheme.typography.labelSmall, color = white45)
            }
        }
    }

    if (fullScreen && video != null && video.ready != null) {
        PartyFullScreenVideo(
            video = video,
            imageUrl = track?.artworkUrl,
            playback = playback,
            canControl = live.controlsRoom,
            onPlayPause = viewModel::togglePlay,
            onNext = viewModel::next,
            onPrevious = viewModel::previous,
            onSeek = viewModel::seek,
            onClose = { fullScreen = false },
        )
    }
}

/** Host-only: the room's Song/Video choice, which every phone in the party follows. */
@Composable
private fun PartyVideoSwitch(video: Boolean, loading: Boolean, accent: Color, onChoose: (Boolean) -> Unit) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(white12)
            .padding(3.dp)
            .selectableGroup()
            .testTag("party_video_switch"),
    ) {
        PartyVideoPart(
            label = stringResource(com.spotineil.core.ui.R.string.ui_video_song),
            on = !video,
            loading = false,
            accent = accent,
            onClick = { onChoose(false) },
        )
        PartyVideoPart(
            label = stringResource(com.spotineil.core.ui.R.string.ui_video_video),
            on = video,
            loading = loading,
            accent = accent,
            onClick = { onChoose(true) },
        )
    }
}

@Composable
private fun PartyVideoPart(label: String, on: Boolean, loading: Boolean, accent: Color, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (on) accent else Color.Transparent)
            .selectable(selected = on, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(
                color = Color.Black,
                strokeWidth = 2.dp,
                modifier = Modifier.padding(end = 6.dp).size(14.dp).testTag("party_video_loading"),
            )
        }
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = if (on) Color.Black else white,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun PartyTabs(selected: PartyTab, onSelect: (PartyTab) -> Unit, pending: Int, theme: PartyTheme) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PartyTab.entries.forEach { tab ->
            val isSelected = tab == selected
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(if (isSelected) theme.accent else white06)
                    .clickable { onSelect(tab) }
                    .padding(vertical = 9.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    when (tab) {
                        PartyTab.Queue -> Icons.AutoMirrored.Rounded.QueueMusic
                        PartyTab.Requests -> Icons.Rounded.Star
                        PartyTab.Chat -> Icons.Rounded.ChatBubble
                    },
                    null,
                    tint = if (isSelected) Color.Black else white70,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    stringResource(tab.label),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = if (isSelected) Color.Black else white70,
                )
                if (tab == PartyTab.Requests && pending > 0) {
                    Spacer(Modifier.width(4.dp))
                    Box(
                        Modifier.size(17.dp).clip(CircleShape).background(if (isSelected) Color.Black else theme.accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            pending.coerceAtMost(99).toString(),
                            color = if (isSelected) theme.accent else Color.Black,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Queue
// ---------------------------------------------------------------------------------------------

@Composable
private fun QueueTab(live: PartySeen, theme: PartyTheme, viewModel: PartyViewModel, onAdd: () -> Unit) {
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val now = rememberNow()
    val projection = remember(live, now) { live.projection(now) }
    val currentIndex = if (live.youAreHost) {
        val playingId = playback.track?.media?.mediaId
        live.tracks.indexOfFirst { it.mediaId == playingId }.takeIf { it >= 0 } ?: live.currentIndex
    } else {
        projection.index
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Button(
                onClick = onAdd,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = theme.accent.copy(alpha = 0.20f),
                    contentColor = theme.accent,
                ),
                shape = RoundedCornerShape(16.dp),
            ) {
                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
                Text(
                    stringResource(if (live.controlsRoom) R.string.party_add_song else R.string.party_request_song),
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        if (live.tracks.isEmpty()) {
            item { EmptyPartyText(stringResource(R.string.party_queue_empty)) }
        }
        itemsIndexed(live.tracks, key = { index, media -> "${media.mediaId}#$index" }) { index, media ->
            QueueRow(
                index = index,
                media = media,
                isCurrent = index == currentIndex,
                canPlay = live.controlsRoom,
                theme = theme,
                onClick = { viewModel.playNow(index) },
                vote = live.votes[media.mediaId],
                canVote = live.hasVotes && index > currentIndex,
                isHost = live.youAreHost,
                onToggleVote = { viewModel.toggleVote(media.mediaId) },
            )
        }
    }
}

@Composable
private fun QueueRow(
    index: Int,
    media: PlayableMedia,
    isCurrent: Boolean,
    canPlay: Boolean,
    theme: PartyTheme,
    onClick: () -> Unit,
    vote: PartyVote? = null,
    canVote: Boolean = false,
    isHost: Boolean = false,
    onToggleVote: () -> Unit = {},
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isCurrent) theme.accent.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (canPlay) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) {
                if (isCurrent) {
                    Icon(Icons.Rounded.MusicNote, null, tint = theme.accent, modifier = Modifier.size(18.dp))
                } else {
                    Text((index + 1).toString(), style = MaterialTheme.typography.labelMedium, color = white45)
                }
            }
            CoverImage(media.artworkUrl, null, Modifier.size(42.dp), shape = RoundedCornerShape(10.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    media.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                    color = if (isCurrent) theme.accent else white,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    media.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = white70,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (canVote) {
                VotePill(count = vote?.count ?: 0, mine = vote?.mine == true, theme = theme, onClick = onToggleVote)
                Spacer(Modifier.width(6.dp))
            }
            Text(timeText(media.durationMs), style = MaterialTheme.typography.labelSmall, color = white45)
        }
        val votes = vote?.count ?: 0
        if (isHost && canVote && votes > 0) {
            // The host sees who wants this song next; the order never changes on its own.
            val names = vote?.voters.orEmpty()
            val extra = names.size - 3
            val who = names.take(3).joinToString(", ") + if (extra > 0) " +$extra" else ""
            Text(
                stringResource(R.string.party_want_next_voters, who),
                style = MaterialTheme.typography.labelSmall,
                color = white70,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
            )
        }
    }
}

/** "Want this next" pill on an upcoming queue row: filled when this phone voted. */
@Composable
private fun VotePill(count: Int, mine: Boolean, theme: PartyTheme, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (mine) theme.accent else Color.Transparent)
            .border(1.dp, if (mine) theme.accent else white45, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.ThumbUp,
            stringResource(R.string.party_want_next_desc),
            tint = if (mine) Color.Black else white70,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            if (count > 0) count.toString() else stringResource(R.string.party_want_next),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (mine) Color.Black else white,
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Requests
// ---------------------------------------------------------------------------------------------

@Composable
private fun RequestsTab(
    live: PartySeen,
    theme: PartyTheme,
    viewModel: PartyViewModel,
    onAskLook: () -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(
                stringResource(if (live.requireApproval) R.string.party_approval_on else R.string.party_approval_off),
                style = MaterialTheme.typography.bodySmall,
                color = white45,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
        if (!live.youAreHost) {
            item {
                OutlinedButton(
                    onClick = onAskLook,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, theme.accent.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = theme.accent),
                ) {
                    Icon(Icons.Rounded.Star, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(stringResource(R.string.party_theme_request_button), fontWeight = FontWeight.Bold)
                }
            }
        }
        if (live.requests.isEmpty()) {
            item {
                EmptyPartyText(
                    stringResource(
                        if (live.youAreHost) R.string.party_requests_empty_host else R.string.party_requests_empty_guest,
                    ),
                )
            }
        }
        items(live.requests, key = { it.id }) { request ->
            RequestRow(request = request, isHost = live.youAreHost, theme = theme, viewModel = viewModel)
        }
    }
}

@Composable
private fun RequestRow(request: PartyRequestSeen, isHost: Boolean, theme: PartyTheme, viewModel: PartyViewModel) {
    val statusColor = when (request.status) {
        "approved" -> Color(0xFF69F0AE)
        "declined" -> Color(0xFFFF5252)
        else -> theme.accent
    }
    // A look request carries a theme key instead of a song: its swatch stands in for the cover.
    val isTheme = request.kind == "theme"
    val askedTheme = request.theme?.let { themeFor(it) }
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isTheme && askedTheme != null) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brush.linearGradient(askedTheme.background))
                        .border(1.dp, askedTheme.accent.copy(alpha = 0.6f), RoundedCornerShape(12.dp)),
                )
            } else {
                CoverImage(
                    request.media?.artworkUrl,
                    null,
                    Modifier.size(48.dp),
                    shape = RoundedCornerShape(12.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (isTheme && askedTheme != null) {
                        stringResource(
                            R.string.party_theme_request_wants,
                            request.name.ifBlank { stringResource(R.string.party_guest_name) },
                            stringResource(askedTheme.label),
                        )
                    } else {
                        request.media?.title ?: stringResource(R.string.party_no_song)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = white,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!isTheme) {
                    Text(
                        request.media?.artist.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = white70,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    request.name.ifBlank { stringResource(R.string.party_guest_name) },
                    style = MaterialTheme.typography.labelSmall,
                    color = white45,
                )
            }
            if (isHost && request.status == "pending") {
                IconButton(onClick = { viewModel.decide(request.id, approve = false) }) {
                    Icon(Icons.Rounded.Close, null, tint = Color(0xFFFF5252))
                }
                IconButton(onClick = { viewModel.decide(request.id, approve = true) }) {
                    Icon(Icons.Rounded.Check, null, tint = Color(0xFF69F0AE))
                }
            } else {
                Text(
                    stringResource(
                        when (request.status) {
                            "approved" -> R.string.party_request_approved
                            "declined" -> R.string.party_request_declined
                            else -> R.string.party_request_pending
                        },
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Chat
// ---------------------------------------------------------------------------------------------

private val partyEmoji = listOf("❤️", "🔥", "😂", "👏", "🎉", "🕺", "💃", "🎵", "😍", "🙌", "😮", "💯")

@Composable
private fun ChatTab(live: PartySeen, theme: PartyTheme, viewModel: PartyViewModel) {
    var input by rememberSaveable { mutableStateOf("") }
    val replyTo by viewModel.replyTo.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    LaunchedEffect(live.messages.size) {
        if (live.messages.isNotEmpty()) listState.animateScrollToItem(live.messages.lastIndex)
    }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (live.messages.isEmpty()) {
                item { EmptyPartyText(stringResource(R.string.party_chat_empty)) }
            }
            items(live.messages, key = { it.id }) { message ->
                if (message.kind == "system") {
                    SystemNotice(message.text)
                } else {
                    MessageBubble(message = message, theme = theme, onReply = { viewModel.setReply(message) })
                }
            }
        }
        replyTo?.let { target ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(top = 4.dp)
                    .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                    .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(
                            R.string.party_chat_replying_to,
                            target.name.ifBlank {
                                stringResource(if (target.mine) R.string.party_you else R.string.party_guest_name)
                            },
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = theme.accent,
                    )
                    Text(
                        target.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = white70,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { viewModel.setReply(null) }) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.party_chat_cancel_reply), tint = white70)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            partyEmoji.forEach { emoji ->
                Box(
                    // An emoji goes into the message box, never straight to the room:
                    // the person sends it (or deletes it) themselves.
                    Modifier
                        .clip(CircleShape)
                        .clickable { input = (input + emoji).take(MESSAGE_LIMIT) }
                        .padding(7.dp),
                ) {
                    Text(emoji, fontSize = scaledSp(21.sp))
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { if (it.length <= MESSAGE_LIMIT) input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.party_chat_hint)) },
                maxLines = 4,
                shape = RoundedCornerShape(22.dp),
                colors = darkFieldColors(theme.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (input.isNotBlank()) viewModel.send(input)
                        input = ""
                    },
                ),
            )
            IconButton(
                onClick = {
                    if (input.isNotBlank()) viewModel.send(input)
                    input = ""
                },
                enabled = input.isNotBlank(),
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.Send,
                    stringResource(R.string.party_send),
                    tint = if (input.isNotBlank()) theme.accent else white45,
                )
            }
        }
    }
}

/** A join/leave notice: centered, small and dim, with no bubble and no actions. */
@Composable
private fun SystemNotice(text: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = white45,
            textAlign = TextAlign.Center,
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(message: PartyMessage, theme: PartyTheme, onReply: () -> Unit = {}) {
    val mine = message.mine
    val emojiOnly = message.text.length <= 8 && message.text.none { it.isLetterOrDigit() }
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            // Every bubble carries its sender's name, including this phone's own.
            Text(
                message.name.ifBlank {
                    stringResource(if (mine) R.string.party_you else R.string.party_guest_name)
                },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = theme.accent,
            )
            Spacer(Modifier.height(2.dp))
            Box {
                Box(
                    Modifier
                        .clip(
                            RoundedCornerShape(
                                topStart = 16.dp,
                                topEnd = 16.dp,
                                bottomStart = if (mine) 16.dp else 4.dp,
                                bottomEnd = if (mine) 4.dp else 16.dp,
                            ),
                        )
                        .background(if (mine) theme.accent.copy(alpha = 0.88f) else Color.White.copy(alpha = 0.10f))
                        .combinedClickable(onClick = {}, onLongClick = { menuOpen = true })
                        .padding(horizontal = 13.dp, vertical = 8.dp),
                ) {
                    Column {
                        val replyText = message.replyText
                        if (replyText != null) {
                            Column(
                                Modifier
                                    .padding(bottom = 6.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (mine) Color.Black.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f),
                                    )
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                            ) {
                                Text(
                                    message.replyName?.takeIf { it.isNotBlank() }
                                        ?: stringResource(R.string.party_guest_name),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (mine) Color.Black.copy(alpha = 0.75f) else theme.accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    replyText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (mine) Color.Black.copy(alpha = 0.75f) else white70,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Text(
                            message.text,
                            color = if (mine) Color.Black else white,
                            fontSize = if (emojiOnly) scaledSp(26.sp) else scaledSp(15.sp),
                        )
                    }
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.party_chat_reply)) },
                        onClick = {
                            menuOpen = false
                            onReply()
                        },
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Sheets
// ---------------------------------------------------------------------------------------------

/**
 * Full-screen party lyrics in the karaoke presentation: the cover's colours behind, the
 * previous line above, the current line large in the middle (sliding in as it changes) and
 * the next line below. Synced lines only get the stack; plain lyrics show as a quiet list.
 * The host taps a line to move the party there; guests read along. Position follows the
 * room (the host's player when it is playing the party song, otherwise the projection),
 * ticking four times a second so lines change on time between polls.
 */
@Composable
private fun PartyLyricsScreen(
    live: PartySeen,
    playback: com.spotineil.core.model.PlaybackState,
    theme: PartyTheme,
    viewModel: PartyViewModel,
    lyricsUi: PartyLyricsUi,
    onClose: () -> Unit,
) {
    BackHandler { onClose() }
    val now = rememberNow(250)
    val projection = remember(live, now) { live.projection(now) }
    val playerMedia = playback.track?.media
    val onPartyPlayer = live.controlsRoom && playerMedia != null &&
        live.tracks.any { it.mediaId == playerMedia.mediaId }
    val track = if (onPartyPlayer) playerMedia else live.tracks.getOrNull(projection.index)
    val position = if (onPartyPlayer) playback.estimatedPosition(now) else projection.positionMs
    val duration = track?.durationMs ?: 0L
    val playing = if (onPartyPlayer) playback.isPlaying else live.isPlaying
    val canControl = live.controlsRoom
    val loaded = (lyricsUi as? PartyLyricsUi.Loaded)?.takeIf { it.mediaId == track?.mediaId }
    val lyrics = loaded?.lyrics
    val synced = lyrics?.isSynced == true
    val lines = lyrics?.lines.orEmpty().filter { it.text.isNotBlank() }
    val current = if (synced && lines.isNotEmpty()) {
        lines.indexOfLast { it.timeMs <= position }.coerceAtLeast(0)
    } else {
        0
    }
    val dominant by rememberDominantColor(track?.artworkUrl, theme.background.first())
    val top = lerp(dominant.copy(alpha = 1f), Color.Black, 0.25f)
    val bottom = lerp(dominant.copy(alpha = 1f), Color.Black, 0.8f)

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(top, bottom)))
            .clickable {},
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        track?.title ?: stringResource(R.string.party_no_song),
                        color = white,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        track?.artist.orEmpty(),
                        color = white70,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.free_back), tint = white)
                }
            }
            when {
                lyricsUi is PartyLyricsUi.NotAvailable -> {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            stringResource(R.string.party_lyrics_not_available),
                            color = white.copy(alpha = 0.6f),
                            fontSize = scaledSp(22.sp),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                loaded == null -> {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = white.copy(alpha = 0.6f), strokeWidth = 2.dp)
                            Spacer(Modifier.height(16.dp))
                            Text(
                                stringResource(R.string.party_lyrics_loading),
                                color = white.copy(alpha = 0.6f),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                !synced -> {
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        itemsIndexed(lines, key = { index, line -> "$index" }) { _, line ->
                            Text(
                                line.text,
                                color = white.copy(alpha = 0.8f),
                                fontSize = scaledSp(17.sp),
                                lineHeight = scaledSp(24.sp),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            )
                        }
                    }
                }
                else -> {
                    Column(
                        Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        lines.getOrNull(current - 1)?.let { previous ->
                            Text(
                                previous.text,
                                color = white.copy(alpha = 0.35f),
                                fontSize = scaledSp(22.sp),
                                textAlign = TextAlign.Center,
                                lineHeight = scaledSp(28.sp),
                                modifier = Modifier.then(
                                    if (canControl) Modifier.clickable { viewModel.seek(previous.timeMs) } else Modifier,
                                ),
                            )
                            Spacer(Modifier.height(24.dp))
                        }
                        AnimatedContent(
                            targetState = lines.getOrNull(current)?.text.orEmpty(),
                            transitionSpec = {
                                (slideInVertically { it / 2 } + fadeIn()) togetherWith
                                    (slideOutVertically { -it / 2 } + fadeOut())
                            },
                            label = "partyLyric",
                        ) { text ->
                            Text(
                                text,
                                color = white,
                                fontSize = scaledSp(36.sp),
                                fontWeight = FontWeight.ExtraBold,
                                textAlign = TextAlign.Center,
                                lineHeight = scaledSp(44.sp),
                            )
                        }
                        lines.getOrNull(current + 1)?.let { next ->
                            Spacer(Modifier.height(24.dp))
                            Text(
                                next.text,
                                color = white.copy(alpha = 0.55f),
                                fontSize = scaledSp(24.sp),
                                textAlign = TextAlign.Center,
                                lineHeight = scaledSp(30.sp),
                                modifier = Modifier.then(
                                    if (canControl) Modifier.clickable { viewModel.seek(next.timeMs) } else Modifier,
                                ),
                            )
                        }
                    }
                }
            }
            if (duration > 0) {
                LinearProgressIndicator(
                    progress = { (position.toFloat() / duration).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = white,
                    trackColor = white.copy(alpha = 0.25f),
                    drawStopIndicator = {},
                    gapSize = 0.dp,
                )
            }
            if (canControl) {
                Box(
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    IconButton(onClick = viewModel::togglePlay) {
                        Icon(
                            if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            stringResource(if (playing) R.string.yt_pause else R.string.free_play),
                            tint = white,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MembersSheet(live: PartySeen, theme: PartyTheme, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF130E1C),
        contentColor = white,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.party_members_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    stringResource(R.string.party_member_count, live.memberCount.coerceAtLeast(live.members.size)),
                    style = MaterialTheme.typography.labelLarge,
                    color = theme.accent,
                )
            }
            Spacer(Modifier.height(10.dp))
            LazyColumn(Modifier.heightIn(max = 430.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (live.members.isEmpty()) {
                    item { Text(stringResource(R.string.party_members_empty), color = white45) }
                }
                items(live.members) { member ->
                    MemberRow(member, theme)
                }
            }
        }
    }
}

@Composable
private fun MemberRow(member: PartyMember, theme: PartyTheme) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).padding(horizontal = 6.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(32.dp).clip(CircleShape).background(theme.accent.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Person, null, tint = theme.accent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(
            member.name.ifBlank { stringResource(R.string.party_guest_name) },
            style = MaterialTheme.typography.bodyLarge,
            color = white,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (member.isHost) {
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(theme.accent.copy(alpha = 0.18f)).padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(stringResource(R.string.party_host_badge), style = MaterialTheme.typography.labelSmall, color = theme.accent)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeRequestSheet(live: PartySeen, theme: PartyTheme, viewModel: PartyViewModel, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF130E1C),
        contentColor = white,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(
                stringResource(R.string.party_theme_request_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.party_theme_only_host),
                style = MaterialTheme.typography.bodySmall,
                color = white45,
            )
            Spacer(Modifier.height(14.dp))
            partyThemes.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { option ->
                        ThemeOption(
                            theme = option,
                            selected = option.key == live.theme,
                            onClick = {
                                viewModel.requestTheme(option.key)
                                onDismiss()
                            },
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSheet(live: PartySeen, theme: PartyTheme, viewModel: PartyViewModel, onDismiss: () -> Unit) {
    var nameText by remember(live.code, live.name) { mutableStateOf(live.name) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF130E1C),
        contentColor = white,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(
                stringResource(R.string.party_settings),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.party_name_label), style = MaterialTheme.typography.labelLarge, color = white70)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it.take(120) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = darkFieldColors(theme.accent),
                )
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = { viewModel.setName(nameText) }) {
                    Text(stringResource(R.string.party_save_name), color = theme.accent)
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.party_visibility), style = MaterialTheme.typography.labelLarge, color = white70)
            Spacer(Modifier.height(8.dp))
            VisibilityChoice(isPublic = live.isPublic, accent = theme.accent, onSelect = viewModel::setVisibility)
            Spacer(Modifier.height(18.dp))
            HorizontalDivider(color = white12)
            Spacer(Modifier.height(14.dp))
            Text(stringResource(R.string.party_theme), style = MaterialTheme.typography.labelLarge, color = white70)
            Spacer(Modifier.height(8.dp))
            partyThemes.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { option ->
                        ThemeOption(
                            theme = option,
                            selected = option.key == live.theme,
                            onClick = { viewModel.setTheme(option.key) },
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
            }
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = white12)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.party_require_approval),
                        style = MaterialTheme.typography.bodyLarge,
                        color = white,
                    )
                    Text(
                        stringResource(R.string.party_require_approval_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = white45,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = live.requireApproval,
                    onCheckedChange = viewModel::setApproval,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = theme.accent,
                        uncheckedThumbColor = white70,
                        uncheckedTrackColor = white12,
                    ),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.party_theme_only_host),
                style = MaterialTheme.typography.labelSmall,
                color = white45,
            )
        }
    }
}

@Composable
private fun RowScope.ThemeOption(theme: PartyTheme, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(theme.background))
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) theme.accent else Color.White.copy(alpha = 0.12f),
                RoundedCornerShape(16.dp),
            )
            .clickable(onClick = onClick)
            .padding(11.dp),
    ) {
        Text(
            stringResource(theme.label),
            style = MaterialTheme.typography.labelLarge,
            color = white,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(theme.accent, theme.beam, theme.sparkle).forEach { dot ->
                Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddSongSheet(
    isHost: Boolean,
    canControl: Boolean,
    theme: PartyTheme,
    viewModel: PartyViewModel,
    onDismiss: () -> Unit,
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val searching by viewModel.searching.collectAsStateWithLifecycle()
    var picked by remember { mutableStateOf<YouTubeVideo?>(null) }
    ModalBottomSheet(
        onDismissRequest = {
            viewModel.clearSearch()
            onDismiss()
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF130E1C),
        contentColor = white,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(
                stringResource(if (isHost || canControl) R.string.party_add_song else R.string.party_request_song),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = viewModel::onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.party_search_songs)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = darkFieldColors(theme.accent),
            )
            if (searching) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = theme.accent,
                    trackColor = white12,
                )
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (query.trim().length >= 2 && results.isEmpty() && !searching) {
                    item { Text(stringResource(R.string.party_search_empty), color = white45, modifier = Modifier.padding(8.dp)) }
                }
                items(results, key = { it.id }) { video ->
                    SearchResultRow(
                        video = video,
                        selected = picked?.id == video.id,
                        theme = theme,
                        onClick = { picked = video },
                    )
                }
            }
            picked?.let { video ->
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = white12)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CoverImage(video.thumbnailUrl, null, Modifier.size(44.dp), shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(video.songTitle, color = white, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                        Text(video.artist, color = white70, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (isHost) {
                        TextButton(onClick = { viewModel.playNext(video); onDismiss() }) {
                            Text(stringResource(R.string.party_play_next), color = theme.accent)
                        }
                        Button(
                            onClick = { viewModel.addToEnd(video); onDismiss() },
                            colors = ButtonDefaults.buttonColors(containerColor = theme.accent, contentColor = Color.Black),
                        ) {
                            Text(stringResource(R.string.party_add_to_end))
                        }
                    } else if (canControl) {
                        // Open control: a guest adds at the end of the room list. No Play next —
                        // that would rewrite the host's queue under everyone.
                        Button(
                            onClick = { viewModel.addToEnd(video); onDismiss() },
                            colors = ButtonDefaults.buttonColors(containerColor = theme.accent, contentColor = Color.Black),
                        ) {
                            Text(stringResource(R.string.party_add_to_end))
                        }
                    } else {
                        Button(
                            onClick = { viewModel.request(video); onDismiss() },
                            colors = ButtonDefaults.buttonColors(containerColor = theme.accent, contentColor = Color.Black),
                        ) {
                            Text(stringResource(R.string.party_request))
                        }
                    }
                }
            }
            if (isHost) {
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.party_host_add_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = white45,
                )
            } else if (canControl) {
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.party_control_add_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = white45,
                )
            } else {
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.party_guest_add_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = white45,
                )
            }
        }
    }
}

@Composable
private fun SearchResultRow(video: YouTubeVideo, selected: Boolean, theme: PartyTheme, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) theme.accent.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(video.thumbnailUrl, null, Modifier.size(42.dp), shape = RoundedCornerShape(9.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                video.songTitle,
                color = if (selected) theme.accent else white,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            )
            Text(
                video.artist,
                color = white70,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Text(timeText(video.durationMs), style = MaterialTheme.typography.labelSmall, color = white45)
    }
}

// ---------------------------------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------------------------------

@Composable
private fun PartyLoading(theme: PartyTheme, roomCode: String, onBack: () -> Unit, onLeave: () -> Unit) {
    BackHandler { onBack() }
    Box(Modifier.fillMaxSize()) {
        PartyBackdrop(theme, playing = true)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            SimpleTopBar(onBack)
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = theme.accent)
                    Spacer(Modifier.height(16.dp))
                    Text(
                        stringResource(R.string.party_connecting, roomCode),
                        style = MaterialTheme.typography.bodyMedium,
                        color = white70,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(10.dp))
                    TextButton(onClick = onLeave) {
                        Text(stringResource(R.string.party_leave), color = theme.accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun SimpleTopBar(onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = white)
        }
    }
}

@Composable
private fun GlassCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(Color.Black.copy(alpha = 0.30f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(24.dp))
            .padding(16.dp),
        content = content,
    )
}

@Composable
private fun EmptyPartyText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = white45,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp, horizontal = 20.dp),
    )
}

@Composable
private fun darkFieldColors(accent: Color) = OutlinedTextFieldDefaults.colors(
    focusedTextColor = white,
    unfocusedTextColor = white,
    focusedBorderColor = accent,
    unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
    focusedLabelColor = accent,
    unfocusedLabelColor = white45,
    focusedPlaceholderColor = white45,
    unfocusedPlaceholderColor = white45,
    cursorColor = accent,
)

/** A disco backdrop: a slow rotating set of light beams, a glow and twinkling dots. */
@Composable
private fun PartyBackdrop(theme: PartyTheme, playing: Boolean) {
    // Reduce motion keeps the room's look but stops the beams turning and the glow pulsing.
    val reduce = LocalReduceMotion.current
    var spin = 0f
    var pulse = if (playing) 0.85f else 0.35f
    if (!reduce) {
        val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "party")
        val animatedSpin by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                animation = androidx.compose.animation.core.tween(
                    durationMillis = 36_000,
                    easing = androidx.compose.animation.core.LinearEasing,
                ),
                repeatMode = androidx.compose.animation.core.RepeatMode.Restart,
            ),
            label = "spin",
        )
        val animatedPulse by transition.animateFloat(
            initialValue = 0.55f,
            targetValue = 1f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                animation = androidx.compose.animation.core.tween(
                    durationMillis = 1_800,
                    easing = androidx.compose.animation.core.FastOutSlowInEasing,
                ),
                repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
            ),
            label = "pulse",
        )
        spin = animatedSpin
        pulse = animatedPulse
    }
    val stars = remember { List(44) { Offset(Random.nextFloat(), Random.nextFloat()) } }
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(theme.background))
        val glow = if (playing) pulse else 0.35f
        rotate(spin, center) {
            repeat(3) { i ->
                rotate(i * 120f, center) {
                    val width = size.width * 0.22f
                    drawRect(
                        brush = Brush.horizontalGradient(
                            listOf(Color.Transparent, theme.beam.copy(alpha = 0.13f * glow), Color.Transparent),
                        ),
                        topLeft = Offset(center.x - width / 2f, 0f),
                        size = Size(width, size.height),
                    )
                }
            }
        }
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(theme.accent.copy(alpha = 0.20f * glow), Color.Transparent),
                center = Offset(size.width * 0.5f, size.height * 0.26f),
                radius = size.minDimension * 0.75f,
            ),
            radius = size.minDimension * 0.75f,
            center = Offset(size.width * 0.5f, size.height * 0.26f),
        )
        stars.forEachIndexed { i, star ->
            val twinkle = (0.15f + 0.55f * ((pulse + i * 0.09f) % 1f)).coerceIn(0.08f, 0.7f)
            drawCircle(
                color = theme.sparkle.copy(alpha = twinkle),
                radius = (1.1f + (i % 3) * 0.7f) * density,
                center = Offset(star.x * size.width, star.y * size.height),
            )
        }
    }
}

@Composable
private fun rememberNow(tickMs: Long = 1_000L): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(tickMs) {
        while (true) {
            delay(tickMs)
            now = System.currentTimeMillis()
        }
    }
    return now
}

private fun timeText(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}
