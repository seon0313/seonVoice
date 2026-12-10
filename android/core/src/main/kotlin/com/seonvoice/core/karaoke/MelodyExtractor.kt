package com.seonvoice.core.karaoke

import com.seonvoice.core.dsp.Dsp
import com.seonvoice.core.dsp.Fft
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 오디오(원곡·멜로디 있는 반주)에서 주선율 자동 추출 (web: src/karaoke/extract.ts).
 * 배음−배음사이 salience → Viterbi 궤적 → 반음 분절.
 */
object MelodyExtractor {
    data class Options(
        val minHz: Double = 100.0,
        val maxHz: Double = 1000.0,
        val harmonics: Int = 8,
        val harmonicDecay: Double = 0.8,
        val jumpCost: Double = 0.02,
        val voicingRatio: Double = 0.35,
        val minNoteSec: Double = 0.12,
    )

    class Contour(val hop: Double, val midi: FloatArray)

    private const val CENTS_PER_BIN = 10

    fun contour(samples: FloatArray, sampleRate: Int, o: Options = Options(), progress: (Double) -> Unit = {}): Contour {
        val factor = maxOf(1, floor(sampleRate / 16000.0).toInt())
        val x = Dsp.decimate(samples, factor)
        val sr = sampleRate.toDouble() / factor
        val nfft = 2048
        val hopN = (sr * 0.01).roundToInt()
        val win = Dsp.hann(nfft)
        val nCand = floor(1200 * log2(o.maxHz / o.minHz) / CENTS_PER_BIN).toInt() + 1
        val candHz = DoubleArray(nCand) { o.minHz * 2.0.pow(it * CENTS_PER_BIN / 1200.0) }
        val nFrames = maxOf(0, (x.size - nfft) / hopN + 1)
        val sal = FloatArray(nFrames * nCand)
        val frameMax = FloatArray(nFrames)
        val re = DoubleArray(nfft)
        val im = DoubleArray(nfft)
        val mag = DoubleArray(nfft / 2)
        val binHz = sr / nfft
        fun peak(i: Int) = maxOf(if (i > 0) mag[i - 1] else 0.0, mag[i], mag[i + 1])

        for (f in 0 until nFrames) {
            val off = f * hopN
            for (i in 0 until nfft) { re[i] = (x[off + i] * win[i]).toDouble(); im[i] = 0.0 }
            Fft.transform(re, im)
            for (i in 0 until nfft / 2) mag[i] = sqrt(hypot(re[i], im[i]))
            var fm = 0f
            for (c in 0 until nCand) {
                var s = 0.0
                var w = 1.0
                for (h in 1..o.harmonics) {
                    val bi = (candHz[c] * h / binHz).roundToInt()
                    if (bi + 1 >= mag.size) break
                    val between = (candHz[c] * (h - 0.5) / binHz).roundToInt()
                    s += w * (peak(bi) - peak(between))
                    w *= o.harmonicDecay
                }
                val v = maxOf(0.0, s).toFloat()
                sal[f * nCand + c] = v
                if (v > fm) fm = v
            }
            frameMax[f] = fm
            if (f % 200 == 0) progress(0.8 * f / maxOf(1, nFrames))
        }

        val path = IntArray(nFrames)
        if (nFrames > 0) {
            val back = IntArray(nFrames * nCand)
            var prev = DoubleArray(nCand)
            var cur = DoubleArray(nCand)
            val arg = IntArray(nCand)
            fun local(f: Int, c: Int): Double {
                val m = frameMax[f]
                return -ln(1e-6 + if (m > 0) sal[f * nCand + c] / m else 0f)
            }
            for (c in 0 until nCand) prev[c] = local(0, c)
            for (f in 1 until nFrames) {
                for (c in 0 until nCand) { cur[c] = prev[c]; arg[c] = c }
                for (c in 1 until nCand) if (cur[c - 1] + o.jumpCost < cur[c]) { cur[c] = cur[c - 1] + o.jumpCost; arg[c] = arg[c - 1] }
                for (c in nCand - 2 downTo 0) if (cur[c + 1] + o.jumpCost < cur[c]) { cur[c] = cur[c + 1] + o.jumpCost; arg[c] = arg[c + 1] }
                for (c in 0 until nCand) { back[f * nCand + c] = arg[c]; cur[c] += local(f, c) }
                val t = prev; prev = cur; cur = t
            }
            var best = 0
            for (c in 1 until nCand) if (prev[c] < prev[best]) best = c
            for (f in nFrames - 1 downTo 0) {
                path[f] = best
                if (f > 0) best = back[f * nCand + best]
            }
        }
        val pathSal = FloatArray(nFrames) { sal[it * nCand + path[it]] }
        val sorted = pathSal.sortedArray()
        val ref = if (sorted.isEmpty()) 0f else sorted[(sorted.size * 0.9).toInt().coerceAtMost(sorted.size - 1)]
        val midi = FloatArray(nFrames) { f ->
            if (ref > 0 && pathSal[f] >= ref * o.voicingRatio) (12 * log2(candHz[path[f]] / 440) + 69).toFloat() else Float.NaN
        }
        progress(0.9)
        return Contour(hopN / sr, midi)
    }

    fun segment(contour: Contour, minNoteSec: Double = Options().minNoteSec): List<MelodyNote> {
        val m = contour.midi
        val n = m.size
        val smooth = FloatArray(n) { i ->
            if (m[i].isNaN()) Float.NaN else {
                val w = (maxOf(0, i - 5)..minOf(n - 1, i + 5)).map { m[it] }.filter { !it.isNaN() }.sorted()
                w[w.size / 2]
            }
        }
        val notes = ArrayList<MelodyNote>()
        var curStart = -1
        var curMidi = 0
        val values = ArrayList<Float>()
        fun close(endIdx: Int) {
            if (curStart < 0) return
            val med = values.sorted()[values.size / 2]
            val start = curStart * contour.hop
            val end = endIdx * contour.hop
            if (end - start >= minNoteSec) notes.add(MelodyNote(start, end, med.roundToInt()))
            curStart = -1
            values.clear()
        }
        for (i in 0 until n) {
            val v = smooth[i]
            if (v.isNaN()) { close(i); continue }
            if (curStart >= 0 && abs(v - curMidi) < 0.7f) values.add(v)
            else { close(i); curStart = i; curMidi = v.roundToInt(); values.add(v) }
        }
        close(n)
        val merged = ArrayList<MelodyNote>()
        for (note in notes.sortedNotes()) {
            val prev = merged.lastOrNull()
            if (prev != null && prev.midi == note.midi && note.start - prev.end < 0.06) merged[merged.size - 1] = prev.copy(end = note.end)
            else merged.add(note)
        }
        return merged
    }

    fun extract(samples: FloatArray, sampleRate: Int, title: String, o: Options = Options(), progress: (Double) -> Unit = {}): MelodyTrack {
        val notes = segment(contour(samples, sampleRate, o, progress), o.minNoteSec)
        progress(1.0)
        return MelodyTrack(title, notes, MelodySource.AUDIO)
    }
}
