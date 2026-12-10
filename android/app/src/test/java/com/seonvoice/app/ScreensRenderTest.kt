package com.seonvoice.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.seonvoice.app.ui.PitchBars
import com.seonvoice.app.ui.SeonVoiceTheme
import com.seonvoice.app.karaoke.TrailPoint
import com.seonvoice.app.ui.VoiceScreen
import com.seonvoice.core.analysis.Framer
import com.seonvoice.core.analysis.VoiceAnalyzer
import com.seonvoice.core.analysis.VoiceFeatures
import com.seonvoice.core.dsp.Synth
import com.seonvoice.core.karaoke.GuidanceState
import com.seonvoice.core.karaoke.KaraokeCoach
import com.seonvoice.core.karaoke.MelodyNote
import com.seonvoice.core.karaoke.MelodySource
import com.seonvoice.core.karaoke.MelodyTrack
import com.seonvoice.core.analysis.Pitch
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreensRenderTest {
    @get:Rule val compose = createComposeRule()

    /** 첫 프레임 그리기까지 끝났는지 확인 (Canvas draw 블록 예외도 여기서 드러난다) */
    private fun drawn() {
        compose.waitForIdle()
        compose.onRoot().assertExists()
    }

    @Test
    fun voiceScreenShowsAnalyzedVowel() {
        val sr = 48000
        val analyzer = VoiceAnalyzer()
        var last: VoiceFeatures? = null
        Framer(sr, 2048, 1024) { s, t -> last = analyzer.analyze(s, sr, t) }
            .push(Synth.vowel(220.0, Synth.VOWELS.getValue('a'), sr.toDouble(), 0.6))
        compose.setContent { SeonVoiceTheme { VoiceScreen(last, micOn = true, onStart = {}, onStop = {}) } }
        compose.onNodeWithText("A3").assertExists()
        drawn()
    }

    @Test
    fun pitchBarsRenderGuidance() {
        val notes = listOf(60, 62, 64, 65, 67, 65, 64, 62).mapIndexed { i, m -> MelodyNote(i * 0.5, i * 0.5 + 0.45, m) }
        val track = MelodyTrack("test", notes, MelodySource.MIDI)
        val coach = KaraokeCoach(track)
        val trail = ArrayList<TrailPoint>()
        var g = coach.update(0.0, null)
        var t = 0.15
        while (t < 1.9) {
            val target = track.noteAt(t - 0.12)?.midi ?: 60
            val sung = target - if (t > 1.5) 0.5 else 0.0 // 마지막 음은 50센트 낮게
            val r = kotlin.math.round(sung).toInt()
            g = coach.update(t, Pitch(true, 0.0, 1.0, r, (sung - r) * 100, ""))
            if (g.displayMidi.isFinite()) trail.add(TrailPoint(t, g.displayMidi, g.state == GuidanceState.OK))
            t += 0.02
        }
        check(g.state == GuidanceState.UP) { "expected UP, got ${g.state}" }
        val now = t
        // PitchBars는 매 프레임 시각을 읽는 무한 애니메이션이므로 시계를 수동으로 돌린다
        compose.mainClock.autoAdvance = false
        compose.setContent {
            SeonVoiceTheme {
                Column {
                    PitchBars(track, 0, g, trail, time = { now }, modifier = Modifier.width(411.dp).height(260.dp))
                }
            }
        }
        repeat(10) { compose.mainClock.advanceTimeByFrame() }
        compose.onRoot().assertExists()
    }
}
