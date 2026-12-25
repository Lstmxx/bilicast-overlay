package com.bilicast.overlay.core.remux

data class DashSeg(
    val index: Int,
    val offset: Long,
    val size: Long,
    val startMs: Long,
    val durationMs: Long
)

object SidxParser {
    fun parse(sidx: ByteArray, baseOffset: Long): List<DashSeg> {
        val boxes = Mp4BoxParser.boxes(sidx)
        val box = boxes.firstOrNull { it.type == "sidx" } ?: return emptyList()
        val p = box.payloadStart
        val ver = sidx[p].toInt() and 0xFF
        var q = p + 4
        q += 4 // reference_ID
        val timescale = Mp4BoxParser.readU32(sidx, q); q += 4
        val ept: Long
        val firstOffset: Long
        if (ver == 0) {
            ept = Mp4BoxParser.readU32(sidx, q).toLong(); q += 4
            firstOffset = Mp4BoxParser.readU32(sidx, q).toLong(); q += 4
        } else {
            ept = Mp4BoxParser.readU64(sidx, q); q += 8
            firstOffset = Mp4BoxParser.readU64(sidx, q); q += 8
        }
        q += 2 // reserved
        val count = Mp4BoxParser.readU16(sidx, q); q += 2
        val ts = if (timescale > 0) timescale else 90000
        val out = ArrayList<DashSeg>(count)
        var offset = baseOffset + firstOffset
        var timeTicks = ept
        for (i in 0 until count) {
            if (q + 12 > sidx.size) break
            val r1 = Mp4BoxParser.readU32(sidx, q); q += 4
            val dur = Mp4BoxParser.readU32(sidx, q); q += 4
            q += 4 // SAP
            val refType = (r1 ushr 31) and 1
            val refSize = (r1 and 0x7FFFFFFF).toLong()
            if (refType == 1) {
                // hierarchical reference: skip (not expected for Bilibili DASH)
                continue
            }
            val startMs = timeTicks * 1000L / ts
            val durMs = dur * 1000L / ts
            out.add(DashSeg(out.size, offset, refSize, startMs, durMs))
            offset += refSize
            timeTicks += dur
        }
        return out
    }
}
