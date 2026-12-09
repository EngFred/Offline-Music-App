package com.engfred.musicplayer.feature_automix.data.analysis

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

@Singleton
class AudioWindowDecoder @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    suspend fun decode(uri: Uri, startMs: Long, durationMs: Long): DecodedAudioWindow =
        withContext(Dispatchers.IO) {
            require(startMs >= 0L && durationMs > 0L) { "Audio window must have a positive duration." }
            decodeBlocking(uri, startMs, durationMs)
        }

    private fun decodeBlocking(uri: Uri, startMs: Long, durationMs: Long): DecodedAudioWindow {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val audioTrackIndex = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IllegalArgumentException("No decodable audio track exists for $uri.")
            val inputFormat = extractor.getTrackFormat(audioTrackIndex)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalArgumentException("Audio track has no MIME type: $uri.")
            extractor.selectTrack(audioTrackIndex)
            extractor.seekTo(startMs * 1_000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(inputFormat, null, null, 0)
            codec.start()

            val output = FloatSamples()
            val windowStartUs = startMs * 1_000L
            val windowEndUs = (startMs + durationMs) * 1_000L
            val bufferInfo = MediaCodec.BufferInfo()
            var inputEnded = false
            var outputEnded = false
            var outputSampleRateHz = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var outputChannelCount = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var outputEncoding = AudioFormat.ENCODING_PCM_16BIT
            var idleCycles = 0

            while (!outputEnded && idleCycles < 500) {
                var madeProgress = false
                if (!inputEnded) {
                    val inputIndex = codec.dequeueInputBuffer(10_000L)
                    if (inputIndex >= 0) {
                        val inputBuffer = codec.getInputBuffer(inputIndex)
                            ?: throw IllegalStateException("Decoder returned an empty input buffer.")
                        inputBuffer.clear()
                        val sampleSize = extractor.readSampleData(inputBuffer, 0)
                        if (sampleSize < 0 || extractor.sampleTime >= windowEndUs) {
                            codec.queueInputBuffer(
                                inputIndex,
                                0,
                                0,
                                max(0L, extractor.sampleTime),
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputEnded = true
                        } else {
                            val presentationTimeUs = extractor.sampleTime
                            codec.queueInputBuffer(inputIndex, 0, sampleSize, presentationTimeUs, 0)
                            extractor.advance()
                        }
                        madeProgress = true
                    }
                }

                when (val outputIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000L)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val format = codec.outputFormat
                        outputSampleRateHz = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        outputChannelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            outputEncoding = format.getInteger(
                                MediaFormat.KEY_PCM_ENCODING,
                                AudioFormat.ENCODING_PCM_16BIT
                            )
                        }
                        madeProgress = true
                    }
                    MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    else -> if (outputIndex >= 0) {
                        if (bufferInfo.size > 0 && bufferInfo.presentationTimeUs < windowEndUs) {
                            val buffer = codec.getOutputBuffer(outputIndex)
                                ?: throw IllegalStateException("Decoder returned an empty output buffer.")
                            appendClippedPcm(
                                buffer,
                                bufferInfo,
                                outputSampleRateHz,
                                outputChannelCount,
                                outputEncoding,
                                windowStartUs,
                                windowEndUs,
                                output
                            )
                        }
                        outputEnded = bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        codec.releaseOutputBuffer(outputIndex, false)
                        madeProgress = true
                    }
                }

                idleCycles = if (madeProgress) 0 else idleCycles + 1
                if (inputEnded && idleCycles >= 5) break
            }

            if (output.size == 0) {
                throw IllegalStateException("Could not decode audio samples from $uri.")
            }
            return DecodedAudioWindow(output.toArray(), outputSampleRateHz, startMs)
        } finally {
            try {
                codec?.stop()
            } finally {
                codec?.release()
                extractor.release()
            }
        }
    }

    private fun appendClippedPcm(
        buffer: java.nio.ByteBuffer,
        info: MediaCodec.BufferInfo,
        sampleRateHz: Int,
        channelCount: Int,
        encoding: Int,
        windowStartUs: Long,
        windowEndUs: Long,
        output: FloatSamples
    ) {
        val bytesPerSample = if (encoding == AudioFormat.ENCODING_PCM_FLOAT) 4 else 2
        val bytesPerFrame = bytesPerSample * channelCount
        if (sampleRateHz <= 0 || channelCount <= 0 || bytesPerFrame <= 0) return

        val bufferStartUs = info.presentationTimeUs
        val frameCount = info.size / bytesPerFrame
        val firstFrame = max(
            0,
            (((windowStartUs - bufferStartUs).coerceAtLeast(0L) * sampleRateHz) / 1_000_000L).toInt()
        )
        val lastFrame = min(
            frameCount,
            (((windowEndUs - bufferStartUs).coerceAtLeast(0L) * sampleRateHz) / 1_000_000L).toInt()
        )
        if (firstFrame >= lastFrame) return

        val pcm = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        pcm.position(info.offset)
        for (frame in firstFrame until lastFrame) {
            var mono = 0.0
            val frameOffset = info.offset + frame * bytesPerFrame
            for (channel in 0 until channelCount) {
                val offset = frameOffset + channel * bytesPerSample
                val sample = if (encoding == AudioFormat.ENCODING_PCM_FLOAT) {
                    pcm.getFloat(offset).toDouble()
                } else {
                    pcm.getShort(offset).toDouble() / Short.MAX_VALUE
                }
                mono += sample
            }
            output.add((mono / channelCount).toFloat())
        }
    }

    private class FloatSamples {
        private var values = FloatArray(16_384)
        var size: Int = 0
            private set

        fun add(value: Float) {
            if (size == values.size) values = values.copyOf(values.size * 2)
            values[size++] = value
        }

        fun toArray(): FloatArray = values.copyOf(size)
    }
}
