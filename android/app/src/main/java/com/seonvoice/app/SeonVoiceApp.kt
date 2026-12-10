package com.seonvoice.app

import android.app.Application
import com.seonvoice.app.karaoke.KaraokeEngine

/** 앱 전체에서 하나인 노래방 엔진 — 화면(ViewModel)과 오버레이 서비스가 함께 쓴다 */
class SeonVoiceApp : Application() {
    val engine: KaraokeEngine by lazy { KaraokeEngine(this) }
}
