package com.guitartar.app.model

data class TabNote(
    val midiPitch: Int,
    val string: Int, // 1 = high E, ..., 6 = low E
    val fret: Int,
    val startSec: Double,
    val endSec: Double,
    val startBeat: Double,
    val durationBeats: Double,
    val amplitude: Float,
)
