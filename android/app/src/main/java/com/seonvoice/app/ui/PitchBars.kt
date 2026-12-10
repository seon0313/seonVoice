package com.seonvoice.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.seonvoice.app.karaoke.TrailPoint
import com.seonvoice.core.dsp.Music
import com.seonvoice.core.karaoke.Guidance
import com.seonvoice.core.karaoke.GuidanceState
import com.seonvoice.core.karaoke.MelodyTrack

/**
 * 노래방 음정 막대: 오른쪽에서 흘러오는 가이드 음 + 내 음정 궤적 (web: src/viz/karaoke.ts).
 * 현재 위치선은 왼쪽 30% 지점, 세로 범위 16반음.
 */
@Composable
fun PitchBars(
    track: MelodyTrack?,
    transpose: Int,
    guidance: Guidance?,
    trail: List<TrailPoint>,
    time: () -> Double,
    modifier: Modifier = Modifier,
    pastSec: Double = 2.5,
    futureSec: Double = 5.0,
) {
    val now by produceState(0.0) { while (true) withFrameNanos { value = time() } }
    val center = remember { mutableDoubleStateOf(64.0) }
    val measurer = rememberTextMeasurer()
    Canvas(modifier) {
        drawRect(Palette.panel)
        val t = now
        val nowX = size.width * 0.3f
        val pxPerSec = (size.width - nowX) / futureSec
        fun x(time: Double) = (nowX + (time - t) * pxPerSec).toFloat()

        val visible = track?.notesBetween(t - pastSec, t + futureSec).orEmpty()
        if (visible.isNotEmpty()) {
            val want = (visible.minOf { it.midi } + visible.maxOf { it.midi }) / 2.0 + transpose
            center.doubleValue += (want - center.doubleValue) * 0.04
        } else if (guidance?.displayMidi?.isFinite() == true) {
            center.doubleValue += (guidance.displayMidi - center.doubleValue) * 0.04
        }
        val range = 16.0
        val lo = center.doubleValue - range / 2
        fun y(m: Double) = (size.height - (m - lo) / range * size.height).toFloat()
        val rowH = size.height / range.toFloat()

        for (m in kotlin.math.ceil(lo).toInt()..(lo + range).toInt()) {
            val yy = y(m.toDouble())
            drawLine(if (((m % 12) + 12) % 12 == 0) Palette.gridStrong else Palette.grid, Offset(0f, yy), Offset(size.width, yy))
            label(measurer, Music.midiToName(m), Offset(6f, yy - 16f), 10)
        }

        for (n in visible) {
            val m = (n.midi + transpose).toDouble()
            val active = guidance?.target?.let { kotlin.math.abs(it.start - n.start) < 1e-6 } == true
            val color = when {
                active && guidance?.state == GuidanceState.OK -> Palette.good
                active -> Palette.accent
                n.end < t -> Palette.barPast
                else -> Palette.barFuture
            }
            val x0 = x(n.start)
            drawRoundRect(color, Offset(x0, y(m) - rowH * 0.38f), Size(maxOf(4f, x(n.end) - x0 - 3f), rowH * 0.76f), CornerRadius(8f))
        }

        for (i in 1 until trail.size) {
            val a = trail[i - 1]
            val b = trail[i]
            if (b.t - a.t > 0.12) continue
            drawLine(if (b.ok) Palette.good else Palette.warn, Offset(x(a.t), y(a.midi)), Offset(x(b.t), y(b.midi)), strokeWidth = 7f, cap = StrokeCap.Round)
        }
        drawLine(Palette.textStrong, Offset(nowX, 0f), Offset(nowX, size.height), strokeWidth = 2f)
        if (guidance?.displayMidi?.isFinite() == true) {
            drawCircle(if (guidance.state == GuidanceState.OK) Palette.good else Palette.warn, 14f, Offset(nowX, y(guidance.displayMidi)))
        }
    }
}

private fun DrawScope.label(measurer: TextMeasurer, text: String, at: Offset, sizeSp: Int) {
    drawText(measurer, text, at, TextStyle(color = Palette.text, fontSize = sizeSp.sp))
}
