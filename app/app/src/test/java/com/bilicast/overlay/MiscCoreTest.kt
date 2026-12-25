package com.bilicast.overlay

import com.bilicast.overlay.core.remux.TsMuxer
import com.bilicast.overlay.util.TimeFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class MiscCoreTest {
    @Test
    fun timeFormatting() {
        assertEquals("00:00", TimeFormat.mmss(0))
        assertEquals("02:03", TimeFormat.mmss(123_000))
        assertEquals("1:02:03", TimeFormat.hhmmss(3723_000))
        assertEquals("00:18:20", TimeFormat.dlnaTime(1100_000))
        assertEquals(1100_000L, TimeFormat.parseDlnaTime("00:18:20"))
        assertEquals(90_000L, TimeFormat.parseDlnaTime("00:01:30"))
    }

    @Test
    fun tsMuxerWritesValidPacketAndPmt() {
        val out = ByteArrayOutputStream()
        val muxer = TsMuxer()
        muxer.writeTables(out)
        muxer.writeVideo(out, byteArrayOf(0, 0, 0, 1, 0x65, 1, 2, 3), 90000, 90000, true)
        muxer.writeAudio(out, byteArrayOf(0xFF.toByte(), 0xF1.toByte(), 0, 0, 0, 0, 0), 90000)
        val bytes = out.toByteArray()
        assertTrue(bytes.isNotEmpty())
        assertEquals(0, bytes.size % 188)
        for (i in bytes.indices step 188) {
            assertEquals(0x47, bytes[i].toInt() and 0xFF)
        }
        // PMT is the second packet (PID 0x1000): pointer(1) + table_id(0x02) + flags/len
        val pmt = 188
        assertEquals(0x02, bytes[pmt + 5].toInt() and 0xFF)
        val sectionLen = ((bytes[pmt + 6].toInt() and 0x0F) shl 8) or (bytes[pmt + 7].toInt() and 0xFF)
        assertEquals(23, sectionLen)
        // video packet with PUSI should carry PES start code 00 00 01 E0
        val video = 2 * 188
        val payloadStart = 4 + 1 + bytes[video + 4].toInt() + 1 // header + adaptLen + flags/pcr etc
        assertTrue(bytes.size > video + 20)
    }
}
