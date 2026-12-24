package com.guitartar.app.tab

import com.guitartar.app.model.NoteEvent
import com.guitartar.app.model.TabDocument
import com.guitartar.app.model.TabNote
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

object FretboardAssigner {
    // Index 0 = string 1 (high E4), ..., index 5 = string 6 (low E2).
    private val OPEN_MIDI = intArrayOf(64, 59, 55, 50, 45, 40)
    private const val MAX_FRET = 20
    private const val MAX_FRET_SPAN = 4
    private const val SIXTEENTH = 0.25
    private const val ONSET_GROUP_SEC = 0.05
    private const val MAX_CANDIDATES_PER_GROUP = 32
    private const val MAX_COMBINATIONS = 2000

    private data class Position(val stringIndex: Int, val fret: Int) {
        val string: Int get() = stringIndex + 1
    }

    private data class Candidate(
        val notes: List<NoteEvent>,
        val positions: List<Position>,
        val handPos: Double,
        val internalCost: Double,
    )

    fun assign(
        notes: List<NoteEvent>,
        tempo: TempoInfo,
        quantize: Boolean,
        durationSec: Double,
        beatsPerBar: Int = 4,
    ): TabDocument {
        val beatPeriod = tempo.beatPeriodSec
        if (notes.isEmpty()) {
            val durationBeats = max(1.0, (durationSec - tempo.beatOriginSec) / beatPeriod)
            return TabDocument(
                notes = emptyList(),
                bpm = tempo.bpm,
                beatsPerBar = beatsPerBar,
                durationBeats = durationBeats,
                durationSec = durationSec,
                beatOriginSec = tempo.beatOriginSec,
                quantized = quantize,
            )
        }

        val sorted = notes.sortedWith(compareBy({ it.startSec }, { it.midiPitch }))
        val groups = ArrayList<MutableList<NoteEvent>>()
        for (note in sorted) {
            val last = groups.lastOrNull()
            if (last != null && abs(note.startSec - last[0].startSec) <= ONSET_GROUP_SEC) {
                last.add(note)
            } else {
                groups.add(mutableListOf(note))
            }
        }

        val candidatesPerGroup = groups.map { buildCandidates(it) }
        val groupCount = groups.size

        // DP over note groups.
        val dp = Array(groupCount) { DoubleArray(candidatesPerGroup[it].size) { Double.POSITIVE_INFINITY } }
        val prevChoice = Array(groupCount) { IntArray(candidatesPerGroup[it].size) { -1 } }
        for (ci in candidatesPerGroup[0].indices) {
            val c = candidatesPerGroup[0][ci]
            dp[0][ci] = c.internalCost + 0.02 * c.handPos
        }
        for (g in 1 until groupCount) {
            val gap = (groups[g][0].startSec - groups[g - 1][0].startSec).coerceAtLeast(0.0)
            val allowedShift = when {
                gap < 0.25 -> 1.0
                gap < 0.6 -> 2.5
                gap < 1.5 -> 4.0
                else -> 8.0
            }
            for (ci in candidatesPerGroup[g].indices) {
                val cur = candidatesPerGroup[g][ci]
                var bestCost = Double.POSITIVE_INFINITY
                var bestPrev = -1
                for (pi in candidatesPerGroup[g - 1].indices) {
                    val prev = candidatesPerGroup[g - 1][pi]
                    val shift = abs(cur.handPos - prev.handPos)
                    val shiftPenalty = max(0.0, shift - allowedShift) * 0.8 + shift * 0.08
                    val cost = dp[g - 1][pi] + shiftPenalty + cur.internalCost
                    if (cost < bestCost) {
                        bestCost = cost
                        bestPrev = pi
                    }
                }
                dp[g][ci] = bestCost
                prevChoice[g][ci] = bestPrev
            }
        }

        // Backtrack best candidate per group.
        var bestLast = 0
        var bestLastCost = Double.POSITIVE_INFINITY
        for (ci in candidatesPerGroup[groupCount - 1].indices) {
            if (dp[groupCount - 1][ci] < bestLastCost) {
                bestLastCost = dp[groupCount - 1][ci]
                bestLast = ci
            }
        }
        val chosen = IntArray(groupCount)
        chosen[groupCount - 1] = bestLast
        for (g in groupCount - 1 downTo 1) {
            chosen[g - 1] = prevChoice[g][chosen[g]].coerceAtLeast(0)
        }

        val tabNotes = ArrayList<TabNote>()
        for (g in 0 until groupCount) {
            val candidate = candidatesPerGroup[g][chosen[g]]
            for (idx in candidate.notes.indices) {
                val note = candidate.notes[idx]
                val pos = candidate.positions[idx]
                val startBeatRaw = (note.startSec - tempo.beatOriginSec) / beatPeriod
                val durationRaw = (note.endSec - note.startSec) / beatPeriod
                val startBeat: Double
                val durationBeats: Double
                if (quantize) {
                    startBeat = (startBeatRaw / SIXTEENTH).roundToInt() * SIXTEENTH
                    durationBeats = max(SIXTEENTH, (durationRaw / SIXTEENTH).roundToInt() * SIXTEENTH)
                } else {
                    startBeat = startBeatRaw
                    durationBeats = max(0.05, durationRaw)
                }
                tabNotes.add(
                    TabNote(
                        midiPitch = note.midiPitch,
                        string = pos.string,
                        fret = pos.fret,
                        startSec = note.startSec,
                        endSec = note.endSec,
                        startBeat = startBeat,
                        durationBeats = durationBeats,
                        amplitude = note.amplitude,
                    )
                )
            }
        }
        tabNotes.sortWith(compareBy({ it.startBeat }, { it.string }))

        val lastNoteEnd = tabNotes.maxOfOrNull { it.startBeat + it.durationBeats } ?: 0.0
        val audioBeats = (durationSec - tempo.beatOriginSec) / beatPeriod
        val durationBeats = max(lastNoteEnd, audioBeats).coerceAtLeast(1.0)

        return TabDocument(
            notes = tabNotes,
            bpm = tempo.bpm,
            beatsPerBar = beatsPerBar,
            durationBeats = durationBeats,
            durationSec = durationSec,
            beatOriginSec = tempo.beatOriginSec,
            quantized = quantize,
        )
    }

    private fun buildCandidates(group: List<NoteEvent>): List<Candidate> {
        // Deduplicate identical pitches within one onset group.
        val uniqueNotes = group.distinctBy { it.midiPitch }
        val optionsPerNote = uniqueNotes.map { optionsFor(it.midiPitch) }
        if (optionsPerNote.any { it.isEmpty() }) {
            // Should not happen after MIDI range filtering; fall back to closest playable string.
            val fallback = uniqueNotes.mapIndexed { idx, note ->
                listOf(fallbackPosition(note.midiPitch, idx))
            }
            return buildFallback(uniqueNotes, fallback)
        }

        val combos = ArrayList<Candidate>()
        val currentPositions = arrayOfNulls<Position>(uniqueNotes.size)
        var examined = 0
        fun dfs(index: Int) {
            if (examined >= MAX_COMBINATIONS) return
            if (index == uniqueNotes.size) {
                examined++
                val positions = currentPositions.map { it!! }
                if (positions.map { it.stringIndex }.toSet().size != positions.size) return
                val fretted = positions.map { it.fret }.filter { it > 0 }
                val span = if (fretted.isEmpty()) 0 else (fretted.maxOrNull()!! - fretted.minOrNull()!!)
                if (span > MAX_FRET_SPAN) return
                var internal = 0.0
                for (pos in positions) {
                    internal += pos.fret * 0.08
                    if (pos.fret == 0) internal -= 0.35
                }
                internal += span * 0.25
                val handPos = if (fretted.isEmpty()) 0.0 else fretted.average()
                combos.add(Candidate(uniqueNotes, positions, handPos, internal))
                return
            }
            for (pos in optionsPerNote[index]) {
                if (currentPositions.any { it != null && it.stringIndex == pos.stringIndex }) continue
                currentPositions[index] = pos
                dfs(index + 1)
                currentPositions[index] = null
            }
        }
        dfs(0)
        if (combos.isEmpty()) {
            val fallback = uniqueNotes.mapIndexed { idx, note -> listOf(fallbackPosition(note.midiPitch, idx)) }
            return buildFallback(uniqueNotes, fallback)
        }
        return combos.sortedBy { it.internalCost }.take(MAX_CANDIDATES_PER_GROUP)
    }

    private fun buildFallback(notes: List<NoteEvent>, options: List<List<Position>>): List<Candidate> {
        val positions = notes.indices.map { options[it].first() }
        val fretted = positions.map { it.fret }.filter { it > 0 }
        val internal = positions.sumOf { it.fret * 0.08 }
        val handPos = if (fretted.isEmpty()) 0.0 else fretted.average()
        return listOf(Candidate(notes, positions, handPos, internal))
    }

    private fun optionsFor(midi: Int): List<Position> {
        val result = ArrayList<Position>(6)
        for (stringIndex in 0 until 6) {
            val fret = midi - OPEN_MIDI[stringIndex]
            if (fret in 0..MAX_FRET) result.add(Position(stringIndex, fret))
        }
        return result
    }

    private fun fallbackPosition(midi: Int, index: Int): Position {
        var bestString = 0
        var bestFret = 0
        var bestDistance = Int.MAX_VALUE
        for (stringIndex in 0 until 6) {
            val fret = (midi - OPEN_MIDI[stringIndex]).coerceIn(0, MAX_FRET)
            val distance = abs(midi - (OPEN_MIDI[stringIndex] + fret))
            if (distance < bestDistance) {
                bestDistance = distance
                bestString = stringIndex
                bestFret = fret
            }
        }
        // Avoid duplicate strings in a fallback chord when possible.
        val shifted = (bestString + index) % 6
        return Position(shifted, (midi - OPEN_MIDI[shifted]).coerceIn(0, MAX_FRET))
    }
}
