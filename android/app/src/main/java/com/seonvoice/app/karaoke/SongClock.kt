package com.seonvoice.app.karaoke

import android.media.MediaPlayer
import android.os.SystemClock

/** 곡 진행 시각의 출처 */
interface SongClock {
    fun now(): Double
    val playing: Boolean
}

class StopwatchClock : SongClock {
    private val start = SystemClock.elapsedRealtimeNanos()
    override fun now() = (SystemClock.elapsedRealtimeNanos() - start) / 1e9
    override val playing = true
}

class MediaPlayerClock(private val player: MediaPlayer) : SongClock {
    override fun now(): Double = runCatching { player.currentPosition / 1000.0 }.getOrDefault(0.0)
    override val playing: Boolean get() = runCatching { player.isPlaying }.getOrDefault(false)
}

/** WebView의 YouTube IFrame 플레이어가 100ms마다 보내는 시각을 받아 사이를 보간한다 */
class YouTubeClock : SongClock {
    @Volatile private var reported = 0.0
    @Volatile private var reportedAt = SystemClock.elapsedRealtimeNanos()
    @Volatile private var state = -1

    fun report(time: Double, playerState: Int) {
        if (time != reported || playerState != state) {
            reported = time
            reportedAt = SystemClock.elapsedRealtimeNanos()
            state = playerState
        }
    }

    override fun now(): Double = if (playing) reported + (SystemClock.elapsedRealtimeNanos() - reportedAt) / 1e9 else reported
    override val playing: Boolean get() = state == 1
}
