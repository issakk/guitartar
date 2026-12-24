package com.guitartar.app.transcription

import com.guitartar.app.model.NoteEvent

object NoteDecoder {
    const val N_FREQ = 88
    private const val ONSET_THRESHOLD = 0.5f
    private const val FRAME_THRESHOLD = 0.3f
    private const val MIN_NOTE_LEN_FRAMES = 11
    private const val ENERGY_TOL = 11
    private const val MIDI_OFFSET = 21
    private const val MAX_FREQ_IDX = 87
    private const val MIN_GUITAR_MIDI = 40 // E2
    private const val MAX_GUITAR_MIDI = 88 // E6

    private data class OnsetPeak(val frame: Int, val pitchIdx: Int)

    fun decode(
        noteFrames: Array<FloatArray>,
        onsetFrames: Array<FloatArray>,
        frameToTimeSec: (Int) -> Double,
    ): List<NoteEvent> {
        val nFrames = noteFrames.size
        if (nFrames < 3) return emptyList()
        val frames = noteFrames
        val onsets = Array(nFrames) { onsetFrames[it].copyOf() }

        // Add onsets inferred from large frame-to-frame increases (n_diff = 2).
        val frameDiff = Array(nFrames) { FloatArray(N_FREQ) }
        var maxOnset = 0f
        var maxDiff = 0f
        for (t in 0 until nFrames) {
            for (p in 0 until N_FREQ) {
                val v = onsets[t][p]
                if (v > maxOnset) maxOnset = v
                if (t >= 2) {
                    val d1 = frames[t][p] - frames[t - 1][p]
                    val d2 = frames[t][p] - frames[t - 2][p]
                    val d = minOf(d1, d2)
                    if (d > 0f) {
                        frameDiff[t][p] = d
                        if (d > maxDiff) maxDiff = d
                    }
                }
            }
        }
        if (maxDiff > 0f && maxOnset > 0f) {
            val scale = maxOnset / maxDiff
            for (t in 2 until nFrames) {
                for (p in 0 until N_FREQ) {
                    val d = frameDiff[t][p] * scale
                    if (d > onsets[t][p]) onsets[t][p] = d
                }
            }
        }

        // Local maxima along time with strict greater on both sides (argrelmax mode='clip').
        val peaks = ArrayList<OnsetPeak>()
        for (t in 1 until nFrames - 1) {
            for (p in 0 until N_FREQ) {
                val v = onsets[t][p]
                if (v >= ONSET_THRESHOLD && v > onsets[t - 1][p] && v > onsets[t + 1][p]) {
                    peaks.add(OnsetPeak(t, p))
                }
            }
        }
        // Upstream reverses np.where order: descending time, and descending pitch within a frame.
        peaks.reverse()

        val remaining = Array(nFrames) { frames[it].copyOf() }
        val results = ArrayList<NoteEvent>()

        for (peak in peaks) {
            val start = peak.frame
            val f = peak.pitchIdx
            if (start >= nFrames - 1) continue
            var i = start + 1
            var k = 0
            while (i < nFrames - 1 && k < ENERGY_TOL) {
                if (remaining[i][f] < FRAME_THRESHOLD) k++ else k = 0
                i++
            }
            i -= k
            if (i - start <= MIN_NOTE_LEN_FRAMES) continue
            for (t in start until i) {
                remaining[t][f] = 0f
                if (f < MAX_FREQ_IDX) remaining[t][f + 1] = 0f
                if (f > 0) remaining[t][f - 1] = 0f
            }
            var amp = 0f
            for (t in start until i) amp += frames[t][f]
            amp /= (i - start).toFloat()
            addNote(results, start, i, f, amp, frameToTimeSec)
        }

        // Melodia trick: pick up leftover energy peaks.
        while (true) {
            var maxVal = FRAME_THRESHOLD
            var iMid = -1
            var pf = -1
            for (t in 0 until nFrames) {
                val row = remaining[t]
                for (p in 0 until N_FREQ) {
                    if (row[p] > maxVal) {
                        maxVal = row[p]
                        iMid = t
                        pf = p
                    }
                }
            }
            if (iMid < 0) break
            remaining[iMid][pf] = 0f

            // Forward pass
            var i = iMid + 1
            var k = 0
            while (i < nFrames - 1 && k < ENERGY_TOL) {
                if (remaining[i][pf] < FRAME_THRESHOLD) k++ else k = 0
                remaining[i][pf] = 0f
                if (pf < MAX_FREQ_IDX) remaining[i][pf + 1] = 0f
                if (pf > 0) remaining[i][pf - 1] = 0f
                i++
            }
            val iEnd = i - 1 - k

            // Backward pass
            i = iMid - 1
            k = 0
            while (i > 0 && k < ENERGY_TOL) {
                if (remaining[i][pf] < FRAME_THRESHOLD) k++ else k = 0
                remaining[i][pf] = 0f
                if (pf < MAX_FREQ_IDX) remaining[i][pf + 1] = 0f
                if (pf > 0) remaining[i][pf - 1] = 0f
                i--
            }
            val iStart = (i + 1 + k).coerceAtLeast(0)
            val iEndSafe = iEnd.coerceAtMost(nFrames - 1)
            if (iEndSafe - iStart <= MIN_NOTE_LEN_FRAMES) continue
            var amp = 0f
            for (t in iStart until iEndSafe) amp += frames[t][pf]
            amp /= (iEndSafe - iStart).toFloat()
            addNote(results, iStart, iEndSafe, pf, amp, frameToTimeSec)
        }

        return results.sortedWith(compareBy({ it.startSec }, { it.midiPitch }))
    }

    private fun addNote(
        results: MutableList<NoteEvent>,
        startFrame: Int,
        endFrame: Int,
        pitchIdx: Int,
        amplitude: Float,
        frameToTimeSec: (Int) -> Double,
    ) {
        val midi = pitchIdx + MIDI_OFFSET
        if (midi < MIN_GUITAR_MIDI || midi > MAX_GUITAR_MIDI) return
        val startSec = frameToTimeSec(startFrame).coerceAtLeast(0.0)
        val endSec = frameToTimeSec(endFrame).coerceAtLeast(startSec)
        results.add(NoteEvent(midi, startSec, endSec, amplitude))
    }
}
