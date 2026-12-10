package com.seonvoice.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class MainActivityTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun frames(n: Int = 5) = repeat(n) { compose.mainClock.advanceTimeByFrame() }

    @Test
    fun karaokeScreenAndLinkParsing() {
        compose.mainClock.autoAdvance = false
        frames()
        compose.onNodeWithText("🎤 수동 싱크로 시작 (TV·PC 재생)").assertExists()
        compose.onNodeWithText("🎼 MIDI").assertExists()

        // 잘못된 링크 → 안내 문구
        compose.onNodeWithText("확인").performClick()
        frames()
        compose.onNodeWithText("유튜브 링크를 인식하지 못했습니다.").assertExists()

        // 올바른 링크 → 영상 영역 생성 + 상태 변경
        compose.onNodeWithText("유튜브 링크 (TJ노래방 등)").performTextInput("https://youtu.be/dQw4w9WgXcQ")
        compose.onNodeWithText("확인").performClick()
        frames()
        // 앱 안 재생 대신 유튜브 앱 경로를 기본으로 제안
        compose.onNodeWithText("▶ 유튜브 앱에서 부르기 (추천)").assertExists()
        compose.onNodeWithText("앱 안에서 재생해 보기 (유튜브가 막을 수 있음)").assertExists()
    }

    @Test
    fun voiceTab() {
        compose.mainClock.autoAdvance = false
        frames()
        compose.onNodeWithText("🔬 발성 분석").performClick()
        frames()
        compose.onNodeWithText("🎙 마이크 시작").assertIsDisplayed()
    }
}
