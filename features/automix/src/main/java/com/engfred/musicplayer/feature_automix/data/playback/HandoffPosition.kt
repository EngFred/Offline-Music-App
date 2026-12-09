package com.engfred.musicplayer.feature_automix.data.playback

import androidx.media3.common.C

internal fun latestHandoffPositionMs(
    lastKnownPositionMs: Long,
    incomingPositionMs: Long,
    incomingStartMs: Long
): Long {
    val validIncomingPositionMs = incomingPositionMs
        .takeIf { it != C.TIME_UNSET && it >= incomingStartMs }
        ?: incomingStartMs
    return maxOf(lastKnownPositionMs, validIncomingPositionMs, incomingStartMs)
}
