package com.imbigdark.wavesnap

import com.imbigdark.wavesnap.capture.VolumeChordDetector
import com.imbigdark.wavesnap.capture.VolumeChordDetector.Decision
import com.imbigdark.wavesnap.capture.VolumeChordDetector.Companion.KEY_VOLUME_DOWN
import com.imbigdark.wavesnap.capture.VolumeChordDetector.Companion.KEY_VOLUME_UP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeChordDetectorTest {

    @Test
    fun simultaneousPressTriggersChord() {
        val detector = VolumeChordDetector(chordWindowMs = 180L, cooldownMs = 500L)
        val first = detector.onKeyDown(KEY_VOLUME_UP, eventTimeMs = 1000L, isRepeat = false)
        assertTrue(first is Decision.Hold)

        val second = detector.onKeyDown(KEY_VOLUME_DOWN, eventTimeMs = 1090L, isRepeat = false)
        assertEquals(Decision.TriggerChord, second)

        assertEquals(Decision.Consume, detector.onKeyUp(KEY_VOLUME_UP))
        assertEquals(Decision.Consume, detector.onKeyUp(KEY_VOLUME_DOWN))
    }

    @Test
    fun singlePressReplaysVolumeOnRelease() {
        val detector = VolumeChordDetector(chordWindowMs = 180L)
        assertTrue(detector.onKeyDown(KEY_VOLUME_UP, eventTimeMs = 2000L, isRepeat = false) is Decision.Hold)
        assertEquals(Decision.EmitSingleVolume(KEY_VOLUME_UP), detector.onKeyUp(KEY_VOLUME_UP))
    }

    @Test
    fun holdTimeoutReplaysSingleVolume() {
        val detector = VolumeChordDetector(chordWindowMs = 180L)
        assertTrue(detector.onKeyDown(KEY_VOLUME_DOWN, eventTimeMs = 3000L, isRepeat = false) is Decision.Hold)
        assertEquals(Decision.EmitSingleVolume(KEY_VOLUME_DOWN), detector.onHoldTimeout(KEY_VOLUME_DOWN))
    }

    @Test
    fun cooldownBlocksDoubleTrigger() {
        val detector = VolumeChordDetector(chordWindowMs = 180L, cooldownMs = 600L)
        detector.onKeyDown(KEY_VOLUME_UP, 1000L, false)
        assertEquals(Decision.TriggerChord, detector.onKeyDown(KEY_VOLUME_DOWN, 1050L, false))
        detector.onKeyUp(KEY_VOLUME_UP)
        detector.onKeyUp(KEY_VOLUME_DOWN)

        detector.onKeyDown(KEY_VOLUME_UP, 1200L, false)
        assertEquals(Decision.Consume, detector.onKeyDown(KEY_VOLUME_DOWN, 1250L, false))
    }

    @Test
    fun unrelatedKeyPassesThrough() {
        val detector = VolumeChordDetector()
        assertEquals(Decision.PassThrough, detector.onKeyDown(keyCode = 4, eventTimeMs = 100L, isRepeat = false))
    }
}
