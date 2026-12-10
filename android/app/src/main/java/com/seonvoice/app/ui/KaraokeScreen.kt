package com.seonvoice.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seonvoice.app.karaoke.ClockMode
import com.seonvoice.app.karaoke.KaraokeEngine
import com.seonvoice.app.karaoke.KaraokeSettings
import com.seonvoice.app.karaoke.YouTubePlayer
import com.seonvoice.app.overlay.OverlayService
import com.seonvoice.core.dsp.Music
import com.seonvoice.core.karaoke.Guidance
import com.seonvoice.core.karaoke.GuidanceState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 노래방 탭.
 * 추천 흐름: 링크 → 음정 막대 불러오기 → [유튜브 앱에서 부르기] → 유튜브 앱이 열리고 그 위에 음정 막대 창이 뜬다.
 * 앱 안 임베드 재생은 유튜브가 "봇 확인"으로 막는 경우가 있어 보조 수단으로만 둔다.
 */
@Composable
fun KaraokeScreen(engine: KaraokeEngine, sharedLink: String?, requestMic: (() -> Unit) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by engine.state.collectAsStateLifecycle()
    val guidance by engine.guidance.collectAsStateLifecycle()
    val trail by engine.trail.collectAsStateLifecycle()
    var link by rememberSaveable { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var askListener by remember { mutableStateOf(false) }
    var listenerAsked by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(sharedLink) {
        if (!sharedLink.isNullOrBlank()) {
            link = sharedLink
            engine.loadYouTube(sharedLink)
        }
    }
    val pickMidi = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(engine::importMidi) }
    val pickAudio = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(engine::importAudio) }

    fun singInYouTubeApp() = requestMic {
        val id = state.videoId ?: return@requestMic
        if (!Settings.canDrawOverlays(context)) {
            engine.setStatus("[다른 앱 위에 표시] 권한을 켠 뒤 다시 눌러 주세요.")
            context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
            return@requestMic
        }
        if (!engine.sessionClock.available && !listenerAsked) {
            askListener = true
            return@requestMic
        }
        OverlayService.start(context)
        scope.launch {
            withTimeoutOrNull(2000) { engine.state.first { it.singing } }
            openYouTubeApp(context, id)
        }
    }

    if (askListener) {
        AlertDialog(
            onDismissRequest = { askListener = false },
            title = { Text("유튜브와 자동 싱크") },
            text = {
                Text(
                    "[알림 접근]을 허용하면 유튜브 앱의 재생 위치를 읽어 음정 막대를 자동으로 맞춥니다 (알림 내용은 읽지 않아요).\n\n" +
                        "허용하지 않으면 첫 가사가 나올 때 [지금 첫 음!]을 눌러 직접 맞추면 됩니다.\n\n" +
                        "APK로 설치했다면 먼저 [앱 정보 → ⋮ → 제한된 설정 허용]이 필요할 수 있어요.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    askListener = false
                    listenerAsked = true
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }) { Text("허용하러 가기") }
            },
            dismissButton = {
                TextButton(onClick = {
                    askListener = false
                    listenerAsked = true
                    singInYouTubeApp()
                }) { Text("수동 싱크로 계속") }
            },
        )
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = link,
                onValueChange = { link = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("유튜브 링크 (TJ노래방 등)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { engine.loadYouTube(link) }),
            )
            FilledTonalButton(onClick = { engine.loadYouTube(link) }) { Text("확인") }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("음정 막대", color = Palette.text, fontSize = 13.sp)
            OutlinedButton(onClick = { pickMidi.launch(arrayOf("audio/midi", "audio/x-midi", "audio/mid", "application/x-midi", "*/*")) }, enabled = !state.busy) { Text("🎼 MIDI") }
            OutlinedButton(onClick = { pickAudio.launch(arrayOf("audio/*")) }, enabled = !state.busy) { Text("🎵 오디오 자동 추출") }
        }
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(state.status, color = Palette.text, fontSize = 13.sp)

        if (state.videoId != null && !state.singing) {
            Button(onClick = ::singInYouTubeApp, modifier = Modifier.fillMaxWidth()) {
                Text("▶ 유튜브 앱에서 부르기 (추천)", fontWeight = FontWeight.Bold)
            }
            if (state.mode != ClockMode.EMBED) {
                TextButton(onClick = engine::useEmbed) { Text("앱 안에서 재생해 보기 (유튜브가 막을 수 있음)", color = Palette.text) }
            }
        }

        if (state.mode == ClockMode.EMBED) state.videoId?.let { id ->
            YouTubePlayer(
                videoId = id,
                clock = engine.youTubeClock,
                controller = engine.youTubeController,
                onStatus = engine::setStatus,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)),
            )
        }

        GuidanceBanner(guidance, state.singing)
        PitchBars(
            track = state.track,
            transpose = state.settings.transpose,
            guidance = guidance,
            trail = trail,
            time = engine::songTime,
            modifier = Modifier.fillMaxWidth().heightIn(min = 260.dp).aspectRatio(1.6f).clip(RoundedCornerShape(8.dp)),
        )

        if (state.singing && state.track != null) SyncControls(engine, state.settings.offsetSec)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.singing) OutlinedButton(onClick = {
                if (state.mode == ClockMode.YOUTUBE_APP) OverlayService.stop(context) else engine.stopSinging()
            }, modifier = Modifier.weight(1f)) { Text("■ 정지") }
            else Button(onClick = { requestMic { engine.startSinging() } }, modifier = Modifier.weight(1f)) {
                Text(
                    when (state.mode) {
                        ClockMode.EMBED -> "🎤 노래 시작"
                        ClockMode.BACKING -> "🎤 반주 틀고 시작"
                        else -> "🎤 수동 싱크로 시작 (TV·PC 재생)"
                    },
                    fontWeight = FontWeight.Bold,
                )
            }
            OutlinedButton(onClick = { showSettings = !showSettings }) { Text(if (showSettings) "설정 닫기" else "⚙ 설정") }
        }
        if (showSettings) SettingsPanel(engine, state.settings)
        Text("이어폰을 쓰면 반주가 마이크로 섞이지 않아 더 정확합니다.", color = Palette.text, fontSize = 12.sp)
    }
}

private fun openYouTubeApp(context: Context, id: String) {
    val url = Uri.parse("https://www.youtube.com/watch?v=$id")
    val intent = Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(Intent(intent).setPackage("com.google.android.youtube"))
    } catch (_: ActivityNotFoundException) {
        context.startActivity(intent)
    }
}

@Composable
private fun SyncControls(engine: KaraokeEngine, offset: Double) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { engine.nudgeSync(-0.1) }) { Text("◀ 0.1초") }
        Button(onClick = engine::alignFirstNoteNow, modifier = Modifier.weight(1f)) { Text("지금 첫 음!", fontWeight = FontWeight.Bold) }
        OutlinedButton(onClick = { engine.nudgeSync(0.1) }) { Text("0.1초 ▶") }
    }
    Text("싱크 ${"%+.2f".format(offset)}초 — 첫 가사가 나오는 순간 [지금 첫 음!], 막대가 늦으면 ▶ 빠르면 ◀", color = Palette.text, fontSize = 12.sp)
}

fun guidanceLabel(g: Guidance?, singing: Boolean): Pair<String, Color> = when (g?.state) {
    GuidanceState.UP -> "▲ 올려요" to Palette.warn
    GuidanceState.DOWN -> "▼ 내려요" to Palette.bad
    GuidanceState.OK -> "● 좋아요" to Palette.good
    GuidanceState.SILENT -> "♪ 불러요" to Palette.text
    GuidanceState.REST, null -> (if (singing) "쉬는 구간" else "대기 중") to Palette.gridStrong
}

@Composable
private fun GuidanceBanner(g: Guidance?, singing: Boolean) {
    val (text, color) = guidanceLabel(g, singing)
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
private fun SettingsPanel(engine: KaraokeEngine, s: KaraokeSettings) {
    Column(
        Modifier.fillMaxWidth().background(Palette.panel, RoundedCornerShape(8.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("키 ${if (s.transpose > 0) "+" else ""}${s.transpose}", Modifier.weight(1f))
            OutlinedButton(onClick = { engine.updateSettings { it.copy(transpose = (it.transpose - 1).coerceAtLeast(-12)) } }) { Text("♭") }
            Box(Modifier.padding(4.dp))
            OutlinedButton(onClick = { engine.updateSettings { it.copy(transpose = (it.transpose + 1).coerceAtMost(12)) } }) { Text("♯") }
        }
        Text("싱크 ${"%+.2f".format(s.offsetSec)}초 (막대가 늦으면 +, 빠르면 −)")
        Slider(value = s.offsetSec.toFloat().coerceIn(-30f, 30f), onValueChange = { v -> engine.updateSettings { it.copy(offsetSec = (v * 20).toInt() / 20.0) } }, valueRange = -30f..30f)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("옥타브 무시 (남녀 키 차이 허용)", Modifier.weight(1f))
            Switch(checked = s.octaveFree, onCheckedChange = { c -> engine.updateSettings { it.copy(octaveFree = c) } })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("스피커 에코 제거 (기기에 따라 음량이 줄 수 있음)", Modifier.weight(1f))
            Switch(checked = s.echoCancel, onCheckedChange = { c -> engine.updateSettings { it.copy(echoCancel = c) } })
        }
    }
}
