package com.bilicast.overlay

import com.bilicast.overlay.core.media.QualitySelector
import com.bilicast.overlay.core.net.DashData
import com.bilicast.overlay.core.net.DashStream
import com.bilicast.overlay.core.net.FormatInfo
import com.bilicast.overlay.core.net.PlayUrlData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QualitySelectorTest {
    private fun stream(id: Int, codecid: Int, bw: Long, audio: Boolean = false) = DashStream(
        id = id,
        baseUrl = "https://example.com/$id.m4s",
        backupUrls = emptyList(),
        bandwidth = bw,
        codecid = codecid,
        codecs = if (audio) "mp4a.40.2" else if (codecid == 7) "avc1.640033" else "hvc1.1.6.L120.90",
        width = if (audio) 0 else 1920,
        height = if (audio) 0 else 1080,
        frameRate = "60",
        initRange = "0-100",
        indexRange = "101-200"
    )

    private fun play(streams: List<DashStream>): PlayUrlData = PlayUrlData(
        quality = 80,
        acceptQuality = listOf(116, 112, 80, 64, 32, 16),
        supportFormats = listOf(FormatInfo(116, "1080P 60帧", "1080P60"), FormatInfo(80, "1080P 高清", "1080P")),
        dash = DashData(streams, listOf(stream(30280, 0, 153322, audio = true), stream(30216, 0, 67206, audio = true)), 299500L),
        durl = emptyList(),
        timelengthMs = 299500L
    )

    @Test
    fun vipWithAvcGets1080P60Default() {
        val p = play(listOf(stream(116, 7, 5_000_000), stream(80, 7, 2_000_000), stream(116, 12, 4_000_000)))
        val opts = QualitySelector.buildOptions(p, isVip = true, isLogin = true)
        assertTrue(opts.first { it.qn == 116 }.available)
        assertTrue(opts.first { it.qn == 80 }.available)
        assertFalse(opts.first { it.qn == 64 }.available)
        assertEquals(116, QualitySelector.defaultQuality(opts))
    }

    @Test
    fun nonVipSeesVipQualitiesDisabledWithReason() {
        val p = play(listOf(stream(64, 7, 1_000_000), stream(32, 7, 500_000)))
        val opts = QualitySelector.buildOptions(p, isVip = false, isLogin = true)
        val q116 = opts.first { it.qn == 116 }
        assertFalse(q116.available)
        assertEquals("需大会员", q116.reason)
        assertTrue(opts.first { it.qn == 64 }.available)
        assertEquals(64, QualitySelector.defaultQuality(opts))
    }

    @Test
    fun hevcOnlyQualityIsUnavailableForTv() {
        val p = play(listOf(stream(80, 12, 2_000_000)))
        val opts = QualitySelector.buildOptions(p, isVip = true, isLogin = true)
        val q80 = opts.first { it.qn == 80 }
        assertFalse(q80.available)
        assertTrue(q80.reason.contains("HEVC"))
    }

    @Test
    fun selectPicksAvcVideoAndBestAacAudio() {
        val p = play(listOf(stream(64, 7, 1_000_000), stream(64, 12, 800_000)))
        val bundle = QualitySelector.select(p, 64)
        assertEquals(7, bundle.video.codecid)
        assertEquals(30280, bundle.audio?.id)
        assertEquals("720P", bundle.label)
    }
}
