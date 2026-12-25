package com.bilicast.overlay

import com.bilicast.overlay.core.remux.SidxParser
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer

class SidxParserTest {
    private fun buildSidx(): ByteArray {
        val payload = ByteBuffer.allocate(56)
        payload.put(1) // version 1
        payload.put(0); payload.put(0); payload.put(0) // flags
        payload.putInt(1) // reference_ID
        payload.putInt(16000) // timescale
        payload.putLong(0L) // earliest_presentation_time
        payload.putLong(0L) // first_offset
        payload.putShort(0) // reserved
        payload.putShort(2) // reference_count
        // ref 0: size 1000, dur 80000 (5s)
        payload.putInt(1000)
        payload.putInt(80000)
        payload.putInt(0x90000000.toInt())
        // ref 1: size 2000, dur 80000 (5s)
        payload.putInt(2000)
        payload.putInt(80000)
        payload.putInt(0x90000000.toInt())
        val body = payload.array()
        val box = ByteBuffer.allocate(8 + body.size)
        box.putInt(8 + body.size)
        box.put("sidx".toByteArray(Charsets.ISO_8859_1))
        box.put(body)
        return box.array()
    }

    @Test
    fun parsesVersion1SidxReferences() {
        val segs = SidxParser.parse(buildSidx(), 1698L)
        assertEquals(2, segs.size)
        assertEquals(1698L, segs[0].offset)
        assertEquals(1000L, segs[0].size)
        assertEquals(0L, segs[0].startMs)
        assertEquals(5000L, segs[0].durationMs)
        assertEquals(2698L, segs[1].offset)
        assertEquals(2000L, segs[1].size)
        assertEquals(5000L, segs[1].startMs)
        assertEquals(5000L, segs[1].durationMs)
    }
}
