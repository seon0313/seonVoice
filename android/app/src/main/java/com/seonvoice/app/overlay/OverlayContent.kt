package com.seonvoice.app.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seonvoice.app.karaoke.KaraokeEngine
import com.seonvoice.app.ui.Palette
import com.seonvoice.app.ui.PitchBars
import com.seonvoice.app.ui.guidanceLabel

/** 유튜브 위 플로팅 창 내용. 위쪽 막대를 끌어 옮긴다 */
@Composable
fun OverlayContent(engine: KaraokeEngine, onDrag: (Float, Float) -> Unit, onClose: () -> Unit) {
    val state by engine.state.collectAsStateWithLifecycle()
    val guidance by engine.guidance.collectAsStateWithLifecycle()
    val trail by engine.trail.collectAsStateWithLifecycle()
    val (label, color) = guidanceLabel(guidance, state.singing)

    Column(
        Modifier.width(340.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xE60B0D11)).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().pointerInput(Unit) { detectDragGestures { change, d -> change.consume(); onDrag(d.x, d.y) } },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, color = color, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                val sync = if (state.sessionSynced) "🔗 ${engine.syncSourceLabel() ?: "유튜브 앱 연동"}" else "수동 싱크"
                val diff = guidance?.diffCents?.takeIf { it.isFinite() }?.let { "%+.0f¢ · ".format(it) } ?: ""
                Text("${diff}점수 ${guidance?.score ?: 0} · $sync", color = Palette.text, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = onClose) { Text("✕", color = Palette.text, fontSize = 18.sp) }
        }
        PitchBars(
            track = state.track,
            transpose = state.settings.transpose,
            guidance = guidance,
            trail = trail,
            time = engine::songTime,
            modifier = Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(8.dp)),
            pastSec = 2.0,
            futureSec = 4.0,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { engine.nudgeSync(-0.1) }, contentPadding = ButtonDefaults.TextButtonContentPadding) { Text("◀0.1초") }
            Button(onClick = engine::alignFirstNoteNow, modifier = Modifier.weight(1f), contentPadding = ButtonDefaults.TextButtonContentPadding) {
                Text("지금 첫 음!", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(onClick = { engine.nudgeSync(0.1) }, contentPadding = ButtonDefaults.TextButtonContentPadding) { Text("0.1초▶") }
        }
        Text("싱크 ${"%+.2f".format(state.settings.offsetSec)}초 · 막대가 늦으면 ▶, 빠르면 ◀", color = Palette.text, fontSize = 10.sp, modifier = Modifier.padding(start = 2.dp))
    }
}
