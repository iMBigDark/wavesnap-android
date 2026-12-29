package com.imbigdark.wavesnap.capture

/**
 * Pure Kotlin state machine for detecting simultaneous Volume Up + Volume Down presses
 * without breaking normal single-button volume adjustments.
 */
class VolumeChordDetector(
    private var chordWindowMs: Long = 180L,
    private val cooldownMs: Long = 650L,
) {
    sealed class Decision {
        /** Do not consume; let Android handle this key event normally. */
        data object PassThrough : Decision()

        /** Consume this event; wait up to chordWindowMs to see if the opposite key arrives. */
        data class Hold(val keyCode: Int, val timeoutMs: Long) : Decision()

        /** Both volume keys were pressed together within chordWindowMs. */
        data object TriggerChord : Decision()

        /** Consume silently (e.g. key repeat or release belonging to an already triggered chord). */
        data object Consume : Decision()

        /** Pending single volume press expired or released without its partner; replay volume step. */
        data class EmitSingleVolume(val keyCode: Int) : Decision()
    }

    private var upDownAtMs: Long? = null
    private var downDownAtMs: Long? = null
    private var chordActive = false
    private var lastTriggerAtMs: Long = Long.MIN_VALUE / 2

    fun setChordWindowMs(windowMs: Long) {
        chordWindowMs = windowMs.coerceIn(100L, 350L)
    }

    fun onKeyDown(keyCode: Int, eventTimeMs: Long, isRepeat: Boolean): Decision {
        if (keyCode != KEY_VOLUME_UP && keyCode != KEY_VOLUME_DOWN) {
            return Decision.PassThrough
        }
        if (isRepeat) {
            return if (chordActive || upDownAtMs != null || downDownAtMs != null) {
                Decision.Consume
            } else {
                Decision.PassThrough
            }
        }

        if (chordActive) {
            return Decision.Consume
        }

        if (keyCode == KEY_VOLUME_UP) {
            upDownAtMs = eventTimeMs
            val other = downDownAtMs
            if (other != null && eventTimeMs - other <= chordWindowMs) {
                return triggerIfReady(eventTimeMs)
            }
            return Decision.Hold(keyCode, chordWindowMs)
        } else {
            downDownAtMs = eventTimeMs
            val other = upDownAtMs
            if (other != null && eventTimeMs - other <= chordWindowMs) {
                return triggerIfReady(eventTimeMs)
            }
            return Decision.Hold(keyCode, chordWindowMs)
        }
    }

    fun onKeyUp(keyCode: Int): Decision {
        if (keyCode != KEY_VOLUME_UP && keyCode != KEY_VOLUME_DOWN) {
            return Decision.PassThrough
        }

        if (chordActive) {
            if (keyCode == KEY_VOLUME_UP) upDownAtMs = null else downDownAtMs = null
            if (upDownAtMs == null && downDownAtMs == null) {
                chordActive = false
            }
            return Decision.Consume
        }

        val hadPending = if (keyCode == KEY_VOLUME_UP) {
            val pending = upDownAtMs != null
            upDownAtMs = null
            pending
        } else {
            val pending = downDownAtMs != null
            downDownAtMs = null
            pending
        }

        return if (hadPending) {
            Decision.EmitSingleVolume(keyCode)
        } else {
            Decision.PassThrough
        }
    }

    /** Called by the service's timeout handler when the hold window expires without the second key. */
    fun onHoldTimeout(keyCode: Int): Decision {
        if (chordActive) return Decision.Consume
        return if (keyCode == KEY_VOLUME_UP && upDownAtMs != null && downDownAtMs == null) {
            upDownAtMs = null
            Decision.EmitSingleVolume(KEY_VOLUME_UP)
        } else if (keyCode == KEY_VOLUME_DOWN && downDownAtMs != null && upDownAtMs == null) {
            downDownAtMs = null
            Decision.EmitSingleVolume(KEY_VOLUME_DOWN)
        } else {
            Decision.Consume
        }
    }

    fun reset() {
        upDownAtMs = null
        downDownAtMs = null
        chordActive = false
    }

    private fun triggerIfReady(eventTimeMs: Long): Decision {
        chordActive = true
        return if (eventTimeMs - lastTriggerAtMs >= cooldownMs) {
            lastTriggerAtMs = eventTimeMs
            Decision.TriggerChord
        } else {
            Decision.Consume
        }
    }

    companion object {
        const val KEY_VOLUME_UP = 24     // KeyEvent.KEYCODE_VOLUME_UP
        const val KEY_VOLUME_DOWN = 25   // KeyEvent.KEYCODE_VOLUME_DOWN
    }
}
