package com.bilicast.overlay

import com.bilicast.overlay.core.media.LinkParser
import com.bilicast.overlay.core.media.ParsedLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkParserTest {
    @Test
    fun parsesBvFromShareText() {
        val p = LinkParser.parse("【2027春晚小品】 https://www.bilibili.com/video/BV1ZfSszkEgj?share_source=copy_web")
        assertTrue(p is ParsedLink.Bvid)
        assertEquals("BV1ZfSszkEgj", (p as ParsedLink.Bvid).bvid)
    }

    @Test
    fun parsesPlainBv() {
        val p = LinkParser.parse("BV1ZfSszkEgj")
        assertTrue(p is ParsedLink.Bvid)
        assertEquals("BV1ZfSszkEgj", (p as ParsedLink.Bvid).bvid)
    }

    @Test
    fun parsesShortLink() {
        val p = LinkParser.parse("看这个 https://b23.tv/abc123XYZ 哈哈")
        assertTrue(p is ParsedLink.Short)
        assertEquals("https://b23.tv/abc123XYZ", (p as ParsedLink.Short).url)
    }

    @Test
    fun parsesBangumiEp() {
        val p = LinkParser.parse("https://www.bilibili.com/bangumi/play/ep123456?from=search")
        assertTrue(p is ParsedLink.Ep)
        assertEquals(123456L, (p as ParsedLink.Ep).epId)
    }

    @Test
    fun parsesAvNumber() {
        val p = LinkParser.parse("https://www.bilibili.com/video/av170001")
        assertTrue(p is ParsedLink.Avid)
        assertEquals(170001L, (p as ParsedLink.Avid).aid)
    }

    @Test
    fun returnsNoneForEmptyOrIrrelevantText() {
        assertTrue(LinkParser.parse(null) is ParsedLink.None)
        assertTrue(LinkParser.parse("hello world") is ParsedLink.None)
        assertTrue(LinkParser.parse("https://example.com/page") is ParsedLink.None)
    }
}
