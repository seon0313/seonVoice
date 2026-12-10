package com.seonvoice.core.dsp

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sin

object Fft {
    /** 반복형 radix-2 FFT (in-place). n은 2의 거듭제곱 */
    fun transform(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        require(n and (n - 1) == 0) { "FFT size must be a power of two" }
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            val wr = cos(ang)
            val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1.0
                var ci = 0.0
                for (k in 0 until len / 2) {
                    val a = i + k
                    val b = a + len / 2
                    val tr = re[b] * cr - im[b] * ci
                    val ti = re[b] * ci + im[b] * cr
                    re[b] = re[a] - tr
                    im[b] = im[a] - ti
                    re[a] += tr
                    im[a] += ti
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }

    fun nextPow2(n: Int): Int = 1 shl ceil(ln(maxOf(1, n).toDouble()) / ln(2.0)).toInt()

    fun magnitudeSpectrum(x: FloatArray, n: Int = nextPow2(x.size)): DoubleArray {
        val re = DoubleArray(n)
        val im = DoubleArray(n)
        for (i in 0 until minOf(n, x.size)) re[i] = x[i].toDouble()
        transform(re, im)
        return DoubleArray(n / 2) { hypot(re[it], im[it]) }
    }
}
