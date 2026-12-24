package com.guitartar.app.playback

import com.guitartar.app.model.TabDocument
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

object GuitarSynth {
    const val SAMPLE_RATE = 44100

    fun render(document: TabDocument): ShortArray {
        if (document.notes.isEmpty()) return ShortArray(0)
        val beatPeriod = 60.0 / document.bpm
        data class Event(val startSec: Double, val durSec: Double, val note: com.guitartar.app.model.TabNote)

        var maxEndSec = 0.0
        val events = document.notes.map { note ->
            val start = (document.beatOriginSec + note.startBeat * beatPeriod).coerceAtLeast(0.0)
            val dur = (note.durationBeats * beatPeriod).coerceAtLeast(0.08)
            maxEndSec = maxOf(maxEndSec, start + dur)
            Event(start, dur, note)
        }
        val totalSamples = ((maxEndSec + 1.2) * SAMPLE_RATE).roundToInt().coerceAtLeast(SAMPLE_RATE / 2)
        val mix = FloatArray(totalSamples)
        for (event in events) {
            val freq = 440.0 * 2.0.pow((event.note.midiPitch - 69) / 12.0)
            val startSample = (event.startSec * SAMPLE_RATE).roundToInt().coerceIn(0, totalSamples - 1)
            val durSamples = ((event.durSec + 0.8) * SAMPLE_RATE).roundToInt()
            addPluckedString(
                mix = mix,
                startSample = startSample,
                frequency = freq,
                durationSamples = durSamples,
                amplitude = event.note.amplitude.coerceIn(0.25f, 1f),
                pitchSeed = event.note.midiPitch,
            )
        }
        val out = ShortArray(totalSamples)
        var peak = 0f
        for (v in mix) {
            val a = abs(v)
            if (a > peak) peak = a
        }
        val norm = if (peak > 0.95f) 0.95f / peak else 1f
        for (i in out.indices) {
            val v = (mix[i] * norm * 0.85f).coerceIn(-1f, 1f)
            out[i] = (v * 32767f).roundToInt().toShort()
        }
        return out
    }

    private fun addPluckedString(
        mix: FloatArray,
        startSample: Int,
        frequency: Double,
        durationSamples: Int,
        amplitude: Float,
        pitchSeed: Int,
    ) {
        if (durationSamples <= 0 || startSample >= mix.size) return
        val n = (SAMPLE_RATE / frequency).roundToInt().coerceAtLeast(2)
        val rng = Random(pitchSeed * 7919 + 17)
        val ring = FloatArray(n) { rng.nextFloat() * 2f - 1f }
        // Soften the excitation noise.
        for (i in 1 until n) ring[i] = 0.5f * (ring[i] + ring[i - 1])
        var idx = 0
        val decay = 0.996f
        val attack = 24
        val total = minOf(durationSamples, mix.size - startSample)
        for (s in 0 until total) {
            val cur = ring[idx]
            val next = 0.5f * (ring[idx] + ring[(idx + 1) % n]) * decay
            ring[idx] = next
            idx = (idx + 1) % n
            val env = if (s < attack) s.toFloat() / attack else 1f
            val release = if (s > total - 2000) ((total - s).toFloat() / 2000f).coerceIn(0f, 1f) else 1f
            mix[startSample + s] += cur * amplitude * env * release * 0.45f
        }
    }
}
