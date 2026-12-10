package com.seonvoice.app.karaoke

import android.service.notification.NotificationListenerService

/**
 * 내용 없는 알림 리스너. 알림은 읽지 않으며, 이 서비스가 허용돼 있어야
 * MediaSessionManager로 유튜브 앱의 재생 위치를 읽을 수 있다.
 */
class MediaListenerService : NotificationListenerService()
