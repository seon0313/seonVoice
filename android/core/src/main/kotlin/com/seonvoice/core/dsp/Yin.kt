package com.seonvoice.core.dsp

import kotlin.math.ceil
import kotlin.math.floor

data class YinResult(val f0: Double, val confidence: Double)

/** YIN 기본주파수 추정 (de Cheveigné & Kawahara 2002) */
object Yin {
    fun estimate(x: FloatArray, sampleRate: Double, minHz: Double, maxHz: Double, threshold: Double): YinResult {
        val tauMin = maxOf(2, floor(sampleRate / maxHz).toInt())
        val tauMax = minOf(x.size / 2, ceil(sampleRate / minHz).toInt())
        val w = x.size - tauMax
        if (tauMax <= tauMin || w <= 0) return YinResult(Double.NaN, 0.0)
        val d = DoubleArray(tauMax + 1)
        d[0] = 1.0
        var running = 0.0
        for (tau in 1..tauMax) {
            var s = 0.0
            for (i in 0 until w) {
                val diff = (x[i] - x[i + tau]).toDouble()
                s += diff * diff
            }
            running += s
            d[tau] = if (running > 0) s * tau / running else 1.0
        }
        var best = -1
        var tau = tauMin
        while (tau <= tauMax) {
            if (d[tau] < threshold) {
                while (tau + 1 <= tauMax && d[tau + 1] < d[tau]) tau++
                best = tau
                break
            }
            tau++
        }
        if (best < 0) {
            var minVal = Double.MAX_VALUE
            for (t in tauMin..tauMax) if (d[t] < minVal) { minVal = d[t]; best = t }
        }
        var refined = best.toDouble()
        var v = d[best]
        if (best > tauMin && best < tauMax) {
            val (off, value) = Dsp.parabolicPeak(d[best - 1], d[best], d[best + 1])
            refined = best + off
            v = value
        }
        return YinResult(sampleRate / refined, (1 - v).coerceIn(0.0, 1.0))
    }
}
