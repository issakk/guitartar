package com.guitartar.app.tab

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt

data class TempoInfo(
    val bpm: Double,
    val beatPeriodSec: Double,
    val beatOriginSec: Double,
)

object TempoEstimator {
    private const val DEFAULT_BPM = 100.0

    fun estimate(
        onsetEnvelope: FloatArray,
        frameRate: Double,
        firstNoteSec: Double? = null,
    ): TempoInfo {
        val n = onsetEnvelope.size
        if (n < (frameRate * 2).toInt()) {
            return TempoInfo(DEFAULT_BPM, 60.0 / DEFAULT_BPM, 0.0)
        }
        var mean = 0.0
        for (v in onsetEnvelope) mean += v
        mean /= n
        val env = FloatArray(n) { (onsetEnvelope[it] - mean).coerceAtLeast(0f) }

        val minLag = floor(frameRate * 60.0 / 180.0).toInt().coerceAtLeast(1)
        val maxLag = ceil(frameRate * 60.0 / 60.0).toInt().coerceAtMost(n - 1)
        if (maxLag <= minLag) {
            return TempoInfo(DEFAULT_BPM, 60.0 / DEFAULT_BPM, 0.0)
        }

        val scores = DoubleArray(maxLag + 1)
        for (lag in minLag..maxLag) {
            var sum = 0.0
            val limit = n - lag
            for (i in 0 until limit) sum += env[i].toDouble() * env[i + lag].toDouble()
            scores[lag] = sum / limit.toDouble()
        }

        var bestLag = minLag
        var bestScore = -1.0
        for (lag in minLag..maxLag) {
            val bpm = frameRate * 60.0 / lag
            val score = scores[lag] * tempoPrior(bpm)
            if (score > bestScore) {
                bestScore = score
                bestLag = lag
            }
        }

        var refinedLag = bestLag.toDouble()
        if (bestLag in (minLag + 1) until maxLag) {
            val a = scores[bestLag - 1]
            val b = scores[bestLag]
            val c = scores[bestLag + 1]
            val denom = a - 2 * b + c
            if (abs(denom) > 1e-12) {
                refinedLag += 0.5 * (a - c) / denom
            }
        }
        var bpm = frameRate * 60.0 / refinedLag.coerceAtLeast(1.0)
        while (bpm < 70.0) bpm *= 2.0
        while (bpm > 170.0) bpm /= 2.0
        val beatPeriod = 60.0 / bpm

        // Find the beat phase that lines up with the strongest onsets.
        val lagFrames = frameRate * beatPeriod
        var bestPhase = 0.0
        var bestPhaseScore = -1.0
        val steps = 24
        for (s in 0 until steps) {
            val phase = s.toDouble() / steps * lagFrames
            var sum = 0.0
            var pos = phase
            while (pos < n) {
                val idx = pos.roundToInt()
                if (idx in 0 until n) sum += env[idx].toDouble()
                pos += lagFrames
            }
            if (sum > bestPhaseScore) {
                bestPhaseScore = sum
                bestPhase = phase
            }
        }
        var originSec = bestPhase / frameRate
        if (firstNoteSec != null) {
            val shiftBeats = floor((firstNoteSec - originSec) / beatPeriod)
            originSec += shiftBeats * beatPeriod
            if (originSec > firstNoteSec + 1e-6) originSec -= beatPeriod
        }
        return TempoInfo(bpm, beatPeriod, originSec)
    }

    private fun tempoPrior(bpm: Double): Double {
        val center = 110.0
        val d = (bpm - center) / 50.0
        return 0.5 + 0.5 * exp(-0.5 * d * d)
    }
}
