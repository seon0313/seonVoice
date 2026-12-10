package com.seonvoice.core.karaoke

import java.net.URI

object YouTube {
    private val ID = Regex("^[A-Za-z0-9_-]{11}$")

    /** 유튜브 링크에서 영상 ID 추출 (watch?v=, youtu.be/, shorts/, embed/, live/, music.youtube.com) */
    fun parseId(input: String): String? {
        val s = input.trim()
        if (ID.matches(s)) return s
        val uri = runCatching { URI(if (s.startsWith("http")) s else "https://$s") }.getOrNull() ?: return null
        val host = (uri.host ?: return null).removePrefix("www.").removePrefix("m.").removePrefix("music.")
        val path = uri.rawPath ?: ""
        val id = when (host) {
            "youtu.be" -> path.trimStart('/').substringBefore('/')
            "youtube.com", "youtube-nocookie.com" -> {
                val v = uri.rawQuery?.split('&')?.firstOrNull { it.startsWith("v=") }?.removePrefix("v=")
                v ?: Regex("^/(shorts|embed|live|v)/([^/?#]+)").find(path)?.groupValues?.get(2)
            }
            else -> null
        }
        return id?.takeIf { ID.matches(it) }
    }
}
