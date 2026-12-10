package com.seonvoice.core.karaoke

/** 노래방 가이드 음 (음정 막대 하나) */
data class MelodyNote(val start: Double, val end: Double, val midi: Int)

enum class MelodySource { MIDI, AUDIO, MANUAL }

data class MelodyTrack(val title: String, val notes: List<MelodyNote>, val source: MelodySource) {
    val duration: Double get() = notes.maxOfOrNull { it.end } ?: 0.0

    /** time에 울리는 음 (이진 탐색) */
    fun noteAt(time: Double): MelodyNote? {
        var lo = 0
        var hi = notes.size - 1
        var idx = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (notes[mid].start <= time) { idx = mid; lo = mid + 1 } else hi = mid - 1
        }
        var i = idx
        while (i >= 0 && i > idx - 4) {
            if (notes[i].end > time) return notes[i]
            i--
        }
        return null
    }

    fun notesBetween(from: Double, to: Double): List<MelodyNote> = notes.filter { it.end > from && it.start < to }
}

internal fun List<MelodyNote>.sortedNotes() = sortedWith(compareBy({ it.start }, { it.midi }))
