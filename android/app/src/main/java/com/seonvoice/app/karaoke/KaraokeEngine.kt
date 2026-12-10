package com.seonvoice.app.karaoke

import android.app.Application
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import com.seonvoice.app.audio.AudioDecoder
import com.seonvoice.app.audio.MicAnalyzer
import com.seonvoice.core.analysis.AnalyzerOptions
import com.seonvoice.core.analysis.VoiceFeatures
import com.seonvoice.core.karaoke.CoachOptions
import com.seonvoice.core.karaoke.Guidance
import com.seonvoice.core.karaoke.GuidanceState
import com.seonvoice.core.karaoke.KaraokeCoach
import com.seonvoice.core.karaoke.MelodyExtractor
import com.seonvoice.core.karaoke.MelodySource
import com.seonvoice.core.karaoke.MelodyTrack
import com.seonvoice.core.karaoke.Midi
import com.seonvoice.core.karaoke.YouTube
import com.seonvoice.core.karaoke.offsetForFirstNoteAt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class TrailPoint(val t: Double, val midi: Double, val ok: Boolean)

/** 곡 진행 시각을 어디서 얻는가 */
enum class ClockMode {
    /** 앱 안의 유튜브 임베드 플레이어 */
    EMBED,
    /** 유튜브 앱 + 플로팅 오버레이 (미디어 세션 연동 또는 수동 싱크) */
    YOUTUBE_APP,
    /** 불러온 오디오 파일을 반주로 재생 */
    BACKING,
    /** 스톱워치 — 다른 기기(TV·PC)로 영상을 틀고 [지금 첫 음!]으로 맞춘다 */
    MANUAL,
}

data class KaraokeSettings(
    val transpose: Int = 0,
    val offsetSec: Double = 0.0,
    val octaveFree: Boolean = true,
    /** 스피커 반주 에코 제거. 기기에 따라 미디어 볼륨이 줄 수 있어 기본은 끔 (이어폰 권장) */
    val echoCancel: Boolean = false,
)

data class KaraokeUiState(
    val status: String = "유튜브 링크를 넣고, 음정 막대(MIDI 또는 오디오 파일)를 불러오세요.",
    val videoId: String? = null,
    val track: MelodyTrack? = null,
    val busy: Boolean = false,
    val singing: Boolean = false,
    val mode: ClockMode = ClockMode.MANUAL,
    /** 유튜브 앱 모드에서 미디어 세션 연동 여부 */
    val sessionSynced: Boolean = false,
    val syncSource: String? = null,
    val settings: KaraokeSettings = KaraokeSettings(),
)

/**
 * 마이크 분석 + 노래방 진행을 담당하는 앱 단일 엔진.
 * 앱 화면과 유튜브 위 오버레이(OverlayService)가 같은 상태를 공유한다.
 */
class KaraokeEngine(private val app: Application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _features = MutableStateFlow<VoiceFeatures?>(null)
    val features: StateFlow<VoiceFeatures?> = _features.asStateFlow()
    private val _state = MutableStateFlow(KaraokeUiState())
    val state: StateFlow<KaraokeUiState> = _state.asStateFlow()
    private val _guidance = MutableStateFlow<Guidance?>(null)
    val guidance: StateFlow<Guidance?> = _guidance.asStateFlow()
    private val _trail = MutableStateFlow<List<TrailPoint>>(emptyList())
    val trail: StateFlow<List<TrailPoint>> = _trail.asStateFlow()
    private val _micOn = MutableStateFlow(false)
    val micOn: StateFlow<Boolean> = _micOn.asStateFlow()

    val youTubeClock = YouTubeClock()
    val youTubeController = YouTubeController()
    val sessionClock = MediaSessionClock(app)
    private var backing: MediaPlayer? = null
    @Volatile private var clock: SongClock = StopwatchClock()

    private val coach = KaraokeCoach()
    private val trailBuf = ArrayDeque<TrailPoint>()
    private val mic = MicAnalyzer(app) { onFeatures(it) }

    fun songTime(): Double = clock.now() + _state.value.settings.offsetSec

    private fun onFeatures(f: VoiceFeatures) {
        _features.value = f
        if (!_state.value.singing) return
        val t = songTime()
        val g = coach.update(t, f.pitch)
        _guidance.value = g
        synchronized(trailBuf) {
            if (trailBuf.isNotEmpty() && trailBuf.last().t > t + 1) trailBuf.clear() // 되감기
            if (g.displayMidi.isFinite()) trailBuf.addLast(TrailPoint(t, g.displayMidi, g.state == GuidanceState.OK))
            while (trailBuf.isNotEmpty() && trailBuf.first().t < t - 4) trailBuf.removeFirst()
            _trail.value = trailBuf.toList()
        }
    }

    // ---- 발성 분석 ----
    fun startMic(tractLengthCm: Double = 17.0) = runCatching {
        mic.start(echoCancel = false, options = AnalyzerOptions(tractLengthCm = tractLengthCm))
        _micOn.value = true
    }.onFailure { setStatus("마이크 시작 실패: ${it.message}") }

    fun stopMic() {
        stopSinging()
        mic.stop()
        _micOn.value = false
    }

    // ---- 곡 준비 ----
    fun setStatus(s: String) = _state.update { it.copy(status = s) }

    /** 링크만 기억한다. 재생은 [앱 안 플레이어] 또는 [유튜브 앱에서 부르기] 중 선택 */
    fun loadYouTube(link: String): Boolean {
        val id = YouTube.parseId(link)
        if (id == null) {
            setStatus("유튜브 링크를 인식하지 못했습니다.")
            return false
        }
        _state.update { it.copy(videoId = id, status = "링크 확인됨. [유튜브 앱에서 부르기]를 누르세요. (앱 안 재생이 막히면 이 방법을 쓰세요)") }
        return true
    }

    fun useEmbed() {
        releaseBacking()
        clock = youTubeClock
        _state.update { it.copy(mode = ClockMode.EMBED, status = "앱 안 플레이어 불러오는 중…") }
    }

    fun importMidi(uri: Uri) = scope.launch {
        _state.update { it.copy(busy = true) }
        runCatching {
            withContext(Dispatchers.IO) {
                Midi.parse(app.contentResolver.openInputStream(uri)!!.use { it.readBytes() }, displayName(uri))
            }
        }.onSuccess { setTrack(it) }.onFailure { setStatus("MIDI 읽기 실패: ${it.message}") }
        _state.update { it.copy(busy = false) }
    }

    fun importAudio(uri: Uri) = scope.launch {
        _state.update { it.copy(busy = true) }
        runCatching {
            val name = displayName(uri)
            val pcm = withContext(Dispatchers.IO) {
                AudioDecoder.decode(app, uri) { p -> setStatus("오디오 디코딩 중… ${(p * 100).roundToInt()}%") }
            }
            withContext(Dispatchers.Default) {
                MelodyExtractor.extract(pcm.samples, pcm.sampleRate, name) { p -> setStatus("멜로디 추출 중… ${(p * 100).roundToInt()}%") }
            }
        }.onSuccess { track ->
            setTrack(track)
            if (_state.value.videoId == null) prepareBacking(uri)
        }.onFailure { setStatus("오디오 처리 실패: ${it.message}") }
        _state.update { it.copy(busy = false) }
    }

    private fun setTrack(track: MelodyTrack) {
        coach.track = track
        coach.reset()
        val src = if (track.source == MelodySource.MIDI) "MIDI" else "오디오 자동 추출"
        _state.update { it.copy(track = track, status = "음정 막대 준비됨: ${track.title} · ${track.notes.size}개 음 · ${track.duration.roundToInt()}초 ($src)") }
    }

    private fun prepareBacking(uri: Uri) {
        releaseBacking()
        backing = MediaPlayer().apply {
            setDataSource(app, uri)
            prepare()
        }
        clock = MediaPlayerClock(backing!!)
        _state.update { it.copy(mode = ClockMode.BACKING) }
    }

    private fun releaseBacking() {
        backing?.release()
        backing = null
    }

    fun updateSettings(transform: (KaraokeSettings) -> KaraokeSettings) {
        _state.update { it.copy(settings = transform(it.settings)) }
        val s = _state.value.settings
        coach.options = coach.options.copy(transpose = s.transpose, octaveFree = s.octaveFree)
    }

    fun nudgeSync(deltaSec: Double) = updateSettings { it.copy(offsetSec = ((it.offsetSec + deltaSec) * 100).roundToInt() / 100.0) }

    /** [지금 첫 음!] — 첫 가사(첫 음)가 시작되는 순간에 탭하면 막대를 그 순간에 맞춘다 */
    fun alignFirstNoteNow() {
        val track = _state.value.track ?: return
        val off = track.offsetForFirstNoteAt(clock.now())
        updateSettings { it.copy(offsetSec = (off * 100).roundToInt() / 100.0) }
        coach.reset()
        synchronized(trailBuf) { trailBuf.clear() }
    }

    // ---- 노래 ----
    /** 앱 화면에서 시작 (임베드 / 반주 파일 / 수동) */
    fun startSinging() {
        when (_state.value.mode) {
            ClockMode.EMBED -> youTubeController.playFromStart()
            ClockMode.BACKING -> backing?.apply { seekTo(0); start() }
            else -> {
                clock = StopwatchClock()
                _state.update { it.copy(mode = ClockMode.MANUAL) }
            }
        }
        beginCoaching()
        if (_state.value.mode == ClockMode.MANUAL && _state.value.track != null) {
            setStatus("다른 기기에서 영상을 틀고, 첫 가사가 나오는 순간 [지금 첫 음!]을 누르세요.")
        }
    }

    /** 오버레이 서비스에서 호출: 유튜브 앱 재생 위치에 맞춰 시작 */
    fun startForYouTubeApp() {
        releaseBacking()
        val synced = sessionClock.start()
        clock = if (synced) sessionClock else StopwatchClock()
        _state.update {
            it.copy(
                mode = ClockMode.YOUTUBE_APP,
                sessionSynced = synced,
                status = if (synced) "유튜브 앱과 연동됨" else "수동 싱크: 첫 가사가 나올 때 [지금 첫 음!]을 누르세요",
            )
        }
        beginCoaching()
    }

    private fun beginCoaching() {
        val s = _state.value.settings
        runCatching { mic.start(echoCancel = s.echoCancel) }.onFailure {
            setStatus("마이크 시작 실패: ${it.message}")
            return
        }
        _micOn.value = true
        coach.options = CoachOptions(transpose = s.transpose, octaveFree = s.octaveFree)
        coach.reset()
        synchronized(trailBuf) { trailBuf.clear() }
        _trail.value = emptyList()
        _guidance.value = null
        _state.update { it.copy(singing = true) }
    }

    fun syncSourceLabel(): String? = if (_state.value.sessionSynced) sessionClock.description else null

    fun stopSinging() {
        if (!_state.value.singing) return
        if (_state.value.mode == ClockMode.EMBED) youTubeController.pause()
        backing?.takeIf { it.isPlaying }?.pause()
        sessionClock.stop()
        mic.stop()
        _micOn.value = false
        _state.update { it.copy(singing = false, status = "점수 ${coach.score}점 · 다시 하려면 [노래 시작]") }
    }

    private fun displayName(uri: Uri): String =
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment ?: "song"
}
