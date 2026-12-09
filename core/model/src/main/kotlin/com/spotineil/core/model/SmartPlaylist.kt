package com.spotineil.core.model

import kotlinx.serialization.Serializable

/**
 * A dynamically generated playlist based on listening history and library state.
 * These are not stored as user-created playlists but computed on demand.
 */
@Serializable
sealed interface SmartPlaylist {
    /** Songs added to your library most recently */
    @Serializable
    data object RecentlyAdded : SmartPlaylist {
        override val id = "smart_recently_added"
        override val name = "Recently Added"
        override val description = "Songs you've added recently"
        override val icon = "ic_recently_added"
    }

    /** Songs in your library that you've never played */
    @Serializable
    data object NeverPlayed : SmartPlaylist {
        override val id = "smart_never_played"
        override val name = "Never Played"
        override val description = "Songs in your library you haven't listened to yet"
        override val icon = "ic_never_played"
    }

    /** Your most played songs this month */
    @Serializable
    data object TopOfMonth : SmartPlaylist {
        override val id = "smart_top_month"
        override val name = "Top of Month"
        override val description = "Your most played songs this month"
        override val icon = "ic_top_month"
    }

    /** Songs you used to love but haven't played in a while */
    @Serializable
    data object ForgottenGems : SmartPlaylist {
        override val id = "smart_forgotten_gems"
        override val name = "Forgotten Gems"
        override val description = "Songs you played a lot but not recently"
        override val icon = "ic_forgotten_gems"
    }

    /** Your most played songs this year */
    @Serializable
    data object TopOfYear : SmartPlaylist {
        override val id = "smart_top_year"
        override val name = "Top of Year"
        override val description = "Your most played songs this year"
        override val icon = "ic_top_year"
    }

    /** Your all-time top songs */
    @Serializable
    data object TopAllTime : SmartPlaylist {
        override val id = "smart_top_all_time"
        override val name = "Top All Time"
        override val description = "Your most played songs of all time"
        override val icon = "ic_top_all_time"
    }

    val id: String
    val name: String
    val description: String
    val icon: String

    companion object {
        val all = listOf(
            RecentlyAdded,
            NeverPlayed,
            TopOfMonth,
            ForgottenGems,
            TopOfYear,
            TopAllTime
        )

        fun getById(id: String): SmartPlaylist? = all.firstOrNull { it.id == id }
    }
}