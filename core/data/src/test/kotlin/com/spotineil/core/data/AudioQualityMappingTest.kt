package com.spotineil.core.data

import com.metrolist.innertubex.extraction.AudioQuality
import com.spotineil.core.data.innertube.audioQualityFor
import com.spotineil.core.model.AudioStreamQuality
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioQualityMappingTest {

    @Test
    fun `quality choice maps to the extractor quality`() {
        assertEquals(AudioQuality.LOW, audioQualityFor(AudioStreamQuality.Low))
        assertEquals(AudioQuality.AUTO, audioQualityFor(AudioStreamQuality.Normal))
        assertEquals(AudioQuality.HIGH, audioQualityFor(AudioStreamQuality.High))
    }
}
