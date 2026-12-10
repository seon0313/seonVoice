package com.seonvoice.core

import com.seonvoice.core.analysis.Framer
import com.seonvoice.core.analysis.VoiceAnalyzer
import com.seonvoice.core.analysis.VoiceFeatures
import com.seonvoice.core.dsp.Dsp
import com.seonvoice.core.dsp.Lpc
import com.seonvoice.core.dsp.Music
import com.seonvoice.core.dsp.Synth
import com.seonvoice.core.dsp.Yin
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DspTest {
    @Test
    fun nearestNote() {
        assertEquals("A4", Music.nearestNote(440.0).name)
        assertEquals("C4", Music.nearestNote(261.63).name)
        assertEquals(20.0, Music.nearestNote(440 * Math.pow(2.0, 20 / 1200.0)).cents, 0.1)
    }

    @Test
    fun yinTracksSines() {
        for (hz in listOf(82.4, 220.0, 440.0, 987.8)) {
            val sr = 24000.0
            val x = FloatArray(1024) { sin(2 * PI * hz * it / sr).toFloat() }
            val r = Yin.estimate(x, sr, 60.0, 1400.0, 0.15)
            assertTrue(abs(1200 * log2(r.f0 / hz)) < 3, "hz=$hz got ${r.f0}")
        }
    }

    @Test
    fun formantsOfVowels() {
        for ((v, truth) in Synth.VOWELS) {
            val x = Dsp.decimate(Synth.vowel(120.0, truth, 48000.0, 0.2).copyOfRange(4800, 6240), 4)
            val r = Lpc.lpc(Dsp.applyWindow(Dsp.preEmphasis(x), Dsp.hann(x.size)), 14)
            val f = Lpc.formantsFromEnvelope(Lpc.envelopeDb(r.a, r.error), 12000.0 / 512, maxHz = 5900.0)
            for (target in truth.take(2)) {
                val closest = f.minBy { abs(it - target) }
                assertTrue(abs(closest - target) / target < 0.12, "/$v/ target $target got $f")
            }
        }
    }

    @Test
    fun framerOverlaps() {
        val starts = ArrayList<Float>()
        val fr = Framer(1000, 8, 4) { s, _ -> starts.add(s[0]) }
        val data = FloatArray(20) { it.toFloat() }
        var i = 0
        while (i < 20) { val c = data.copyOfRange(i, minOf(20, i + 3)); fr.push(c); i += 3 }
        assertEquals(listOf(0f, 4f, 8f, 12f), starts)
    }

    @Test
    fun analyzerEndToEnd() {
        val sr = 48000
        val an = VoiceAnalyzer()
        var last: VoiceFeatures? = null
        val fr = Framer(sr, 2048, 1024) { s, t -> last = an.analyze(s, sr, t) }
        fr.push(Synth.vowel(261.63, Synth.VOWELS.getValue('a'), sr.toDouble(), 0.5))
        val f = last!!
        assertTrue(f.pitch.voiced)
        assertEquals("C4", f.pitch.note)
        assertTrue(abs(f.pitch.cents) < 5)
        assertTrue(f.formants.size >= 2)
        assertTrue((f.vocalTract?.size ?: 0) > 5)
        assertFalse(an.analyze(FloatArray(2048), sr, 0.0).pitch.voiced)
    }
}
