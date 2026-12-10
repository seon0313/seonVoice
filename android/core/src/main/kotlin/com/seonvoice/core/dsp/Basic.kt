package com.seonvoice.core.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** 기본 신호처리 유틸리티 (web: src/dsp/basic.ts 와 동일한 알고리즘) */
object Dsp {
    fun rms(x: FloatArray): Float {
        var s = 0.0
        for (v in x) s += v * v
        return sqrt(s / max(1, x.size)).toFloat()
    }

    fun toDb(amplitude: Float, floor: Float = -120f): Float =
        if (amplitude > 0f) max(floor, (20 * log10(amplitude.toDouble())).toFloat()) else floor

    private val hannCache = HashMap<Int, FloatArray>()
    fun hann(n: Int): FloatArray = synchronized(hannCache) {
        hannCache.getOrPut(n) { FloatArray(n) { i -> (0.5 - 0.5 * cos(2 * PI * i / (n - 1))).toFloat() } }
    }

    fun applyWindow(x: FloatArray, w: FloatArray): FloatArray = FloatArray(x.size) { x[it] * w[it] }

    fun preEmphasis(x: FloatArray, a: Float = 0.97f): FloatArray {
        val out = FloatArray(x.size)
        if (x.isEmpty()) return out
        out[0] = x[0]
        for (i in 1 until x.size) out[i] = x[i] - a * x[i - 1]
        return out
    }

    private val firCache = HashMap<Int, FloatArray>()
    private fun lowpass(factor: Int): FloatArray = synchronized(firCache) {
        firCache.getOrPut(factor) {
            val taps = 16 * factor + 1
            val fc = 0.45 / factor
            val m = (taps - 1) / 2.0
            val h = DoubleArray(taps) { i ->
                val t = i - m
                val sinc = if (t == 0.0) 2 * fc else sin(2 * PI * fc * t) / (PI * t)
                val win = 0.42 - 0.5 * cos(2 * PI * i / (taps - 1)) + 0.08 * cos(4 * PI * i / (taps - 1))
                sinc * win
            }
            val sum = h.sum()
            FloatArray(taps) { (h[it] / sum).toFloat() }
        }
    }

    /** factor배 다운샘플 (윈도우드 sinc 저역통과 후 솎아내기) */
    fun decimate(x: FloatArray, factor: Int): FloatArray {
        if (factor <= 1) return x
        val h = lowpass(factor)
        val m = (h.size - 1) / 2
        val outLen = x.size / factor
        return FloatArray(outLen) { o ->
            val c = o * factor
            var acc = 0f
            for (k in h.indices) {
                val idx = c + k - m
                if (idx >= 0 && idx < x.size) acc += h[k] * x[idx]
            }
            acc
        }
    }

    /** 극대값 주변 3점 포물선 보간 → (분수 오프셋, 값) */
    fun parabolicPeak(ym1: Double, y0: Double, yp1: Double): Pair<Double, Double> {
        val denom = ym1 - 2 * y0 + yp1
        if (abs(denom) < 1e-30) return 0.0 to y0
        val offset = 0.5 * (ym1 - yp1) / denom
        return offset to (y0 - 0.25 * (ym1 - yp1) * offset)
    }
}
