package com.bilicast.overlay.core.remux

object AdtsFrameBuilder {
    fun build(aac: ByteArray, audioObjectType: Int, sampleRateIndex: Int, channelConfig: Int): ByteArray {
        val profile = (audioObjectType - 1).coerceIn(0, 3)
        val frameLen = aac.size + 7
        val h = ByteArray(7)
        h[0] = 0xFF.toByte()
        h[1] = 0xF1.toByte()
        h[2] = ((profile shl 6) or ((sampleRateIndex and 0x0F) shl 2) or ((channelConfig shr 2) and 0x01)).toByte()
        h[3] = (((channelConfig and 0x03) shl 6) or ((frameLen shr 11) and 0x03)).toByte()
        h[4] = ((frameLen shr 3) and 0xFF).toByte()
        h[5] = (((frameLen and 0x07) shl 5) or 0x1F).toByte()
        h[6] = 0xFC.toByte()
        val out = ByteArray(7 + aac.size)
        System.arraycopy(h, 0, out, 0, 7)
        System.arraycopy(aac, 0, out, 7, aac.size)
        return out
    }
}
