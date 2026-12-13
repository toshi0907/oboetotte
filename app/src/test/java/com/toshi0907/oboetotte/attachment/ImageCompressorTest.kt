package com.toshi0907.oboetotte.attachment

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageCompressorTest {
    @Test
    fun isCompressionTarget() {
        assertTrue(ImageCompressor.isCompressionTarget("image/jpeg"))
        assertTrue(ImageCompressor.isCompressionTarget("IMAGE/PNG"))
        assertTrue(ImageCompressor.isCompressionTarget("image/heic"))
        assertFalse(ImageCompressor.isCompressionTarget("image/gif"))
        assertFalse(ImageCompressor.isCompressionTarget("image/svg+xml"))
        assertFalse(ImageCompressor.isCompressionTarget("application/pdf"))
        assertFalse(ImageCompressor.isCompressionTarget(null))
    }

    @Test
    fun sampleSizeFor_keepsLongSideAtLeastMax() {
        assertEquals(1, ImageCompressor.sampleSizeFor(2001, 2000))
        assertEquals(1, ImageCompressor.sampleSizeFor(3999, 2000))
        assertEquals(2, ImageCompressor.sampleSizeFor(4000, 2000))
        assertEquals(2, ImageCompressor.sampleSizeFor(6000, 2000))
        assertEquals(4, ImageCompressor.sampleSizeFor(8000, 2000))
    }

    @Test
    fun scaledSize_keepsAspectRatio() {
        assertEquals(2000 to 1500, ImageCompressor.scaledSize(4000, 3000, 2000))
        assertEquals(1500 to 2000, ImageCompressor.scaledSize(3000, 4000, 2000))
        assertEquals(2000 to 1, ImageCompressor.scaledSize(10000, 1, 2000))
        assertEquals(1800 to 1200, ImageCompressor.scaledSize(1800, 1200, 2000))
    }

    @Test
    fun renameForFormat() {
        assertEquals("IMG_1.jpg", ImageCompressor.renameForFormat("IMG_1.heic", ImageCompressor.Format.JPEG))
        assertEquals("IMG_1.JPEG", ImageCompressor.renameForFormat("IMG_1.JPEG", ImageCompressor.Format.JPEG))
        assertEquals("a.png", ImageCompressor.renameForFormat("a.png", ImageCompressor.Format.PNG))
        assertEquals("a.jpg", ImageCompressor.renameForFormat("a.png", ImageCompressor.Format.JPEG))
        assertEquals("noext", ImageCompressor.renameForFormat("noext", ImageCompressor.Format.JPEG))
        assertEquals(".hidden", ImageCompressor.renameForFormat(".hidden", ImageCompressor.Format.JPEG))
    }

    private fun pngWithChunks(vararg types: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A))
        types.forEach { type ->
            val data = ByteArray(13)
            out.write(byteArrayOf(0, 0, 0, data.size.toByte()))
            out.write(type.toByteArray(Charsets.US_ASCII))
            out.write(data)
            out.write(ByteArray(4)) // CRC
        }
        return out.toByteArray()
    }

    private fun webp(chunk: String, flags: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("RIFF".toByteArray())
        out.write(ByteArray(4))
        out.write("WEBP".toByteArray())
        out.write(chunk.toByteArray())
        out.write(byteArrayOf(10, 0, 0, 0, flags.toByte()))
        out.write(ByteArray(20))
        return out.toByteArray()
    }

    @Test
    fun isAnimated_detectsApng() {
        assertTrue(ImageCompressor.isAnimated(ByteArrayInputStream(pngWithChunks("IHDR", "acTL", "IDAT", "IEND"))))
        assertFalse(ImageCompressor.isAnimated(ByteArrayInputStream(pngWithChunks("IHDR", "IDAT", "acTL", "IEND"))))
        assertFalse(ImageCompressor.isAnimated(ByteArrayInputStream(pngWithChunks("IHDR", "IDAT", "IEND"))))
    }

    @Test
    fun isAnimated_pngScanLimit() {
        val ancillary62 = Array(62) { "tEXt" }
        val ancillary63 = Array(63) { "tEXt" }
        // 調べる範囲内のacTLは検出する。
        assertTrue(ImageCompressor.isAnimated(ByteArrayInputStream(pngWithChunks("IHDR", *ancillary62, "acTL", "IDAT"))))
        // 範囲を超えて判定できない場合も、アニメーションの可能性があるためtrue(縮小しない)。
        assertTrue(ImageCompressor.isAnimated(ByteArrayInputStream(pngWithChunks("IHDR", *ancillary63, "acTL", "IDAT"))))
        assertTrue(ImageCompressor.isAnimated(ByteArrayInputStream(pngWithChunks("IHDR", *ancillary63, "IDAT"))))
        // 範囲内でIDATに達すれば静止画。
        assertFalse(ImageCompressor.isAnimated(ByteArrayInputStream(pngWithChunks("IHDR", *ancillary62, "IDAT"))))
    }

    @Test
    fun isAnimated_detectsAnimatedWebp() {
        assertTrue(ImageCompressor.isAnimated(ByteArrayInputStream(webp("VP8X", 0x02))))
        assertFalse(ImageCompressor.isAnimated(ByteArrayInputStream(webp("VP8X", 0x10))))
        assertFalse(ImageCompressor.isAnimated(ByteArrayInputStream(webp("VP8 ", 0x02))))
    }

    @Test
    fun isAnimated_falseForJpegAndTruncatedData() {
        assertFalse(ImageCompressor.isAnimated(ByteArrayInputStream(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()))))
        assertFalse(ImageCompressor.isAnimated(ByteArrayInputStream(ByteArray(0))))
        assertFalse(ImageCompressor.isAnimated(ByteArrayInputStream(pngWithChunks("IHDR").copyOf(20))))
    }
}
