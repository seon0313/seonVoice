package com.seonvoice.core.karaoke

import com.seonvoice.core.analysis.Pitch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

enum class GuidanceState { UP, DOWN, OK, SILENT, REST }

data class Guidance(
    val state: GuidanceState,
    /** 목표 대비 편차 (cent, 평활). 양수 = 높게 부름 */
    val diffCents: Double,
    /** 키 조절 반영된 목표 음 */
    val target: MelodyNote?,
    /** 그릴 사용자 음정 (옥타브 자유면 목표 옥타브로 옮긴 값) */
    val displayMidi: Double,
    val score: Int,
)

data class CoachOptions(
    val transpose: Int = 0,
    val octaveFree: Boolean = true,
    val okCents: Double = 35.0,
    val latency: Double = 0.12,
    val smoothingSec: Double = 0.08,
)

/** 실시간 음정 코치 (web: src/karaoke/coach.ts) */
class KaraokeCoach(var track: MelodyTrack? = null, var options: CoachOptions = CoachOptions()) {
    private var smoothed = Double.NaN
    private var lastTime = Double.NaN
    private var hitTime = 0.0
    private var judgedTime = 0.0

    val score: Int get() = if (judgedTime > 0) (100 * hitTime / judgedTime).roundToInt() else 0

    fun update(time: Double, pitch: Pitch?): Guidance {
        val o = options
        val dt = if (lastTime.isFinite()) (time - lastTime).coerceIn(0.0, 0.2) else 0.0
        lastTime = time
        val target = track?.noteAt(time - o.latency)?.let { it.copy(midi = it.midi + o.transpose) }

        if (pitch == null || !pitch.voiced) {
            smoothed = Double.NaN
            if (target != null) judgedTime += dt
            return Guidance(if (target != null) GuidanceState.SILENT else GuidanceState.REST, Double.NaN, target, Double.NaN, score)
        }
        val sung = pitch.midiFloat
        if (target == null) {
            smoothed = Double.NaN
            return Guidance(GuidanceState.REST, Double.NaN, null, sung, score)
        }
        var diff = sung - target.midi
        if (o.octaveFree) diff -= 12 * Math.round(diff / 12).toDouble()
        val alpha = if (o.smoothingSec > 0 && dt > 0) 1 - exp(-dt / o.smoothingSec) else 1.0
        smoothed = if (smoothed.isNaN() || abs(diff - smoothed) > 3) diff else smoothed + alpha * (diff - smoothed)
        val cents = smoothed * 100
        val ok = abs(cents) <= o.okCents
        judgedTime += dt
        if (ok) hitTime += dt
        val state = when {
            ok -> GuidanceState.OK
            cents < 0 -> GuidanceState.UP
            else -> GuidanceState.DOWN
        }
        return Guidance(state, cents, target, target.midi + smoothed, score)
    }

    fun reset() {
        smoothed = Double.NaN
        lastTime = Double.NaN
        hitTime = 0.0
        judgedTime = 0.0
    }
}
