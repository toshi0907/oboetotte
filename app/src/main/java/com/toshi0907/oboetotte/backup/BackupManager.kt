package com.toshi0907.oboetotte.backup

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.room.withTransaction
import com.toshi0907.oboetotte.Checklist
import com.toshi0907.oboetotte.RepeatRule
import com.toshi0907.oboetotte.attachment.AttachmentRetention
import com.toshi0907.oboetotte.attachment.AttachmentStorage
import com.toshi0907.oboetotte.attachment.DiscardOutputStream
import com.toshi0907.oboetotte.attachment.SizeLimitExceededException
import com.toshi0907.oboetotte.attachment.copyToWithLimit
import com.toshi0907.oboetotte.attachment.formatLimitBytes
import com.toshi0907.oboetotte.attachment.readBytesWithLimit
import com.toshi0907.oboetotte.data.AppDatabase
import com.toshi0907.oboetotte.data.ChecklistTemplate
import com.toshi0907.oboetotte.data.OperationLog
import com.toshi0907.oboetotte.data.SavedLocation
import com.toshi0907.oboetotte.data.Task
import com.toshi0907.oboetotte.data.TaskAttachment
import com.toshi0907.oboetotte.data.TaskList
import com.toshi0907.oboetotte.data.TagColors
import com.toshi0907.oboetotte.data.TaskTag
import com.toshi0907.oboetotte.data.TaskTags
import com.toshi0907.oboetotte.data.VibrationPattern
import com.toshi0907.oboetotte.data.attachmentGroupId
import com.toshi0907.oboetotte.notification.ReminderScheduler
import com.toshi0907.oboetotte.notification.VibrationPatternPlayer
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * ローカルバックアップの実体。エクスポート形式はZIP(`oboetotte_backup_*.zip`)で、
 * [ENTRY_JSON]エントリにタスク等のメタデータ([FORMAT_VERSION]管理のJSON、内容は従来と同じ)、
 * [ENTRY_ATTACHMENTS_DIR]/配下に添付ファイルの実体を格納する。インポート時はZIPのマジックナンバー
 * (先頭4バイト)で自動判別しており、添付機能追加前の(添付を含まない)プレーンJSON形式の
 * バックアップファイルも引き続き読み込める。
 */
object BackupManager {
    internal const val FORMAT_VERSION = 2
    private const val ENTRY_JSON = "backup.json"
    private const val ENTRY_ATTACHMENTS_DIR = "attachments"
    private const val ATTACHMENT_STAGING_DIR_NAME = "attachments_import_staging"
    private const val ATTACHMENT_BACKUP_DIR_NAME = "attachments_import_backup"
    private const val TAG = "BackupManager"
    private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    // インポート時の上限(信頼できない入力によるOutOfMemoryError・ストレージ枯渇対策)。
    // backup.json(またはプレーンJSON形式のファイル)はorg.jsonでメモリ上にパースするため、
    // 文字列化・オブジェクト化で数倍に膨らむことを見込んで小さめに抑える(1タスク数百バイト〜
    // 数KB程度のため、数千〜数万件のタスクでも十分収まる)。
    private const val MAX_JSON_BYTES = 16L * 1024 * 1024
    // ZIP全体の展開後の合計サイズ。エクスポート側には上限が無く、上限を下げすぎると正当なバックアップを
    // 復元できなくなるため、Todoアプリの現実的な添付総量(添付1件の上限100MBで80件分)を大きく上回る値にする。
    // ZIP bomb等でこれより手前に端末の容量を使い切りそうな場合は、空き容量の確認
    // (MIN_FREE_SPACE_BYTES)で別途中止する。
    private const val MAX_IMPORT_TOTAL_BYTES = 8L * 1024 * 1024 * 1024
    // ZIPのエントリ数(backup.json+添付ファイル数)。大量の小さなエントリによる処理の長期化を防ぐ。
    // 上記と同じ理由で、現実的な添付件数を大きく上回る値にする。
    private const val MAX_IMPORT_ENTRIES = 50_000

    suspend fun export(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
        val db = AppDatabase.getInstance(context)
        val lists = db.taskListDao().getAll().first()
        val tasks = db.taskDao().getAll().first()
        // タグはタスクより後に読む。読み込みの合間に作成・付与されたタグがあっても、先に読んだタスクには
        // 含まれないため「定義の無いタグへの参照」がバックアップに入らない(合間に削除されたタグへの参照は
        // インポート時に取り除かれる)。
        val tags = db.taskTagDao().getAll().first()
        val savedLocations = db.savedLocationDao().getAll().first()
        val checklistTemplates = db.checklistTemplateDao().getAll().first()
        val attachments = db.taskAttachmentDao().getAll().first()
        val vibrationPatterns = db.vibrationPatternDao().getAll().first()
        val operationLogs = db.operationLogDao().getAll().first()

        val json = JSONObject().apply {
            put("version", FORMAT_VERSION)
            put("exportedAt", System.currentTimeMillis())
            put(
                "lists",
                JSONArray(
                    lists.map { list ->
                        JSONObject().apply {
                            put("id", list.id)
                            put("name", list.name)
                        }
                    }
                )
            )
            put(
                "tags",
                JSONArray(
                    tags.map { tag ->
                        JSONObject().apply {
                            put("id", tag.id)
                            put("name", tag.name)
                            put("color", tag.color ?: JSONObject.NULL)
                        }
                    }
                )
            )
            put(
                "tasks",
                JSONArray(
                    tasks.map { task ->
                        JSONObject().apply {
                            put("id", task.id)
                            put("title", task.title)
                            put("isDone", task.isDone)
                            put("dueAt", task.dueAt ?: JSONObject.NULL)
                            put("listId", task.listId ?: JSONObject.NULL)
                            put("parentTaskId", task.parentTaskId ?: JSONObject.NULL)
                            put("repeatRule", task.repeatRule ?: JSONObject.NULL)
                            put("repeatDaysOfWeek", task.repeatDaysOfWeek ?: JSONObject.NULL)
                            put("repeatIntervalDays", task.repeatIntervalDays ?: JSONObject.NULL)
                            put("repeatDates", task.repeatDates ?: JSONObject.NULL)
                            put("skipHolidays", task.skipHolidays)
                            put("pauseStartDate", task.pauseStartDate ?: JSONObject.NULL)
                            put("pauseEndDate", task.pauseEndDate ?: JSONObject.NULL)
                            put("locationName", task.locationName ?: JSONObject.NULL)
                            put("latitude", task.latitude ?: JSONObject.NULL)
                            put("longitude", task.longitude ?: JSONObject.NULL)
                            put("radiusMeters", task.radiusMeters ?: JSONObject.NULL)
                            put("notifyOnArrival", task.notifyOnArrival)
                            put("notifyOnDeparture", task.notifyOnDeparture)
                            put("url", task.url ?: JSONObject.NULL)
                            put("memo", task.memo ?: JSONObject.NULL)
                            put("checklist", task.checklist ?: JSONObject.NULL)
                            put("seriesId", task.seriesId ?: JSONObject.NULL)
                            put("autoSnoozeMinutes", task.autoSnoozeMinutes ?: JSONObject.NULL)
                            put("notifyOnlyMode", task.notifyOnlyMode)
                            put("persistentNotification", task.persistentNotification)
                            put("vibrationPatternId", task.vibrationPatternId ?: JSONObject.NULL)
                            put("completedAt", task.completedAt ?: JSONObject.NULL)
                            put("tagIds", task.tagIds ?: JSONObject.NULL)
                            put("postponeCount", task.postponeCount)
                            put("attachmentKeepCount", task.attachmentKeepCount ?: JSONObject.NULL)
                        }
                    }
                )
            )
            put(
                "savedLocations",
                JSONArray(
                    savedLocations.map { location ->
                        JSONObject().apply {
                            put("id", location.id)
                            put("name", location.name)
                            put("latitude", location.latitude)
                            put("longitude", location.longitude)
                            put("radiusMeters", location.radiusMeters)
                        }
                    }
                )
            )
            put(
                "checklistTemplates",
                JSONArray(
                    checklistTemplates.map { template ->
                        JSONObject().apply {
                            put("id", template.id)
                            put("name", template.name)
                            put("items", template.items)
                        }
                    }
                )
            )
            put(
                "vibrationPatterns",
                JSONArray(
                    vibrationPatterns.map { pattern ->
                        JSONObject().apply {
                            put("id", pattern.id)
                            put("name", pattern.name)
                            put("onMs", pattern.onMs)
                            put("offMs", pattern.offMs)
                            put("durationMs", pattern.durationMs)
                        }
                    }
                )
            )
            put(
                "attachments",
                JSONArray(
                    attachments.map { attachment ->
                        JSONObject().apply {
                            put("id", attachment.id)
                            put("taskId", attachment.taskId)
                            put("fileName", attachment.fileName)
                            put("storedFileName", attachment.storedFileName)
                            put("mimeType", attachment.mimeType ?: JSONObject.NULL)
                            put("sizeBytes", attachment.sizeBytes)
                            put("createdAt", attachment.createdAt)
                        }
                    }
                )
            )
            put(
                "operationLogs",
                JSONArray(
                    operationLogs.map { log ->
                        JSONObject().apply {
                            put("id", log.id)
                            put("timestamp", log.timestamp)
                            put("source", log.source)
                            put("action", log.action)
                            put("detail", log.detail)
                            put("taskGroupId", log.taskGroupId ?: JSONObject.NULL)
                        }
                    }
                )
            )
        }

        // インポート側の上限(MAX_JSON_BYTES)を超えるバックアップは復元できないため、書き出す前に
        // 失敗させる(クラウド自動バックアップでも失敗扱いになり、古いバックアップの削除も行われない)。
        val jsonBytes = json.toString(2).toByteArray(Charsets.UTF_8)
        if (jsonBytes.size > MAX_JSON_BYTES) {
            throw SizeLimitExceededException(
                "バックアップのデータ部分のサイズが上限(${formatLimitBytes(MAX_JSON_BYTES)})を超えています"
            )
        }

        val output = context.contentResolver.openOutputStream(uri)
            ?: throw IOException("出力先を開けませんでした")
        output.use { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry(ENTRY_JSON))
                zip.write(jsonBytes)
                zip.closeEntry()

                attachments.forEach { attachment ->
                    val file = AttachmentStorage.file(context, attachment.storedFileName)
                    if (file.exists()) {
                        zip.putNextEntry(ZipEntry("$ENTRY_ATTACHMENTS_DIR/${attachment.storedFileName}"))
                        file.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            }
        }
    }

    suspend fun import(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
        // ZIP内の添付ファイルはメモリに保持せず、読み込みながら一時ディレクトリへ直接書き出す
        // (巨大なファイル・ZIP bombでのOutOfMemoryError対策)。既存の添付ディレクトリ・DBには
        // 以降の検証をすべて通過するまで一切触れないため、途中で失敗しても一時ディレクトリを
        // 消すだけで元の状態のまま残る。
        val stagingDir = File(context.filesDir, ATTACHMENT_STAGING_DIR_NAME).apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            importWithStaging(context, uri, stagingDir)
        } finally {
            stagingDir.deleteRecursively()
        }
    }

    private suspend fun importWithStaging(context: Context, uri: Uri, stagingDir: File) {
        val attachmentFileNames = mutableSetOf<String>()

        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("ファイルを開けませんでした")
        val json = BufferedInputStream(input).use { stream ->
            if (isZip(stream)) {
                var jsonText: String? = null
                var entryCount = 0
                var totalBytes = 0L
                val totalLimitMessage =
                    "バックアップの展開後のサイズが上限(${formatLimitBytes(MAX_IMPORT_TOTAL_BYTES)})を超えています"
                ZipInputStream(stream).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        entryCount++
                        if (entryCount > MAX_IMPORT_ENTRIES) {
                            throw SizeLimitExceededException(
                                "バックアップに含まれるファイル数が上限(${MAX_IMPORT_ENTRIES}件)を超えています"
                            )
                        }
                        // 展開後のサイズはZipEntry.sizeの申告値(偽装可能)ではなく、実際に展開した
                        // バイト数で数える。読み飛ばすだけのエントリも展開処理自体は走るため合計に含める。
                        val remaining = MAX_IMPORT_TOTAL_BYTES - totalBytes
                        when {
                            entry.name == ENTRY_JSON -> {
                                if (jsonText != null) {
                                    throw IOException("バックアップの形式が不正です($ENTRY_JSON が重複しています)")
                                }
                                val jsonLimit = minOf(MAX_JSON_BYTES, remaining)
                                val limitMessage = if (jsonLimit == MAX_JSON_BYTES) {
                                    "バックアップのデータ部分のサイズが上限(${formatLimitBytes(MAX_JSON_BYTES)})を超えています"
                                } else {
                                    totalLimitMessage
                                }
                                val jsonBytes = zip.readBytesWithLimit(jsonLimit, limitMessage)
                                totalBytes += jsonBytes.size
                                jsonText = jsonBytes.toString(Charsets.UTF_8)
                            }
                            entry.name.startsWith("$ENTRY_ATTACHMENTS_DIR/") && !entry.isDirectory -> {
                                val storedFileName = entry.name.removePrefix("$ENTRY_ATTACHMENTS_DIR/")
                                // パストラバーサルを狙った不正なエントリ名なら例外を投げてインポートを中断する。
                                AttachmentStorage.file(context, storedFileName)
                                if (!attachmentFileNames.add(storedFileName)) {
                                    throw IOException("バックアップの形式が不正です(添付ファイルのエントリが重複しています)")
                                }
                                File(stagingDir, storedFileName).outputStream().use { out ->
                                    totalBytes += zip.copyToWithLimit(
                                        out,
                                        remaining,
                                        totalLimitMessage,
                                        storageDir = context.filesDir
                                    )
                                }
                            }
                            else -> totalBytes += zip.copyToWithLimit(DiscardOutputStream, remaining, totalLimitMessage)
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
                JSONObject(jsonText ?: throw IOException("バックアップの形式が不正です"))
            } else {
                val bytes = stream.readBytesWithLimit(
                    MAX_JSON_BYTES,
                    "バックアップのサイズが上限(${formatLimitBytes(MAX_JSON_BYTES)})を超えています"
                )
                JSONObject(bytes.toString(Charsets.UTF_8))
            }
        }

        // 匿名化バックアップ(AnonymizedBackup)は内容を伏せているため復元の対象外。既存データに触れる前に中断する。
        if (json.optBoolean(AnonymizedBackup.KEY_ANONYMIZED, false)) {
            throw AnonymizedBackupImportException()
        }

        val listsJson = json.getJSONArray("lists")
        val lists = (0 until listsJson.length()).map { i ->
            val obj = listsJson.getJSONObject(i)
            TaskList(id = obj.getLong("id"), name = obj.getString("name"))
        }

        // タグ機能追加前のバックアップにはtagsキーが無いため、無ければ空扱いにする。
        val tagsJson = json.optJSONArray("tags")
        val tags = if (tagsJson == null) {
            emptyList()
        } else {
            (0 until tagsJson.length()).map { i ->
                val obj = tagsJson.getJSONObject(i)
                TaskTag(
                    id = obj.getLong("id"),
                    name = obj.getString("name"),
                    // 旧形式には無い。解釈できない値(不正・改ざんされたファイル)は色なしとして取り込む。
                    color = if (obj.isNull("color")) null else TagColors.normalize(obj.optString("color"))
                )
            }
        }
        val tagIdSet = tags.map { it.id }.toSet()

        // 旧形式のバックアップにはvibrationPatternsキーが無いため、無ければ空扱いにする。
        // 設定画面で入力できない範囲の値(不正・改ざんされたファイル)は取り込まない。
        val vibrationPatternsJson = json.optJSONArray("vibrationPatterns")
        val vibrationPatterns = if (vibrationPatternsJson == null) {
            emptyList()
        } else {
            (0 until vibrationPatternsJson.length()).map { i ->
                val obj = vibrationPatternsJson.getJSONObject(i)
                VibrationPattern(
                    id = obj.getLong("id"),
                    name = obj.getString("name"),
                    onMs = obj.getLong("onMs"),
                    offMs = obj.getLong("offMs"),
                    durationMs = obj.getLong("durationMs")
                )
            }.filter { VibrationPatternPlayer.isValid(it.onMs, it.offMs, it.durationMs) }
        }
        val vibrationPatternIds = vibrationPatterns.map { it.id }.toSet()

        val tasksJson = json.getJSONArray("tasks")
        val importedAt = System.currentTimeMillis()
        val tasks = (0 until tasksJson.length()).map { i ->
            val obj = tasksJson.getJSONObject(i)
            val isDone = obj.getBoolean("isDone")
            val pause = importedPause(obj)
            Task(
                id = obj.getLong("id"),
                title = obj.getString("title"),
                isDone = isDone,
                dueAt = if (obj.isNull("dueAt")) null else obj.getLong("dueAt"),
                listId = if (obj.isNull("listId")) null else obj.getLong("listId"),
                parentTaskId = if (obj.isNull("parentTaskId")) null else obj.getLong("parentTaskId"),
                repeatRule = if (obj.isNull("repeatRule")) null else obj.getString("repeatRule"),
                repeatDaysOfWeek = if (obj.isNull("repeatDaysOfWeek")) null else obj.getString("repeatDaysOfWeek"),
                // キーの無い旧形式のバックアップはisNullがtrueを返すためnullになる。範囲外の値は無視する
                // (TaskCompletion側でも次回分を生成しない)。getIntはInt範囲外の値を桁あふれさせて
                // 範囲内の値に化けさせうるため、Longのまま範囲を検証してからIntにする。
                repeatIntervalDays = (if (obj.isNull("repeatIntervalDays")) null else obj.getLong("repeatIntervalDays"))
                    ?.takeIf { it in RepeatRule.INTERVAL_DAYS_RANGE }
                    ?.toInt(),
                // キーの無い旧形式・不定期以外のルールはnull。解釈できない日付は捨て、上限件数までに正規化する
                // (有効な日付が無ければnull)。
                repeatDates = if (obj.isNull("repeatDates") || obj.optString("repeatRule") != RepeatRule.CUSTOM_DATES) {
                    null
                } else {
                    RepeatRule.formatDates(
                        RepeatRule.parseDates(obj.getString("repeatDates")).take(RepeatRule.MAX_CUSTOM_DATES)
                    )
                },
                // キーの無い旧形式はオフ・一時停止なし。不定期・繰り返しなしでは保持しない。
                skipHolidays = obj.optBoolean("skipHolidays", false) &&
                    RepeatRule.supportsSkip(if (obj.isNull("repeatRule")) null else obj.optString("repeatRule")),
                pauseStartDate = pause?.first?.toString(),
                pauseEndDate = pause?.second?.toString(),
                locationName = if (obj.isNull("locationName")) null else obj.getString("locationName"),
                latitude = if (obj.isNull("latitude")) null else obj.getDouble("latitude"),
                longitude = if (obj.isNull("longitude")) null else obj.getDouble("longitude"),
                radiusMeters = if (obj.isNull("radiusMeters")) null else obj.getInt("radiusMeters"),
                notifyOnArrival = obj.optBoolean("notifyOnArrival", false),
                notifyOnDeparture = obj.optBoolean("notifyOnDeparture", false),
                url = if (obj.isNull("url")) null else obj.getString("url"),
                memo = if (obj.isNull("memo")) null else obj.getString("memo"),
                // キーの無い旧形式のバックアップはnull。想定外の形式も正規化して取り込む。
                checklist = if (obj.isNull("checklist")) null else Checklist.format(Checklist.parse(obj.getString("checklist"))),
                seriesId = if (obj.isNull("seriesId")) null else obj.getLong("seriesId"),
                // UIが選択肢として提供する間隔(SNOOZE_OPTIONS)以外の値がバックアップファイルに
                // 含まれていた場合、想定外の間隔で再通知が繰り返されてしまうため無視してnullにする。
                autoSnoozeMinutes = (if (obj.isNull("autoSnoozeMinutes")) null else obj.getLong("autoSnoozeMinutes"))
                    ?.takeIf { minutes -> ReminderScheduler.SNOOZE_OPTIONS.any { it.minutes == minutes } },
                notifyOnlyMode = obj.optBoolean("notifyOnlyMode", false),
                persistentNotification = obj.optBoolean("persistentNotification", false) &&
                    !obj.optBoolean("notifyOnlyMode", false),
                // 参照先のパターンがバックアップに含まれていなければ、パターン未使用として取り込む。
                vibrationPatternId = (if (obj.isNull("vibrationPatternId")) null else obj.getLong("vibrationPatternId"))
                    ?.takeIf { it in vibrationPatternIds },
                // キーの無い旧形式(nullを含む)は0回。範囲外の値はIntの範囲へ丸める(getIntの桁あふれを避ける)。
                postponeCount = obj.optLong("postponeCount", 0L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                // キーの無い旧形式(nullを含む)は「すべて保持」。繰り返しなしのタスクや範囲外の値も同様。
                // 小数(99.9等)を切り捨てて範囲内として受け入れないよう、整数値の場合のみ採用する。
                attachmentKeepCount = AttachmentRetention.normalizeKeepCount(
                    (obj.opt("attachmentKeepCount") as? Number)
                        ?.takeIf { it is Int || it is Long }
                        ?.toLong()
                        ?.takeIf { it in AttachmentRetention.MIN_KEEP_COUNT..AttachmentRetention.MAX_KEEP_COUNT }
                        ?.toInt(),
                    if (obj.isNull("repeatRule")) null else obj.optString("repeatRule")
                ),
                // キーの無い旧形式はnull。バックアップに含まれないタグのIDは取り除く。
                tagIds = if (obj.isNull("tagIds")) {
                    null
                } else {
                    TaskTags.format(TaskTags.parse(obj.getString("tagIds")).filter { it in tagIdSet })
                },
                // completedAtキーの無い旧形式のバックアップの完了済みタスクは、DBマイグレーション
                // (MIGRATION_22_23)と同じ考え方でインポート時点を完了日時とみなす。未完了タスクには
                // 完了日時を持たせない。
                completedAt = if (!isDone) {
                    null
                } else if (obj.isNull("completedAt")) {
                    importedAt
                } else {
                    obj.getLong("completedAt")
                }
            )
        }

        // 旧形式のバックアップにはsavedLocations/attachmentsキーが無いため、
        // optJSONArrayで無ければ空扱いにする。
        val savedLocationsJson = json.optJSONArray("savedLocations")
        val savedLocations = if (savedLocationsJson == null) {
            emptyList()
        } else {
            (0 until savedLocationsJson.length()).map { i ->
                val obj = savedLocationsJson.getJSONObject(i)
                SavedLocation(
                    id = obj.getLong("id"),
                    name = obj.getString("name"),
                    latitude = obj.getDouble("latitude"),
                    longitude = obj.getDouble("longitude"),
                    radiusMeters = obj.getInt("radiusMeters")
                )
            }
        }

        // チェックリストのテンプレート機能追加前のバックアップにはchecklistTemplatesキーが無い。その場合は
        // null とし、端末上の既存のテンプレートを消さずに残す(操作ログと同じ扱い)。名前・項目が空になるもの、
        // 名前が重複するもの(不正・改ざんされたファイル)は取り込まない。
        val checklistTemplatesJson = json.optJSONArray("checklistTemplates")
        val checklistTemplates = if (checklistTemplatesJson == null) {
            null
        } else {
            (0 until checklistTemplatesJson.length()).mapNotNull { i ->
                val obj = checklistTemplatesJson.getJSONObject(i)
                val name = Checklist.normalizeText(obj.getString("name"))
                val items = Checklist.formatTemplate(Checklist.parse(obj.getString("items")))
                if (name.isEmpty() || items == null) {
                    null
                } else {
                    // テンプレートは他のデータから参照されないため、IDは引き継がず採番し直す
                    // (不正な巨大IDで以降の自動採番ができなくなるのを防ぐ)。
                    ChecklistTemplate(name = name, items = items)
                }
            }.distinctBy { it.name }
        }

        val attachmentsJson = json.optJSONArray("attachments")
        val attachments = if (attachmentsJson == null) {
            emptyList()
        } else {
            (0 until attachmentsJson.length()).map { i ->
                val obj = attachmentsJson.getJSONObject(i)
                val storedFileName = obj.getString("storedFileName")
                // パストラバーサルを狙った不正な値なら例外を投げてインポートを中断する。
                AttachmentStorage.file(context, storedFileName)
                TaskAttachment(
                    id = obj.getLong("id"),
                    taskId = obj.getLong("taskId"),
                    fileName = obj.getString("fileName"),
                    storedFileName = storedFileName,
                    mimeType = if (obj.isNull("mimeType")) null else obj.getString("mimeType"),
                    sizeBytes = obj.getLong("sizeBytes"),
                    createdAt = obj.getLong("createdAt")
                )
            }
        }

        // 旧形式のバックアップにはoperationLogsキーが無い。その場合はnullとし、端末の既存ログを残す
        // (タスクとの紐づけのみ解除する)。キーがあれば既存ログをこの内容で全件置き換える。
        // 操作ログは復元できなくても困らない履歴のため、不正な要素はインポート全体を失敗させず読み飛ばす。
        // taskGroupIdは取り込むタスクのいずれかのattachmentGroupIdと一致する場合のみ維持する
        // (エクスポート前に削除済みのタスクを指すログの紐づけを残すと、インポート後に同じIDで
        // 新規作成されたタスクの詳細画面に無関係なログが表示されてしまうため)。
        val taskGroupIds = tasks.map { it.attachmentGroupId() }.toSet()
        val operationLogsJson = json.optJSONArray("operationLogs")
        val operationLogs = operationLogsJson?.let { array ->
            (0 until array.length()).mapNotNull { i ->
                try {
                    val obj = array.getJSONObject(i)
                    // 元のIDは並び順の決定(同時刻のログの前後関係)にのみ使い、DBへは引き継がない
                    // (自動採番させる)。不正に大きなIDを取り込むとAUTOINCREMENTの採番が尽き、
                    // 以降の操作ログが記録できなくなるため。
                    OperationLog(
                        id = obj.getLong("id"),
                        timestamp = obj.getLong("timestamp"),
                        source = obj.getString("source"),
                        action = obj.getString("action"),
                        detail = if (obj.isNull("detail")) "" else obj.getString("detail"),
                        taskGroupId = (if (obj.isNull("taskGroupId")) null else obj.getLong("taskGroupId"))
                            ?.takeIf { it in taskGroupIds }
                    )
                } catch (e: JSONException) {
                    Log.w(TAG, "不正な操作ログを読み飛ばしました(index=$i)", e)
                    null
                }
            }
                // 古い順に自動採番させ、表示順(timestamp DESC, id DESC)を元のとおりに保つ。
                .sortedWith(compareBy({ it.timestamp }, { it.id }))
                .map { it.copy(id = 0) }
        }

        // 添付ファイルのメタデータ(JSON)と実体(ZIPエントリ)が1対1で対応していることを検証する。
        // 一方にしか無い場合、実体の無い添付やインポートされない孤立ファイルが生まれてしまう。
        val declaredNames = attachments.map { it.storedFileName }
        if (declaredNames.toSet().size != declaredNames.size) {
            throw IOException("バックアップの形式が不正です(添付ファイルのstoredFileNameが重複しています)")
        }
        if (declaredNames.toSet() != attachmentFileNames) {
            throw IOException("バックアップの形式が不正です(添付ファイルのメタデータと実体が一致しません)")
        }

        // ここまでのバリデーションをすべて通過した後にのみ、既存データの削除・新データの反映を行う。
        // DBとファイルシステムは別々のリソースであり単一のトランザクションにできないため、
        // 失敗した場合に「より復元しやすい」順序で処理する。
        // 1. 添付ファイルの実体は、ZIPの読み込み時点ですでに一時ディレクトリへ書き込み済み
        //    (ディスク容量不足等のI/O失敗はそこで起きるため、既存のDB・添付ファイルには触れていない)。
        // 2. 添付ディレクトリの入れ替え(ファイル単位ではなくディレクトリ単位のrenameTo。
        //    同一ボリューム上でのディレクトリ名の付け替えのみで完了する軽い操作で、失敗の
        //    可能性は低い)を、DBの更新より先に行う。この時点で失敗してもDBは未着手のまま。
        // 3. 最後にDBをトランザクションで置き換える。DB側が失敗した場合(Room側で自動的に
        //    ロールバックされる)は、2で入れ替えたディレクトリも明示的に元へ戻す。
        val attachmentsDir = AttachmentStorage.directory(context)
        val backupDir = File(context.filesDir, ATTACHMENT_BACKUP_DIR_NAME)
        backupDir.deleteRecursively()
        if (!attachmentsDir.renameTo(backupDir)) {
            throw IOException("添付ファイルディレクトリの入れ替えに失敗しました")
        }
        if (!stagingDir.renameTo(attachmentsDir)) {
            // 失敗時は退避しておいた旧ディレクトリを元の名前に戻す。この「復旧」自体が
            // 失敗する可能性もゼロではないが、同一ボリューム上のディレクトリ名の
            // 付け替えのみであり実際に失敗する見込みは極めて低いため、失敗時はLogに
            // 残すのみとする(端末のストレージ破損など、アプリ側での対処が困難な状況)。
            if (!backupDir.renameTo(attachmentsDir)) {
                Log.e(TAG, "添付ディレクトリの復旧に失敗しました: $backupDir")
            }
            throw IOException("添付ファイルディレクトリの入れ替えに失敗しました")
        }

        try {
            val db = AppDatabase.getInstance(context)
            db.withTransaction {
                db.taskDao().deleteAll()
                db.taskListDao().deleteAll()
                db.savedLocationDao().deleteAll()
                db.taskAttachmentDao().deleteAll()
                db.vibrationPatternDao().deleteAll()
                db.taskTagDao().deleteAll()
                db.taskListDao().insertAll(lists)
                db.taskTagDao().insertAll(tags)
                db.taskDao().insertAll(tasks)
                db.savedLocationDao().insertAll(savedLocations)
                db.taskAttachmentDao().insertAll(attachments)
                db.vibrationPatternDao().insertAll(vibrationPatterns)
                if (checklistTemplates != null) {
                    db.checklistTemplateDao().deleteAll()
                    db.checklistTemplateDao().insertAll(checklistTemplates)
                }
                if (operationLogs != null) {
                    // バックアップに操作ログが含まれていれば全件置き換える。ログのtaskGroupIdは
                    // 同じバックアップ内のタスクのIDを指しており、タスクも元のIDのまま復元されるため
                    // 紐づけをそのまま維持できる。保存期間を過ぎたログは、インポート後の操作ログ記録
                    // (insertAndPurge)で自動的に削除される。
                    db.operationLogDao().deleteAll()
                    db.operationLogDao().insertAll(operationLogs)
                } else {
                    // 操作ログを含まない旧形式のバックアップでは既存ログを残す。取り込んだタスクは
                    // 元のIDのまま復元されるため、既存ログのタスクとの紐づけが無関係なタスクを
                    // 指してしまわないよう解除する(ログ自体は設定画面で引き続き見られる)。
                    db.operationLogDao().clearTaskGroupIds()
                }
            }
        } catch (e: Exception) {
            // DB側が失敗した場合は、直前で入れ替えたディレクトリを元に戻す
            // (新しい添付ディレクトリの内容はstagingDirへ戻し、finallyで削除する)。
            if (!attachmentsDir.renameTo(stagingDir) || !backupDir.renameTo(attachmentsDir)) {
                Log.e(TAG, "DB更新失敗後の添付ディレクトリの復旧に失敗しました: $backupDir")
            }
            throw e
        }

        backupDir.deleteRecursively()
    }

    /** 先頭のマジックナンバーを覗き見て判定し、[stream]の読み込み位置は先頭に戻しておく。 */
    private fun isZip(stream: BufferedInputStream): Boolean {
        stream.mark(ZIP_MAGIC.size)
        val head = ByteArray(ZIP_MAGIC.size)
        var read = 0
        while (read < head.size) {
            val n = stream.read(head, read, head.size - read)
            if (n < 0) break
            read += n
        }
        stream.reset()
        return read == head.size && head.contentEquals(ZIP_MAGIC)
    }
}

/**
 * バックアップのタスクから一時停止期間を取り出す。開始・終了の両方が解釈でき[RepeatRule.isValidPause]を満たし、かつ
 * 祝日スキップ・一時停止を使える繰り返しルールの場合のみ返す(それ以外はnull)。
 */
private fun importedPause(obj: JSONObject): Pair<java.time.LocalDate, java.time.LocalDate>? {
    val rule = if (obj.isNull("repeatRule")) null else obj.optString("repeatRule")
    if (!RepeatRule.supportsSkip(rule)) return null
    val start = RepeatRule.parseDate(if (obj.isNull("pauseStartDate")) null else obj.optString("pauseStartDate"))
    val end = RepeatRule.parseDate(if (obj.isNull("pauseEndDate")) null else obj.optString("pauseEndDate"))
    return if (start != null && end != null && RepeatRule.isValidPause(start, end)) start to end else null
}
