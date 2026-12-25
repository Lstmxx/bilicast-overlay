package com.bilicast.overlay.core.remux

data class Sample(
    val offset: Int,
    val size: Int,
    val duration: Int,
    val flags: Int,
    val ctsOffset: Int
)

data class ParsedSegment(
    val trackId: Int,
    val baseDecodeTime: Long,
    val samples: List<Sample>
)

object Fmp4SegmentParser {
    fun parse(seg: ByteArray, expectTrackId: Int): ParsedSegment? {
        val top = Mp4BoxParser.boxes(seg)
        val moof = top.firstOrNull { it.type == "moof" } ?: return null
        val traf = Mp4BoxParser.boxes(seg, moof.payloadStart, moof.end).firstOrNull { it.type == "traf" } ?: return null
        var trackId = expectTrackId
        var baseDataOffset = 0L
        var defaultDuration = 0
        var defaultSize = 0
        var defaultFlags = 0
        var baseDecodeTime = 0L
        var sampleCount = 0
        var dataOffset = 0
        var hasDataOffset = false
        var firstSampleFlags = -1
        val entries = ArrayList<IntArray>() // [duration, size, flags, cts]

        for (b in Mp4BoxParser.boxes(seg, traf.payloadStart, traf.end)) {
            val p = b.payloadStart
            when (b.type) {
                "tfhd" -> {
                    val flags = ((seg[p + 1].toInt() and 0xFF) shl 16) or ((seg[p + 2].toInt() and 0xFF) shl 8) or (seg[p + 3].toInt() and 0xFF)
                    var q = p + 4
                    trackId = Mp4BoxParser.readU32(seg, q); q += 4
                    if (flags and 0x1 != 0) { baseDataOffset = Mp4BoxParser.readU64(seg, q); q += 8 }
                    if (flags and 0x2 != 0) { q += 4 }
                    if (flags and 0x8 != 0) { defaultDuration = Mp4BoxParser.readU32(seg, q); q += 4 }
                    if (flags and 0x10 != 0) { defaultSize = Mp4BoxParser.readU32(seg, q); q += 4 }
                    if (flags and 0x20 != 0) { defaultFlags = Mp4BoxParser.readU32(seg, q); q += 4 }
                }
                "tfdt" -> {
                    val ver = seg[p].toInt() and 0xFF
                    baseDecodeTime = if (ver == 1) Mp4BoxParser.readU64(seg, p + 4) else Mp4BoxParser.readU32(seg, p + 4).toLong()
                }
                "trun" -> {
                    val ver = seg[p].toInt() and 0xFF
                    val flags = ((seg[p + 1].toInt() and 0xFF) shl 16) or ((seg[p + 2].toInt() and 0xFF) shl 8) or (seg[p + 3].toInt() and 0xFF)
                    var q = p + 4
                    sampleCount = Mp4BoxParser.readU32(seg, q); q += 4
                    if (flags and 0x1 != 0) { dataOffset = Mp4BoxParser.readU32(seg, q); q += 4; hasDataOffset = true }
                    if (flags and 0x4 != 0) { firstSampleFlags = Mp4BoxParser.readU32(seg, q); q += 4 }
                    for (i in 0 until sampleCount) {
                        var dur = defaultDuration
                        var size = defaultSize
                        var sflags = defaultFlags
                        var cts = 0
                        if (flags and 0x100 != 0) { dur = Mp4BoxParser.readU32(seg, q); q += 4 }
                        if (flags and 0x200 != 0) { size = Mp4BoxParser.readU32(seg, q); q += 4 }
                        if (flags and 0x400 != 0) { sflags = Mp4BoxParser.readU32(seg, q); q += 4 }
                        if (flags and 0x800 != 0) { cts = Mp4BoxParser.readU32(seg, q); q += 4 }
                        if (i == 0 && firstSampleFlags >= 0) sflags = firstSampleFlags
                        entries.add(intArrayOf(dur, size, sflags, cts))
                    }
                }
            }
        }
        if (entries.isEmpty()) return null
        if (trackId != expectTrackId && expectTrackId != 0) {
            // still parse using actual track
        }
        val dataStart: Int = if (hasDataOffset) {
            moof.start + dataOffset
        } else {
            val mdat = top.firstOrNull { it.type == "mdat" }
            mdat?.payloadStart ?: moof.end
        }
        var pos = dataStart
        val samples = ArrayList<Sample>(entries.size)
        for (e in entries) {
            samples.add(Sample(pos, e[1], e[0], e[2], e[3]))
            pos += e[1]
        }
        return ParsedSegment(trackId, baseDecodeTime, samples)
    }

    fun isKeyframe(flags: Int): Boolean {
        // ISO BMFF sample_flags: bit 16 (0x00010000) = sample_is_non_sync_sample
        return (flags and 0x00010000) == 0
    }
}
