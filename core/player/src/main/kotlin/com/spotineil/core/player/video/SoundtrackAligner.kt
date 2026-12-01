package com.spotineil.core.player.video

import com.spotineil.core.model.VideoTimeline
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * How a soundtrack's loudness rises and falls in a few pitch ranges, [FRAMES_PER_SECOND] times a
 * second. It is small and stays nearly the same when the sound is louder, quieter or compressed
 * differently, so two versions of a recording can be compared. Feed it the sound in order.
 */
internal class SoundtrackOutline(private val sampleRate: Int, private val channels: Int) {
    // Splits the sound with simple low-pass filters: below 200 Hz, 200–800, 800–3200 and above.
    private val smoothing = CUTOFFS_HZ.map { (1.0 - kotlin.math.exp(-2.0 * Math.PI * it / sampleRate)).toFloat() }.toFloatArray()
    private val low = FloatArray(CUTOFFS_HZ.size)
    private val energy = DoubleArray(BANDS)
    private val previous = FloatArray(BANDS)
    private var inFrame = 0
    private var framesDone = 0L
    private var samplesDone = 0L
    private var held = ShortArray(0)
    private var values = FloatArray(BANDS * FRAMES_PER_SECOND * 300)
    private var size = 0

    fun add(pcm: ShortArray, count: Int) {
        // A buffer can end in the middle of a sample of all channels: keep the rest for the next one.
        val data: ShortArray
        val n: Int
        if (held.isEmpty()) {
            data = pcm
            n = count
        } else {
            data = held + pcm.copyOf(count)
            n = data.size
        }
        var i = 0
        while (i + channels <= n) {
            var sum = 0
            for (c in 0 until channels) sum += data[i + c]
            i += channels
            sample(sum / (32768f * channels))
        }
        held = if (i < n) data.copyOfRange(i, n) else ShortArray(0)
    }

    private fun sample(x: Float) {
        var below = 0f
        for (b in CUTOFFS_HZ.indices) {
            low[b] += smoothing[b] * (x - low[b])
            val band = low[b] - below
            energy[b] += (band * band).toDouble()
            below = low[b]
        }
        val top = x - below
        energy[BANDS - 1] += (top * top).toDouble()
        inFrame++
        samplesDone++
        // Counted from the start, so frames stay exactly on time whatever the sample rate.
        if (samplesDone * FRAMES_PER_SECOND >= (framesDone + 1) * sampleRate) endFrame()
    }

    private fun endFrame() {
        if (size + BANDS > values.size) values = values.copyOf(values.size * 2)
        for (b in 0 until BANDS) {
            val loudness = ln(energy[b] / inFrame + 1e-7).toFloat()
            // Only rises: the start of each note or drum hit, which is what lines up best.
            values[size++] = if (framesDone == 0L) 0f else max(0f, loudness - previous[b])
            previous[b] = loudness
            energy[b] = 0.0
        }
        inFrame = 0
        framesDone++
    }

    /** [BANDS] values for every frame. */
    fun result(): FloatArray = values.copyOf(size)

    companion object {
        const val FRAMES_PER_SECOND = 50
        private val CUTOFFS_HZ = doubleArrayOf(200.0, 800.0, 3200.0)
        const val BANDS = 4
    }
}

/**
 * Finds where each part of a song is in its music video by comparing their [SoundtrackOutline]s.
 * Gives null rather than a guess when the two don't clearly match.
 */
internal object SoundtrackAligner {
    private const val FPS = SoundtrackOutline.FRAMES_PER_SECOND
    private const val BANDS = SoundtrackOutline.BANDS

    /** Each part of the song compared is this long, and the next one starts this much later. */
    private const val WINDOW = 12 * FPS
    private const val STEP = 4 * FPS

    /** How alike a part must be (1 = the same), and by how much it must beat any other place. */
    private const val MIN_LIKENESS = 0.45f
    private const val MIN_LEAD = 0.06f

    /** Places this close together count as one place. */
    private const val SAME_PLACE = FPS / 4
    private const val SAME_SHIFT = 3

    /** Parts that must be found on their own, and that must fit in the end, out of those that aren't silent. */
    private const val MIN_FOUND = 0.3f
    private const val MIN_FITTING = 0.6f
    private const val MIN_QUICK = 0.7f

    private class Match(val songFrame: Int, val shift: Int, val likeness: Float)

    /**
     * Where a short piece of the song ([song]) is in a piece of the video ([video]), in frames from
     * the start of both, or null unless nearly all of it clearly agrees. It only says something
     * about this piece: [align] is still needed for the rest of the song.
     */
    fun quick(song: FloatArray, video: FloatArray, checkCancelled: () -> Unit = {}): Int? {
        val songFrames = song.size / BANDS
        val videoFrames = video.size / BANDS
        if (songFrames < WINDOW + 3 * STEP || videoFrames < songFrames) return null
        val matches = mutableListOf<Match>()
        var tried = 0
        for (start in 0..songFrames - WINDOW step STEP) {
            checkCancelled()
            val part = normalized(song, start) ?: continue
            tried++
            find(part, video, videoFrames, start)?.let { matches += it }
        }
        // They overlap, so four in step cover a good half minute of music.
        val best = matches.maxOfOrNull { m -> matches.count { abs(it.shift - m.shift) <= SAME_SHIFT } } ?: return null
        if (best < 4 || best < tried * MIN_QUICK || matches.size - best > 1) return null
        val middle = matches.first { m -> matches.count { abs(it.shift - m.shift) <= SAME_SHIFT } == best }
        return median(matches.filter { abs(it.shift - middle.shift) <= SAME_SHIFT }.map { it.shift })
    }

    fun align(song: FloatArray, video: FloatArray, checkCancelled: () -> Unit = {}): VideoTimeline? {
        val songFrames = song.size / BANDS
        val videoFrames = video.size / BANDS
        if (songFrames < WINDOW || videoFrames < WINDOW) return null

        val matches = mutableListOf<Match>()
        val parts = LinkedHashMap<Int, FloatArray>() // every part that isn't silent, by its first frame
        var start = 0
        while (start + WINDOW <= songFrames) {
            checkCancelled()
            val part = normalized(song, start)
            if (part != null) {
                parts[start] = part
                find(part, video, videoFrames, start)?.let { matches += it }
            }
            start += STEP
        }
        val tried = parts.size
        if (tried == 0) return null

        // The video plays the song forwards: keep the biggest set of matches that does too. This
        // drops a chorus found at another chorus.
        val kept = longestForward(matches)
        if (kept.size < 3 || kept.size < tried * MIN_FOUND) return null

        // A shift found only once is too little to trust.
        val sure = group(kept).filter { it.size >= 2 }
        if (sure.isEmpty()) return null

        // A repeated chorus can look the same in several places, so some parts weren't found or were
        // found at another chorus. The shifts are known now: see whether those parts fit there.
        val all = kept.filter { m -> sure.any { m in it } }.associateByTo(java.util.TreeMap<Int, Match>()) { it.songFrame }
        for ((frame, part) in parts) {
            checkCancelled()
            if (frame in all) continue
            val before = sure.lastOrNull { it.first().songFrame < frame }
            val after = sure.firstOrNull { it.last().songFrame > frame }
            listOfNotNull(before, after).distinct()
                .mapNotNull { near(part, video, videoFrames, frame, median(it.map { m -> m.shift })) }
                .maxByOrNull { it.likeness }
                ?.let { all[frame] = it }
        }
        val solid = group(all.values.toList()).filter { it.size >= 2 }
        if (solid.isEmpty() || solid.sumOf { it.size } < tried * MIN_FITTING) return null

        val shifts = solid.map { median(it.map { m -> m.shift }) }
        return VideoTimeline(
            solid.indices.map { i ->
                val from = if (i == 0) 0 else boundary(song, video, solid[i - 1].last().songFrame, solid[i].first().songFrame, shifts[i - 1], shifts[i])
                VideoTimeline.Part(from * 1000L / FPS, shifts[i] * 1000L / FPS)
            },
        )
    }

    /** Neighbours with the same shift together, in the song's order. */
    private fun group(matches: List<Match>): List<List<Match>> {
        val out = mutableListOf<MutableList<Match>>()
        for (m in matches) {
            // A lone part between two groups with the same shift was a mistake: they are one group.
            val last = out.lastOrNull()
            val previous = out.getOrNull(out.size - 2)
            when {
                last != null && sameShift(last, m) -> last += m
                last != null && last.size == 1 && previous != null && sameShift(previous, m) -> {
                    out.removeAt(out.size - 1)
                    previous += m
                }
                else -> out += mutableListOf(m)
            }
        }
        return out
    }

    private fun sameShift(group: List<Match>, m: Match) = abs(median(group.map { it.shift }) - m.shift) <= SAME_SHIFT

    /** How well [part] fits the video around [shift] (give or take a few frames), or null when it doesn't. */
    private fun near(part: FloatArray, video: FloatArray, videoFrames: Int, songFrame: Int, shift: Int): Match? {
        var best: Match? = null
        for (s in shift - SAME_SHIFT..shift + SAME_SHIFT) {
            val place = songFrame + s
            if (place < 0 || place + WINDOW > videoFrames) continue
            val there = normalized(video, place) ?: continue
            var sum = 0f
            for (i in part.indices) sum += part[i] * there[i]
            val bands = (0 until BANDS).count { b -> (0 until WINDOW).any { part[it * BANDS + b] != 0f } }
            val likeness = sum / max(1, bands)
            if (likeness >= MIN_LIKENESS && likeness > (best?.likeness ?: 0f)) best = Match(songFrame, s, likeness)
        }
        return best
    }

    /** The window at [start] with each band evened out, or null when it is (nearly) silent. */
    private fun normalized(values: FloatArray, start: Int): FloatArray? {
        val out = FloatArray(WINDOW * BANDS)
        var heard = false
        for (b in 0 until BANDS) {
            var mean = 0.0
            for (f in 0 until WINDOW) mean += values[(start + f) * BANDS + b]
            mean /= WINDOW
            var variance = 0.0
            for (f in 0 until WINDOW) {
                val d = values[(start + f) * BANDS + b] - mean
                variance += d * d
            }
            val length = sqrt(variance)
            if (length < 0.5) continue
            heard = true
            for (f in 0 until WINDOW) out[f * BANDS + b] = ((values[(start + f) * BANDS + b] - mean) / length).toFloat()
        }
        return if (heard) out else null
    }

    private fun find(part: FloatArray, video: FloatArray, videoFrames: Int, songFrame: Int): Match? {
        val places = videoFrames - WINDOW + 1
        val likeness = FloatArray(places)
        var used = 0
        for (b in 0 until BANDS) {
            if ((0 until WINDOW).all { part[it * BANDS + b] == 0f }) continue
            used++
            // Running totals give every place's average and spread without adding it all up again.
            var sum = 0.0
            var squares = 0.0
            for (f in 0 until WINDOW) {
                val v = video[f * BANDS + b].toDouble()
                sum += v
                squares += v * v
            }
            for (place in 0 until places) {
                val spread = sqrt(max(0.0, squares - sum * sum / WINDOW))
                if (spread >= 0.5) {
                    var product = 0f
                    var p = b
                    var v = place * BANDS + b
                    repeat(WINDOW) {
                        product += part[p] * video[v]
                        p += BANDS
                        v += BANDS
                    }
                    likeness[place] += (product / spread).toFloat()
                }
                if (place + 1 < places) {
                    val leaving = video[place * BANDS + b].toDouble()
                    val coming = video[(place + WINDOW) * BANDS + b].toDouble()
                    sum += coming - leaving
                    squares += coming * coming - leaving * leaving
                }
            }
        }
        if (used == 0) return null
        val best = likeness.indices.maxBy { likeness[it] }
        var second = -1f
        for (i in likeness.indices) if (abs(i - best) > SAME_PLACE) second = max(second, likeness[i])
        val score = likeness[best] / used
        if (score < MIN_LIKENESS || score - second / used < MIN_LEAD) return null
        return Match(songFrame, best - songFrame, score)
    }

    private fun longestForward(matches: List<Match>): List<Match> {
        if (matches.isEmpty()) return emptyList()
        val score = FloatArray(matches.size)
        val before = IntArray(matches.size) { -1 }
        for (i in matches.indices) {
            score[i] = matches[i].likeness
            for (j in 0 until i) {
                val place = matches[i].songFrame + matches[i].shift
                val earlier = matches[j].songFrame + matches[j].shift
                // A jump costs a little, so one shift for the whole song wins over many.
                val jump = if (abs(matches[i].shift - matches[j].shift) > SAME_SHIFT) 1f else 0f
                if (place > earlier && score[j] + matches[i].likeness - jump > score[i]) {
                    score[i] = score[j] + matches[i].likeness - jump
                    before[i] = j
                }
            }
        }
        val out = ArrayDeque<Match>()
        var i = score.indices.maxBy { score[it] }
        while (i >= 0) {
            out.addFirst(matches[i])
            i = before[i]
        }
        return out
    }

    /**
     * The frame where the video changes from one shift to the next. [lastBefore] and [firstAfter]
     * are the starts of the last part that fits the first shift and the first part that fits the
     * second. A whole part fitted, so most of it is on its own side of the change.
     */
    private fun boundary(song: FloatArray, video: FloatArray, lastBefore: Int, firstAfter: Int, shiftBefore: Int, shiftAfter: Int): Int {
        val a = lastBefore + WINDOW * 2 / 3
        val b = firstAfter + WINDOW / 3
        val from = min(a, b).coerceIn(0, song.size / BANDS)
        val end = max(a, b).coerceIn(from, song.size / BANDS)
        // How badly each frame fits either shift; the best cut has the least of both around it.
        fun misfit(frame: Int, shift: Int): Float {
            val v = frame + shift
            if (v < 0 || v >= video.size / BANDS) return 2f
            var d = 0f
            for (b in 0 until BANDS) d += abs(song[frame * BANDS + b] - video[v * BANDS + b])
            return min(d, 2f)
        }
        var total = 0f
        for (f in from until end) total += misfit(f, shiftAfter)
        var best = total
        var cut = from
        for (f in from until end) {
            total += misfit(f, shiftBefore) - misfit(f, shiftAfter)
            if (total < best) {
                best = total
                cut = f + 1
            }
        }
        return cut
    }

    private fun median(values: List<Int>): Int = values.sorted()[values.size / 2]
}
