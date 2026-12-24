package com.guitartar.app.model

data class NoteEvent(
    val midiPitch: Int,
    val startSec: Double,
    val endSec: Double,
    val amplitude: Float,
) {
    val durationSec: Double get() = (endSec - startSec).coerceAtLeast(0.0)
}
