package com.bilicast.overlay.core.remux

import java.nio.ByteBuffer

data class Box(val type: String, val start: Int, val size: Int, val headerSize: Int) {
    val payloadStart: Int get() = start + headerSize
    val end: Int get() = start + size
}

data class InitInfo(
    val trackId: Int,
    val timescale: Int,
    val durationTicks: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val isVideo: Boolean,
    val spsList: List<ByteArray> = emptyList(),
    val ppsList: List<ByteArray> = emptyList(),
    val nalLengthSize: Int = 4,
    val audioObjectType: Int = 2,
    val sampleRateIndex: Int = 4,
    val channelConfig: Int = 2
)

object Mp4BoxParser {
    private val SAMPLE_RATES = intArrayOf(
        96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050,
        16000, 12000, 11025, 8000, 7350, 0, 0, 0
    )

    fun boxes(data: ByteArray, start: Int = 0, end: Int = data.size): List<Box> {
        val out = ArrayList<Box>()
        var p = start
        while (p + 8 <= end) {
            var size = readU32(data, p)
            val type = String(data, p + 4, 4, Charsets.ISO_8859_1)
            var hdr = 8
            if (size == 1) {
                if (p + 16 > end) break
                size = readU64(data, p + 8).toInt()
                hdr = 16
            } else if (size == 0) {
                size = end - p
            }
            if (size < hdr || p + size > end) break
            out.add(Box(type, p, size, hdr))
            p += size
        }
        return out
    }

    fun find(data: ByteArray, box: Box, type: String): Box? = boxes(data, box.payloadStart, box.end).firstOrNull { it.type == type }

    fun parseInit(data: ByteArray): InitInfo? {
        val top = boxes(data)
        val moov = top.firstOrNull { it.type == "moov" } ?: return null
        val trak = boxes(data, moov.payloadStart, moov.end).firstOrNull { it.type == "trak" } ?: return null
        val tkhd = boxes(data, trak.payloadStart, trak.end).firstOrNull { it.type == "tkhd" }
        val mdia = boxes(data, trak.payloadStart, trak.end).firstOrNull { it.type == "mdia" } ?: return null
        val mdhd = boxes(data, mdia.payloadStart, mdia.end).firstOrNull { it.type == "mdhd" }
        val hdlr = boxes(data, mdia.payloadStart, mdia.end).firstOrNull { it.type == "hdlr" }
        val minf = boxes(data, mdia.payloadStart, mdia.end).firstOrNull { it.type == "minf" } ?: return null
        val stbl = boxes(data, minf.payloadStart, minf.end).firstOrNull { it.type == "stbl" } ?: return null
        val stsd = boxes(data, stbl.payloadStart, stbl.end).firstOrNull { it.type == "stsd" } ?: return null

        val trackId = if (tkhd != null) {
            val p = tkhd.payloadStart
            val ver = data[p].toInt() and 0xFF
            if (ver == 1) readU32(data, p + 4 + 16) else readU32(data, p + 4 + 8)
        } else 1

        var timescale = 90000
        var durationTicks = 0L
        if (mdhd != null) {
            val p = mdhd.payloadStart
            val ver = data[p].toInt() and 0xFF
            if (ver == 1) {
                timescale = readU32(data, p + 4 + 16)
                durationTicks = readU64(data, p + 4 + 20)
            } else {
                timescale = readU32(data, p + 4 + 8)
                durationTicks = readU32(data, p + 4 + 12).toLong()
            }
        }
        if (timescale <= 0) timescale = 90000
        val durationMs = if (durationTicks > 0) durationTicks * 1000L / timescale else 0L

        val handler = if (hdlr != null) String(data, hdlr.payloadStart + 8, 4, Charsets.ISO_8859_1) else ""
        val entry = boxes(data, stsd.payloadStart + 8, stsd.end).firstOrNull() ?: return null
        val entryType = entry.type

        return when (entryType) {
            "avc1", "avc3" -> {
                val p = entry.payloadStart
                val width = readU16(data, p + 24)
                val height = readU16(data, p + 26)
                val avcC = boxes(data, p + 78, entry.end).firstOrNull { it.type == "avcC" }
                var sps = emptyList<ByteArray>()
                var pps = emptyList<ByteArray>()
                var lenSize = 4
                if (avcC != null) {
                    val q = avcC.payloadStart
                    lenSize = (data[q + 4].toInt() and 0x03) + 1
                    var r = q + 5
                    val numSps = data[r].toInt() and 0x1F
                    r += 1
                    val spsList = ArrayList<ByteArray>()
                    for (i in 0 until numSps) {
                        val l = readU16(data, r); r += 2
                        spsList.add(data.copyOfRange(r, r + l)); r += l
                    }
                    val numPps = data[r].toInt() and 0xFF
                    r += 1
                    val ppsList = ArrayList<ByteArray>()
                    for (i in 0 until numPps) {
                        val l = readU16(data, r); r += 2
                        ppsList.add(data.copyOfRange(r, r + l)); r += l
                    }
                    sps = spsList
                    pps = ppsList
                }
                InitInfo(trackId, timescale, durationTicks, durationMs, width, height, true, sps, pps, lenSize)
            }
            "mp4a" -> {
                val p = entry.payloadStart
                val channelCount = readU16(data, p + 16)
                val esds = boxes(data, p + 28, entry.end).firstOrNull { it.type == "esds" }
                var aot = 2
                var sri = 4
                var ch = channelCount.coerceIn(1, 7)
                if (esds != null) {
                    val asc = parseEsds(data, esds.payloadStart + 4, esds.end)
                    if (asc != null && asc.isNotEmpty()) {
                        val bits = BitReader(asc)
                        var objType = bits.read(5)
                        if (objType == 31) objType = 32 + bits.read(6)
                        aot = objType
                        var idx = bits.read(4)
                        if (idx == 15) {
                            val rate = bits.read(24)
                            idx = SAMPLE_RATES.indexOfFirst { it == rate }.let { if (it >= 0) it else 4 }
                        }
                        sri = idx
                        val cfgCh = bits.read(4)
                        if (cfgCh > 0) ch = cfgCh
                    }
                }
                InitInfo(trackId, timescale, durationTicks, durationMs, 0, 0, false, audioObjectType = aot, sampleRateIndex = sri, channelConfig = ch)
            }
            else -> InitInfo(trackId, timescale, durationTicks, durationMs, 0, 0, handler == "vide")
        }
    }

    private fun parseEsds(data: ByteArray, start: Int, end: Int): ByteArray? {
        var p = start
        while (p < end - 2) {
            val tag = data[p].toInt() and 0xFF
            p += 1
            var len = 0
            var count = 0
            while (p < end && count < 4) {
                val b = data[p].toInt() and 0xFF
                p += 1
                len = (len shl 7) or (b and 0x7F)
                count += 1
                if ((b and 0x80) == 0) break
            }
            if (tag == 0x05) {
                return if (p + len <= end) data.copyOfRange(p, p + len) else data.copyOfRange(p, end)
            }
            if (tag == 0x03) {
                p += 3 // ES_ID(2) + flags(1)
                continue
            }
            if (tag == 0x04) {
                p += 13 // objectType(1)+streamType(1)+bufferSize(3)+maxBitrate(4)+avgBitrate(4)
                continue
            }
            p += len
        }
        return null
    }

    private class BitReader(private val data: ByteArray) {
        private var bitPos = 0
        fun read(n: Int): Int {
            var v = 0
            for (i in 0 until n) {
                val byteIdx = bitPos / 8
                if (byteIdx >= data.size) return v shl (n - i)
                val bit = (data[byteIdx].toInt() shr (7 - (bitPos % 8))) and 1
                v = (v shl 1) or bit
                bitPos += 1
            }
            return v
        }
    }

    fun readU16(d: ByteArray, p: Int): Int = ((d[p].toInt() and 0xFF) shl 8) or (d[p + 1].toInt() and 0xFF)
    fun readU32(d: ByteArray, p: Int): Int = ((d[p].toInt() and 0xFF) shl 24) or ((d[p + 1].toInt() and 0xFF) shl 16) or
        ((d[p + 2].toInt() and 0xFF) shl 8) or (d[p + 3].toInt() and 0xFF)
    fun readU64(d: ByteArray, p: Int): Long = (readU32(d, p).toLong() shl 32) or (readU32(d, p + 4).toLong() and 0xFFFFFFFFL)
}
