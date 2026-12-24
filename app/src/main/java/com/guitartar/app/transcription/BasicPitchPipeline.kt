package com.guitartar.app.transcription

import com.guitartar.app.model.NoteEvent
import kotlin.math.floor
import kotlin.math.min

data class TranscriptionResult(
    val notes: List<NoteEvent>,
    val onsetEnvelope: FloatArray,
    val frameRate: Double,
    val durationSec: Double,
)

class BasicPitchPipeline(modelBytes: ByteArray) : java.io.Closeable {
    private val model = BasicPitchModel(modelBytes)

    fun transcribe(audio: FloatArray, onProgress: (Float) -> Unit = {}): TranscriptionResult {
        val originalLength = audio.size
        if (originalLength == 0) {
            return TranscriptionResult(emptyList(), FloatArray(0), FRAME_RATE, 0.0)
        }

        // Matches upstream get_audio_input: prepend half the overlap.
        val padded = FloatArray(originalLength + OVERLAP_SAMPLES / 2)
        audio.copyInto(padded, OVERLAP_SAMPLES / 2)

        val windows = ((padded.size - 1) / HOP_SAMPLES) + 1
        val noteFrames = ArrayList<FloatArray>(windows * FRAMES_PER_WINDOW)
        val onsetFrames = ArrayList<FloatArray>(windows * FRAMES_PER_WINDOW)

        var windowStart = 0
        var windowIndex = 0
        while (windowStart < padded.size) {
            val window = FloatArray(WINDOW_SAMPLES)
            val copyLen = min(WINDOW_SAMPLES, padded.size - windowStart)
            padded.copyInto(window, 0, windowStart, windowStart + copyLen)
            val output = model.run(window)
            // Remove half of the overlapping frames from both ends.
            val firstKept = OVERLAPPING_FRAMES / 2
            val lastKeptExclusive = WINDOW_FRAMES - OVERLAPPING_FRAMES / 2
            for (f in firstKept until lastKeptExclusive) {
                noteFrames.add(output.note[f])
                onsetFrames.add(output.onset[f])
            }
            windowStart += HOP_SAMPLES
            windowIndex++
            onProgress((windowIndex.toFloat() / windows.toFloat()).coerceIn(0f, 1f))
        }

        // Trim to expected frames, matching upstream unwrap_output.
        val expectedFrames = floor(
            (originalLength.toDouble() / HOP_SAMPLES.toDouble()) *
                (WINDOW_FRAMES - OVERLAPPING_FRAMES).toDouble()
        ).toInt()
        val frameCount = min(expectedFrames, noteFrames.size).coerceAtLeast(0)
        if (frameCount == 0) {
            return TranscriptionResult(emptyList(), FloatArray(0), FRAME_RATE, originalLength.toDouble() / SAMPLE_RATE)
        }
        val notesArr = Array(frameCount) { noteFrames[it] }
        val onsetsArr = Array(frameCount) { onsetFrames[it] }

        val notes = NoteDecoder.decode(
            noteFrames = notesArr,
            onsetFrames = onsetsArr,
            frameToTimeSec = ::frameToTimeSec,
        )

        val envelope = FloatArray(frameCount)
        for (t in 0 until frameCount) {
            var sum = 0f
            for (p in 0 until NoteDecoder.N_FREQ) sum += onsetsArr[t][p]
            envelope[t] = sum
        }
        var maxEnv = 0f
        for (v in envelope) if (v > maxEnv) maxEnv = v
        if (maxEnv > 0f) {
            for (i in envelope.indices) envelope[i] /= maxEnv
        }

        return TranscriptionResult(
            notes = notes,
            onsetEnvelope = envelope,
            frameRate = FRAME_RATE,
            durationSec = originalLength.toDouble() / SAMPLE_RATE,
        )
    }

    private fun frameToTimeSec(frame: Int): Double {
        val originalTime = frame.toDouble() * FFT_HOP / SAMPLE_RATE
        val windowNumber = floor(frame.toDouble() / WINDOW_FRAMES).toInt()
        return originalTime - WINDOW_TIME_OFFSET_SEC * windowNumber
    }

    override fun close() {
        model.close()
    }

    companion object {
        const val SAMPLE_RATE = 22050
        const val FFT_HOP = 256
        const val WINDOW_FRAMES = 172
        const val WINDOW_SAMPLES = SAMPLE_RATE * 2 - FFT_HOP
        const val OVERLAPPING_FRAMES = 30
        const val OVERLAP_SAMPLES = OVERLAPPING_FRAMES * FFT_HOP
        const val HOP_SAMPLES = WINDOW_SAMPLES - OVERLAP_SAMPLES
        const val FRAME_RATE = 86.0
        const val FRAMES_PER_WINDOW = WINDOW_FRAMES - OVERLAPPING_FRAMES
        val WINDOW_TIME_OFFSET_SEC: Double =
            (FFT_HOP.toDouble() / SAMPLE_RATE) * (WINDOW_FRAMES.toDouble() - WINDOW_SAMPLES.toDouble() / FFT_HOP) +
                0.0018
    }
}
