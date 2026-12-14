package com.toshi0907.oboetotte

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ZoomMathTest {
    private val delta = 0.001f

    @Test
    fun clampScale_keepsWithinRange() {
        assertEquals(1f, ZoomMath.clampScale(0.3f), delta)
        assertEquals(3f, ZoomMath.clampScale(3f), delta)
        assertEquals(ZoomMath.MAX_SCALE, ZoomMath.clampScale(20f), delta)
    }

    @Test
    fun fittedSize_fitsWideContentToWidth() {
        val fitted = ZoomMath.fittedSize(Size(2000f, 1000f), Size(1000f, 2000f))
        assertEquals(1000f, fitted.width, delta)
        assertEquals(500f, fitted.height, delta)
    }

    @Test
    fun fittedSize_fitsTallContentToHeight() {
        val fitted = ZoomMath.fittedSize(Size(500f, 4000f), Size(1000f, 2000f))
        assertEquals(250f, fitted.width, delta)
        assertEquals(2000f, fitted.height, delta)
    }

    @Test
    fun fittedSize_returnsZeroForEmptyContent() {
        assertEquals(Size.Zero, ZoomMath.fittedSize(Size(0f, 100f), Size(1000f, 2000f)))
    }

    @Test
    fun zoomAbout_keepsFocusPointInPlace() {
        // 中心から(100, 50)の位置を2倍に拡大すると、その点が動かないよう逆向きに(100, 50)ずらす
        val offset = ZoomMath.zoomAbout(1f, 2f, Offset.Zero, Offset(100f, 50f))
        assertEquals(-100f, offset.x, delta)
        assertEquals(-50f, offset.y, delta)
    }

    @Test
    fun zoomAbout_centerFocusKeepsOffsetScaled() {
        val offset = ZoomMath.zoomAbout(2f, 4f, Offset(10f, -20f), Offset.Zero)
        assertEquals(20f, offset.x, delta)
        assertEquals(-40f, offset.y, delta)
    }

    @Test
    fun clampOffset_resetsAtMinScale() {
        assertEquals(Offset.Zero, ZoomMath.clampOffset(Offset(50f, 50f), 1f, Size(1000f, 500f), Size(1000f, 2000f)))
    }

    @Test
    fun clampOffset_limitsToContentEdges() {
        // 幅1000の内容を2倍にすると左右に500ずつはみ出す。高さ500×2=1000は画面(2000)より小さいので縦は中央固定
        val offset = ZoomMath.clampOffset(Offset(900f, 300f), 2f, Size(1000f, 500f), Size(1000f, 2000f))
        assertEquals(500f, offset.x, delta)
        assertEquals(0f, offset.y, delta)
    }

    @Test
    fun pdfRenderSize_scalesToTargetWidth() {
        assertEquals(Pair(1000, 2000), ZoomMath.pdfRenderSize(100, 200, 1000, 8_000_000L))
    }

    @Test
    fun pdfRenderSize_shrinksWhenTooManyPixels() {
        val (width, height) = ZoomMath.pdfRenderSize(100, 400, 2000, 1_000_000L)!!
        assertEquals(500, width)
        assertEquals(2000, height)
    }

    @Test
    fun pdfRenderSize_rejectsInvalidPage() {
        assertNull(ZoomMath.pdfRenderSize(0, 100, 1000, 8_000_000L))
    }

    @Test
    fun pdfRenderSize_rejectsSizeThatCannotFitCap() {
        // 幅1画素に切り上げると高さだけで上限を超える極端に細長いページ
        assertNull(ZoomMath.pdfRenderSize(1, 20_000_000, 2160, 8_000_000L))
    }
}
