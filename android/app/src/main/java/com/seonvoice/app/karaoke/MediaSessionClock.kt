package com.seonvoice.app.karaoke

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import androidx.core.app.NotificationManagerCompat

/**
 * 유튜브 앱이 재생 중인 위치를 안드로이드 미디어 세션(공식 API)으로 읽는 시계.
 * 다른 앱의 미디어 세션을 보려면 사용자가 [알림 접근]을 허용해야 한다 (MediaListenerService).
 */
class MediaSessionClock(private val context: Context) : SongClock {
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val component = ComponentName(context, MediaListenerService::class.java)
    @Volatile private var controller: MediaController? = null
    @Volatile private var lastPosition = 0.0
    private val listener = MediaSessionManager.OnActiveSessionsChangedListener { pick(it) }

    val available: Boolean
        get() = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    /** 연동된 앱 이름과 곡 제목 (표시용) */
    val description: String?
        get() = controller?.let { c ->
            val title = c.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            listOfNotNull(if (c.packageName.contains("youtube")) "YouTube" else c.packageName, title).joinToString(" · ")
        }

    fun start(): Boolean {
        if (!available) return false
        return runCatching {
            manager.addOnActiveSessionsChangedListener(listener, component)
            pick(manager.getActiveSessions(component))
            true
        }.getOrDefault(false)
    }

    fun stop() {
        runCatching { manager.removeOnActiveSessionsChangedListener(listener) }
        controller = null
    }

    private fun pick(sessions: List<MediaController>?) {
        val list = sessions.orEmpty()
        controller = list.firstOrNull { it.packageName.contains("youtube") && it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: list.firstOrNull { it.packageName.contains("youtube") }
            ?: list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
    }

    override fun now(): Double {
        val state = controller?.playbackState ?: return lastPosition
        var posMs = state.position.toDouble()
        if (state.state == PlaybackState.STATE_PLAYING && state.lastPositionUpdateTime > 0) {
            posMs += (SystemClock.elapsedRealtime() - state.lastPositionUpdateTime) * state.playbackSpeed
        }
        lastPosition = posMs / 1000.0
        return lastPosition
    }

    override val playing: Boolean
        get() = controller?.playbackState?.state == PlaybackState.STATE_PLAYING
}
