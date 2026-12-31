package com.toshi0907.oboetotte.calendarsync

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.toshi0907.oboetotte.data.AppDatabase
import com.toshi0907.oboetotte.data.CalendarSyncEvent
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * タスクを端末のカレンダーへ一方向に同期する。毎回「あるべき予定」の全体をタスクから計算し、カレンダーとの
 * 差分だけを反映するため、何度実行しても同じ結果になる。このアプリが作成したと確認できる予定以外は更新も
 * 削除もしない(詳細はdocs/architecture/calendar-sync.md)。
 */
object CalendarSync {
    private const val TAG = "CalendarSync"
    val PERMISSIONS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

    private val mutex = Mutex()

    fun hasPermission(context: Context): Boolean = PERMISSIONS.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * 同期を1回行い、結果を記録して返す。無効かつ予定の削除待ちの場合は、作成済みの予定をすべて削除する。
     * どちらでもなければ何もせずnullを返す。予定の作成と対応表への記録の間で中断されないよう、
     * 呼び出し元(WorkManager)がキャンセルされても最後まで実行する。
     */
    suspend fun sync(context: Context): CalendarSyncResult? = withContext(NonCancellable + Dispatchers.IO) {
        mutex.withLock {
            val enabled = CalendarSyncSettings.isEnabled(context)
            if (!enabled && !CalendarSyncSettings.isCleanupPending(context)) return@withLock null
            val installId = CalendarSyncSettings.installId(context) ?: return@withLock null
            val result = try {
                if (hasPermission(context)) {
                    reconcile(context, installId, enabled)
                } else {
                    CalendarSyncResult.PERMISSION_DENIED
                }
            } catch (e: Exception) {
                // 例外のメッセージにはタスク名が含まれうるため、種類だけを残す。
                Log.e(TAG, "カレンダー同期に失敗しました: ${e.javaClass.simpleName}")
                CalendarSyncResult.FAILED
            }
            // 実行中に有効/無効が切り替えられた場合、この結果は古いため記録しない(切り替え時に予約された
            // 次の同期が記録する)。
            if (CalendarSyncSettings.isEnabled(context) == enabled) {
                if (!enabled && result == CalendarSyncResult.SUCCESS) CalendarSyncSettings.setCleanupDone(context)
                CalendarSyncSettings.recordResult(context, result)
            }
            result
        }
    }

    private suspend fun reconcile(context: Context, installId: String, enabled: Boolean): CalendarSyncResult {
        val targetId = if (enabled) {
            val selected = CalendarSyncSettings.getCalendar(context)
                ?: return CalendarSyncResult.CALENDAR_UNAVAILABLE
            // 書き込み先が消えた・書き込めなくなった・IDが別のカレンダーを指している場合は、他へ切り替えず止める。
            CalendarEventStore.writableCalendars(context).firstOrNull {
                it.id == selected.id && it.accountName == selected.accountName &&
                    it.ownerAccount == selected.ownerAccount
            }?.id ?: return CalendarSyncResult.CALENDAR_UNAVAILABLE
        } else {
            null
        }

        val db = AppDatabase.getInstance(context)
        val syncEventDao = db.calendarSyncEventDao()
        syncEventDao.deleteOtherInstalls(installId)
        val desired = if (enabled) {
            desiredCalendarEvents(
                db.taskDao().getPendingWithDueDate(), db.taskTagDao().getAll().first(), ZoneId.systemDefault()
            )
        } else {
            emptyList()
        }

        val store = CalendarEventStore(context, installId)
        val records = syncEventDao.getAll()
        val marked = store.findMarked()
        val markedIds = marked.map { it.eventId }.toSet()
        val unmarked = records.filter { it.eventId !in markedIds }.mapNotNull { record ->
            store.findUnmarked(record.eventId, record.taskId)?.takeIf { isSameAsWritten(it, record) }
        }
        val plan = planCalendarSync(desired, marked + unmarked, targetId)

        plan.deletes.forEach { store.delete(it.eventId) }
        val desiredIds = desired.map { it.taskId }.toSet()
        records.filter { it.taskId !in desiredIds }.forEach { syncEventDao.delete(it.taskId) }
        if (targetId == null) return CalendarSyncResult.SUCCESS

        val recordsByTask = records.associateBy { it.taskId }
        suspend fun remember(eventId: Long, event: DesiredEvent) {
            val record = CalendarSyncEvent(event.taskId, eventId, targetId, event.title, event.dtStart, installId)
            if (recordsByTask[event.taskId] != record) syncEventDao.upsert(record)
        }
        plan.unchanged.forEach { (current, event) -> remember(current.eventId, event) }
        plan.updates.forEach { (current, event) ->
            store.update(current.eventId, event)
            remember(current.eventId, event)
        }
        plan.inserts.forEach { event -> remember(store.insert(targetId, event), event) }
        return CalendarSyncResult.SUCCESS
    }
}
