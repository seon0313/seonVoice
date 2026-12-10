package com.seonvoice.app.ui

import android.app.Application
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.seonvoice.app.audio.AudioDecoder
import com.seonvoice.app.audio.MicAnalyzer
import com.seonvoice.app.karaoke.MediaPlayerClock
import com.seonvoice.app.karaoke.SongClock
import com.seonvoice.app.karaoke.StopwatchClock
import com.seonvoice.app.karaoke.YouTubeClock
import com.seonvoice.app.karaoke.YouTubeController
import com.seonvoice.core.analysis.AnalyzerOptions
import com.seonvoice.core.analysis.VoiceFeatures
import com.seonvoice.core.karaoke.CoachOptions
import com.seonvoice.core.karaoke.Guidance
import com.seonvoice.core.karaoke.KaraokeCoach
import com.seonvoice.core.karaoke.MelodyExtractor
import com.seonvoice.core.karaoke.MelodySource
import com.seonvoice.core.karaoke.MelodyTrack
import com.seonvoice.core.karaoke.Midi
import com.seonvoice.core.karaoke.YouTube
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class TrailPoint(val t: Double, val midi: Double, val ok: Boolean)

data class KaraokeSettings(
    val transpose: Int = 0,
    val offsetSec: Double = 0.0,
    val octaveFree: Boolean = true,
    val echoCancel: Boolean = true,
)

data class KaraokeUiState(
    val status: String = "유튜브 링크를 넣고, 음정 막대(MIDI 또는 오디오 파일)를 불러오세요.",
    val videoId: String? = null,
    val track: MelodyTrack? = null,
    val busy: Boolean = false,
    val singing: Boolean = false,
    val settings: KaraokeSettings = KaraokeSettings(),
)

/** 마이크 분석 + 노래방 상태를 한 곳에서 관리 (화면 회전·탭 전환에도 유지) */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val _features = MutableStateFlow<VoiceFeatures?>(null)
    val features: StateFlow<VoiceFeatures?> = _features.asStateFlow()

    private val _karaoke = MutableStateFlow(KaraokeUiState())
    val karaoke: StateFlow<KaraokeUiState> = _karaoke.asStateFlow()

    private val _guidance = MutableStateFlow<Guidance?>(null)
    val guidance: StateFlow<Guidance?> = _guidance.asStateFlow()

    private val _trail = MutableStateFlow<List<TrailPoint>>(emptyList())
    val trail: StateFlow<List<TrailPoint>> = _trail.asStateFlow()

    private val _micOn = MutableStateFlow(false)
    val micOn: StateFlow<Boolean> = _micOn.asStateFlow()

    val youTubeClock = YouTubeClock()
    val youTubeController = YouTubeController()
    private var backing: MediaPlayer? = null
    private var backingUri: Uri? = null
    @Volatile var clock: SongClock = StopwatchClock()
        private set

    private val coach = KaraokeCoach()
    private val trailBuf = ArrayDeque<TrailPoint>()
    private val mic = MicAnalyzer(app) { onFeatures(it) }

    /** 화면에서 쓰는 곡 시각 (싱크 오프셋 반영) */
    fun songTime(): Double = clock.now() + _karaoke.value.settings.offsetSec

    private fun onFeatures(f: VoiceFeatures) {
        _features.value = f
        if (!_karaoke.value.singing) return
        val t = songTime()
        val g = coach.update(t, f.pitch)
        _guidance.value = g
        synchronized(trailBuf) {
            if (trailBuf.isNotEmpty() && trailBuf.last().t > t + 1) trailBuf.clear() // 되감기
            if (g.displayMidi.isFinite()) trailBuf.addLast(TrailPoint(t, g.displayMidi, g.state.name == "OK"))
            while (trailBuf.isNotEmpty() && trailBuf.first().t < t - 4) trailBuf.removeFirst()
            _trail.value = trailBuf.toList()
        }
    }

    // ---- 발성 분석 탭 ----
    fun startMic(tractLengthCm: Double = 17.0) = runCatching {
        mic.start(echoCancel = false, options = AnalyzerOptions(tractLengthCm = tractLengthCm))
        _micOn.value = true
    }.onFailure { setStatus("마이크 시작 실패: ${it.message}") }

    fun stopMic() {
        stopSinging()
        mic.stop()
        _micOn.value = false
    }

    // ---- 노래방 탭 ----
    fun setStatus(s: String) = _karaoke.update { it.copy(status = s) }

    fun loadYouTube(link: String) {
        val id = YouTube.parseId(link)
        if (id == null) {
            setStatus("유튜브 링크를 인식하지 못했습니다.")
            return
        }
        releaseBacking()
        clock = youTubeClock
        _karaoke.update { it.copy(videoId = id, status = "영상 불러오는 중…") }
    }

    fun importMidi(uri: Uri) = viewModelScope.launch {
        _karaoke.update { it.copy(busy = true) }
        runCatching {
            withContext(Dispatchers.IO) {
                val bytes = getApplication<Application>().contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                Midi.parse(bytes, displayName(uri))
            }
        }.onSuccess { setTrack(it) }.onFailure { setStatus("MIDI 읽기 실패: ${it.message}") }
        _karaoke.update { it.copy(busy = false) }
    }

    /** 사용자가 가진 오디오 파일 → 멜로디 자동 추출. 유튜브 영상이 없으면 이 파일을 반주로 재생한다 */
    fun importAudio(uri: Uri) = viewModelScope.launch {
        _karaoke.update { it.copy(busy = true) }
        runCatching {
            val name = displayName(uri)
            val pcm = withContext(Dispatchers.IO) {
                AudioDecoder.decode(getApplication(), uri) { p -> setStatus("오디오 디코딩 중… ${(p * 100).roundToInt()}%") }
            }
            withContext(Dispatchers.Default) {
                MelodyExtractor.extract(pcm.samples, pcm.sampleRate, name) { p -> setStatus("멜로디 추출 중… ${(p * 100).roundToInt()}%") }
            }
        }.onSuccess { track ->
            setTrack(track)
            if (_karaoke.value.videoId == null) prepareBacking(uri)
        }.onFailure { setStatus("오디오 처리 실패: ${it.message}") }
        _karaoke.update { it.copy(busy = false) }
    }

    private fun setTrack(track: MelodyTrack) {
        coach.track = track
        coach.reset()
        val src = if (track.source == MelodySource.MIDI) "MIDI" else "오디오 자동 추출"
        _karaoke.update {
            it.copy(track = track, status = "음정 막대 준비됨: ${track.title} · ${track.notes.size}개 음 · ${track.duration.roundToInt()}초 ($src)")
        }
    }

    private fun prepareBacking(uri: Uri) {
        releaseBacking()
        backingUri = uri
        backing = MediaPlayer().apply {
            setDataSource(getApplication(), uri)
            prepare()
        }
        clock = MediaPlayerClock(backing!!)
    }

    private fun releaseBacking() {
        backing?.release()
        backing = null
        backingUri = null
    }

    fun updateSettings(transform: (KaraokeSettings) -> KaraokeSettings) {
        _karaoke.update { it.copy(settings = transform(it.settings)) }
        val s = _karaoke.value.settings
        coach.options = CoachOptions(transpose = s.transpose, octaveFree = s.octaveFree)
    }

    fun startSinging() {
        val s = _karaoke.value.settings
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
        when {
            _karaoke.value.videoId != null -> youTubeController.playFromStart()
            backing != null -> backing!!.apply { seekTo(0); start() }
            else -> clock = StopwatchClock()
        }
        _karaoke.update {
            it.copy(singing = true, status = if (it.track == null) "음정 막대 없이 시작 — 내 음정만 표시됩니다." else it.status)
        }
    }

    fun stopSinging() {
        if (!_karaoke.value.singing) return
        youTubeController.pause()
        backing?.takeIf { it.isPlaying }?.pause()
        mic.stop()
        _micOn.value = false
        _karaoke.update { it.copy(singing = false, status = "점수 ${coach.score}점 · 다시 하려면 [노래 시작]") }
    }

    private fun displayName(uri: Uri): String =
        getApplication<Application>().contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment ?: "song"

    override fun onCleared() {
        mic.stop()
        releaseBacking()
    }
}
