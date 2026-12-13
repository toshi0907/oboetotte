package com.toshi0907.oboetotte.attachment

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream

/**
 * 添付する静止画を長辺[MAX_LONG_SIDE]pxへ縮小して保存し直す(Issue #160)。透過のある画像はPNG、それ以外は
 * JPEG(品質[JPEG_QUALITY])で書き出す。元の長辺が[MAX_LONG_SIDE]px以下の画像・アニメーション画像
 * (GIF・アニメーションWebP/PNG)・対象外の形式・デコードできない画像は縮小せず、元のファイルのまま使う。
 * 撮影時の向き(EXIFのOrientation)は画素へ反映し、それ以外のEXIF情報(位置情報等)は引き継がない。
 */
object ImageCompressor {
    private const val TAG = "ImageCompressor"
    const val MAX_LONG_SIDE = 2000
    const val JPEG_QUALITY = 85

    /** 縮小の対象とする静止画のMIMEタイプ(GIF・SVG・HEIFのシーケンス等は含めない)。 */
    private val TARGET_MIME_TYPES = setOf(
        "image/jpeg", "image/jpg", "image/pjpeg", "image/png", "image/webp",
        "image/heic", "image/heif", "image/bmp", "image/x-ms-bmp"
    )

    enum class Format(val mimeType: String, val extension: String) {
        JPEG("image/jpeg", "jpg"),
        PNG("image/png", "png")
    }

    fun isCompressionTarget(mimeType: String?): Boolean =
        mimeType != null && mimeType.lowercase().substringBefore(';').trim() in TARGET_MIME_TYPES

    /**
     * [source]を縮小し、[outputFileFor]が返すファイル(引数は書き出す形式)へ書き出す。縮小しなかった場合
     * (対象外・縮小不要・失敗・縮小しても小さくならない)はnullを返し、出力ファイルは残さない。
     * ブロッキングI/Oのため`Dispatchers.IO`上で呼び出すこと。
     */
    fun compress(source: File, mimeType: String?, outputFileFor: (Format) -> File): Format? {
        if (!isCompressionTarget(mimeType)) return null
        var output: File? = null
        try {
            if (source.inputStream().buffered().use { isAnimated(it) }) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(source.path, bounds)
            val width = bounds.outWidth
            val height = bounds.outHeight
            if (width <= 0 || height <= 0 || maxOf(width, height) <= MAX_LONG_SIDE) return null

            val decoded = BitmapFactory.decodeFile(
                source.path,
                BitmapFactory.Options().apply { inSampleSize = sampleSizeFor(maxOf(width, height), MAX_LONG_SIDE) }
            ) ?: return null
            val (targetWidth, targetHeight) = scaledSize(decoded.width, decoded.height, MAX_LONG_SIDE)
            val scaled = if (targetWidth != decoded.width || targetHeight != decoded.height) {
                Bitmap.createScaledBitmap(decoded, targetWidth, targetHeight, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }
            val oriented = try {
                applyOrientation(scaled, readOrientation(source))
            } catch (e: Throwable) {
                scaled.recycle()
                throw e
            }
            try {
                val format = if (hasTransparency(oriented)) Format.PNG else Format.JPEG
                val out = outputFileFor(format)
                output = out
                val written = out.outputStream().use { stream ->
                    oriented.compress(
                        if (format == Format.PNG) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,
                        if (format == Format.PNG) 100 else JPEG_QUALITY,
                        stream
                    )
                }
                // 書き出しに失敗した場合や、縮小しても元より小さくならない場合は元のファイルを使う。
                if (!written || out.length() <= 0L || out.length() >= source.length()) {
                    out.delete()
                    return null
                }
                return format
            } finally {
                oriented.recycle()
            }
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "画像の縮小中にメモリが不足したため、元の画像のまま保存します", e)
        } catch (e: Exception) {
            Log.w(TAG, "画像を縮小できなかったため、元の画像のまま保存します", e)
        }
        output?.delete()
        return null
    }

    /**
     * 長辺が[maxLongSide]を下回らない範囲で最大の2のべき乗の間引き率(BitmapFactoryのinSampleSize)。
     * 間引いた後に[scaledSize]で正確な大きさへ縮小するため、デコード時のメモリ使用量を抑える目的で使う。
     */
    internal fun sampleSizeFor(longSide: Int, maxLongSide: Int): Int {
        var sample = 1
        while (longSide / (sample * 2) >= maxLongSide) sample *= 2
        return sample
    }

    /** 縦横比を保ったまま長辺を[maxLongSide]以下にした大きさ(既に収まっていればそのまま)。 */
    internal fun scaledSize(width: Int, height: Int, maxLongSide: Int): Pair<Int, Int> {
        val longSide = maxOf(width, height)
        if (longSide <= maxLongSide) return width to height
        val ratio = maxLongSide.toDouble() / longSide
        return if (width >= height) {
            maxLongSide to maxOf(1, Math.round(height * ratio).toInt())
        } else {
            maxOf(1, Math.round(width * ratio).toInt()) to maxLongSide
        }
    }

    /**
     * 形式を変えた場合に表示用のファイル名の拡張子を合わせる(`IMG_1.heic`→`IMG_1.jpg`)。
     * 元の拡張子が同じ形式(`jpeg`/`JPG`等)なら変えず、拡張子が無ければ付けない。
     */
    internal fun renameForFormat(fileName: String, format: Format): String {
        val dot = fileName.lastIndexOf('.')
        if (dot <= 0 || dot == fileName.lastIndex) return fileName
        val extension = fileName.substring(dot + 1).lowercase()
        val sameFormat = when (format) {
            Format.JPEG -> extension == "jpg" || extension == "jpeg"
            Format.PNG -> extension == "png"
        }
        return if (sameFormat) fileName else fileName.substring(0, dot + 1) + format.extension
    }

    /**
     * アニメーションWebP(VP8Xのアニメーションフラグ)またはアニメーションPNG(IDATより前のacTLチャンク)か。
     * PNGでIDATより前のチャンクを[MAX_PNG_CHUNKS_TO_SCAN]個調べても判定できなかった場合は、アニメーションの
     * 可能性を否定できないためtrue(縮小しない)とする。
     */
    internal fun isAnimated(input: InputStream): Boolean {
        val data = DataInputStream(input)
        val header = ByteArray(12)
        try {
            data.readFully(header)
        } catch (e: EOFException) {
            return false
        }
        if (header.ascii(0, 4) == "RIFF" && header.ascii(8, 4) == "WEBP") {
            val chunk = ByteArray(9)
            try {
                data.readFully(chunk)
            } catch (e: EOFException) {
                return false
            }
            return chunk.ascii(0, 4) == "VP8X" && (chunk[8].toInt() and 0x02) != 0
        }
        if (!header.copyOfRange(0, 8).contentEquals(PNG_SIGNATURE)) return false
        // シグネチャ直後の8バイト(最初のチャンクの長さ・種類)は読み込み済み。
        var length = header.uInt(8)
        var type = try {
            ByteArray(4).also { data.readFully(it) }.ascii(0, 4)
        } catch (e: EOFException) {
            return false
        }
        repeat(MAX_PNG_CHUNKS_TO_SCAN) {
            when (type) {
                "acTL" -> return true
                "IDAT", "IEND" -> return false
            }
            // チャンクのデータ部とCRC(4バイト)を読み飛ばして次のチャンクへ。
            if (!skipFully(data, length + 4)) return false
            val next = ByteArray(8)
            try {
                data.readFully(next)
            } catch (e: EOFException) {
                return false
            }
            length = next.uInt(0)
            type = next.ascii(4, 4)
        }
        return true
    }

    private const val MAX_PNG_CHUNKS_TO_SCAN = 64
    private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A)

    private fun skipFully(input: DataInputStream, count: Long): Boolean {
        var remaining = count
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped <= 0) {
                if (input.read() < 0) return false
                remaining--
            } else {
                remaining -= skipped
            }
        }
        return true
    }

    private fun ByteArray.ascii(offset: Int, length: Int): String =
        String(this, offset, length, Charsets.US_ASCII)

    private fun ByteArray.uInt(offset: Int): Long =
        ((this[offset].toLong() and 0xFF) shl 24) or ((this[offset + 1].toLong() and 0xFF) shl 16) or
            ((this[offset + 2].toLong() and 0xFF) shl 8) or (this[offset + 3].toLong() and 0xFF)

    /**
     * 画面表示用に[file]の画像を長辺おおよそ[maxSize]pxへ間引いてデコードし、EXIFのOrientationを画素へ
     * 反映して返す(カメラで撮影した直後の確認ダイアログ用。カメラアプリは縦向きの写真でも画素は横向きの
     * まま保存してEXIFで向きを指定することが多いため)。デコードできない場合はnull。
     * ブロッキングI/Oのため`Dispatchers.IO`上で呼び出すこと。
     */
    fun decodeOrientedPreview(file: File, maxSize: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val longSide = maxOf(bounds.outWidth, bounds.outHeight)
        if (longSide <= 0) {
            null
        } else {
            BitmapFactory.decodeFile(
                file.path,
                BitmapFactory.Options().apply { inSampleSize = sampleSizeFor(longSide, maxSize) }
            )?.let { applyOrientation(it, readOrientation(file)) }
        }
    } catch (e: Exception) {
        Log.w(TAG, "プレビュー用の画像をデコードできませんでした", e)
        null
    } catch (e: OutOfMemoryError) {
        Log.w(TAG, "プレビュー用の画像をデコードできませんでした", e)
        null
    }

    // androidx版のExifInterfaceを使う(フレームワーク版はAndroid 10以前でPNG・WebPのEXIFを読めず、
    // 向きを反映できないまま縮小してしまうため)。
    private fun readOrientation(file: File): Int = try {
        ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } catch (e: Exception) {
        ExifInterface.ORIENTATION_NORMAL
    }

    /** EXIFのOrientationを画素へ反映する(書き出す画像にはEXIFを付けないため)。 */
    private fun applyOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    /** 実際に不透明でない画素があるか(アルファチャンネルを持つだけの不透明な画像はJPEGにする)。 */
    private fun hasTransparency(bitmap: Bitmap): Boolean {
        if (!bitmap.hasAlpha()) return false
        val row = IntArray(bitmap.width)
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
            if (row.any { (it ushr 24) != 0xFF }) return true
        }
        return false
    }
}
