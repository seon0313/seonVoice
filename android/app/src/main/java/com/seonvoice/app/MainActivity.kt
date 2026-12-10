package com.seonvoice.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.seonvoice.app.karaoke.ClockMode
import com.seonvoice.app.ui.AppViewModel
import com.seonvoice.app.ui.KaraokeScreen
import com.seonvoice.app.ui.SeonVoiceTheme
import com.seonvoice.app.ui.VoiceScreen
import com.seonvoice.app.ui.collectAsStateLifecycle

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    private val engine get() = vm.engine
    private var sharedLink by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        sharedLink = extractLink(intent)
        setContent {
            SeonVoiceTheme {
                var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
                val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
                    if (granted[Manifest.permission.RECORD_AUDIO] == true) pending?.invoke() else engine.setStatus("마이크 권한이 필요합니다.")
                    pending = null
                }
                val requestMic: (() -> Unit) -> Unit = { action ->
                    if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) action()
                    else {
                        pending = action
                        // 알림 권한은 오버레이(포그라운드 서비스) 알림 표시용 — 거절해도 동작한다
                        val perms = buildList {
                            add(Manifest.permission.RECORD_AUDIO)
                            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        permission.launch(perms.toTypedArray())
                    }
                }
                var tab by rememberSaveable { mutableIntStateOf(0) }
                Scaffold { inner ->
                    Column(Modifier.fillMaxSize().padding(inner)) {
                        TabRow(selectedTabIndex = tab) {
                            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("🎤 노래방") })
                            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("🔬 발성 분석") })
                        }
                        when (tab) {
                            0 -> KaraokeScreen(engine, sharedLink, requestMic)
                            else -> {
                                val features by engine.features.collectAsStateLifecycle()
                                val micOn by engine.micOn.collectAsStateLifecycle()
                                VoiceScreen(features, micOn, onStart = { cm -> requestMic { engine.startMic(cm) } }, onStop = engine::stopMic)
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        extractLink(intent)?.let { sharedLink = it }
    }

    /** 유튜브 앱 [공유] → seonVoice 로 받은 텍스트에서 링크만 꺼낸다 */
    private fun extractLink(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_SEND) return null
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return null
        return Regex("https?://\\S+").find(text)?.value ?: text
    }

    override fun onStop() {
        super.onStop()
        // 유튜브 앱 위 오버레이로 부르는 중이면 마이크를 유지한다 (포그라운드 서비스가 관리)
        val overlayMode = engine.state.value.mode == ClockMode.YOUTUBE_APP && engine.state.value.singing
        if (!isChangingConfigurations && !overlayMode) engine.stopMic()
    }
}
