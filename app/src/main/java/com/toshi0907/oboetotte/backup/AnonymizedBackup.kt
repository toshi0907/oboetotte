package com.toshi0907.oboetotte.backup

import android.content.Context
import android.net.Uri
import com.toshi0907.oboetotte.Checklist
import com.toshi0907.oboetotte.RepeatRule
import com.toshi0907.oboetotte.data.AppDatabase
import com.toshi0907.oboetotte.data.TagColors
import com.toshi0907.oboetotte.data.TaskTags
import com.toshi0907.oboetotte.oplog.OperationLogSource
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** 匿名化バックアップをインポートしようとした場合に投げる。復元の対象外のため。 */
class AnonymizedBackupImportException : IOException("匿名化バックアップは復元できません")

/**
 * 匿名化バックアップ(Issue #168)。利用実績の解析用に、通常バックアップ([BackupManager.export])と
 * 同じJSON構造のまま、ユーザーが入力した自由テキスト・位置情報・添付ファイルの実体などの詳細情報を
 * 伏せたプレーンJSONを書き出す。ID同士の関連と日時はそのまま残す。
 *
 * - 自由テキスト(タスク名・URL・メモ・チェックリスト項目・タグ名・リスト名など)は文字数のみ
 *   (`{"len":12}`)にする。チェックリストは項目ごとのチェック状態と文字数の配列にする。
 * - 位置情報は緯度経度・場所の名称を削除し、半径・到着/離脱の通知設定などの設定値のみ残す
 *   (タスクには位置情報リマインダーの利用有無として`hasLocation`を追加する)。
 * - 添付ファイルは実体・ファイル名を含めず、MIMEタイプとサイズのみ残す。
 * - 操作ログ・通知履歴は種別・経路・日時・対象IDを残し、内容の文字列は文字数のみにする。
 *   位置情報の更新履歴(デバッグ用)は含めない。
 *
 * トップレベルに`"anonymized": true`を持ち、[BackupManager.import]はこれを見て復元を拒否する。
 * 詳細はdocs/architecture/anonymized-backup.md。
 */
object AnonymizedBackup {
    /** トップレベルに置く、匿名化バックアップであることを示すキー。 */
    const val KEY_ANONYMIZED = "anonymized"

    /** 手動作成(設定画面)時の既定のファイル名のプレフィックス。 */
    const val MANUAL_FILE_PREFIX = "oboetotte_anonymized_"

    suspend fun export(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
        val bytes = buildJson(context).toString(2).toByteArray(Charsets.UTF_8)
        val output = context.contentResolver.openOutputStream(uri)
            ?: throw IOException("出力先を開けませんでした")
        output.use { it.write(bytes) }
    }

    private suspend fun buildJson(context: Context): JSONObject {
        val db = AppDatabase.getInstance(context)
        val lists = db.taskListDao().getAll().first()
        val tasks = db.taskDao().getAll().first()
        // 通常バックアップと同じく、タグはタスクより後に読む(定義の無いタグへの参照を入れないため)。
        val tags = db.taskTagDao().getAll().first()
        val savedLocations = db.savedLocationDao().getAll().first()
        val checklistTemplates = db.checklistTemplateDao().getAll().first()
        val attachments = db.taskAttachmentDao().getAll().first()
        val vibrationPatterns = db.vibrationPatternDao().getAll().first()
        val operationLogs = db.operationLogDao().getAll().first()
        val notificationLogs = db.notificationLogDao().getAll().first()
        // タスクとタグは別々に読むため、その合間に削除されたタグへの参照がタスクに残りうる。
        // 匿名化バックアップは復元しない(インポート時の除去が働かない)ため、書き出し時に取り除く。
        val tagIds = tags.map { it.id }.toSet()

        return JSONObject().apply {
            put("version", BackupManager.FORMAT_VERSION)
            put(KEY_ANONYMIZED, true)
            put("exportedAt", System.currentTimeMillis())
            put("lists", JSONArray(lists.map { JSONObject().put("id", it.id).put("name", textInfo(it.name)) }))
            put(
                "tags",
                JSONArray(
                    tags.map {
                        JSONObject().put("id", it.id).put("name", textInfo(it.name))
                            .put("color", TagColors.normalize(it.color) ?: JSONObject.NULL)
                    }
                )
            )
            put(
                "tasks",
                JSONArray(
                    tasks.map { task ->
                        JSONObject().apply {
                            put("id", task.id)
                            put("title", textInfo(task.title))
                            put("isDone", task.isDone)
                            put("dueAt", task.dueAt ?: JSONObject.NULL)
                            put("listId", task.listId ?: JSONObject.NULL)
                            put("parentTaskId", task.parentTaskId ?: JSONObject.NULL)
                            // 文字列のカテゴリ値・日付は、インポートしたバックアップ経由で任意の文字列が
                            // 入りうるため、既知の値・正規化した形式のみ残す(それ以外は不明扱い)。
                            put("repeatRule", task.repeatRule?.let { categorical(it, REPEAT_RULES) } ?: JSONObject.NULL)
                            put(
                                "repeatDaysOfWeek",
                                task.repeatDaysOfWeek?.let { RepeatRule.formatDaysOfWeek(RepeatRule.parseDaysOfWeek(it)) }
                                    ?: JSONObject.NULL
                            )
                            put("repeatIntervalDays", task.repeatIntervalDays ?: JSONObject.NULL)
                            put(
                                "repeatDates",
                                task.repeatDates?.let { RepeatRule.formatDates(RepeatRule.parseDates(it)) }
                                    ?: JSONObject.NULL
                            )
                            put("skipHolidays", task.skipHolidays)
                            put("pauseStartDate", RepeatRule.parseDate(task.pauseStartDate)?.toString() ?: JSONObject.NULL)
                            put("pauseEndDate", RepeatRule.parseDate(task.pauseEndDate)?.toString() ?: JSONObject.NULL)
                            // 緯度経度・場所の名称は含めず、利用有無と設定値のみ残す。
                            put("hasLocation", task.latitude != null && task.longitude != null)
                            put("radiusMeters", task.radiusMeters ?: JSONObject.NULL)
                            put("notifyOnArrival", task.notifyOnArrival)
                            put("notifyOnDeparture", task.notifyOnDeparture)
                            put("url", task.url?.let { textInfo(it) } ?: JSONObject.NULL)
                            put("memo", task.memo?.let { textInfo(it) } ?: JSONObject.NULL)
                            put("checklist", task.checklist?.let { checklistInfo(it) } ?: JSONObject.NULL)
                            put("seriesId", task.seriesId ?: JSONObject.NULL)
                            put("autoSnoozeMinutes", task.autoSnoozeMinutes ?: JSONObject.NULL)
                            put("notifyOnlyMode", task.notifyOnlyMode)
                            put("persistentNotification", task.persistentNotification)
                            put("vibrationPatternId", task.vibrationPatternId ?: JSONObject.NULL)
                            put("completedAt", task.completedAt ?: JSONObject.NULL)
                            put(
                                "tagIds",
                                task.tagIds?.let { ids -> TaskTags.format(TaskTags.parse(ids).filter { it in tagIds }) }
                                    ?: JSONObject.NULL
                            )
                            put("postponeCount", task.postponeCount)
                            put("attachmentKeepCount", task.attachmentKeepCount ?: JSONObject.NULL)
                        }
                    }
                )
            )
            put(
                "savedLocations",
                JSONArray(savedLocations.map { JSONObject().put("id", it.id).put("radiusMeters", it.radiusMeters) })
            )
            put(
                "checklistTemplates",
                JSONArray(
                    checklistTemplates.map { template ->
                        JSONObject()
                            .put("id", template.id)
                            .put("name", textInfo(template.name))
                            .put("items", checklistInfo(template.items))
                    }
                )
            )
            put(
                "vibrationPatterns",
                JSONArray(
                    vibrationPatterns.map { pattern ->
                        JSONObject()
                            .put("id", pattern.id)
                            .put("name", textInfo(pattern.name))
                            .put("onMs", pattern.onMs)
                            .put("offMs", pattern.offMs)
                            .put("durationMs", pattern.durationMs)
                    }
                )
            )
            put(
                "attachments",
                JSONArray(
                    attachments.map { attachment ->
                        JSONObject()
                            .put("id", attachment.id)
                            .put("taskId", attachment.taskId)
                            .put("mimeType", attachment.mimeType ?: JSONObject.NULL)
                            .put("sizeBytes", attachment.sizeBytes)
                            .put("createdAt", attachment.createdAt)
                    }
                )
            )
            put(
                "operationLogs",
                JSONArray(
                    operationLogs.map { log ->
                        JSONObject()
                            .put("id", log.id)
                            .put("timestamp", log.timestamp)
                            .put("source", categorical(log.source, OPERATION_LOG_SOURCES))
                            .put("action", log.action)
                            .put("detail", textInfo(log.detail))
                            .put("taskGroupId", log.taskGroupId ?: JSONObject.NULL)
                    }
                )
            )
            put(
                "notificationLogs",
                JSONArray(
                    notificationLogs.map { log ->
                        val condition = NotificationConditionInfo.from(log.triggerCondition)
                        JSONObject()
                            .put("id", log.id)
                            .put("triggeredAt", log.triggeredAt)
                            .put("taskTitle", textInfo(log.taskTitle))
                            .put("triggerCondition", textInfo(log.triggerCondition))
                            .put("type", condition.type)
                            .put("notifyOnly", condition.notifyOnly)
                            .put("radiusMeters", condition.radiusMeters ?: JSONObject.NULL)
                    }
                )
            )
        }
    }

    /** 匿名化バックアップに残すカテゴリ値が既知の値でない場合の置き換え先。 */
    const val UNKNOWN_CATEGORY = "UNKNOWN"

    private val REPEAT_RULES = setOf(
        RepeatRule.DAILY,
        RepeatRule.WEEKLY,
        RepeatRule.WEEKLY_DAYS,
        RepeatRule.MONTHLY,
        RepeatRule.AFTER_COMPLETION,
        RepeatRule.CUSTOM_DATES
    )

    private val OPERATION_LOG_SOURCES = setOf(
        OperationLogSource.APP,
        OperationLogSource.NOTIFICATION,
        OperationLogSource.WIDGET,
        OperationLogSource.SHARE,
        OperationLogSource.AUTO
    )

    private fun categorical(value: String, known: Set<String>): String =
        if (value in known) value else UNKNOWN_CATEGORY

    private fun textInfo(text: String): JSONObject = JSONObject().put("len", anonymizedLength(text))

    private fun checklistInfo(value: String): JSONArray = JSONArray(
        Checklist.parse(value).map { item ->
            JSONObject().put("checked", item.checked).put("len", anonymizedLength(item.text))
        }
    )
}

/** 匿名化バックアップに残す文字数。サロゲートペア(絵文字等)も1文字として数える。 */
fun anonymizedLength(text: String): Int = text.codePointCount(0, text.length)

/**
 * 通知履歴の発火条件([com.toshi0907.oboetotte.data.NotificationLog.triggerCondition])から、
 * 匿名化バックアップに残す種別・設定値を取り出したもの。発火条件の文字列には位置情報の場所の名称が
 * 含まれうるため、文字列そのものは残さずこの構造化した値だけを残す。
 */
data class NotificationConditionInfo(
    /** 通知の種別。[TYPES]のいずれか、判別できなければ[TYPE_UNKNOWN]。 */
    val type: String,
    /** 「通知のみ(自動完了)」モードのタスクの通知か(期限・スヌーズの通知のみ判別できる)。 */
    val notifyOnly: Boolean,
    /** 位置情報の通知の場合の半径(m)。 */
    val radiusMeters: Int?
) {
    companion object {
        const val TYPE_DUE = "期限到達"
        const val TYPE_SNOOZE = "スヌーズ経由の再通知"
        const val TYPE_AUTO_SNOOZE = "オートスヌーズ経由の再通知"
        const val TYPE_LOCATION_ARRIVAL = "位置情報到着"
        const val TYPE_LOCATION_DEPARTURE = "位置情報離脱"
        const val TYPE_NO_DUE_REVIEW = "週次の見直し"
        const val TYPE_UNKNOWN = "不明"

        private const val NOTIFY_ONLY_SUFFIX = "(通知のみ・自動完了)"
        private val RADIUS_SUFFIX = Regex("半径(\\d+)m\\)$")

        // 前方一致で判定するため、より長い(他の種別を接頭辞に含む)ものを先に並べる。
        private val TYPES = listOf(
            TYPE_AUTO_SNOOZE,
            TYPE_SNOOZE,
            TYPE_DUE,
            TYPE_LOCATION_ARRIVAL,
            TYPE_LOCATION_DEPARTURE,
            TYPE_NO_DUE_REVIEW
        )

        fun from(condition: String): NotificationConditionInfo {
            val type = TYPES.firstOrNull { condition.startsWith(it) } ?: TYPE_UNKNOWN
            val isLocation = type == TYPE_LOCATION_ARRIVAL || type == TYPE_LOCATION_DEPARTURE
            // 期限・スヌーズの発火条件は固定の文言+接尾辞のみで、場所の名称等の自由テキストを含まない。
            val notifyOnly = (type == TYPE_DUE || type == TYPE_SNOOZE || type == TYPE_AUTO_SNOOZE) &&
                condition == type + NOTIFY_ONLY_SUFFIX
            val radius = if (isLocation) {
                RADIUS_SUFFIX.find(condition)?.groupValues?.get(1)?.toIntOrNull()
            } else {
                null
            }
            return NotificationConditionInfo(type, notifyOnly, radius)
        }
    }
}
