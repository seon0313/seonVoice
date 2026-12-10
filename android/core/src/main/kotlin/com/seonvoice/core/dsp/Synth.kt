package com.seonvoice.core.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** 소스-필터 모음 합성기 (테스트·데모용, web: src/dsp/synth.ts) */
object Synth {
    val VOWELS = mapOf(
        'a' to doubleArrayOf(730.0, 1090.0, 2440.0, 3400.0),
        'i' to doubleArrayOf(270.0, 2290.0, 3010.0, 3700.0),
        'u' to doubleArrayOf(300.0, 870.0, 2240.0, 3300.0),
        'e' to doubleArrayOf(530.0, 1840.0, 2480.0, 3500.0),
        'o' to doubleArrayOf(570.0, 840.0, 2410.0, 3300.0),
    )

    fun vowel(
        f0: Double, formants: DoubleArray, sampleRate: Double, seconds: Double,
        openQuotient: Double = 0.6, vibratoHz: Double = 0.0, vibratoCents: Double = 50.0,
    ): FloatArray {
        val n = (seconds * sampleRate).roundToInt()
        val tp = openQuotient * 0.66
        var y = DoubleArray(n)
        var phase = 0.0
        var prevG = 0.0
        for (i in 0 until n) {
            val t = i / sampleRate
            val vib = if (vibratoHz > 0) 2.0.pow(vibratoCents / 1200 * sin(2 * PI * vibratoHz * t)) else 1.0
            phase += f0 * vib / sampleRate
            phase -= floor(phase)
            val g = when {
                phase < tp -> 0.5 * (1 - cos(PI * phase / tp))
                phase < openQuotient -> cos(PI / 2 * ((phase - tp) / (openQuotient - tp)))
                else -> 0.0
            }
            y[i] = if (i > 0) g - prevG else 0.0
            prevG = g
        }
        formants.forEachIndexed { idx, f ->
            val bw = 60.0 + 20 * idx
            val r = exp(-PI * bw / sampleRate)
            val c = 2 * r * cos(2 * PI * f / sampleRate)
            val d = -r * r
            val gain = 1 - c - d
            val out = DoubleArray(n)
            for (i in 0 until n) out[i] = gain * y[i] + c * (if (i > 0) out[i - 1] else 0.0) + d * (if (i > 1) out[i - 2] else 0.0)
            y = out
        }
        val peak = y.maxOfOrNull { abs(it) }?.takeIf { it > 0 } ?: 1.0
        return FloatArray(n) { (0.5 * y[it] / peak).toFloat() }
    }
}
