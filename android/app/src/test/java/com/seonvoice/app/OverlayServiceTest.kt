package com.seonvoice.app

import android.content.Context
import android.view.WindowManager
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.seonvoice.app.karaoke.ClockMode
import com.seonvoice.app.overlay.OverlayContent
import com.seonvoice.app.overlay.OverlayService
import com.seonvoice.app.ui.SeonVoiceTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAudioRecord
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowWindowManagerImpl

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@Config(sdk = [35])
class OverlayServiceTest {
    @get:Rule val compose = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<SeonVoiceApp>()

    private fun quietMic() {
        // Robolectric의 가짜 마이크는 실시간 속도 없이 버퍼를 즉시 돌려주므로 조용한 소스로 바꾼다
        ShadowAudioRecord.setSourceProvider {
            object : ShadowAudioRecord.AudioRecordSource {
                override fun readInFloatArray(a: FloatArray?, off: Int, n: Int, blocking: Boolean): Int { Thread.sleep(20); return 0 }
            }
        }
    }

    /**
     * 서비스 수명주기와 엔진 상태. (오버레이 창의 음정 막대는 무한 애니메이션이라 Robolectric 루퍼가
     * idle에 도달하지 못하므로 여기서는 권한 없음 → 창 없음 경로로 검사하고, 창 내용은 아래 테스트에서 본다)
     */
    @Test
    fun serviceStartsYouTubeModeWithManualSyncAndStopsCleanly() {
        quietMic()
        ShadowSettings.setCanDrawOverlays(false)
        val wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val windowsBefore = Shadow.extract<ShadowWindowManagerImpl>(wm).views.size // 테스트 규칙의 액티비티 창
        val controller = Robolectric.buildService(OverlayService::class.java).create().startCommand(0, 1)

        val state = app.engine.state.value
        assertEquals(ClockMode.YOUTUBE_APP, state.mode)
        assertFalse("알림 접근이 없으면 수동 싱크", state.sessionSynced)
        assertEquals("권한이 없으면 창을 띄우지 않는다", windowsBefore, Shadow.extract<ShadowWindowManagerImpl>(wm).views.size)

        controller.destroy()
        assertFalse(app.engine.state.value.singing)
    }

    @Test
    fun overlayContentShowsGuidanceAndManualSync() {
        quietMic()
        val engine = app.engine
        compose.mainClock.autoAdvance = false
        var closed = false
        compose.setContent { SeonVoiceTheme { OverlayContent(engine, onDrag = { _, _ -> }, onClose = { closed = true }) } }
        repeat(5) { compose.mainClock.advanceTimeByFrame() }

        compose.onNodeWithText("수동 싱크", substring = true).assertExists()
        compose.onNodeWithText("0.1초▶").performClick()
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        assertEquals(0.1, engine.state.value.settings.offsetSec, 1e-9)
        compose.onNodeWithText("✕").performClick()
        assertTrue(closed)
    }
}
