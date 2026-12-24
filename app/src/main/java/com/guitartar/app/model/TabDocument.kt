package com.guitartar.app.model

data class TabDocument(
    val notes: List<TabNote>,
    val bpm: Double,
    val beatsPerBar: Int,
    val durationBeats: Double,
    val durationSec: Double,
    val beatOriginSec: Double,
    val quantized: Boolean,
)
