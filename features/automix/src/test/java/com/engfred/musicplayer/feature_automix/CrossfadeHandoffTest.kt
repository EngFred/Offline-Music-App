package com.engfred.musicplayer.feature_automix

import androidx.media3.common.C
import com.engfred.musicplayer.feature_automix.data.playback.latestHandoffPositionMs
import org.junit.Assert.assertEquals
import org.junit.Test

class CrossfadeHandoffTest {
    @Test
    fun neverHandsOffBeforeTheIncomingCue() {
        assertEquals(
            12_000L,
            latestHandoffPositionMs(
                lastKnownPositionMs = 12_000L,
                incomingPositionMs = 0L,
                incomingStartMs = 12_000L
            )
        )
    }

    @Test
    fun retainsLastKnownPositionWhenIncomingReportsAnUnsetPosition() {
        assertEquals(
            18_250L,
            latestHandoffPositionMs(
                lastKnownPositionMs = 18_250L,
                incomingPositionMs = C.TIME_UNSET,
                incomingStartMs = 12_000L
            )
        )
    }

    @Test
    fun tracksIncomingPlaybackForwardWithoutMovingBackward() {
        assertEquals(
            18_500L,
            latestHandoffPositionMs(
                lastKnownPositionMs = 18_250L,
                incomingPositionMs = 18_500L,
                incomingStartMs = 12_000L
            )
        )
    }
}
