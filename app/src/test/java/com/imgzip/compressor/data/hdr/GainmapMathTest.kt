package com.imgzip.compressor.data.hdr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class GainmapMathTest {

    @Test
    fun hlgInverseOetf_anchors75PercentToDiffuseWhite() {
        val scene75 = GainmapMath.hlgInverseOetf(0.75f)
        assertTrue(abs(scene75 * 3.77416f - 1.0f) < 0.01f)
        assertEquals(0f, GainmapMath.hlgInverseOetf(0f), 1e-6f)
        assertTrue(GainmapMath.hlgInverseOetf(1.0f) > 0.99f)
    }

    @Test
    fun hlgRowToSdrAndLogGain_preservesShadowsAndExtendsHighlights() {
        val hlgRow = floatArrayOf(
            0.10f, 0.10f, 0.10f,
            0.40f, 0.40f, 0.40f,
            0.75f, 0.75f, 0.75f,
            0.98f, 0.98f, 0.98f,
        )
        val argb = IntArray(4)
        val logGain = FloatArray(4)
        GainmapMath.hlgRowToSdrAndLogGain(hlgRow, 4, argb, 0, logGain, 0)

        val luma = { idx: Int -> (argb[idx] ushr 16) and 0xFF }
        assertTrue("Monotonic sRGB brightness", luma(0) < luma(1) && luma(1) < luma(2) && luma(2) < luma(3))
        assertTrue("Diffuse white 75% maps below 255", luma(2) in 200..248)
        assertEquals("Shadow should have ~0 EV boost", 0f, logGain[0], 0.05f)
        assertTrue("Specular peak should carry positive HDR gain (>1.5 stops)", logGain[3] > 1.5f)
    }

    @Test
    fun analyticalGainmap_protectsShadowsAndSkinWhileLiftingSpecular() {
        val w = 64
        val h = 64
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                pixels[y * w + x] = when {
                    x < 24 -> (0xFF shl 24) or (30 shl 16) or (30 shl 8) or 30
                    x < 44 -> (0xFF shl 24) or (228 shl 16) or (175 shl 8) or 145
                    else -> (0xFF shl 24) or (252 shl 16) or (252 shl 8) or 252
                }
            }
        }
        val res = GainmapMath.computeAnalyticalGainmap(pixels, w, h)
        assertEquals(w, res.width)
        assertEquals(h, res.height)
        assertTrue("Expected dynamic ratioMax in [2.8, 5.0], got ${res.ratioMax}", res.ratioMax in 2.8f..5.0f)

        val alpha = { x: Int, y: Int -> res.alphaBytes[y * w + x].toInt() and 0xFF }
        val shadowGain = alpha(10, 32)
        val skinGain = alpha(34, 32)
        val highlightGain = alpha(54, 32)
        assertTrue("Shadow lift should be zero ($shadowGain)", shadowGain <= 4)
        assertTrue("Highlight ($highlightGain) must exceed skin ($skinGain)", highlightGain > skinGain + 35)
    }

    @Test
    fun guidedUpsampleGainmap_scalesDimensionsAndProducesSmoothEdges() {
        val lowW = 16
        val lowH = 12
        val dstW = 48
        val dstH = 36
        val lowNgm = FloatArray(lowW * lowH) { idx ->
            if (idx % lowW >= lowW / 2) 0.90f else 0.0f
        }
        val guideLuma = FloatArray(dstW * dstH) { idx ->
            if (idx % dstW >= dstW / 2) 0.95f else 0.15f
        }
        val res = GainmapMath.guidedUpsampleGainmap(lowNgm, lowW, lowH, 0.85f, guideLuma, dstW, dstH)
        assertEquals(dstW, res.width)
        assertEquals(dstH, res.height)
        assertTrue(res.ratioMax in 2.5f..5.0f)
        val left = res.alphaBytes[18 * dstW + 6].toInt() and 0xFF
        val right = res.alphaBytes[18 * dstW + 40].toInt() and 0xFF
        assertTrue("Bright side ($right) >> dark side ($left)", right > left + 150)
    }

    @Test
    fun jpegMpfPatcher_preservesAndPatchesOffsetAcrossPrimaryResize() {
        val gainmap = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xDB.toByte(), 0x11, 0x22, 0xFF.toByte(), 0xD9.toByte(),
        )
        val tiff = ByteArray(8 + 2 + 12 + 32)
        tiff[0] = 'M'.code.toByte(); tiff[1] = 'M'.code.toByte()
        tiff[3] = 0x2A; tiff[7] = 0x08
        tiff[9] = 0x01
        tiff[10] = 0xB0.toByte(); tiff[11] = 0x02
        tiff[17] = 0x20
        tiff[21] = 22
        val tiffStartInPrimary = 2 + 4 + 4
        val primaryPrefix = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(),
            0xFF.toByte(), 0xE2.toByte(),
            (((4 + tiff.size + 2) ushr 8) and 0xFF).toByte(),
            ((4 + tiff.size + 2) and 0xFF).toByte(),
            'M'.code.toByte(), 'P'.code.toByte(), 'F'.code.toByte(), 0,
        )
        val primarySuffix = byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0x01, 0x02, 0xFF.toByte(), 0xD9.toByte())
        val origPrimarySize = primaryPrefix.size + tiff.size + primarySuffix.size
        val origOffset = origPrimarySize - tiffStartInPrimary
        tiff[45] = gainmap.size.toByte()
        tiff[49] = origOffset.toByte()

        val combinedOrig = primaryPrefix + tiff + primarySuffix + gainmap
        val split = JpegMpfPatcher.splitPrimaryAndGainmap(combinedOrig)!!
        assertEquals(origPrimarySize, split.primaryJpeg.size)
        assertEquals(gainmap.size, split.gainmapJpeg.size)

        val fakeApp1 = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), 0x00, 0x0A, 1, 2, 3, 4, 5, 6, 7, 8)
        val modifiedPrimary = split.primaryJpeg.copyOfRange(0, 2) + fakeApp1 +
            split.primaryJpeg.copyOfRange(2, split.primaryJpeg.size)
        val recombined = JpegMpfPatcher.recombineWithGainmap(modifiedPrimary, split.gainmapJpeg)

        val split2 = JpegMpfPatcher.splitPrimaryAndGainmap(recombined)!!
        assertEquals(modifiedPrimary.size, split2.primaryJpeg.size)
        assertTrue(gainmap.contentEquals(split2.gainmapJpeg))
    }
}
