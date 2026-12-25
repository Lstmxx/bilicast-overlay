package com.bilicast.overlay.core.remux

import java.io.ByteArrayOutputStream

/** Minimal MPEG-TS muxer: PAT/PMT + H.264 video PES + AAC (ADTS) audio PES. */
class TsMuxer {
    private var ccPat = 0
    private var ccPmt = 0
    private var ccVideo = 0
    private var ccAudio = 0

    private val pmtPid = 0x1000
    private val videoPid = 0x100
    private val audioPid = 0x101

    fun writeTables(out: ByteArrayOutputStream) {
        writeSection(out, 0, buildPat(), ccPat).also { ccPat = (ccPat + 1) and 0x0F }
        writeSection(out, pmtPid, buildPmt(), ccPmt).also { ccPmt = (ccPmt + 1) and 0x0F }
    }

    fun writeVideo(out: ByteArrayOutputStream, annexB: ByteArray, pts90: Long, dts90: Long, keyframe: Boolean) {
        val pes = buildPes(0xE0, annexB, pts90, dts90, video = true)
        var off = 0
        var first = true
        while (off < pes.size) {
            val cap = if (first) 176 else 184
            val len = minOf(cap, pes.size - off)
            val chunk = pes.copyOfRange(off, off + len)
            writePacket(out, videoPid, chunk, pusi = first, pcr90 = if (first) dts90 else null, randomAccess = first && keyframe, cc = ccVideo)
            ccVideo = (ccVideo + 1) and 0x0F
            off += len
            first = false
        }
    }

    fun writeAudio(out: ByteArrayOutputStream, adts: ByteArray, pts90: Long) {
        val pes = buildPes(0xC0, adts, pts90, pts90, video = false)
        var off = 0
        var first = true
        while (off < pes.size) {
            val len = minOf(184, pes.size - off)
            val chunk = pes.copyOfRange(off, off + len)
            writePacket(out, audioPid, chunk, pusi = first, pcr90 = null, randomAccess = false, cc = ccAudio)
            ccAudio = (ccAudio + 1) and 0x0F
            off += len
            first = false
        }
    }

    private fun buildPes(streamId: Int, payload: ByteArray, pts90: Long, dts90: Long, video: Boolean): ByteArray {
        val out = ByteArrayOutputStream(payload.size + 20)
        out.write(0); out.write(0); out.write(1); out.write(streamId)
        val pesLen = 8 + payload.size
        if (video || pesLen > 0xFFFF) {
            out.write(0); out.write(0)
        } else {
            out.write((pesLen shr 8) and 0xFF); out.write(pesLen and 0xFF)
        }
        out.write(0x80)
        val hasDts = pts90 != dts90
        out.write(if (hasDts) 0xC0 else 0x80)
        out.write(if (hasDts) 10 else 5)
        out.write(ptsBytes(pts90, if (hasDts) 0x3 else 0x2))
        if (hasDts) out.write(ptsBytes(dts90, 0x1))
        out.write(payload)
        return out.toByteArray()
    }

    private fun ptsBytes(pts: Long, prefix: Int): ByteArray {
        return byteArrayOf(
            ((prefix shl 4) or (((pts shr 30) and 0x07) shl 1).toInt() or 1).toByte(),
            ((pts shr 22) and 0xFF).toByte(),
            ((((pts shr 15) and 0x7F) shl 1) or 1).toByte(),
            ((pts shr 7) and 0xFF).toByte(),
            (((pts and 0x7F) shl 1) or 1).toByte()
        )
    }

    private fun writeSection(out: ByteArrayOutputStream, pid: Int, section: ByteArray, cc: Int) {
        val payload = ByteArray(184)
        payload[0] = 0 // pointer field
        System.arraycopy(section, 0, payload, 1, section.size)
        for (i in 1 + section.size until 184) payload[i] = 0xFF.toByte()
        writePacket(out, pid, payload, pusi = true, pcr90 = null, randomAccess = false, cc = cc)
    }

    private fun writePacket(out: ByteArrayOutputStream, pid: Int, payload: ByteArray, pusi: Boolean, pcr90: Long?, randomAccess: Boolean, cc: Int) {
        val pkt = ByteArray(188)
        pkt[0] = 0x47
        pkt[1] = ((if (pusi) 0x40 else 0) or ((pid shr 8) and 0x1F)).toByte()
        pkt[2] = (pid and 0xFF).toByte()

        val pcrLen = if (pcr90 != null) 6 else 0
        val minAf = if (pcr90 != null) 1 + 1 + pcrLen else 0 // length byte + flags + pcr
        val needAf = payload.size < 184 || pcr90 != null || randomAccess
        if (!needAf) {
            pkt[3] = ((0x1 shl 4) or (cc and 0x0F)).toByte()
            System.arraycopy(payload, 0, pkt, 4, 184)
        } else {
            val afTotal = 184 - payload.size // includes length byte
            val afc = if (afTotal > 0) 3 else 1
            pkt[3] = ((afc shl 4) or (cc and 0x0F)).toByte()
            if (afTotal > 0) {
                val afLen = afTotal - 1
                var pos = 4
                pkt[pos++] = afLen.toByte()
                if (afLen >= 1) {
                    var flags = 0
                    if (randomAccess) flags = flags or 0x40
                    if (pcr90 != null) flags = flags or 0x10
                    pkt[pos++] = flags.toByte()
                    if (pcr90 != null && afLen >= 7) {
                        val base = pcr90 and 0x1FFFFFFFFL
                        pkt[pos++] = ((base shr 25) and 0xFF).toByte()
                        pkt[pos++] = ((base shr 17) and 0xFF).toByte()
                        pkt[pos++] = ((base shr 9) and 0xFF).toByte()
                        pkt[pos++] = ((base shr 1) and 0xFF).toByte()
                        pkt[pos++] = (((base and 1L) shl 7) or 0x7E).toByte()
                        pkt[pos++] = 0
                    }
                    while (pos < 4 + afTotal) pkt[pos++] = 0xFF.toByte()
                }
            }
            System.arraycopy(payload, 0, pkt, 4 + afTotal, payload.size)
        }
        out.write(pkt)
    }

    private fun buildPat(): ByteArray {
        val body = ByteArray(13)
        body[0] = 0x00 // table id
        body[1] = 0xB0.toByte()
        body[2] = 13
        body[3] = 0x00; body[4] = 0x01 // tsid
        body[5] = 0xC1.toByte()
        body[6] = 0x00; body[7] = 0x00
        body[8] = 0x00; body[9] = 0x01 // program 1
        body[10] = (0xE0 or ((pmtPid shr 8) and 0x1F)).toByte()
        body[11] = (pmtPid and 0xFF).toByte()
        val crc = crc32(body, 0, 12)
        body[12] = ((crc ushr 24) and 0xFF).toByte()
        val section = ByteArray(16)
        System.arraycopy(body, 0, section, 0, 12)
        // section_length covers bytes after section_length field: 5 + 4 + crc(4) = 13? recompute below
        return patPmtWrap(body, 12)
    }

    private fun buildPmt(): ByteArray {
        val streams = 2
        val sectionLen = 5 + 4 + streams * 5 + 4 // 5 fixed + pcr/info(4) + streams + crc
        val total = 3 + sectionLen
        val b = ByteArray(total)
        b[0] = 0x02
        b[1] = (0xB0 or ((sectionLen shr 8) and 0x0F)).toByte()
        b[2] = (sectionLen and 0xFF).toByte()
        b[3] = 0x00; b[4] = 0x01
        b[5] = 0xC1.toByte(); b[6] = 0x00; b[7] = 0x00
        b[8] = (0xE0 or ((videoPid shr 8) and 0x1F)).toByte()
        b[9] = (videoPid and 0xFF).toByte()
        b[10] = 0xF0.toByte(); b[11] = 0x00
        var p = 12
        // video H.264
        b[p++] = 0x1B
        b[p++] = (0xE0 or ((videoPid shr 8) and 0x1F)).toByte()
        b[p++] = (videoPid and 0xFF).toByte()
        b[p++] = 0xF0.toByte(); b[p++] = 0x00
        // audio AAC ADTS
        b[p++] = 0x0F
        b[p++] = (0xE0 or ((audioPid shr 8) and 0x1F)).toByte()
        b[p++] = (audioPid and 0xFF).toByte()
        b[p++] = 0xF0.toByte(); b[p++] = 0x00
        val crc = crc32(b, 0, p)
        b[p++] = ((crc ushr 24) and 0xFF).toByte()
        b[p++] = ((crc ushr 16) and 0xFF).toByte()
        b[p++] = ((crc ushr 8) and 0xFF).toByte()
        b[p++] = (crc and 0xFF).toByte()
        return b
    }

    private fun patPmtWrap(body: ByteArray, crcOffset: Int): ByteArray {
        // PAT section: table_id(1) + flags/len(2) + 5 fixed + 4 program + crc(4) = 16
        val b = ByteArray(16)
        b[0] = 0x00
        val sectionLen = 13
        b[1] = (0xB0 or ((sectionLen shr 8) and 0x0F)).toByte()
        b[2] = (sectionLen and 0xFF).toByte()
        b[3] = 0x00; b[4] = 0x01
        b[5] = 0xC1.toByte(); b[6] = 0x00; b[7] = 0x00
        b[8] = 0x00; b[9] = 0x01
        b[10] = (0xE0 or ((pmtPid shr 8) and 0x1F)).toByte()
        b[11] = (pmtPid and 0xFF).toByte()
        val crc = crc32(b, 0, 12)
        b[12] = ((crc ushr 24) and 0xFF).toByte()
        b[13] = ((crc ushr 16) and 0xFF).toByte()
        b[14] = ((crc ushr 8) and 0xFF).toByte()
        b[15] = (crc and 0xFF).toByte()
        return b
    }

    private fun crc32(data: ByteArray, off: Int, len: Int): Int {
        var crc = -1
        for (i in off until off + len) {
            crc = crc xor ((data[i].toInt() and 0xFF) shl 24)
            for (j in 0 until 8) {
                crc = if (crc and Int.MIN_VALUE != 0) (crc shl 1) xor 0x04C11DB7 else crc shl 1
            }
        }
        return crc
    }
}
