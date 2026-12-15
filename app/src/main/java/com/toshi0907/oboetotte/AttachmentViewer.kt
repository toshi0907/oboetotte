package com.toshi0907.oboetotte

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.toshi0907.oboetotte.attachment.AttachmentStorage
import com.toshi0907.oboetotte.attachment.ImageCompressor
import com.toshi0907.oboetotte.data.TaskAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

private const val TAG = "AttachmentViewer"

/**
 * 添付ファイル(画像・PDF)を全画面で表示し、ピンチ操作・ダブルタップで拡大できるビューア。
 * PDFは1ページずつ左右スワイプで切り替え、[initialPage]のページから表示する。
 * 背景は黒、表示中の画像・ページの背景は白で固定する(透過部分が暗い背景に透けて読めなくなるのを防ぐため)。
 */
@Composable
fun AttachmentViewerDialog(
    attachment: TaskAttachment,
    initialPage: Int = 0,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        // ツールバーは画像の表示領域の上に別枠で置く(重ねると縦長のページの上端が隠れ、移動しても見えないため)。
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .safeDrawingPadding()
        ) {
            var pageLabel by remember { mutableStateOf<String?>(null) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = attachment.fileName,
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                pageLabel?.let {
                    Text(
                        text = it,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
                IconButton(onClick = onDismiss) {
                    Text(text = "✕", color = Color.White, style = MaterialTheme.typography.titleMedium)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clipToBounds()
            ) {
                if (attachment.mimeType == "application/pdf") {
                    PdfViewer(attachment, initialPage, onPageLabelChange = { pageLabel = it })
                } else {
                    ImageViewer(attachment)
                }
            }
        }
    }
}

@Composable
private fun ImageViewer(attachment: TaskAttachment) {
    val context = LocalContext.current
    // null: 読み込み中、Result.failure: 読み込み失敗
    val bitmap by produceState<Result<Bitmap>?>(initialValue = null, attachment.storedFileName) {
        value = withContext(Dispatchers.IO) {
            val file = AttachmentStorage.file(context, attachment.storedFileName)
            ImageCompressor.decodeOrientedPreview(file, VIEWER_IMAGE_MAX_SIZE)
                ?.let { Result.success(it) }
                ?: Result.failure(IllegalStateException("decode failed"))
        }
    }
    val zoomState = remember(attachment.storedFileName) { ZoomState() }
    ViewerContent(result = bitmap, zoomState = zoomState, errorText = "画像を表示できません")
}

@Composable
private fun PdfViewer(
    attachment: TaskAttachment,
    initialPage: Int,
    onPageLabelChange: (String?) -> Unit
) {
    val context = LocalContext.current
    val file = remember(attachment.storedFileName) {
        AttachmentStorage.file(context, attachment.storedFileName)
    }
    // null: 読み込み中、0以下: 表示できない
    val pageCount by produceState<Int?>(initialValue = null, file) {
        value = withContext(Dispatchers.IO) { pdfPageCount(file) }
    }
    val count = pageCount
    when {
        count == null -> CenterBox { CircularProgressIndicator(color = Color.White) }
        count <= 0 -> CenterBox { ViewerMessage("PDFを表示できません") }
        else -> {
            val pagerState = rememberPagerState(initialPage = initialPage.coerceIn(0, count - 1)) { count }
            val zoomStates = remember(file) { HashMap<Int, ZoomState>() }
            fun zoomStateFor(page: Int) = zoomStates.getOrPut(page) { ZoomState() }
            LaunchedEffect(pagerState.currentPage, count) {
                onPageLabelChange("${pagerState.currentPage + 1} / $count")
            }
            // 別のページへ移ったら、離れたページの拡大状態は元に戻す(戻ってきたときに全体が見えるように)。
            LaunchedEffect(pagerState.settledPage) {
                zoomStates.forEach { (page, state) -> if (page != pagerState.settledPage) state.reset() }
            }
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val targetWidthPx = with(LocalDensity.current) { maxWidth.roundToPx() }
                HorizontalPager(
                    state = pagerState,
                    // 拡大中はページ内の移動を優先し、ページ送りはしない(ダブルタップで戻してから送る)。
                    userScrollEnabled = !zoomStateFor(pagerState.currentPage).isZoomed,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    val bitmap by produceState<Result<Bitmap>?>(initialValue = null, file, page, targetWidthPx) {
                        value = withContext(Dispatchers.IO) {
                            renderPdfPage(file, page, targetWidthPx * PDF_RENDER_SCALE)
                                ?.let { Result.success(it) }
                                ?: Result.failure(IllegalStateException("render failed"))
                        }
                    }
                    ViewerContent(
                        result = bitmap,
                        zoomState = zoomStateFor(page),
                        errorText = "このページを表示できません"
                    )
                }
            }
        }
    }
}

@Composable
private fun ViewerContent(result: Result<Bitmap>?, zoomState: ZoomState, errorText: String) {
    when {
        result == null -> CenterBox { CircularProgressIndicator(color = Color.White) }
        result.isFailure -> {
            // 拡大中に描画し直して失敗した場合、拡大状態のままだとページ送りが止まったままになるため戻す。
            LaunchedEffect(zoomState) { zoomState.reset() }
            CenterBox { ViewerMessage(errorText) }
        }
        else -> ZoomableImage(result.getOrThrow(), zoomState)
    }
}

@Composable
private fun CenterBox(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun ViewerMessage(text: String) {
    Text(text = text, color = Color.White, style = MaterialTheme.typography.bodyMedium)
}

/** 画面内に収まるよう縮小表示した[bitmap]を、ピンチ操作・ダブルタップで拡大・移動できるように表示する。 */
@Composable
private fun ZoomableImage(bitmap: Bitmap, zoomState: ZoomState) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val density = LocalDensity.current
        val container = with(density) { Size(maxWidth.toPx(), maxHeight.toPx()) }
        val fitted = ZoomMath.fittedSize(
            Size(bitmap.width.toFloat(), bitmap.height.toFloat()),
            container
        )
        // 回転等で画面・表示サイズが変わったら、移動量を新しい範囲に収め直す(合成中に状態を書き換えないようSideEffectで)。
        SideEffect { zoomState.updateBounds(container, fitted) }
        val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(zoomState) {
                    detectTapGestures(onDoubleTap = { tap -> zoomState.toggleAt(tap) })
                }
                .pointerInput(zoomState) {
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        // 指の動きがタッチスロップを超えるまでは拡大・移動として扱わず消費もしない
                        // (わずかに指が動いただけでダブルタップが取り消されないように)。
                        var pastTouchSlop = false
                        var accumulatedZoom = 1f
                        var accumulatedPan = Offset.Zero
                        do {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            // 1本指かつ等倍のときは何もしない(ページ送りのスワイプ・ダブルタップに任せる)。
                            if (pressedCount >= 2 || zoomState.isZoomed) {
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = false)
                                if (!pastTouchSlop) {
                                    accumulatedZoom *= zoom
                                    accumulatedPan += pan
                                    val centroidSize = event.calculateCentroidSize(useCurrent = false)
                                    val zoomMotion = abs(1 - accumulatedZoom) * centroidSize
                                    pastTouchSlop = zoomMotion > touchSlop ||
                                        accumulatedPan.getDistance() > touchSlop
                                }
                                if (pastTouchSlop && (zoom != 1f || pan != Offset.Zero) &&
                                    centroid != Offset.Unspecified
                                ) {
                                    zoomState.applyGesture(zoom, pan, centroid)
                                }
                                // 2本指のときはタッチスロップ前でも動きを消費し、ピンチの途中でPDFのページ送りが
                                // 動き出さないようにする(ダブルタップは1本指の操作なので影響しない)。
                                if (pastTouchSlop || pressedCount >= 2) {
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = imageBitmap,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(with(density) { fitted.width.toDp() }, with(density) { fitted.height.toDp() })
                    .graphicsLayer {
                        scaleX = zoomState.scale
                        scaleY = zoomState.scale
                        translationX = zoomState.offset.x
                        translationY = zoomState.offset.y
                    }
                    .background(Color.White)
            )
        }
    }
}

/** 表示中の画像・ページの拡大率と移動量。 */
@Stable
private class ZoomState {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    private var container: Size = Size.Zero
    private var content: Size = Size.Zero

    fun updateBounds(container: Size, content: Size) {
        if (container == this.container && content == this.content) return
        this.container = container
        this.content = content
        offset = ZoomMath.clampOffset(offset, scale, content, container)
    }

    val isZoomed: Boolean get() = scale > 1f

    fun applyGesture(zoom: Float, pan: Offset, centroid: Offset) {
        val center = Offset(container.width / 2f, container.height / 2f)
        val newScale = ZoomMath.clampScale(scale * zoom)
        val newOffset = ZoomMath.zoomAbout(scale, newScale, offset, centroid - center) + pan
        scale = newScale
        offset = ZoomMath.clampOffset(newOffset, newScale, content, container)
    }

    fun toggleAt(tap: Offset) {
        if (isZoomed) {
            reset()
        } else {
            val center = Offset(container.width / 2f, container.height / 2f)
            val newOffset = ZoomMath.zoomAbout(1f, ZoomMath.DOUBLE_TAP_SCALE, Offset.Zero, tap - center)
            scale = ZoomMath.DOUBLE_TAP_SCALE
            offset = ZoomMath.clampOffset(newOffset, scale, content, container)
        }
    }

    fun reset() {
        scale = 1f
        offset = Offset.Zero
    }
}

/** ビューアの拡大・移動の計算(Androidに依存しない純粋関数。単体テスト対象)。 */
internal object ZoomMath {
    const val MIN_SCALE = 1f
    const val MAX_SCALE = 5f
    const val DOUBLE_TAP_SCALE = 2.5f

    fun clampScale(scale: Float): Float = scale.coerceIn(MIN_SCALE, MAX_SCALE)

    /** 縦横比を保ったまま[container]に収まる最大の大きさ。 */
    fun fittedSize(content: Size, container: Size): Size {
        if (content.width <= 0f || content.height <= 0f) return Size.Zero
        val ratio = minOf(container.width / content.width, container.height / content.height)
        return Size(content.width * ratio, content.height * ratio)
    }

    /**
     * 中心基準で拡大している状態(拡大率[oldScale]・移動量[oldOffset])から[newScale]へ変えるとき、
     * 中心からの位置[focus]にある点が画面上で動かないようにするための新しい移動量。
     */
    fun zoomAbout(oldScale: Float, newScale: Float, oldOffset: Offset, focus: Offset): Offset {
        val ratio = newScale / oldScale
        return Offset(
            focus.x - (focus.x - oldOffset.x) * ratio,
            focus.y - (focus.y - oldOffset.y) * ratio
        )
    }

    /** 拡大した内容の端が画面の内側へ入り込まない範囲に移動量を収める(内容が画面より小さい向きは中央に固定)。 */
    fun clampOffset(offset: Offset, scale: Float, content: Size, container: Size): Offset {
        if (scale <= MIN_SCALE) return Offset.Zero
        val maxX = ((content.width * scale - container.width) / 2f).coerceAtLeast(0f)
        val maxY = ((content.height * scale - container.height) / 2f).coerceAtLeast(0f)
        return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
    }

    /**
     * PDFのページ([pageWidth]×[pageHeight]ポイント)を描画するビットマップの大きさ。幅を[targetWidthPx]に合わせ、
     * 画素数が[maxPixels]を超える場合は縦横比を保って縮める(縮めても収まらない場合はnull)。
     */
    fun pdfRenderSize(pageWidth: Int, pageHeight: Int, targetWidthPx: Int, maxPixels: Long): Pair<Int, Int>? {
        if (pageWidth <= 0 || pageHeight <= 0 || targetWidthPx <= 0) return null
        var width = targetWidthPx.toDouble()
        var height = width * pageHeight / pageWidth
        val pixels = width * height
        if (pixels > maxPixels) {
            val shrink = Math.sqrt(maxPixels / pixels)
            width *= shrink
            height *= shrink
        }
        val w = width.toInt().coerceAtLeast(1)
        val h = height.toInt().coerceAtLeast(1)
        // 極端に細長いページで1画素の下限に切り上げた結果、上限を超える場合は描画しない
        return if (w.toLong() * h > maxPixels) null else Pair(w, h)
    }
}

/** ビューアで画像を読み込むときの長辺の目安(実際は間引き率の都合でこの値〜2倍未満になる)。 */
private const val VIEWER_IMAGE_MAX_SIZE = 2048

/** PDFのページを画面幅の何倍の解像度で描画するか(拡大しても文字が粗くならないように)。 */
private const val PDF_RENDER_SCALE = 2

/** PDF1ページ分のビットマップの最大画素数(ARGB_8888で約32MB)。 */
private const val PDF_MAX_PAGE_PIXELS = 8_000_000L

/** PDFのページ数。開けない場合(破損・パスワード付き等)は0。 */
private fun pdfPageCount(file: File): Int {
    if (!file.exists()) return 0
    return try {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { it.pageCount }
        }
    } catch (e: Exception) {
        Log.w(TAG, "PDFを開けませんでした", e)
        0
    }
}

/**
 * PDFの[index]ページ目を幅[targetWidthPx]相当でビットマップに描画する。PdfRendererはスレッドセーフでないため、
 * 呼び出しごとに個別に開いて閉じる(ページ送り中に前後のページを並行して描画しても干渉しない)。
 */
private fun renderPdfPage(file: File, index: Int, targetWidthPx: Int): Bitmap? {
    if (!file.exists()) return null
    return try {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                if (index !in 0 until renderer.pageCount) return@use null
                renderer.openPage(index).use { page ->
                    val (width, height) = ZoomMath.pdfRenderSize(
                        page.width, page.height, targetWidthPx, PDF_MAX_PAGE_PIXELS
                    ) ?: return@use null
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    val matrix = Matrix().apply {
                        setScale(width.toFloat() / page.width, height.toFloat() / page.height)
                    }
                    page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        }
    } catch (e: Exception) {
        Log.w(TAG, "PDFのページを描画できませんでした", e)
        null
    } catch (e: OutOfMemoryError) {
        Log.w(TAG, "PDFのページを描画できませんでした", e)
        null
    }
}
