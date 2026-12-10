package com.seonvoice.core.analysis

import com.seonvoice.core.dsp.Dsp
import com.seonvoice.core.dsp.Lpc
import com.seonvoice.core.dsp.Music
import com.seonvoice.core.dsp.Yin
import kotlin.math.floor
import kotlin.math.roundToInt

data class Pitch(
    val voiced: Boolean,
    val f0: Double,
    val confidence: Double,
    val midi: Int,
    val cents: Double,
    val note: String,
) {
    /** 센트를 포함한 실수 MIDI */
    val midiFloat: Double get() = midi + cents / 100

    companion object {
        val UNVOICED = Pitch(false, Double.NaN, 0.0, 0, Double.NaN, "")
    }
}

data class VoiceFeatures(
    val timeSec: Double,
    val levelDb: Float,
    val pitch: Pitch,
    /** Hz, 낮은 순 (무성이면 빈 목록) */
    val formants: List<Double>,
    /** 성도 단면적 (성문→입술, 최대 1). 무성이면 null */
    val vocalTract: FloatArray?,
)

data class AnalyzerOptions(
    val minHz: Double = 60.0,
    val maxHz: Double = 1400.0,
    val yinThreshold: Double = 0.15,
    val minConfidence: Double = 0.75,
    val gateDb: Float = -50f,
    val a4: Double = 440.0,
    val formantRate: Double = 11025.0,
    val formantWindowSec: Double = 0.03,
    val tractLengthCm: Double = 17.0,
    val tractSmoothing: Float = 0.6f,
)

/**
 * 웹 파이프라인(level → pitch → formants → vocalTract)과 같은 계산을 한 번에 수행한다.
 * 상태(성도 평활)가 있으므로 스트림마다 인스턴스를 하나씩 쓴다.
 */
class VoiceAnalyzer(var options: AnalyzerOptions = AnalyzerOptions()) {
    private var smoothedTract: FloatArray? = null

    fun analyze(samples: FloatArray, sampleRate: Int, timeSec: Double): VoiceFeatures {
        val o = options
        val level = Dsp.toDb(Dsp.rms(samples))
        val pitch = pitch(samples, sampleRate, level)
        if (!pitch.voiced) return VoiceFeatures(timeSec, level, pitch, emptyList(), smoothedTract?.copyOf())

        val factor = maxOf(1, (sampleRate / o.formantRate).roundToInt())
        val sr = sampleRate.toDouble() / factor
        val n = minOf(samples.size, (o.formantWindowSec * sampleRate).roundToInt())
        val seg = samples.copyOfRange(samples.size - n, samples.size)
        val x = Dsp.decimate(seg, factor)
        val xw = Dsp.applyWindow(Dsp.preEmphasis(x), Dsp.hann(x.size))
        val order = (2 + sr / 1000).roundToInt()
        val res = Lpc.lpc(xw, order)
        val env = Lpc.envelopeDb(res.a, res.error, 512)
        val formants = Lpc.formantsFromEnvelope(env, sr / 512, maxHz = sr / 2 - 100)

        val sections = Lpc.sectionsForLength(o.tractLengthCm / 100, sr)
        val areas = Lpc.areaFunction(Lpc.lpc(xw, sections).k)
        val prev = smoothedTract
        smoothedTract = if (prev == null || prev.size != areas.size) areas else
            FloatArray(areas.size) { o.tractSmoothing * prev[it] + (1 - o.tractSmoothing) * areas[it] }
        return VoiceFeatures(timeSec, level, pitch, formants, smoothedTract?.copyOf())
    }

    private fun pitch(samples: FloatArray, sampleRate: Int, levelDb: Float): Pitch {
        val o = options
        val factor = maxOf(1, floor(sampleRate / 22000.0).toInt())
        val x = Dsp.decimate(samples, factor)
        val r = Yin.estimate(x, sampleRate.toDouble() / factor, o.minHz, o.maxHz, o.yinThreshold)
        val voiced = levelDb >= o.gateDb && r.confidence >= o.minConfidence && r.f0.isFinite() && r.f0 in o.minHz..o.maxHz
        if (!voiced) return Pitch.UNVOICED.copy(confidence = r.confidence)
        val n = Music.nearestNote(r.f0, o.a4)
        return Pitch(true, r.f0, r.confidence, n.midi, n.cents, n.name)
    }

    fun reset() {
        smoothedTract = null
    }
}
