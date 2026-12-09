package com.engfred.musicplayer.feature_automix

import com.engfred.musicplayer.feature_automix.data.playback.equalPowerCrossfadeGains
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualPowerCrossfadeTest {
    @Test
    fun keepsCombinedPowerConstantAcrossTheFade() {
        for (step in 0..100) {
            val gains = equalPowerCrossfadeGains(step / 100f)
            val combinedPower = gains.outgoing * gains.outgoing +
                gains.incoming * gains.incoming

            assertEquals(1f, combinedPower, 0.00001f)
            assertTrue(gains.outgoing in 0f..1f)
            assertTrue(gains.incoming in 0f..1f)
        }
    }

    @Test
    fun clampsTheFadeToItsExpectedEndpoints() {
        val beforeStart = equalPowerCrossfadeGains(-0.2f)
        val afterEnd = equalPowerCrossfadeGains(1.2f)

        assertEquals(1f, beforeStart.outgoing, 0.00001f)
        assertEquals(0f, beforeStart.incoming, 0.00001f)
        assertEquals(0f, afterEnd.outgoing, 0.00001f)
        assertEquals(1f, afterEnd.incoming, 0.00001f)
    }
}
