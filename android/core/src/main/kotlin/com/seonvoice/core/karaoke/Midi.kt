package com.seonvoice.core.karaoke

/** 표준 MIDI 파일 → 멜로디 (web: src/karaoke/midi.ts) */
object Midi {
    private class RawNote(val tick: Long, val dur: Long, val midi: Int, val channel: Int)

    fun parse(bytes: ByteArray, title: String = "MIDI"): MelodyTrack {
        val r = Reader(bytes)
        if (r.str(4) != "MThd") throw IllegalArgumentException("MIDI 파일이 아닙니다 (MThd 없음)")
        val hdrLen = r.u32()
        r.u16()
        val nTracks = r.u16()
        val division = r.u16()
        r.pos += (hdrLen - 6).toInt()
        require(division and 0x8000 == 0) { "SMPTE 시간 단위 MIDI는 지원하지 않습니다" }

        val tempos = ArrayList<Pair<Long, Int>>()
        val tracks = ArrayList<List<RawNote>>()
        var t = 0
        while (t < nTracks && r.pos < bytes.size) {
            if (r.str(4) != "MTrk") throw IllegalArgumentException("손상된 MIDI 트랙")
            val len = r.u32()
            val end = r.pos + len.toInt()
            val notes = ArrayList<RawNote>()
            val on = HashMap<Int, Long>()
            var tick = 0L
            var status = 0
            while (r.pos < end) {
                tick += r.varint()
                val b = r.u8()
                if (b == 0xff) {
                    val type = r.u8()
                    val l = r.varint()
                    if (type == 0x51 && l == 3) tempos.add(tick to ((r.u8() shl 16) or (r.u8() shl 8) or r.u8()))
                    else r.pos += l
                    continue
                }
                if (b == 0xf0 || b == 0xf7) { r.pos += r.varint(); continue }
                if (b and 0x80 != 0) status = b else r.pos--
                val cmd = status and 0xf0
                val ch = status and 0x0f
                when (cmd) {
                    0x80, 0x90 -> {
                        val note = r.u8()
                        val vel = r.u8()
                        val key = (ch shl 8) or note
                        if (cmd == 0x90 && vel > 0) on.putIfAbsent(key, tick)
                        else on.remove(key)?.let { st -> notes.add(RawNote(st, tick - st, note, ch)) }
                    }
                    0xc0, 0xd0 -> r.pos += 1
                    else -> r.pos += 2
                }
            }
            r.pos = end
            tracks.add(notes)
            t++
        }

        tempos.sortBy { it.first }
        val toSec = tickToSeconds(tempos, division)
        val candidates = tracks.flatMap { tr -> tr.filter { it.channel != 9 }.groupBy { it.channel }.values }
        val best = candidates.maxByOrNull { melodyScore(it) } ?: emptyList()
        val notes = best.map { MelodyNote(toSec(it.tick), toSec(it.tick + it.dur), it.midi) }.sortedNotes()
        return MelodyTrack(title, monophonic(notes), MelodySource.MIDI)
    }

    private fun melodyScore(notes: List<RawNote>): Double {
        if (notes.size < 8) return -1.0
        val inRange = notes.count { it.midi in 48..84 }.toDouble() / notes.size
        val sorted = notes.sortedBy { it.tick }
        var overlaps = 0
        for (i in 1 until sorted.size) if (sorted[i].tick < sorted[i - 1].tick + sorted[i - 1].dur - 1) overlaps++
        val mono = 1 - overlaps.toDouble() / sorted.size
        return inRange * 2 + mono * 2 + minOf(1.0, notes.size / 200.0)
    }

    private fun monophonic(notes: List<MelodyNote>): List<MelodyNote> {
        val out = ArrayList<MelodyNote>()
        for (n in notes) {
            val prev = out.lastOrNull()
            if (prev != null && n.start < prev.end) {
                if (kotlin.math.abs(n.start - prev.start) < 0.01) {
                    if (n.midi > prev.midi) out[out.size - 1] = n
                    continue
                }
                out[out.size - 1] = prev.copy(end = n.start)
            }
            out.add(n)
        }
        return out.filter { it.end - it.start > 0.03 }
    }

    private fun tickToSeconds(tempos: List<Pair<Long, Int>>, division: Int): (Long) -> Double {
        data class Seg(val tick: Long, var us: Int, val sec: Double)
        val segs = arrayListOf(Seg(0, 500000, 0.0))
        for ((tick, us) in tempos) {
            val last = segs.last()
            if (tick == last.tick) last.us = us
            else segs.add(Seg(tick, us, last.sec + (tick - last.tick).toDouble() * last.us / division / 1e6))
        }
        return { tick ->
            val s = segs.last { it.tick <= tick }
            s.sec + (tick - s.tick).toDouble() * s.us / division / 1e6
        }
    }

    private class Reader(private val b: ByteArray) {
        var pos = 0
        fun u8(): Int {
            if (pos >= b.size) throw IllegalArgumentException("MIDI 파일이 잘렸습니다")
            return b[pos++].toInt() and 0xff
        }
        fun u16(): Int = (u8() shl 8) or u8()
        fun u32(): Long = (u8().toLong() shl 24) or (u8().toLong() shl 16) or (u8().toLong() shl 8) or u8().toLong()
        fun str(n: Int): String = String(CharArray(n) { u8().toChar() })
        fun varint(): Int {
            var v = 0
            repeat(4) {
                val c = u8()
                v = (v shl 7) or (c and 0x7f)
                if (c and 0x80 == 0) return v
            }
            return v
        }
    }
}
