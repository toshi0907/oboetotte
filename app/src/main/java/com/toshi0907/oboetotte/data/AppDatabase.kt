package com.toshi0907.oboetotte.data

import android.content.Context
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.toshi0907.oboetotte.attachment.AttachmentStorage
import com.toshi0907.oboetotte.calendarsync.CalendarSyncObserver

@Database(
    entities = [
        Task::class,
        SavedLocation::class,
        TaskAttachment::class,
        NotificationLog::class,
        LocationUpdateLog::class,
        GeofenceState::class,
        VibrationPattern::class,
        OperationLog::class,
        TaskTag::class,
        ChecklistTemplate::class,
        CalendarSyncEvent::class
    ],
    version = 39,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao
    abstract fun savedLocationDao(): SavedLocationDao
    abstract fun taskAttachmentDao(): TaskAttachmentDao
    abstract fun notificationLogDao(): NotificationLogDao
    abstract fun locationUpdateLogDao(): LocationUpdateLogDao
    abstract fun geofenceStateDao(): GeofenceStateDao
    abstract fun vibrationPatternDao(): VibrationPatternDao
    abstract fun operationLogDao(): OperationLogDao
    abstract fun taskTagDao(): TaskTagDao
    abstract fun checklistTemplateDao(): ChecklistTemplateDao
    abstract fun calendarSyncEventDao(): CalendarSyncEventDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        // バージョン6より前の更新は明示的なMigrationが無いため引き続きfallbackToDestructiveMigration()でデータを破棄する。
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN repeatDaysOfWeek TEXT")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN locationName TEXT")
                db.execSQL("ALTER TABLE tasks ADD COLUMN latitude REAL")
                db.execSQL("ALTER TABLE tasks ADD COLUMN longitude REAL")
                db.execSQL("ALTER TABLE tasks ADD COLUMN radiusMeters INTEGER")
                db.execSQL("ALTER TABLE tasks ADD COLUMN notifyOnArrival INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN notifyOnDeparture INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `saved_locations` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`latitude` REAL NOT NULL, " +
                        "`longitude` REAL NOT NULL, " +
                        "`radiusMeters` INTEGER NOT NULL)"
                )
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN url TEXT")
                db.execSQL("ALTER TABLE tasks ADD COLUMN memo TEXT")
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `task_attachments` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`taskId` INTEGER NOT NULL, " +
                        "`fileName` TEXT NOT NULL, " +
                        "`storedFileName` TEXT NOT NULL, " +
                        "`mimeType` TEXT, " +
                        "`sizeBytes` INTEGER NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL)"
                )
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `notification_logs` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`triggeredAt` INTEGER NOT NULL, " +
                        "`taskTitle` TEXT NOT NULL, " +
                        "`triggerCondition` TEXT NOT NULL)"
                )
            }
        }

        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `location_update_logs` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`timestamp` INTEGER NOT NULL, " +
                        "`type` TEXT NOT NULL, " +
                        "`taskTitle` TEXT, " +
                        "`latitude` REAL, " +
                        "`longitude` REAL, " +
                        "`accuracy` REAL, " +
                        "`detail` TEXT)"
                )
            }
        }

        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN seriesId INTEGER")
            }
        }

        private val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE location_update_logs ADD COLUMN distanceMeters REAL")
                db.execSQL("ALTER TABLE location_update_logs ADD COLUMN radiusMeters INTEGER")
            }
        }

        private val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `geofence_states` (" +
                        "`taskId` INTEGER NOT NULL, " +
                        "`isInside` INTEGER NOT NULL, " +
                        "`latitude` REAL NOT NULL, " +
                        "`longitude` REAL NOT NULL, " +
                        "`radiusMeters` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`taskId`))"
                )
            }
        }

        private val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN aiPrompt TEXT")
                db.execSQL("ALTER TABLE tasks ADD COLUMN aiCachedResponse TEXT")
            }
        }

        private val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN autoSnoozeMinutes INTEGER")
            }
        }

        private val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN aiUseWebSearch INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN aiUseMaps INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN aiUseUrlContext INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN aiCachedSources TEXT")
            }
        }

        private val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN notifyOnlyMode INTEGER NOT NULL DEFAULT 0")
            }
        }

        // AI連携(Gemini)機能の削除に伴い、aiPrompt/aiCachedResponse/aiUseWebSearch/aiUseMaps/
        // aiUseUrlContext/aiCachedSourcesの各カラムを落とす。SQLiteのALTER TABLE DROP COLUMNは
        // 端末のSQLiteバージョンによっては使えないため、新しいテーブルを作って必要なカラムだけ
        // コピーし、古いテーブルと入れ替える(Roomが推奨するカラム削除の手順)。
        private val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `tasks_new` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`isDone` INTEGER NOT NULL DEFAULT 0, " +
                        "`dueAt` INTEGER, " +
                        "`listId` INTEGER, " +
                        "`parentTaskId` INTEGER, " +
                        "`repeatRule` TEXT, " +
                        "`repeatDaysOfWeek` TEXT, " +
                        "`locationName` TEXT, " +
                        "`latitude` REAL, " +
                        "`longitude` REAL, " +
                        "`radiusMeters` INTEGER, " +
                        "`notifyOnArrival` INTEGER NOT NULL DEFAULT 0, " +
                        "`notifyOnDeparture` INTEGER NOT NULL DEFAULT 0, " +
                        "`url` TEXT, " +
                        "`memo` TEXT, " +
                        "`seriesId` INTEGER, " +
                        "`autoSnoozeMinutes` INTEGER, " +
                        "`notifyOnlyMode` INTEGER NOT NULL DEFAULT 0)"
                )
                db.execSQL(
                    "INSERT INTO `tasks_new` (" +
                        "id, title, isDone, dueAt, listId, parentTaskId, repeatRule, repeatDaysOfWeek, " +
                        "locationName, latitude, longitude, radiusMeters, notifyOnArrival, notifyOnDeparture, " +
                        "url, memo, seriesId, autoSnoozeMinutes, notifyOnlyMode) " +
                        "SELECT id, title, isDone, dueAt, listId, parentTaskId, repeatRule, repeatDaysOfWeek, " +
                        "locationName, latitude, longitude, radiusMeters, notifyOnArrival, notifyOnDeparture, " +
                        "url, memo, seriesId, autoSnoozeMinutes, notifyOnlyMode FROM `tasks`"
                )
                db.execSQL("DROP TABLE `tasks`")
                db.execSQL("ALTER TABLE `tasks_new` RENAME TO `tasks`")
            }
        }

        private val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `vibration_patterns` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`onMs` INTEGER NOT NULL, " +
                        "`offMs` INTEGER NOT NULL, " +
                        "`durationMs` INTEGER NOT NULL)"
                )
                db.execSQL("ALTER TABLE tasks ADD COLUMN vibrationPatternId INTEGER")
            }
        }

        private val MIGRATION_22_23 = object : Migration(22, 23) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN completedAt INTEGER")
                // 既存の完了済みタスクは完了日時が記録されていないため、このマイグレーションを実行した
                // 時点(アプリ更新時)を完了日時とみなす。更新直後に過去の完了済みタスクがまとめて
                // 自動削除されてしまわないよう、そこから設定日数経過後に削除対象とする。
                db.execSQL(
                    "UPDATE tasks SET completedAt = ? WHERE isDone = 1",
                    arrayOf<Any>(System.currentTimeMillis())
                )
            }
        }

        private val MIGRATION_23_24 = object : Migration(23, 24) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `operation_logs` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`timestamp` INTEGER NOT NULL, " +
                        "`source` TEXT NOT NULL, " +
                        "`action` TEXT NOT NULL, " +
                        "`detail` TEXT NOT NULL)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_operation_logs_timestamp` ON `operation_logs` (`timestamp`)"
                )
            }
        }

        private val MIGRATION_24_25 = object : Migration(24, 25) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN repeatIntervalDays INTEGER")
            }
        }

        private val MIGRATION_25_26 = object : Migration(25, 26) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE operation_logs ADD COLUMN taskGroupId INTEGER")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_operation_logs_taskGroupId` ON `operation_logs` (`taskGroupId`)"
                )
            }
        }

        private val MIGRATION_26_27 = object : Migration(26, 27) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN checklist TEXT")
            }
        }

        private val MIGRATION_27_28 = object : Migration(27, 28) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN repeatDates TEXT")
            }
        }

        // タグ(Issue #163)。タグ本体のテーブルと、タスク側のタグID(カンマ区切り)の列を追加する。
        private val MIGRATION_28_29 = object : Migration(28, 29) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `task_tags` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL)"
                )
                db.execSQL("ALTER TABLE tasks ADD COLUMN tagIds TEXT")
            }
        }

        // 繰り返しの祝日スキップ・一時停止期間(Issue #156)。
        private val MIGRATION_29_30 = object : Migration(29, 30) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN skipHolidays INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN pauseStartDate TEXT")
                db.execSQL("ALTER TABLE tasks ADD COLUMN pauseEndDate TEXT")
            }
        }

        // チェックリストのテンプレート(Issue #158)。
        private val MIGRATION_30_31 = object : Migration(30, 31) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `checklist_templates` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`items` TEXT NOT NULL)"
                )
            }
        }

        // 先送り回数(Issue #159)。既存タスクは0から数える。
        private val MIGRATION_31_32 = object : Migration(31, 32) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN postponeCount INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_32_33 = object : Migration(32, 33) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN attachmentKeepCount INTEGER")
            }
        }

        // 常駐通知。既存タスクは通常の通知のままにする。
        private val MIGRATION_33_34 = object : Migration(33, 34) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN persistentNotification INTEGER NOT NULL DEFAULT 0")
            }
        }

        // タグの色(Issue #180)。既存のタグは色なしのままにする。
        private val MIGRATION_34_35 = object : Migration(34, 35) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE task_tags ADD COLUMN color TEXT")
            }
        }

        // カレンダー同期で書き込んだ予定とタスクの対応表。
        private val MIGRATION_35_36 = object : Migration(35, 36) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS calendar_sync_events (" +
                        "taskId INTEGER NOT NULL PRIMARY KEY, " +
                        "eventId INTEGER NOT NULL, " +
                        "calendarId INTEGER NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "dtStart INTEGER NOT NULL, " +
                        "installId TEXT NOT NULL)"
                )
            }
        }

        // リスト機能の削除(Issue #183)に伴い、task_listsテーブルとtasks.listId列を落とす。MIGRATION_20_21と同じく、
        // 新しいテーブルに残す列だけをコピーして入れ替える(ALTER TABLE DROP COLUMNは端末によって使えないため)。
        private val MIGRATION_36_37 = object : Migration(36, 37) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val columns =
                    "id, title, isDone, dueAt, parentTaskId, repeatRule, repeatDaysOfWeek, " +
                    "repeatIntervalDays, repeatDates, skipHolidays, pauseStartDate, pauseEndDate, " +
                    "locationName, latitude, longitude, radiusMeters, notifyOnArrival, notifyOnDeparture, " +
                    "url, memo, checklist, seriesId, autoSnoozeMinutes, notifyOnlyMode, " +
                    "persistentNotification, vibrationPatternId, completedAt, tagIds, postponeCount, " +
                    "attachmentKeepCount"
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `tasks_new` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`isDone` INTEGER NOT NULL, " +
                        "`dueAt` INTEGER, " +
                        "`parentTaskId` INTEGER, " +
                        "`repeatRule` TEXT, " +
                        "`repeatDaysOfWeek` TEXT, " +
                        "`repeatIntervalDays` INTEGER, " +
                        "`repeatDates` TEXT, " +
                        "`skipHolidays` INTEGER NOT NULL, " +
                        "`pauseStartDate` TEXT, " +
                        "`pauseEndDate` TEXT, " +
                        "`locationName` TEXT, " +
                        "`latitude` REAL, " +
                        "`longitude` REAL, " +
                        "`radiusMeters` INTEGER, " +
                        "`notifyOnArrival` INTEGER NOT NULL, " +
                        "`notifyOnDeparture` INTEGER NOT NULL, " +
                        "`url` TEXT, " +
                        "`memo` TEXT, " +
                        "`checklist` TEXT, " +
                        "`seriesId` INTEGER, " +
                        "`autoSnoozeMinutes` INTEGER, " +
                        "`notifyOnlyMode` INTEGER NOT NULL, " +
                        "`persistentNotification` INTEGER NOT NULL, " +
                        "`vibrationPatternId` INTEGER, " +
                        "`completedAt` INTEGER, " +
                        "`tagIds` TEXT, " +
                        "`postponeCount` INTEGER NOT NULL, " +
                        "`attachmentKeepCount` INTEGER)"
                )
                db.execSQL("INSERT INTO `tasks_new` ($columns) SELECT $columns FROM `tasks`")
                // AUTOINCREMENTの採番を引き継ぐ。引き継がないと採番が現存する最大IDまで戻り、削除済みタスクのIDが
                // 新しいタスクに再利用されて、IDで紐づく操作ログ(taskGroupId)等が別のタスクのものとして扱われる。
                db.execSQL("DELETE FROM sqlite_sequence WHERE name = 'tasks_new'")
                db.execSQL(
                    "INSERT INTO sqlite_sequence (name, seq) " +
                        "SELECT 'tasks_new', seq FROM sqlite_sequence WHERE name = 'tasks'"
                )
                db.execSQL("DROP TABLE `tasks`")
                db.execSQL("ALTER TABLE `tasks_new` RENAME TO `tasks`")
                db.execSQL("DROP TABLE IF EXISTS `task_lists`")
            }
        }

        // タグの色分けの削除(Issue #184)に伴い、task_tags.color列を落とす。MIGRATION_36_37と同じく、新しいテーブルに
        // 残す列だけをコピーして入れ替える(ALTER TABLE DROP COLUMNは端末によって使えないため)。
        private val MIGRATION_37_38 = object : Migration(37, 38) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `task_tags_new` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL)"
                )
                db.execSQL("INSERT INTO `task_tags_new` (id, name) SELECT id, name FROM `task_tags`")
                // AUTOINCREMENTの採番を引き継ぐ。引き継がないと削除済みタグのIDが新しいタグに再利用され、
                // IDを保存しているウィジェットの絞り込み等が別のタグを指してしまう。
                db.execSQL("DELETE FROM sqlite_sequence WHERE name = 'task_tags_new'")
                db.execSQL(
                    "INSERT INTO sqlite_sequence (name, seq) " +
                        "SELECT 'task_tags_new', seq FROM sqlite_sequence WHERE name = 'task_tags'"
                )
                db.execSQL("DROP TABLE `task_tags`")
                db.execSQL("ALTER TABLE `task_tags_new` RENAME TO `task_tags`")
            }
        }

        // サブタスク機能の削除(Issue #186)に伴い、tasks.parentTaskId列を落とす。サブタスクだった行は
        // 親子関係だけを外して通常のタスクとして残す(親が既に削除されているものだけは取り除く)。方式はMIGRATION_36_37と同じ(テーブルの作り直し)。
        private val MIGRATION_38_39 = object : Migration(38, 39) {
            override fun migrate(db: SupportSQLiteDatabase) {
                deleteOrphanSubtasks(db)
                val columns =
                    "id, title, isDone, dueAt, repeatRule, repeatDaysOfWeek, " +
                    "repeatIntervalDays, repeatDates, skipHolidays, pauseStartDate, pauseEndDate, " +
                    "locationName, latitude, longitude, radiusMeters, notifyOnArrival, notifyOnDeparture, " +
                    "url, memo, checklist, seriesId, autoSnoozeMinutes, notifyOnlyMode, " +
                    "persistentNotification, vibrationPatternId, completedAt, tagIds, postponeCount, " +
                    "attachmentKeepCount"
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `tasks_new` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`isDone` INTEGER NOT NULL, " +
                        "`dueAt` INTEGER, " +
                        "`repeatRule` TEXT, " +
                        "`repeatDaysOfWeek` TEXT, " +
                        "`repeatIntervalDays` INTEGER, " +
                        "`repeatDates` TEXT, " +
                        "`skipHolidays` INTEGER NOT NULL, " +
                        "`pauseStartDate` TEXT, " +
                        "`pauseEndDate` TEXT, " +
                        "`locationName` TEXT, " +
                        "`latitude` REAL, " +
                        "`longitude` REAL, " +
                        "`radiusMeters` INTEGER, " +
                        "`notifyOnArrival` INTEGER NOT NULL, " +
                        "`notifyOnDeparture` INTEGER NOT NULL, " +
                        "`url` TEXT, " +
                        "`memo` TEXT, " +
                        "`checklist` TEXT, " +
                        "`seriesId` INTEGER, " +
                        "`autoSnoozeMinutes` INTEGER, " +
                        "`notifyOnlyMode` INTEGER NOT NULL, " +
                        "`persistentNotification` INTEGER NOT NULL, " +
                        "`vibrationPatternId` INTEGER, " +
                        "`completedAt` INTEGER, " +
                        "`tagIds` TEXT, " +
                        "`postponeCount` INTEGER NOT NULL, " +
                        "`attachmentKeepCount` INTEGER)"
                )
                db.execSQL("INSERT INTO `tasks_new` ($columns) SELECT $columns FROM `tasks`")
                // AUTOINCREMENTの採番を引き継ぐ。引き継がないと採番が現存する最大IDまで戻り、削除済みタスクのIDが
                // 新しいタスクに再利用されて、IDで紐づく操作ログ(taskGroupId)等が別のタスクのものとして扱われる。
                db.execSQL("DELETE FROM sqlite_sequence WHERE name = 'tasks_new'")
                db.execSQL(
                    "INSERT INTO sqlite_sequence (name, seq) " +
                        "SELECT 'tasks_new', seq FROM sqlite_sequence WHERE name = 'tasks'"
                )
                db.execSQL("DROP TABLE `tasks`")
                db.execSQL("ALTER TABLE `tasks_new` RENAME TO `tasks`")
            }
        }

        // MIGRATION_38_39で不要になった添付ファイルの保存名。実体は、マイグレーションが確定した後(onOpen)に削除する
        // (途中で失敗してロールバックされた場合に、実体だけが失われないようにするため)。
        @Volatile
        private var attachmentFilesToDelete: List<String> = emptyList()

        /** 親が既に削除されているサブタスク([orphanSubtaskIds])を、紐づくデータごと削除する。操作ログは残す。 */
        private fun deleteOrphanSubtasks(db: SupportSQLiteDatabase) {
            val parentById = mutableMapOf<Long, Long?>()
            val groupById = mutableMapOf<Long, Long>()
            db.query("SELECT id, parentTaskId, seriesId FROM tasks").use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    parentById[id] = if (cursor.isNull(1)) null else cursor.getLong(1)
                    // Task.attachmentGroupId()と同じ。
                    groupById[id] = if (cursor.isNull(2)) id else cursor.getLong(2)
                }
            }
            val orphanIds = orphanSubtaskIds(parentById)
            orphanIds.forEach { id ->
                db.execSQL("DELETE FROM tasks WHERE id = ?", arrayOf<Any>(id))
                db.execSQL("DELETE FROM geofence_states WHERE taskId = ?", arrayOf<Any>(id))
            }
            // 添付ファイルは繰り返しシリーズで共有しているため、同じシリーズのタスクが残っていれば削除しない。
            val (removed, kept) = groupById.entries.partition { it.key in orphanIds }
            val files = mutableListOf<String>()
            (removed.map { it.value }.toSet() - kept.map { it.value }.toSet()).forEach { groupId ->
                db.query("SELECT storedFileName FROM task_attachments WHERE taskId = ?", arrayOf<Any>(groupId))
                    .use { cursor -> while (cursor.moveToNext()) files += cursor.getString(0) }
                db.execSQL("DELETE FROM task_attachments WHERE taskId = ?", arrayOf<Any>(groupId))
            }
            attachmentFilesToDelete = files
        }

        private fun deleteRemovedAttachmentFiles(context: Context) {
            val files = attachmentFilesToDelete
            attachmentFilesToDelete = emptyList()
            files.forEach { name ->
                try {
                    AttachmentStorage.delete(context, name)
                } catch (e: Exception) {
                    // 実体が残っても表示・動作には影響しないため、DBを開く処理は続ける。
                    Log.w("AppDatabase", "不要になった添付ファイルの削除に失敗しました", e)
                }
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "oboetotte.db"
                )
                    .addMigrations(
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12,
                        MIGRATION_12_13,
                        MIGRATION_13_14,
                        MIGRATION_14_15,
                        MIGRATION_15_16,
                        MIGRATION_16_17,
                        MIGRATION_17_18,
                        MIGRATION_18_19,
                        MIGRATION_19_20,
                        MIGRATION_20_21,
                        MIGRATION_21_22,
                        MIGRATION_22_23,
                        MIGRATION_23_24,
                        MIGRATION_24_25,
                        MIGRATION_25_26,
                        MIGRATION_26_27,
                        MIGRATION_27_28,
                        MIGRATION_28_29,
                        MIGRATION_29_30,
                        MIGRATION_30_31,
                        MIGRATION_31_32,
                        MIGRATION_32_33,
                        MIGRATION_33_34,
                        MIGRATION_34_35,
                        MIGRATION_35_36,
                        MIGRATION_36_37,
                        MIGRATION_37_38,
                        MIGRATION_38_39
                    )
                    .addCallback(object : RoomDatabase.Callback() {
                        override fun onOpen(db: SupportSQLiteDatabase) {
                            deleteRemovedAttachmentFiles(context.applicationContext)
                        }
                    })
                    .fallbackToDestructiveMigration()
                    .build().also {
                        it.invalidationTracker.addObserver(CalendarSyncObserver(context.applicationContext))
                        instance = it
                    }
            }
        }
    }
}
