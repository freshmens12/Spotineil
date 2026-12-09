package com.spotineil.feature.library

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.spotineil.core.model.SmartPlaylist

/**
 * Look and wording for the smart playlists, in one place so the card, the row and the detail
 * screen cannot drift apart. The names live in strings.xml because the app speaks three
 * languages; `core/model` is pure Kotlin and cannot reach R.
 */

internal fun SmartPlaylist.titleRes(): Int = when (this) {
    SmartPlaylist.RecentlyAdded -> R.string.smart_recently_added
    SmartPlaylist.NeverPlayed -> R.string.smart_never_played
    SmartPlaylist.TopOfMonth -> R.string.smart_top_month
    SmartPlaylist.TopOfYear -> R.string.smart_top_year
    SmartPlaylist.TopAllTime -> R.string.smart_top_all_time
    SmartPlaylist.ForgottenGems -> R.string.smart_forgotten_gems
}

internal fun SmartPlaylist.descriptionRes(): Int = when (this) {
    SmartPlaylist.RecentlyAdded -> R.string.smart_recently_added_desc
    SmartPlaylist.NeverPlayed -> R.string.smart_never_played_desc
    SmartPlaylist.TopOfMonth -> R.string.smart_top_month_desc
    SmartPlaylist.TopOfYear -> R.string.smart_top_year_desc
    SmartPlaylist.TopAllTime -> R.string.smart_top_all_time_desc
    SmartPlaylist.ForgottenGems -> R.string.smart_forgotten_gems_desc
}

internal fun SmartPlaylist.icon(): ImageVector = when (this) {
    SmartPlaylist.RecentlyAdded -> Icons.Rounded.Schedule
    SmartPlaylist.NeverPlayed -> Icons.Rounded.VisibilityOff
    SmartPlaylist.TopOfMonth -> Icons.Rounded.TrendingUp
    SmartPlaylist.TopOfYear -> Icons.Rounded.Star
    SmartPlaylist.TopAllTime -> Icons.Rounded.EmojiEvents
    SmartPlaylist.ForgottenGems -> Icons.Rounded.AutoAwesome
}

internal fun SmartPlaylist.brush(): Brush = when (this) {
    SmartPlaylist.RecentlyAdded -> Brush.linearGradient(listOf(Color(0xFF4A2FBD), Color(0xFF8BA9E8)))
    SmartPlaylist.NeverPlayed -> Brush.linearGradient(listOf(Color(0xFF00695C), Color(0xFF4DB6AC)))
    SmartPlaylist.TopOfMonth -> Brush.linearGradient(listOf(Color(0xFFBF360C), Color(0xFFFF8A65)))
    SmartPlaylist.TopOfYear -> Brush.linearGradient(listOf(Color(0xFF6A1B9A), Color(0xFFBA68C8)))
    SmartPlaylist.TopAllTime -> Brush.linearGradient(listOf(Color(0xFF1A237E), Color(0xFF7986CB)))
    SmartPlaylist.ForgottenGems -> Brush.linearGradient(listOf(Color(0xFF3E2723), Color(0xFF8D6E63)))
}
