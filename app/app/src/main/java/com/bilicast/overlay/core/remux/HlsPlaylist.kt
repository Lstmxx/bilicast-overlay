package com.bilicast.overlay.core.remux

import java.util.Locale
import kotlin.math.ceil

object HlsPlaylist {
    fun build(segs: List<DashSeg>, totalDurationMs: Long): String {
        val maxDur = segs.maxOfOrNull { it.durationMs } ?: 5000L
        val target = ceil(maxDur / 1000.0).toInt().coerceAtLeast(1)
        val sb = StringBuilder()
        sb.append("#EXTM3U\n")
        sb.append("#EXT-X-VERSION:3\n")
        sb.append("#EXT-X-TARGETDURATION:").append(target).append("\n")
        sb.append("#EXT-X-MEDIA-SEQUENCE:0\n")
        sb.append("#EXT-X-PLAYLIST-TYPE:VOD\n")
        for (s in segs) {
            sb.append("#EXTINF:").append(String.format(Locale.US, "%.3f", s.durationMs / 1000.0)).append(",\n")
            sb.append("seg/").append(s.index).append(".ts\n")
        }
        sb.append("#EXT-X-ENDLIST\n")
        return sb.toString()
    }
}
