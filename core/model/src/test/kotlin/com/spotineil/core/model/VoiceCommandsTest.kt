package com.spotineil.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** What the car mic and the Home mic send; one line per spoken phrase that used to do nothing. */
class VoiceCommandsTest {

    @Test
    fun playsAWholeSentence() {
        assertEquals(VoiceCommand.PlayQuery("summer crush"), VoiceCommands.parse("Play music Summer Crush"))
        assertEquals(VoiceCommand.PlayQuery("summer crush"), VoiceCommands.parse("play the song summer crush on Spotineil"))
        assertEquals(VoiceCommand.PlayQuery("bohemian rhapsody"), VoiceCommands.parse("can you play Bohemian Rhapsody please"))
    }

    /** The same song asked for in any way, not only the two phrases that used to work. */
    @Test
    fun playsWhateverWayTheTitleIsAskedFor() {
        assertEquals(VoiceCommand.PlayQuery("summer crush"), VoiceCommands.parse("summer crush"))
        assertEquals(VoiceCommand.PlayQuery("summer crush"), VoiceCommands.parse("i want to listen to summer crush"))
        assertEquals(VoiceCommand.PlayQuery("summer crush"), VoiceCommands.parse("put on summer crush"))
        assertEquals(VoiceCommand.PlayQuery("summer crush"), VoiceCommands.parse("search for summer crush"))
        assertEquals(VoiceCommand.PlayQuery("summer crush"), VoiceCommands.parse("play summer crush on spotineil app"))
        assertEquals(VoiceCommand.PlayQuery("jazz"), VoiceCommands.parse("put on some jazz"))
        assertEquals(VoiceCommand.PlayQuery("taylor swift"), VoiceCommands.parse("play music by taylor swift"))
        assertEquals(VoiceCommand.PlayQuery("coldplay"), VoiceCommands.parse("hey google play coldplay"))
    }

    @Test
    fun titlesWithControlWordsArePlayed() {
        assertEquals(VoiceCommand.PlayQuery("stop this train"), VoiceCommands.parse("play Stop This Train"))
        assertEquals(VoiceCommand.PlayQuery("skip to my lou"), VoiceCommands.parse("play Skip to My Lou"))
        assertEquals(VoiceCommand.PlayQuery("back in black"), VoiceCommands.parse("play Back in Black"))
        assertEquals(VoiceCommand.Play, VoiceCommands.parse("play it"))
    }

    @Test
    fun playAloneResumes() {
        assertEquals(VoiceCommand.Play, VoiceCommands.parse("play"))
        assertEquals(VoiceCommand.Play, VoiceCommands.parse("play music"))
        assertEquals(VoiceCommand.Play, VoiceCommands.parse("resume"))
    }

    @Test
    fun transportCommands() {
        assertEquals(VoiceCommand.Pause, VoiceCommands.parse("pause music"))
        assertEquals(VoiceCommand.Pause, VoiceCommands.parse("stop"))
        assertEquals(VoiceCommand.Next, VoiceCommands.parse("next song"))
        assertEquals(VoiceCommand.Next, VoiceCommands.parse("play the next song"))
        assertEquals(VoiceCommand.Previous, VoiceCommands.parse("go back to the previous song"))
        assertEquals(VoiceCommand.Previous, VoiceCommands.parse("last song"))
    }

    @Test
    fun seeksBySeconds() {
        assertEquals(VoiceCommand.SeekBy(10_000), VoiceCommands.parse("forward 10 seconds"))
        assertEquals(VoiceCommand.SeekBy(30_000), VoiceCommands.parse("skip forward thirty seconds"))
        assertEquals(VoiceCommand.SeekBy(-30_000), VoiceCommands.parse("back 30 seconds"))
        assertEquals(VoiceCommand.SeekBy(-60_000), VoiceCommands.parse("rewind a minute"))
        assertEquals(VoiceCommand.SeekBy(-30_000), VoiceCommands.parse("go back half a minute"))
    }

    @Test
    fun setsTheSpeed() {
        assertEquals(VoiceCommand.Speed(2f), VoiceCommands.parse("make it 2x speed"))
        assertEquals(VoiceCommand.Speed(1.5f), VoiceCommands.parse("speed 1.5"))
        assertEquals(VoiceCommand.Speed(0.5f), VoiceCommands.parse("half speed"))
        assertEquals(VoiceCommand.Speed(1f), VoiceCommands.parse("normal speed"))
    }

    @Test
    fun unknownStaysUnknown() {
        assertEquals(VoiceCommand.Unknown, VoiceCommands.parse("hello there"))
        assertEquals(VoiceCommand.Unknown, VoiceCommands.parse("thank you"))
        assertEquals(VoiceCommand.Unknown, VoiceCommands.parse(""))
    }

    @Test
    fun shufflesLikedSongs() {
        assertEquals(VoiceCommand.ShuffleLiked, VoiceCommands.parse("shuffle my liked songs"))
        assertEquals(VoiceCommand.ShuffleLiked, VoiceCommands.parse("shuffle liked"))
        assertEquals(VoiceCommand.ShuffleLiked, VoiceCommands.parse("shuffle my likes"))
        assertEquals(VoiceCommand.ShuffleLiked, VoiceCommands.parse("play my liked songs shuffled"))
        assertEquals(VoiceCommand.ShuffleLiked, VoiceCommands.parse("shuffle liked music"))
        assertEquals(VoiceCommand.ShuffleLiked, VoiceCommands.parse("shuffle my favorites"))
        assertEquals(VoiceCommand.ShuffleLiked, VoiceCommands.parse("shuffle my liked songs on Spotineil"))
        assertEquals(VoiceCommand.ShuffleLiked, VoiceCommands.parse("shuffle my liked songs please"))
    }

    @Test
    fun playsAPlaylistByName() {
        assertEquals(VoiceCommand.PlayPlaylist("road trip"), VoiceCommands.parse("play my playlist Road Trip"))
        assertEquals(VoiceCommand.PlayPlaylist("road trip"), VoiceCommands.parse("play playlist road trip"))
        assertEquals(VoiceCommand.PlayPlaylist("road trip"), VoiceCommands.parse("play the road trip playlist"))
        assertEquals(VoiceCommand.PlayPlaylist("road trip"), VoiceCommands.parse("play my road trip playlist"))
        assertEquals(VoiceCommand.PlayPlaylist("chill"), VoiceCommands.parse("put on my playlist Chill"))
        assertEquals(VoiceCommand.PlayPlaylist("work out mix"), VoiceCommands.parse("play my playlist Work Out Mix"))
        assertEquals(VoiceCommand.Unknown, VoiceCommands.parse("play my playlist"))
    }

    @Test
    fun likesAndUnlikesTheCurrentSong() {
        assertEquals(VoiceCommand.LikeCurrent, VoiceCommands.parse("like this song"))
        assertEquals(VoiceCommand.LikeCurrent, VoiceCommands.parse("like this"))
        assertEquals(VoiceCommand.LikeCurrent, VoiceCommands.parse("like it"))
        assertEquals(VoiceCommand.LikeCurrent, VoiceCommands.parse("like the song"))
        assertEquals(VoiceCommand.LikeCurrent, VoiceCommands.parse("heart this song"))
        assertEquals(VoiceCommand.LikeCurrent, VoiceCommands.parse("add this song to liked songs"))
        assertEquals(VoiceCommand.LikeCurrent, VoiceCommands.parse("add to liked songs"))
        assertEquals(VoiceCommand.LikeCurrent, VoiceCommands.parse("add it to my liked songs"))
        assertEquals(VoiceCommand.LikeCurrent, VoiceCommands.parse("save this song to liked"))
        assertEquals(VoiceCommand.UnlikeCurrent, VoiceCommands.parse("unlike this song"))
        assertEquals(VoiceCommand.UnlikeCurrent, VoiceCommands.parse("unlike this"))
        assertEquals(VoiceCommand.UnlikeCurrent, VoiceCommands.parse("remove this song from liked songs"))
        assertEquals(VoiceCommand.UnlikeCurrent, VoiceCommands.parse("remove from liked songs"))
        assertEquals(VoiceCommand.UnlikeCurrent, VoiceCommands.parse("unlike it"))
    }

    @Test
    fun titlesWithLikeAreStillSongs() {
        assertEquals(VoiceCommand.PlayQuery("liked"), VoiceCommands.parse("play Liked"))
        assertEquals(VoiceCommand.PlayQuery("like a prayer"), VoiceCommands.parse("play Like a Prayer"))
    }

    @Test
    fun newCommandsDoNotBreakOldOnes() {
        assertEquals(VoiceCommand.PlayQuery("summer crush"), VoiceCommands.parse("play Summer Crush"))
        assertEquals(VoiceCommand.PlayQuery("summer crush"), VoiceCommands.parse("play the song summer crush on Spotineil"))
        assertEquals(VoiceCommand.PlayQuery("stop this train"), VoiceCommands.parse("play Stop This Train"))
        assertEquals(VoiceCommand.PlayQuery("back in black"), VoiceCommands.parse("play Back in Black"))
        assertEquals(VoiceCommand.PlayQuery("jazz"), VoiceCommands.parse("put on some jazz"))
        assertEquals(VoiceCommand.SeekBy(10_000), VoiceCommands.parse("forward 10 seconds"))
        assertEquals(VoiceCommand.Speed(2f), VoiceCommands.parse("2x speed"))
        assertEquals(VoiceCommand.Pause, VoiceCommands.parse("pause"))
        assertEquals(VoiceCommand.Next, VoiceCommands.parse("next song"))
        assertEquals(VoiceCommand.Unknown, VoiceCommands.parse("hello there"))
    }

    @Test
    fun matchesPlaylistNames() {
        val names = listOf("Road Trip", "Chill", "Work Out Mix", "Chill Vibes")
        assertEquals("Road Trip", VoiceCommands.matchPlaylist(" road trip ", names))
        assertEquals("Work Out Mix", VoiceCommands.matchPlaylist("work out mix", names))
        assertEquals("Road Trip", VoiceCommands.matchPlaylist("road", names))
        assertEquals("Chill", VoiceCommands.matchPlaylist("chill", names))
        assertEquals(null, VoiceCommands.matchPlaylist("ch", names))
        assertEquals(null, VoiceCommands.matchPlaylist("party", names))
    }
}
