package com.seonvoice.core

import com.seonvoice.core.analysis.Pitch
import com.seonvoice.core.dsp.Music
import com.seonvoice.core.dsp.Synth
import com.seonvoice.core.karaoke.CoachOptions
import com.seonvoice.core.karaoke.GuidanceState
import com.seonvoice.core.karaoke.KaraokeCoach
import com.seonvoice.core.karaoke.MelodyExtractor
import com.seonvoice.core.karaoke.MelodyNote
import com.seonvoice.core.karaoke.MelodySource
import com.seonvoice.core.karaoke.MelodyTrack
import com.seonvoice.core.karaoke.Midi
import com.seonvoice.core.karaoke.YouTube
import com.seonvoice.core.karaoke.offsetForFirstNoteAt
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KaraokeTest {
    /** (midi, startBeat, beats) 트랙들로 SMF 생성. tpq 480, 기본 120bpm */
    private fun buildMidi(tracks: List<List<Triple<Int, Int, Int>>>, tempoUs: Int? = null): ByteArray {
        fun vl(v0: Int): List<Int> {
            var v = v0
            val out = mutableListOf(v and 0x7f)
            v = v shr 7
            while (v != 0) { out.add(0, (v and 0x7f) or 0x80); v = v shr 7 }
            return out
        }
        val tpq = 480
        val bos = ByteArrayOutputStream()
        bos.write(byteArrayOf(0x4d, 0x54, 0x68, 0x64, 0, 0, 0, 6, 0, 1, 0, tracks.size.toByte(), (tpq shr 8).toByte(), (tpq and 255).toByte()))
        tracks.forEachIndexed { ti, notes ->
            val ev = ArrayList<Pair<Int, List<Int>>>()
            if (ti == 0 && tempoUs != null) ev.add(0 to listOf(0xff, 0x51, 3, tempoUs shr 16 and 255, tempoUs shr 8 and 255, tempoUs and 255))
            for ((m, s, d) in notes) {
                ev.add(s * tpq to listOf(0x90 or ti, m, 100))
                ev.add((s + d) * tpq to listOf(0x80 or ti, m, 0))
            }
            ev.sortWith(compareBy({ it.first }, { it.second[0] and 0xf0 }))
            val data = ArrayList<Int>()
            var last = 0
            for ((tick, bytes) in ev) { data.addAll(vl(tick - last)); data.addAll(bytes); last = tick }
            data.addAll(listOf(0, 0xff, 0x2f, 0))
            bos.write(byteArrayOf(0x4d, 0x54, 0x72, 0x6b))
            bos.write(byteArrayOf((data.size shr 24).toByte(), (data.size shr 16).toByte(), (data.size shr 8).toByte(), data.size.toByte()))
            bos.write(ByteArray(data.size) { data[it].toByte() })
        }
        return bos.toByteArray()
    }

    private val melody = List(16) { Triple(60 + it % 8, it, 1) }
    private val chords = List(8) { i -> listOf(listOf(36, 43, 48), listOf(41, 48, 53))[i % 2].map { Triple(it, i * 2, 2) } }.flatten()

    @Test
    fun midiTiming() {
        val t = Midi.parse(buildMidi(listOf(melody)))
        assertEquals(0.5, t.notes[1].start, 1e-6)
        assertEquals(61, t.notes[1].midi)
        assertEquals(1.2, Midi.parse(buildMidi(listOf(melody), 600000)).notes[2].start, 1e-6)
    }

    @Test
    fun midiPicksMelodyTrack() {
        val t = Midi.parse(buildMidi(listOf(chords, melody)))
        assertEquals(16, t.notes.size)
        assertEquals(60, t.notes[0].midi)
        assertFailsWith<IllegalArgumentException> { Midi.parse(byteArrayOf(1, 2, 3, 4)) }
    }

    @Test
    fun extractsMelodyFromMix() {
        val sr = 22050
        val seq = listOf(60, 64, 67, 64, 62, 65, 69, 67)
        val dur = 0.5
        val n = (seq.size * dur * sr).roundToInt()
        val mix = FloatArray(n)
        val vowels = listOf('a', 'e', 'o', 'i')
        seq.forEachIndexed { i, m ->
            val v = Synth.vowel(Music.midiToHz(m.toDouble()), Synth.VOWELS.getValue(vowels[i % 4]), sr.toDouble(), dur, vibratoHz = 5.5, vibratoCents = 25.0)
            v.copyInto(mix, (i * dur * sr).roundToInt())
        }
        for (i in 0 until n) {
            val t = i.toDouble() / sr
            val bass = if ((t / 1).toInt() % 2 == 1) Music.midiToHz(41.0) else Music.midiToHz(36.0)
            var add = 0.25 * sin(2 * PI * bass * t)
            for (m in listOf(48, 52, 55)) add += 0.06 * sin(2 * PI * Music.midiToHz(m.toDouble()) * t)
            mix[i] += add.toFloat()
        }
        val track = MelodyExtractor.extract(mix, sr, "test")
        var correct = 0
        var total = 0
        var t = 0.1
        while (t < seq.size * dur - 0.1) {
            if (kotlin.math.abs(t - Math.round(t / dur) * dur) >= 0.08) {
                total++
                if (track.noteAt(t)?.midi == seq[(t / dur).toInt()]) correct++
            }
            t += 0.02
        }
        assertTrue(correct.toDouble() / total > 0.85, "accuracy ${correct.toDouble() / total}")
    }

    private val track = MelodyTrack("", listOf(MelodyNote(0.0, 10.0, 69)), MelodySource.MANUAL)
    private fun pitch(m: Double): Pitch {
        val r = m.roundToInt()
        return Pitch(true, Music.midiToHz(m), 1.0, r, (m - r) * 100, "")
    }
    private fun run(coach: KaraokeCoach, m: Double) = generateSequence(1.0) { it + 0.02 }.takeWhile { it < 1.5 }.map { coach.update(it, pitch(m)) }.last()

    @Test
    fun coachGuidance() {
        assertEquals(GuidanceState.OK, run(KaraokeCoach(track), 69.1).state)
        val flat = run(KaraokeCoach(track), 68.4)
        assertEquals(GuidanceState.UP, flat.state)
        assertEquals(-60.0, flat.diffCents, 1.0)
        assertEquals(GuidanceState.DOWN, run(KaraokeCoach(track), 69.8).state)
        assertEquals(GuidanceState.OK, run(KaraokeCoach(track, CoachOptions(octaveFree = true)), 57.0).state)
        assertEquals(GuidanceState.UP, run(KaraokeCoach(track, CoachOptions(octaveFree = false)), 57.0).state)
        val tr = run(KaraokeCoach(track, CoachOptions(transpose = 2)), 71.0)
        assertEquals(GuidanceState.OK, tr.state)
        assertEquals(71, tr.target?.midi)
        val c = KaraokeCoach(track)
        assertEquals(GuidanceState.REST, c.update(20.0, pitch(60.0)).state)
        assertEquals(GuidanceState.SILENT, c.update(2.0, Pitch.UNVOICED).state)
    }

    @Test
    fun coachScore() {
        val c = KaraokeCoach(track)
        var t = 1.0
        while (t < 2) { c.update(t, pitch(69.0)); t += 0.02 }
        while (t < 3) { c.update(t, pitch(67.0)); t += 0.02 }
        assertTrue(c.score in 41..59, "score ${c.score}")
    }

    @Test
    fun youtubeIds() {
        for (u in listOf(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=x", "https://youtu.be/dQw4w9WgXcQ?t=10",
            "youtube.com/shorts/dQw4w9WgXcQ", "https://m.youtube.com/embed/dQw4w9WgXcQ",
            "https://music.youtube.com/watch?v=dQw4w9WgXcQ", "dQw4w9WgXcQ",
        )) assertEquals("dQw4w9WgXcQ", YouTube.parseId(u), u)
        assertNull(YouTube.parseId("https://example.com/watch?v=dQw4w9WgXcQ"))
    }
}

class SyncTest {
    @Test
    fun firstNoteTapAlignsSongTime() {
        val track = MelodyTrack("", listOf(MelodyNote(12.5, 13.0, 60), MelodyNote(13.0, 14.0, 62)), MelodySource.MIDI)
        val clockAtTap = 3.2
        val offset = track.offsetForFirstNoteAt(clockAtTap)
        assertEquals(12.5, clockAtTap + offset, 1e-9)
    }
}
