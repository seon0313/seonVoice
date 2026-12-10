package com.seonvoice.core.dsp

import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

class LpcResult(val a: DoubleArray, val k: DoubleArray, val error: Double)

/** LPC·포먼트·Wakita 성도 단면적 (web: src/dsp/lpc.ts) */
object Lpc {
    fun autocorrelation(x: FloatArray, maxLag: Int): DoubleArray = DoubleArray(maxLag + 1) { lag ->
        var s = 0.0
        for (i in lag until x.size) s += x[i].toDouble() * x[i - lag]
        s
    }

    /** 자기상관법 + Levinson-Durbin. 부호 규약: A(z)의 i차 계수 = k_i */
    fun lpc(x: FloatArray, order: Int): LpcResult {
        val r = autocorrelation(x, order)
        r[0] *= 1 + 1e-9
        val a = DoubleArray(order + 1).also { it[0] = 1.0 }
        val k = DoubleArray(order)
        var err = r[0]
        if (err <= 0) return LpcResult(a, k, 0.0)
        for (i in 1..order) {
            var acc = r[i]
            for (j in 1 until i) acc += a[j] * r[i - j]
            val ki = -acc / err
            k[i - 1] = ki
            val tmp = a.copyOf()
            for (j in 1 until i) a[j] = tmp[j] + ki * tmp[i - j]
            a[i] = ki
            err *= 1 - ki * ki
            if (err <= 0) break
        }
        return LpcResult(a, k, err)
    }

    fun envelopeDb(a: DoubleArray, gain: Double, nfft: Int = 512): FloatArray {
        val re = DoubleArray(nfft)
        val im = DoubleArray(nfft)
        for (i in 0 until minOf(a.size, nfft)) re[i] = a[i]
        Fft.transform(re, im)
        val g = sqrt(max(gain, 1e-20))
        return FloatArray(nfft / 2) { (20 * log10(g / max(hypot(re[it], im[it]), 1e-12))).toFloat() }
    }

    fun formantsFromEnvelope(env: FloatArray, binHz: Double, minHz: Double = 90.0, maxHz: Double = Double.MAX_VALUE, max: Int = 5): List<Double> {
        val out = ArrayList<Double>()
        for (i in 1 until env.size - 1) {
            if (out.size >= max) break
            if (env[i] > env[i - 1] && env[i] >= env[i + 1]) {
                val (off, _) = Dsp.parabolicPeak(env[i - 1].toDouble(), env[i].toDouble(), env[i + 1].toDouble())
                val hz = (i + off) * binHz
                if (hz in minHz..maxHz) out.add(hz)
            }
        }
        return out
    }

    /**
     * Wakita(1973) 무손실 음향관: k[0..p-2] = 입술 쪽부터의 구간 경계, k[p-1] = 성문 끝 경계.
     * 반환 index 0 = 성문, 마지막 = 입술, 최대값 1로 정규화.
     */
    fun areaFunction(k: DoubleArray): FloatArray {
        val p = k.size
        val lipsToGlottis = DoubleArray(p)
        if (p == 0) return FloatArray(0)
        lipsToGlottis[0] = 1.0
        for (i in 0 until p - 1) {
            val ki = k[i].coerceIn(-0.999, 0.999)
            lipsToGlottis[i + 1] = lipsToGlottis[i] * ((1 - ki) / (1 + ki))
        }
        val areas = FloatArray(p) { lipsToGlottis[p - 1 - it].toFloat() }
        val maxA = areas.maxOrNull() ?: 0f
        if (maxA > 0) for (i in areas.indices) areas[i] /= maxA
        return areas
    }

    fun sectionsForLength(lengthM: Double, sampleRate: Double, soundSpeed: Double = 350.0): Int =
        max(2, (2 * lengthM * sampleRate / soundSpeed).roundToInt())
}
