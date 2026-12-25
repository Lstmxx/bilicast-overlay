package com.bilicast.overlay

import com.bilicast.overlay.core.net.WbiSigner
import org.junit.Assert.assertEquals
import org.junit.Test

class WbiSignerTest {
    private val imgKey = "7cd084941338484aae1ad9425b84077c"
    private val subKey = "4932caff0ff746eab6f01bf08b70ac45"

    @Test
    fun mixinKeyMatchesReference() {
        assertEquals("ea1db124af3c7062474693fa704f4ff8", WbiSigner.mixinKey(imgKey, subKey))
    }

    @Test
    fun signMatchesReferenceVector() {
        val params = linkedMapOf(
            "bvid" to "BV1ZfSszkEgj",
            "cid" to "44722291897",
            "qn" to "80",
            "fnval" to "4048",
            "fnver" to "0",
            "fourk" to "1"
        )
        val signed = WbiSigner.sign(params, imgKey, subKey, 1700000000L)
        assertEquals(
            "bvid=BV1ZfSszkEgj&cid=44722291897&fnval=4048&fnver=0&fourk=1&qn=80&wts=1700000000&w_rid=8bf4f5bece03bc1415ca72529e29947e",
            signed
        )
    }

    @Test
    fun extractKeyFromUrl() {
        assertEquals("7cd084941338484aae1ad9425b84077c", WbiSigner.extractKey("https://i0.hdslb.com/bfs/wbi/7cd084941338484aae1ad9425b84077c.png"))
    }
}
