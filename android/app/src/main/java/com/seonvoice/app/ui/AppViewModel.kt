package com.seonvoice.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.seonvoice.app.SeonVoiceApp
import com.seonvoice.app.karaoke.KaraokeEngine

/** 화면용 창구. 실제 상태는 앱 단일 [KaraokeEngine]에 있어 오버레이와 공유된다 */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    val engine: KaraokeEngine = (app as SeonVoiceApp).engine
}
