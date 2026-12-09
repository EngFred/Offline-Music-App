package com.engfred.musicplayer.feature_automix.data.playback

import kotlin.math.cos
import kotlin.math.sin

internal data class CrossfadeGains(
    val outgoing: Float,
    val incoming: Float
)

internal fun equalPowerCrossfadeGains(progress: Float): CrossfadeGains {
    val angle = progress.coerceIn(0f, 1f) * (Math.PI / 2.0)
    return CrossfadeGains(
        outgoing = cos(angle).toFloat(),
        incoming = sin(angle).toFloat()
    )
}
