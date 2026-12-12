package com.spotineil.core.model

/**
 * What a spoken phrase asks the player to do. Kept pure (no Android) so it can be tested and used
 * from both the player and the Home screen.
 */
sealed interface VoiceCommand {
    /** Play or resume, when nothing else is said. */
    data object Play : VoiceCommand
    data object Pause : VoiceCommand
    data object Next : VoiceCommand
    data object Previous : VoiceCommand
    /** Move inside the song. A negative value goes back. */
    data class SeekBy(val ms: Long) : VoiceCommand
    /** Playback speed, 1 = normal. */
    data class Speed(val speed: Float) : VoiceCommand
    /** Play the best match for these words. */
    data class PlayQuery(val query: String) : VoiceCommand
    data object Unknown : VoiceCommand
}

/**
 * Turns what the phone's speech recogniser heard into one [VoiceCommand]. English only: that is
 * what the Android Auto / Assistant and the car mic send on this app.
 *
 * The words around the song do not matter: "play Summer Crush", "play music summer crush on
 * Spotineil", "I want to listen to Summer Crush", "put on some jazz", "search for coldplay" and
 * just the title "summer crush" all ask for the same song. Controls work the same way: "pause",
 * "next song", "forward 10 seconds", "back a minute", "make it 2x speed", "normal speed".
 */
object VoiceCommands {

    fun parse(raw: String): VoiceCommand {
        val text = normalize(raw)
        if (text.isEmpty()) return VoiceCommand.Unknown

        speedOf(text)?.let { return VoiceCommand.Speed(it) }
        seekOf(text)?.let { return it }

        // "play Stop This Train", "play Skip to My Lou": after "play", a title wins over control words.
        if (text.startsWith("play ")) {
            val query = cleanQuery(text.removePrefix("play "))
            if (query.isNotEmpty() && !CONTROL_ONLY.matches(query)) return VoiceCommand.PlayQuery(query)
        }

        if (PAUSE.containsMatchIn(text)) return VoiceCommand.Pause
        if (NEXT.containsMatchIn(text)) return VoiceCommand.Next
        if (PREVIOUS.containsMatchIn(text)) return VoiceCommand.Previous

        // A play verb can sit anywhere in the sentence: "can you play X", "i want to hear X".
        PLAY_VERB.find(text)?.let { match ->
            val query = cleanQuery(match.groupValues[1])
            return if (query.isEmpty()) VoiceCommand.Play else VoiceCommand.PlayQuery(query)
        }

        if (PLAY_WORD.containsMatchIn(text)) return VoiceCommand.Play

        // Nothing else recognised: the person said a title (or artist) only. Play what they said.
        if (NOT_A_SONG.containsMatchIn(text)) return VoiceCommand.Unknown
        val query = cleanQuery(text)
        return if (query.isEmpty()) VoiceCommand.Unknown else VoiceCommand.PlayQuery(query)
    }

    private fun normalize(raw: String): String {
        var text = raw.lowercase()
            .replace(Regex("[^a-z0-9.\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        for (prefix in listOf("hey google ", "ok google ", "okay google ", "hey spotify ")) {
            text = text.removePrefix(prefix)
        }
        // The app's name is never part of a title, wherever it sits: "play X on Spotineil".
        text = text.replace(Regex("\\b(?:on|in|from|sa)\\s+spotineil(?:\\s+app)?\\b"), " ")
            .replace(Regex("\\bspotineil(?:\\s+app)?\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        for (suffix in listOf(" please", " for me", " right now", " now")) {
            text = text.removeSuffix(suffix)
        }
        return text.trim()
    }

    // ---- speed ----

    private val HAS_SPEED_WORD = Regex("\\bspeed\\b")

    private fun speedOf(text: String): Float? {
        if (!HAS_SPEED_WORD.containsMatchIn(text) && !TIMES_X.containsMatchIn(text)) return null
        if (HAS_SPEED_WORD.containsMatchIn(text)) {
            if (Regex("\\b(half|0\\.5)\\b").containsMatchIn(text)) return 0.5f
            if (Regex("\\b(double|twice|two times)\\b").containsMatchIn(text)) return 2f
            if (Regex("\\b(normal|regular|default|reset)\\b").containsMatchIn(text)) return 1f
        }
        val found = TIMES_X.find(text)
            ?: Regex("\\bspeed\\b\\s*(?:to|at|=)?\\s*(\\d+(?:\\.\\d+)?)").find(text)
            ?: Regex("(\\d+(?:\\.\\d+)?)\\s*speed\\b").find(text)
        val value = found?.groupValues?.get(1)?.toFloatOrNull() ?: return null
        return value.coerceIn(0.25f, 3f)
    }

    // ---- seek ----

    private fun seekOf(text: String): VoiceCommand.SeekBy? {
        val forward = FORWARD.find(text)
        if (forward != null) {
            val ms = durationMs(forward.groupValues[1]) ?: return null
            return VoiceCommand.SeekBy(ms)
        }
        val back = BACKWARD.find(text)
        if (back != null) {
            val ms = durationMs(back.groupValues[1]) ?: return null
            return VoiceCommand.SeekBy(-ms)
        }
        return null
    }

    /** "10 seconds", "a minute", "one and a half minutes", "half an hour" → milliseconds. */
    private fun durationMs(text: String): Long? {
        Regex("\\bhalf\\s+(?:a\\s+|an\\s+)?(second|minute|hour)").find(text)?.let { match ->
            val unit = unitMs(match.groupValues[1]) ?: return null
            return unit / 2
        }
        Regex("(\\d+(?:\\.\\d+)?)\\s*(seconds?|secs?|sec|minutes?|mins?|min|hours?|hrs?|h)\\b")
            .find(text)?.let { match ->
                val unit = unitMs(match.groupValues[2]) ?: return null
                return (match.groupValues[1].toFloat() * unit).toLong()
            }
        Regex("\\b(${WORD_NUMBERS.keys.joinToString("|")})\\s+(seconds?|secs?|minutes?|mins?|hours?|hrs?)\\b")
            .find(text)?.let { match ->
                val count = WORD_NUMBERS[match.groupValues[1]] ?: return null
                val unit = unitMs(match.groupValues[2]) ?: return null
                return (count * unit).toLong()
            }
        return null
    }

    private fun unitMs(word: String): Long? = when {
        word.startsWith("s") -> 1_000L
        word.startsWith("m") && word != "m" -> 60_000L
        word == "m" -> 60_000L
        word.startsWith("h") -> 3_600_000L
        else -> null
    }

    // ---- play a song ----

    private fun cleanQuery(query: String): String {
        var text = query.trim()
        val drop = Regex("^(the|a|an|some|music|song|songs|track|tracks|something|anything|by|named|called)\\s+")
        while (true) {
            val next = text.replace(drop, "")
            if (next == text) break
            text = next
        }
        text = text.trim()
        // "play music" is only a filler word: that is plain play, not a search.
        return if (text in FILLER_WORDS) "" else text
    }

    private val FILLER_WORDS = setOf(
        "music", "song", "songs", "track", "tracks", "something", "anything",
        "the", "a", "an", "some", "it",
    )

    private val TIMES_X = Regex("(\\d+(?:\\.\\d+)?)\\s*(?:x|times)\\b")
    private val FORWARD = Regex("\\b(?:forward|ahead|fast forward|jump forward|seek forward|skip forward)\\b(?:\\s+(?:by|for))?\\s+(.+)")
    private val BACKWARD = Regex("\\b(?:back|backward|rewind|go back|jump back|seek back|reverse)\\b(?:\\s+(?:by|for))?\\s+(.+)")
    private val PAUSE = Regex("\\b(pause|stop|hold on|hold the music)\\b")
    private val NEXT = Regex("\\b(next|skip)\\b")
    private val PREVIOUS = Regex("\\b(previous|last song|go back|rewind)\\b")
    /** What follows "play" when it is a control, not a title: "play next song". */
    private val CONTROL_ONLY = Regex("(?:next|previous|last)(?:\\s+(?:song|track|one))?")
    private val PLAY_WORD = Regex("\\b(play|resume|continue|unpause)\\b")
    private val PLAY_VERB = Regex(
        "\\b(?:play|put on|listen to|hear|start|search for|search|find|queue|stream|throw on)\\b\\s+(.+)",
    )
    /** The line, with nothing left to play: greetings and answers, not a title. */
    private val NOT_A_SONG = Regex(
        "^(?:hi|hello|hey|thanks|thank you|good morning|good night|yes|no|okay|ok|never mind|what|who|when|where|why|how)\\b",
    )

    private val WORD_NUMBERS = mapOf(
        "a" to 1.0, "an" to 1.0,
        "one" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0, "five" to 5.0,
        "six" to 6.0, "seven" to 7.0, "eight" to 8.0, "nine" to 9.0, "ten" to 10.0,
        "eleven" to 11.0, "twelve" to 12.0, "thirteen" to 13.0, "fourteen" to 14.0,
        "fifteen" to 15.0, "sixteen" to 16.0, "seventeen" to 17.0, "eighteen" to 18.0,
        "nineteen" to 19.0, "twenty" to 20.0, "thirty" to 30.0, "forty" to 40.0,
        "fifty" to 50.0, "sixty" to 60.0, "ninety" to 90.0,
    )
}
