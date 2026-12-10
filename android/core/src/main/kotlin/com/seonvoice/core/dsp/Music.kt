package com.seonvoice.core.dsp

import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

object Music {
    private val NAMES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    fun hzToMidi(hz: Double, a4: Double = 440.0): Double = 69 + 12 * log2(hz / a4)
    fun midiToHz(midi: Double, a4: Double = 440.0): Double = a4 * 2.0.pow((midi - 69) / 12)

    fun midiToName(midi: Int): String = "${NAMES[((midi % 12) + 12) % 12]}${floor(midi / 12.0).toInt() - 1}"

    data class Nearest(val midi: Int, val name: String, val cents: Double)

    fun nearestNote(hz: Double, a4: Double = 440.0): Nearest {
        val exact = hzToMidi(hz, a4)
        val m = exact.roundToInt()
        return Nearest(m, midiToName(m), (exact - m) * 100)
    }
}
