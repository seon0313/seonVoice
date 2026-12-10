package com.seonvoice.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seonvoice.core.analysis.VoiceFeatures
import kotlin.math.log10
import kotlin.math.roundToInt

/** 발성 분석 탭: 튜너 + 음정 기록 + 포먼트 + 성도 모양 */
@Composable
fun VoiceScreen(features: VoiceFeatures?, micOn: Boolean, onStart: (Double) -> Unit, onStop: () -> Unit) {
    var tractCm by remember { mutableDoubleStateOf(17.0) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (micOn) OutlinedButton(onClick = onStop) { Text("■ 정지") }
            else Button(onClick = { onStart(tractCm) }) { Text("🎙 마이크 시작") }
            listOf("남" to 17.0, "여" to 14.5, "아동" to 12.0).forEach { (label, cm) ->
                FilterChip(selected = tractCm == cm, onClick = { tractCm = cm; if (micOn) onStart(cm) }, label = { Text("$label ${cm}cm") })
            }
        }
        Tuner(features)
        PitchHistory(features)
        Panel("성도 모양 (추정) — 왼쪽 성문 · 오른쪽 입술") { VocalTract(features?.vocalTract) }
        val f = features?.formants.orEmpty()
        Text(
            if (f.size >= 2) "포먼트  " + f.take(4).mapIndexed { i, hz -> "F${i + 1} ${hz.roundToInt()}Hz" }.joinToString("  ") else "포먼트  — (모음을 길게 발성해 보세요)",
            color = Palette.text,
        )
        Text("성도 모양은 소리로부터 역추정한 근사치이며 의료적 진단 용도가 아닙니다.", color = Palette.text, fontSize = 12.sp)
    }
}

@Composable
private fun Panel(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = Palette.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@Composable
private fun Tuner(features: VoiceFeatures?) {
    val p = features?.pitch
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (p?.voiced == true) p.note else "—",
            fontSize = 72.sp,
            fontWeight = FontWeight.Bold,
            color = if (p?.voiced == true) centsColor(p.cents) else Palette.gridStrong,
        )
        Text(
            if (p?.voiced == true) "%.1f Hz   %+.0f cent".format(p.f0, p.cents) else "소리를 내 보세요",
            color = Palette.textStrong,
        )
        Canvas(Modifier.fillMaxWidth().height(36.dp).padding(top = 8.dp)) {
            val cx = size.width / 2
            val half = size.width * 0.45f
            drawRect(Palette.good.copy(alpha = 0.15f), Offset(cx - half * 0.2f, 0f), androidx.compose.ui.geometry.Size(half * 0.4f, size.height))
            for (c in -50..50 step 10) {
                val x = cx + c / 50f * half
                drawLine(Palette.gridStrong, Offset(x, size.height * (if (c % 50 == 0) 0.2f else 0.5f)), Offset(x, size.height))
            }
            if (p?.voiced == true) {
                val x = cx + (p.cents.coerceIn(-50.0, 50.0) / 50 * half).toFloat()
                drawLine(centsColor(p.cents), Offset(x, 0f), Offset(x, size.height), strokeWidth = 6f)
            }
            val lv = (((features?.levelDb ?: -120f) + 70f) / 70f).coerceIn(0f, 1f)
            drawLine(Palette.accent, Offset(0f, size.height - 2f), Offset(size.width * lv, size.height - 2f), strokeWidth = 4f)
        }
    }
}

@Composable
private fun PitchHistory(features: VoiceFeatures?) {
    val points = remember { mutableStateListOf<Pair<Double, Double>>() }
    var center by remember { mutableStateOf(60.0) }
    LaunchedEffect(features) {
        val f = features ?: return@LaunchedEffect
        if (f.pitch.voiced) points.add(f.timeSec to f.pitch.midiFloat)
        while (points.isNotEmpty() && points.first().first < f.timeSec - 8) points.removeAt(0)
    }
    Panel("음정 기록 (8초)") {
        Canvas(Modifier.fillMaxWidth().height(160.dp)) {
            drawRect(Palette.panel)
            val tNow = features?.timeSec ?: 0.0
            if (points.isNotEmpty()) center += (points.map { it.second }.sorted()[points.size / 2] - center) * 0.1
            val lo = center - 7
            fun y(m: Double) = (size.height - (m - lo) / 14 * size.height).toFloat()
            fun x(t: Double) = (size.width * (1 - (tNow - t) / 8)).toFloat()
            for (m in kotlin.math.ceil(lo).toInt()..(lo + 14).toInt()) drawLine(Palette.grid, Offset(0f, y(m.toDouble())), Offset(size.width, y(m.toDouble())))
            for (i in 1 until points.size) {
                val a = points[i - 1]
                val b = points[i]
                if (b.first - a.first > 0.1) continue
                drawLine(centsColor((b.second - b.second.roundToInt()) * 100), Offset(x(a.first), y(a.second)), Offset(x(b.first), y(b.second)), strokeWidth = 5f)
            }
        }
    }
}

@Composable
private fun VocalTract(areas: FloatArray?) {
    Canvas(Modifier.fillMaxWidth().height(160.dp)) {
        drawRect(Palette.panel)
        val a = areas ?: return@Canvas
        val left = 24f
        val right = size.width - 24f
        val mid = size.height / 2
        val maxR = size.height * 0.42f
        val sx = (right - left) / a.size
        fun r(v: Float) = maxOf(2f, ((log10(maxOf(v, 1e-4f)) + 2f) / 2f).coerceIn(0.04f, 1f) * maxR)
        val path = Path().apply {
            moveTo(left, mid - r(a[0]))
            a.forEachIndexed { i, v -> lineTo(left + i * sx, mid - r(v)); lineTo(left + (i + 1) * sx, mid - r(v)) }
            for (i in a.indices.reversed()) { lineTo(left + (i + 1) * sx, mid + r(a[i])); lineTo(left + i * sx, mid + r(a[i])) }
            close()
        }
        drawPath(path, Palette.accent.copy(alpha = 0.2f))
        drawPath(path, Palette.accent, style = Stroke(width = 4f))
        drawLine(Palette.formant, Offset(left - 4, mid - r(a[0]) - 6), Offset(left - 4, mid + r(a[0]) + 6), strokeWidth = 6f)
    }
}
