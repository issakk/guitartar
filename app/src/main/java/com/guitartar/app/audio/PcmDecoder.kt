package com.guitartar.app.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder
import kotlin.math.ceil

object PcmDecoder {
    private const val TIMEOUT_US = 20_000L

    fun decodeToMonoFloat(
        context: Context,
        uri: Uri,
        targetSampleRate: Int = 22050,
        onProgress: (Float) -> Unit = {},
    ): FloatArray {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME)
                if (mime != null && mime.startsWith("audio/")) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            require(trackIndex >= 0 && format != null) { "未找到音频轨道" }
            extractor.selectTrack(trackIndex)

            val mime = format.getString(MediaFormat.KEY_MIME) ?: error("未知音频格式")
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val durationUs =
                if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L

            val codec = MediaCodec.createDecoderByType(mime)
            val chunks = ArrayList<FloatArray>()
            var totalSamples = 0
            var pcmFloat = false
            var inputDone = false
            var outputDone = false
            val info = MediaCodec.BufferInfo()
            try {
                codec.configure(format, null, null, 0)
                codec.start()
                while (!outputDone) {
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(TIMEOUT_US)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                val sampleSize = extractor.readSampleData(inBuf, 0)
                                if (sampleSize < 0) {
                                    codec.queueInputBuffer(
                                        inIdx,
                                        0,
                                        0,
                                        0L,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                    )
                                    inputDone = true
                                } else {
                                    codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                    extractor.advance()
                                }
                            }
                        }
                    }
                    val outIdx = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFormat = codec.outputFormat
                            sampleRate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            channels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            if (outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                pcmFloat = outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING) ==
                                    AudioFormat.ENCODING_PCM_FLOAT
                            }
                        }

                        outIdx >= 0 -> {
                            if (info.size > 0) {
                                val outBuf = codec.getOutputBuffer(outIdx)
                                if (outBuf != null) {
                                    outBuf.position(info.offset)
                                    outBuf.limit(info.offset + info.size)
                                    val samples = if (pcmFloat) {
                                        val fb = outBuf.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                                        FloatArray(fb.remaining()).also { fb.get(it) }
                                    } else {
                                        val sb = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                        val s = ShortArray(sb.remaining())
                                        sb.get(s)
                                        FloatArray(s.size) { s[it] / 32768f }
                                    }
                                    if (samples.isNotEmpty()) {
                                        chunks.add(samples)
                                        totalSamples += samples.size
                                    }
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                outputDone = true
                            }
                            if (durationUs > 0) {
                                onProgress((info.presentationTimeUs.toFloat() / durationUs).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            } finally {
                runCatching { codec.stop() }
                codec.release()
            }
            if (totalSamples == 0) return FloatArray(0)

            val interleaved = FloatArray(totalSamples)
            var offset = 0
            for (chunk in chunks) {
                chunk.copyInto(interleaved, offset)
                offset += chunk.size
            }
            val safeChannels = channels.coerceAtLeast(1)
            val frameCount = totalSamples / safeChannels
            val mono = FloatArray(frameCount)
            for (i in 0 until frameCount) {
                var sum = 0f
                val base = i * safeChannels
                for (c in 0 until safeChannels) sum += interleaved[base + c]
                mono[i] = sum / safeChannels
            }
            return resample(mono, sampleRate, targetSampleRate)
        } finally {
            extractor.release()
        }
    }

    private fun resample(input: FloatArray, sourceRate: Int, targetRate: Int): FloatArray {
        if (sourceRate == targetRate || input.isEmpty()) return input
        val filtered = if (sourceRate > targetRate) {
            lowPass(input, ceil(sourceRate.toDouble() / targetRate).toInt())
        } else {
            input
        }
        val outLength = (filtered.size.toDouble() * targetRate / sourceRate).toInt().coerceAtLeast(1)
        val out = FloatArray(outLength)
        val step = sourceRate.toDouble() / targetRate
        for (i in 0 until outLength) {
            val pos = i * step
            val i0 = pos.toInt().coerceAtMost(filtered.size - 1)
            val i1 = (i0 + 1).coerceAtMost(filtered.size - 1)
            val frac = (pos - i0).toFloat()
            out[i] = filtered[i0] * (1f - frac) + filtered[i1] * frac
        }
        return out
    }

    private fun lowPass(input: FloatArray, window: Int): FloatArray {
        if (window <= 1) return input
        val out = FloatArray(input.size)
        var sum = 0f
        var count = 0
        for (i in input.indices) {
            sum += input[i]
            count++
            val drop = i - window
            if (drop >= 0) {
                sum -= input[drop]
                count--
            }
            out[i] = sum / count
        }
        return out
    }
}
