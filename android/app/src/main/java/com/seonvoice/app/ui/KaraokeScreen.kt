package com.seonvoice.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seonvoice.app.karaoke.YouTubePlayer
import com.seonvoice.core.dsp.Music
import com.seonvoice.core.karaoke.Guidance
import com.seonvoice.core.karaoke.GuidanceState

/** 노래방 탭: 유튜브 링크 → 영상, 음정 막대 → 실시간 "올려요/내려요" */
@Composable
fun KaraokeScreen(vm: AppViewModel, sharedLink: String?, requestMic: (() -> Unit) -> Unit) {
    val state by vm.karaoke.collectAsStateLifecycle()
    val guidance by vm.guidance.collectAsStateLifecycle()
    val trail by vm.trail.collectAsStateLifecycle()
    var link by rememberSaveable { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }

    LaunchedEffect(sharedLink) {
        if (!sharedLink.isNullOrBlank()) {
            link = sharedLink
            vm.loadYouTube(sharedLink)
        }
    }
    val pickMidi = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importMidi) }
    val pickAudio = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importAudio) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = link,
                onValueChange = { link = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("유튜브 링크 (TJ노래방 등)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { vm.loadYouTube(link) }),
            )
            FilledTonalButton(onClick = { vm.loadYouTube(link) }) { Text("불러오기") }
        }

        state.videoId?.let { id ->
            YouTubePlayer(
                videoId = id,
                clock = vm.youTubeClock,
                controller = vm.youTubeController,
                onStatus = vm::setStatus,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)),
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("음정 막대", color = Palette.text, fontSize = 13.sp)
            OutlinedButton(onClick = { pickMidi.launch(arrayOf("audio/midi", "audio/x-midi", "audio/mid", "application/x-midi", "*/*")) }, enabled = !state.busy) { Text("🎼 MIDI") }
            OutlinedButton(onClick = { pickAudio.launch(arrayOf("audio/*")) }, enabled = !state.busy) { Text("🎵 오디오 자동 추출") }
        }
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(state.status, color = Palette.text, fontSize = 13.sp)

        GuidanceBanner(guidance, state.singing)
        PitchBars(
            track = state.track,
            transpose = state.settings.transpose,
            guidance = guidance,
            trail = trail,
            time = vm::songTime,
            modifier = Modifier.fillMaxWidth().heightIn(min = 260.dp).aspectRatio(1.6f).clip(RoundedCornerShape(8.dp)),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.singing) OutlinedButton(onClick = vm::stopSinging, modifier = Modifier.weight(1f)) { Text("■ 정지") }
            else Button(onClick = { requestMic { vm.startSinging() } }, modifier = Modifier.weight(1f)) { Text("🎤 노래 시작", fontWeight = FontWeight.Bold) }
            OutlinedButton(onClick = { showSettings = !showSettings }) { Text(if (showSettings) "설정 닫기" else "⚙ 설정") }
        }
        if (showSettings) Settings(vm, state.settings)
        Text("이어폰을 쓰면 반주가 마이크로 섞이지 않아 더 정확합니다.", color = Palette.text, fontSize = 12.sp)
    }
}

@Composable
private fun GuidanceBanner(g: Guidance?, singing: Boolean) {
    val (text, color) = when (g?.state) {
        GuidanceState.UP -> "▲ 올려요" to Palette.warn
        GuidanceState.DOWN -> "▼ 내려요" to Palette.bad
        GuidanceState.OK -> "● 좋아요" to Palette.good
        GuidanceState.SILENT -> "♪ 불러요" to Palette.text
        GuidanceState.REST, null -> (if (singing) "쉬는 구간" else "대기 중") to Palette.gridStrong
    }
    Row(
        Modifier.fillMaxWidth().background(Palette.panel, RoundedCornerShape(8.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = color, fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            val diff = g?.diffCents?.takeIf { it.isFinite() }?.let { "%+.0f¢".format(it) } ?: ""
            Text("$diff  목표 ${g?.target?.let { Music.midiToName(it.midi) } ?: "—"}", color = Palette.textStrong)
            Text("점수 ${g?.score ?: 0}", color = Palette.text, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Settings(vm: AppViewModel, s: KaraokeSettings) {
    Column(
        Modifier.fillMaxWidth().background(Palette.panel, RoundedCornerShape(8.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("키 ${if (s.transpose > 0) "+" else ""}${s.transpose}", Modifier.weight(1f))
            OutlinedButton(onClick = { vm.updateSettings { it.copy(transpose = (it.transpose - 1).coerceAtLeast(-12)) } }) { Text("♭") }
            Box(Modifier.padding(4.dp))
            OutlinedButton(onClick = { vm.updateSettings { it.copy(transpose = (it.transpose + 1).coerceAtMost(12)) } }) { Text("♯") }
        }
        Text("싱크 ${"%+.2f".format(s.offsetSec)}초 (막대가 늦으면 +, 빠르면 −)")
        Slider(value = s.offsetSec.toFloat(), onValueChange = { v -> vm.updateSettings { it.copy(offsetSec = (v * 20).toInt() / 20.0) } }, valueRange = -5f..5f)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("옥타브 무시 (남녀 키 차이 허용)", Modifier.weight(1f))
            Switch(checked = s.octaveFree, onCheckedChange = { c -> vm.updateSettings { it.copy(octaveFree = c) } })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("스피커 에코 제거 (이어폰이면 끄기)", Modifier.weight(1f))
            Switch(checked = s.echoCancel, onCheckedChange = { c -> vm.updateSettings { it.copy(echoCancel = c) } })
        }
    }
}
