package com.seonvoice.app.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.util.Log
import com.seonvoice.core.analysis.AnalyzerOptions
import com.seonvoice.core.analysis.Framer
import com.seonvoice.core.analysis.VoiceAnalyzer
import com.seonvoice.core.analysis.VoiceFeatures

/**
 * 마이크 → Framer(2048/1024) → VoiceAnalyzer → onFeatures (오디오 스레드에서 호출).
 *
 * echoCancel=true 이면 VOICE_COMMUNICATION 소스 + AcousticEchoCanceler 로
 * 휴대폰 스피커에서 나오는 반주가 마이크로 들어가는 것을 줄인다 (기기마다 효과 차이 있음).
 * false 이면 가공되지 않은 소스(UNPROCESSED/VOICE_RECOGNITION)를 쓴다 — 이어폰 사용 시 권장.
 */
class MicAnalyzer(private val context: Context, private val onFeatures: (VoiceFeatures) -> Unit) {
    @Volatile private var running = false
    private var thread: Thread? = null
    val analyzer = VoiceAnalyzer()

    val isRunning: Boolean get() = running

    @SuppressLint("MissingPermission") // 호출 전에 권한을 확인한다
    fun start(echoCancel: Boolean, options: AnalyzerOptions = analyzer.options) {
        stop()
        analyzer.options = options
        analyzer.reset()
        val sampleRate = 48000
        val minBuf = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val source = when {
            echoCancel -> MediaRecorder.AudioSource.VOICE_COMMUNICATION
            unprocessedSupported() -> MediaRecorder.AudioSource.UNPROCESSED
            else -> MediaRecorder.AudioSource.VOICE_RECOGNITION
        }
        val record = AudioRecord(source, sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT, maxOf(minBuf, 8192) * 2)
        check(record.state == AudioRecord.STATE_INITIALIZED) { "마이크를 열 수 없습니다" }
        val aec = if (echoCancel && AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true } else null
        val actualRate = record.sampleRate
        val framer = Framer(actualRate, 2048, 1024) { samples, t -> onFeatures(analyzer.analyze(samples, actualRate, t)) }
        running = true
        thread = Thread({
            val buf = FloatArray(1024)
            try {
                record.startRecording()
                while (running) {
                    val n = record.read(buf, 0, buf.size, AudioRecord.READ_BLOCKING)
                    when {
                        n > 0 -> framer.push(buf, n)
                        n == 0 -> Thread.sleep(5) // 데이터 없음: 바쁜 대기 방지
                        else -> break
                    }
                }
            } catch (e: Exception) {
                Log.e("MicAnalyzer", "recording failed", e)
            } finally {
                runCatching { record.stop() }
                aec?.release()
                record.release()
                running = false
            }
        }, "seonvoice-mic").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    fun stop() {
        running = false
        thread?.join(500)
        thread = null
    }

    private fun unprocessedSupported(): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
    }
}
