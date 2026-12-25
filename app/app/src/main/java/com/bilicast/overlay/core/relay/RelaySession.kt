package com.bilicast.overlay.core.relay

import com.bilicast.overlay.core.media.StreamBundle
import com.bilicast.overlay.core.remux.AdtsFrameBuilder
import com.bilicast.overlay.core.remux.ByteRangeSource
import com.bilicast.overlay.core.remux.DashSeg
import com.bilicast.overlay.core.remux.Fmp4SegmentParser
import com.bilicast.overlay.core.remux.H264AnnexBConverter
import com.bilicast.overlay.core.remux.HlsPlaylist
import com.bilicast.overlay.core.remux.InitInfo
import com.bilicast.overlay.core.remux.Mp4BoxParser
import com.bilicast.overlay.core.remux.SidxParser
import com.bilicast.overlay.core.remux.TsMuxer
import com.bilicast.overlay.util.Logx
import java.io.ByteArrayOutputStream
import java.io.IOException

class RelaySession(
    val token: String,
    val bundle: StreamBundle,
    private val source: ByteRangeSource
) {
    @Volatile var videoInit: InitInfo? = null
    @Volatile var audioInit: InitInfo? = null
    @Volatile var videoSegs: List<DashSeg> = emptyList()
    @Volatile var audioSegs: List<DashSeg> = emptyList()
    val progressiveUrl: String? = bundle.progressiveUrl
    val isProgressive: Boolean get() = progressiveUrl != null && bundle.video.baseUrl.isEmpty()

    private val videoUrls: List<String> = (listOf(bundle.video.baseUrl) + bundle.video.backupUrls).filter { it.isNotBlank() }
    private val audioUrls: List<String> = (bundle.audio?.let { listOf(it.baseUrl) + it.backupUrls } ?: emptyList()).filter { it.isNotBlank() }
    private val lock = Any()
    private val tsCache = object : LinkedHashMap<Int, ByteArray>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ByteArray>?): Boolean = size > 6
    }

    val durationMs: Long get() = if (videoSegs.isNotEmpty()) videoSegs.sumOf { it.durationMs } else bundle.durationMs

    fun prepare() {
        if (isProgressive) return
        val v = bundle.video
        if (v.baseUrl.isBlank()) throw IOException("no video url")
        val (va, vb) = parseRange(v.initRange)
        val vInitBytes = source.fetch(videoUrls, va, vb)
        val vInit = Mp4BoxParser.parseInit(vInitBytes) ?: throw IOException("parse video init failed")
        if (!vInit.isVideo || vInit.spsList.isEmpty()) throw IOException("invalid video init")
        videoInit = vInit
        if (v.indexRange.isBlank()) throw IOException("no indexRange")
        val (ia, ib) = parseRange(v.indexRange)
        val sidxBytes = source.fetch(videoUrls, ia, ib)
        val segs = SidxParser.parse(sidxBytes, ib + 1)
        if (segs.isEmpty()) throw IOException("empty sidx")
        videoSegs = segs
        Logx.i("Relay", "video ready: segs=${segs.size} durMs=${durationMs} track=${vInit.trackId} ts=${vInit.timescale}")

        val a = bundle.audio
        if (a != null && a.baseUrl.isNotBlank() && a.initRange.isNotBlank() && a.indexRange.isNotBlank()) {
            try {
                val (aa, ab) = parseRange(a.initRange)
                val aInitBytes = source.fetch(audioUrls, aa, ab)
                val aInit = Mp4BoxParser.parseInit(aInitBytes)
                if (aInit != null) {
                    audioInit = aInit
                    val (sa, sb) = parseRange(a.indexRange)
                    val aSidx = source.fetch(audioUrls, sa, sb)
                    audioSegs = SidxParser.parse(aSidx, sb + 1)
                    Logx.i("Relay", "audio ready: segs=${audioSegs.size} track=${aInit.trackId} ts=${aInit.timescale} aot=${aInit.audioObjectType} sri=${aInit.sampleRateIndex} ch=${aInit.channelConfig}")
                }
            } catch (e: Exception) {
                Logx.e("Relay", "audio prepare failed, video-only", e)
                audioInit = null
                audioSegs = emptyList()
            }
        }
    }

    fun playlist(): String {
        if (isProgressive) return ""
        return HlsPlaylist.build(videoSegs, durationMs)
    }

    fun segment(index: Int): ByteArray {
        synchronized(lock) {
            tsCache[index]?.let { return it }
            val vSeg = videoSegs.getOrNull(index) ?: throw IOException("segment $index out of range")
            val vInit = videoInit ?: throw IOException("not prepared")
            val t0 = vSeg.startMs
            val t1 = t0 + vSeg.durationMs
            val frames = ArrayList<Frame>()
            val vBytes = source.fetch(videoUrls, vSeg.offset, vSeg.offset + vSeg.size - 1)
            val vParsed = Fmp4SegmentParser.parse(vBytes, vInit.trackId) ?: throw IOException("parse video seg failed")
            var ticks = vParsed.baseDecodeTime
            for (s in vParsed.samples) {
                if (s.offset < 0 || s.offset + s.size > vBytes.size) continue
                val sampleBytes = vBytes.copyOfRange(s.offset, s.offset + s.size)
                val dtsMs = ticks * 1000L / vInit.timescale
                val ctsMs = s.ctsOffset * 1000L / vInit.timescale
                ticks += if (s.duration > 0) s.duration else 1
                val key = Fmp4SegmentParser.isKeyframe(s.flags)
                val annexB = H264AnnexBConverter.toAnnexB(sampleBytes, vInit.nalLengthSize, vInit.spsList, vInit.ppsList, key)
                frames.add(Frame((dtsMs + ctsMs) * 90, dtsMs * 90, annexB, true, key))
            }
            val aInit = audioInit
            if (aInit != null && audioSegs.isNotEmpty()) {
                for (aSeg in audioSegs) {
                    if (aSeg.startMs >= t1 || aSeg.startMs + aSeg.durationMs <= t0) continue
                    try {
                        val aBytes = source.fetch(audioUrls, aSeg.offset, aSeg.offset + aSeg.size - 1)
                        val aParsed = Fmp4SegmentParser.parse(aBytes, aInit.trackId) ?: continue
                        var aticks = aParsed.baseDecodeTime
                        for (s in aParsed.samples) {
                            if (s.offset < 0 || s.offset + s.size > aBytes.size) continue
                            val dtsMs = aticks * 1000L / aInit.timescale
                            aticks += if (s.duration > 0) s.duration else 1
                            if (dtsMs < t0 || dtsMs >= t1) continue
                            val aac = aBytes.copyOfRange(s.offset, s.offset + s.size)
                            val adts = AdtsFrameBuilder.build(aac, aInit.audioObjectType, aInit.sampleRateIndex, aInit.channelConfig)
                            frames.add(Frame(dtsMs * 90, dtsMs * 90, adts, false, false))
                        }
                    } catch (e: Exception) {
                        Logx.e("Relay", "audio seg fetch/parse failed seg=${aSeg.index}", e)
                    }
                }
            }
            frames.sortBy { it.dts90 }
            val out = ByteArrayOutputStream(frames.sumOf { it.data.size } + 4096)
            val muxer = TsMuxer()
            muxer.writeTables(out)
            for (f in frames) {
                if (f.video) muxer.writeVideo(out, f.data, f.pts90, f.dts90, f.key)
                else muxer.writeAudio(out, f.data, f.pts90)
            }
            val bytes = out.toByteArray()
            tsCache[index] = bytes
            Logx.i("Relay", "seg $index built: frames=${frames.size} bytes=${bytes.size} t=[$t0,$t1)")
            return bytes
        }
    }

    fun clear() {
        synchronized(lock) { tsCache.clear() }
    }

    private data class Frame(val pts90: Long, val dts90: Long, val data: ByteArray, val video: Boolean, val key: Boolean)

    private fun parseRange(range: String): Pair<Long, Long> {
        val parts = range.split("-")
        val a = parts.getOrNull(0)?.toLongOrNull() ?: 0L
        val b = parts.getOrNull(1)?.toLongOrNull() ?: a
        return a to b
    }
}
