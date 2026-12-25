package com.bilicast.overlay.core.remux

import java.io.ByteArrayOutputStream

object H264AnnexBConverter {
    private val START_CODE = byteArrayOf(0, 0, 0, 1)

    fun toAnnexB(sample: ByteArray, nalLengthSize: Int, spsList: List<ByteArray>, ppsList: List<ByteArray>, keyframe: Boolean): ByteArray {
        val out = ByteArrayOutputStream(sample.size + 128)
        if (keyframe) {
            for (sps in spsList) {
                out.write(START_CODE); out.write(sps)
            }
            for (pps in ppsList) {
                out.write(START_CODE); out.write(pps)
            }
        }
        var p = 0
        while (p + nalLengthSize <= sample.size) {
            var len = 0
            for (i in 0 until nalLengthSize) len = (len shl 8) or (sample[p + i].toInt() and 0xFF)
            p += nalLengthSize
            if (len <= 0 || p + len > sample.size) break
            out.write(START_CODE)
            out.write(sample, p, len)
            p += len
        }
        return out.toByteArray()
    }
}
