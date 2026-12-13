package com.toshi0907.oboetotte.attachment

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.toshi0907.oboetotte.data.TaskAttachment
import java.io.File
import java.util.UUID

/**
 * タスクの添付ファイルの実体(バイト列)を端末内のアプリ専用ストレージ(filesDir/attachments/)に
 * 保存・削除・参照する。Room側([TaskAttachment])はこのディレクトリ直下のファイル名
 * ([TaskAttachment.storedFileName])のみを保持し、選択時に渡されたUriそのものには依存しない
 * (元ファイルが後から削除・移動されても添付は残る)。
 */
object AttachmentStorage {
    private const val DIR_NAME = "attachments"
    private const val FILE_PROVIDER_AUTHORITY_SUFFIX = ".fileprovider"
    private const val MAX_EXTENSION_LENGTH = 10

    /**
     * 添付ファイル1件あたりの上限サイズ。写真(数MB)・PDF・Office文書・短い動画は十分収まり、
     * Todoアプリの添付としては現実的な範囲を超える巨大ファイルでの内部ストレージ枯渇を防ぐ。
     */
    const val MAX_FILE_BYTES = 100L * 1024 * 1024

    fun directory(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { mkdirs() }

    /**
     * [storedFileName]はバックアップのインポート時など端末外で作られたZIP/JSONに由来する値を
     * 扱うことがあるため、パストラバーサル(`../`等でattachmentsディレクトリの外を指す値)を
     * 拒否する。単一のファイル名(パス区切り無し)であることと、正規化後のパスが必ず
     * attachmentsディレクトリの直下に収まることの両方を検証する。
     */
    fun file(context: Context, storedFileName: String): File {
        require(
            storedFileName.isNotBlank() &&
                storedFileName != "." &&
                storedFileName != ".." &&
                '/' !in storedFileName &&
                '\\' !in storedFileName
        ) { "不正な添付ファイル名です: $storedFileName" }
        val dir = directory(context).canonicalFile
        val candidate = File(dir, storedFileName).canonicalFile
        require(candidate.parentFile == dir) { "不正な添付ファイル名です: $storedFileName" }
        return candidate
    }

    /**
     * [uri]の内容を端末内にコピーする。呼び出し元([TaskViewModel]・共有受信)が`Dispatchers.IO`上で
     * 呼び出すことを想定したブロッキングI/O。
     *
     * [uri]は他アプリから共有Intent経由で渡されることがあり、`openInputStream`はアプリ自身の権限で
     * 実行されるため、[isAllowedSourceUri]を満たさないUri(`file://`等の`content://`以外のスキームや、
     * 自アプリのContentProviderを指す`content://`)は内部ファイルの持ち出しに悪用されうるので
     * コピーせずnullを返す。また共有受信([com.toshi0907.oboetotte.share.ShareReceiverActivity])の
     * ようにユーザー操作なしで外部アプリから巨大なストリームを渡されうるため、1ファイルあたり
     * [MAX_FILE_BYTES]を上限とし、超えた場合や空き容量が[MIN_FREE_SPACE_BYTES]を下回りそうな場合は
     * [StorageLimitException]を投げる。コピー中の例外はいずれも書きかけのファイルを削除した上で
     * 呼び出し元へ投げる。
     *
     * [compressImages]がtrueの場合、コピーした静止画を[ImageCompressor]で長辺2000pxへ縮小して保存し直す
     * (縮小しなかった場合は元のファイルのまま。設定画面の「添付ファイル」で切り替える。Issue #160)。
     */
    fun copyToStorage(context: Context, uri: Uri, compressImages: Boolean = false): CopiedFile? {
        if (!isAllowedSourceUri(context, uri)) return null
        val resolver = context.contentResolver
        val originalName = queryFileName(context, uri) ?: uri.lastPathSegment ?: "file"
        val extension = safeExtension(originalName)
        val storedFileName = if (extension.isNotEmpty()) {
            "${UUID.randomUUID()}.$extension"
        } else {
            UUID.randomUUID().toString()
        }
        val destination = file(context, storedFileName)
        val input = resolver.openInputStream(uri) ?: return null
        try {
            input.use { inStream ->
                destination.outputStream().use { outStream ->
                    inStream.copyToWithLimit(
                        outStream,
                        MAX_FILE_BYTES,
                        "ファイルサイズが上限(${formatLimitBytes(MAX_FILE_BYTES)})を超えています",
                        storageDir = context.filesDir
                    )
                }
            }
            val mimeType = resolver.getType(uri)
            // 縮小後のファイルを書き出す間は元のファイルも残るため、空き容量の下限を割り込みそうなら縮小しない。
            if (compressImages && context.filesDir.usableSpace - destination.length() >= MIN_FREE_SPACE_BYTES) {
                var compressedName: String? = null
                val format = try {
                    ImageCompressor.compress(destination, mimeType) { format ->
                        file(context, "${UUID.randomUUID()}.${format.extension}").also { compressedName = it.name }
                    }
                } catch (e: Throwable) {
                    compressedName?.let { delete(context, it) }
                    throw e
                }
                val name = compressedName
                if (format != null && name != null) {
                    destination.delete()
                    return CopiedFile(
                        fileName = ImageCompressor.renameForFormat(originalName, format),
                        storedFileName = name,
                        mimeType = format.mimeType,
                        sizeBytes = file(context, name).length()
                    )
                }
            }
            return CopiedFile(
                fileName = originalName,
                storedFileName = storedFileName,
                mimeType = mimeType,
                sizeBytes = destination.length()
            )
        } catch (e: Throwable) {
            // 上限超過・I/O失敗のいずれでも、DBに登録されない書きかけのファイルを残さない。
            destination.delete()
            throw e
        }
    }

    /**
     * 添付ファイルのコピー元として受け付けてよいUriか。`content://`のみを許可し、そのうち
     * 自アプリのFileProvider(`${applicationId}.fileprovider`)や自アプリが提供するその他の
     * ContentProviderを指すもの、および自アプリが永続的なアクセス権を持つUri配下(クラウド自動
     * バックアップの保存先フォルダ等、SAFの`takePersistableUriPermission`で得た権限を共有元に
     * 流用されないようにする)を指すものは拒否する。
     */
    private fun isAllowedSourceUri(context: Context, uri: Uri): Boolean {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return false
        val authority = providerAuthority(uri.authority) ?: return false
        if (isOwnFileProviderAuthority(authority, context.packageName)) return false
        @Suppress("DEPRECATION")
        val ownerPackage = context.packageManager.resolveContentProvider(authority, 0)?.packageName
        if (ownerPackage == context.packageName) return false
        return context.contentResolver.persistedUriPermissions.none { permission ->
            val grantedUri = permission.uri
            providerAuthority(grantedUri.authority).equals(authority, ignoreCase = true) &&
                isPathUnder(uri.pathSegments, grantedUri.pathSegments)
        }
    }

    /** [path]が[prefix]と同じ、またはその配下のパス(パスセグメント単位の前方一致)か。 */
    internal fun isPathUnder(path: List<String>, prefix: List<String>): Boolean =
        path.size >= prefix.size && path.subList(0, prefix.size) == prefix

    /**
     * Uriのauthority部分から、ContentResolverが実際にプロバイダの解決に使う値を取り出す。
     * ContentResolverは`userId@authority`形式の先頭のユーザーIDを取り除いて解決するため、
     * 同様に`@`より後ろを使う(`0@<自アプリのauthority>`のような指定で拒否を回避されないようにする)。
     */
    internal fun providerAuthority(rawAuthority: String?): String? =
        rawAuthority?.substringAfterLast('@')?.takeIf { it.isNotEmpty() }

    internal fun isOwnFileProviderAuthority(authority: String, packageName: String): Boolean =
        authority.equals(packageName + FILE_PROVIDER_AUTHORITY_SUFFIX, ignoreCase = true)

    /**
     * 保存用ファイル名に付ける拡張子。共有元のContentProviderが返す`DISPLAY_NAME`は任意の文字列に
     * なりうる(`a./x`のようにパス区切りを含むと[file]の検証で例外になる)ため、英数字のみ・
     * [MAX_EXTENSION_LENGTH]文字以内の場合だけ採用し、それ以外は拡張子なしにフォールバックする。
     */
    internal fun safeExtension(fileName: String): String {
        val extension = fileName.substringAfterLast('.', "")
        return if (extension.length in 1..MAX_EXTENSION_LENGTH && extension.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }) {
            extension
        } else {
            ""
        }
    }

    fun delete(context: Context, storedFileName: String) {
        file(context, storedFileName).delete()
    }

    /** [FileProvider]経由でファイルを外部アプリに公開し、ACTION_VIEWで開くIntentを組み立てる。 */
    fun openIntent(context: Context, attachment: TaskAttachment): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            context.packageName + FILE_PROVIDER_AUTHORITY_SUFFIX,
            file(context, attachment.storedFileName)
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, attachment.mimeType ?: "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun queryFileName(context: Context, uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) {
                    return cursor.getString(index)
                }
            }
        return null
    }

    data class CopiedFile(
        val fileName: String,
        val storedFileName: String,
        val mimeType: String?,
        val sizeBytes: Long
    )
}
