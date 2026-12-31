package com.toshi0907.oboetotte

import android.app.Application
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.toshi0907.oboetotte.attachment.AttachmentRetention
import com.toshi0907.oboetotte.attachment.AttachmentSettings
import com.toshi0907.oboetotte.attachment.AttachmentStorage
import com.toshi0907.oboetotte.attachment.StorageLimitException
import com.toshi0907.oboetotte.backup.CloudBackupResult
import com.toshi0907.oboetotte.backup.CloudBackupRunner
import com.toshi0907.oboetotte.backup.CloudBackupScheduler
import com.toshi0907.oboetotte.backup.CloudBackupSettings
import com.toshi0907.oboetotte.calendarsync.CalendarEventStore
import com.toshi0907.oboetotte.calendarsync.CalendarSyncScheduler
import com.toshi0907.oboetotte.calendarsync.CalendarSyncSettings
import com.toshi0907.oboetotte.calendarsync.CalendarSyncState
import com.toshi0907.oboetotte.calendarsync.WritableCalendar
import com.toshi0907.oboetotte.cleanup.CompletedTaskCleanup
import com.toshi0907.oboetotte.cleanup.CompletedTaskCleanupSettings
import com.toshi0907.oboetotte.review.NoDueReviewScheduler
import com.toshi0907.oboetotte.review.NoDueReviewSettings
import com.toshi0907.oboetotte.review.japaneseLabel
import com.toshi0907.oboetotte.data.AppDatabase
import com.toshi0907.oboetotte.data.LocationUpdateLog
import com.toshi0907.oboetotte.data.NotificationLog
import com.toshi0907.oboetotte.data.OperationLog
import com.toshi0907.oboetotte.data.SavedLocation
import com.toshi0907.oboetotte.data.Task
import com.toshi0907.oboetotte.data.TaskAttachment
import com.toshi0907.oboetotte.data.TaskList
import androidx.room.withTransaction
import com.toshi0907.oboetotte.data.ChecklistTemplate
import com.toshi0907.oboetotte.data.TagColors
import com.toshi0907.oboetotte.data.TaskTag
import com.toshi0907.oboetotte.data.TaskTags
import com.toshi0907.oboetotte.data.VibrationPattern
import com.toshi0907.oboetotte.data.attachmentGroupId
import com.toshi0907.oboetotte.holiday.HolidayCalendar
import com.toshi0907.oboetotte.notification.LocationReminderManager
import com.toshi0907.oboetotte.notification.LocationTrackingSettings
import com.toshi0907.oboetotte.notification.PersistentReminder
import com.toshi0907.oboetotte.notification.ReminderScheduler
import com.toshi0907.oboetotte.notification.VibrationPatternPlayer
import com.toshi0907.oboetotte.oplog.OperationLogSource
import com.toshi0907.oboetotte.oplog.OperationLogger
import com.toshi0907.oboetotte.oplog.describeTaskChanges
import com.toshi0907.oboetotte.oplog.logLabel
import com.toshi0907.oboetotte.update.AppUpdateCheckSettings
import com.toshi0907.oboetotte.widget.refreshTaskWidget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale

object RepeatRule {
    const val DAILY = "DAILY"
    const val WEEKLY = "WEEKLY"
    const val WEEKLY_DAYS = "WEEKLY_DAYS"
    const val MONTHLY = "MONTHLY"
    // 期限ではなく完了日を起点に、Task.repeatIntervalDays日後を次回の期限にする。次回の期限は
    // 完了するまで決まらないため、カレンダー表示での将来の予定の計算(nextDueAt)には含めない。
    const val AFTER_COMPLETION = "AFTER_COMPLETION"
    // 不定期: Task.repeatDatesに保存した日付(複数)を順に期限にする。時刻は期限(dueAt)の時刻を共通で使う。
    // 最後の日付を完了したら次回分は作らずシリーズを終える。
    const val CUSTOM_DATES = "CUSTOM_DATES"

    /** [AFTER_COMPLETION]の間隔として受け付ける日数の範囲。 */
    val INTERVAL_DAYS_RANGE = 1..999

    /** [CUSTOM_DATES]で選択できる日付の最大件数。 */
    const val MAX_CUSTOM_DATES = 100

    /**
     * [CUSTOM_DATES]の日付(ISO-8601の`yyyy-MM-dd`をカンマ区切り)を、昇順・重複なしのリストにする。
     * バックアップの破損等で解釈できない値は捨てる。
     */
    fun parseDates(value: String?): List<LocalDate> {
        if (value.isNullOrBlank()) return emptyList()
        return value.split(",")
            .mapNotNull { runCatching { LocalDate.parse(it.trim()) }.getOrNull() }
            .distinct()
            .sorted()
    }

    /** [parseDates]の逆変換。空ならnull。 */
    fun formatDates(dates: Collection<LocalDate>): String? =
        dates.distinct().sorted().joinToString(",").ifEmpty { null }

    /**
     * [CUSTOM_DATES]の次回の期限。[dates]のうち[current]の日付(ローカルタイムゾーン)より後で最も近い日に、
     * [current]の時刻を組み合わせる。該当する日付が無ければ(最後の日付だった場合)null。
     */
    fun nextDueAtCustomDates(
        current: Long,
        dates: List<LocalDate>,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long? {
        val zoned = Instant.ofEpochMilli(current).atZone(zone)
        val currentDate = zoned.toLocalDate()
        val nextDate = dates.filter { it > currentDate }.minOrNull() ?: return null
        return nextDate.atTime(zoned.toLocalTime()).atZone(zone).toInstant().toEpochMilli()
    }

    /**
     * [CUSTOM_DATES]を保存する際の正規化。[dates]から[today]より前の日付を除き(上限[MAX_CUSTOM_DATES]件)、
     * 期限を残った最も早い日付+[dueAt]の時刻に合わせる。有効な日付が残らない場合はnull。
     */
    fun alignCustomDates(
        dueAt: Long,
        dates: Collection<LocalDate>,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault()
    ): Pair<Long, List<LocalDate>>? {
        val valid = dates.filter { it >= today }.distinct().sorted().take(MAX_CUSTOM_DATES)
        val first = valid.firstOrNull() ?: return null
        val time = Instant.ofEpochMilli(dueAt).atZone(zone).toLocalTime()
        return first.atTime(time).atZone(zone).toInstant().toEpochMilli() to valid
    }

    // 曜日はISO-8601に合わせて月曜=1〜日曜=7の数値をカンマ区切りで保存する。
    // バックアップの破損等で範囲外の値が混ざっていても、呼び出し側の`isNotEmpty()`チェックが
    // 有効な曜日の有無として正しく働くよう、1〜7以外は捨てる。
    fun parseDaysOfWeek(value: String?): Set<Int> {
        if (value.isNullOrBlank()) return emptySet()
        return value.split(",").mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }.toSet()
    }

    fun formatDaysOfWeek(days: Set<Int>): String = days.sorted().joinToString(",")

    /**
     * [current]の次回の期限(ローカルタイムゾーン基準)。繰り返しタスクを完了した際の次回分生成
     * ([TaskCompletion.complete])と、カレンダー表示での将来の予定の計算の両方から使い、
     * 両者の日付が必ず一致するようにしている。[WEEKLY_DAYS]は[daysOfWeek]が空でないこと、
     * [CUSTOM_DATES]は[customDates]の次の日付(残っていなければ[current]をそのまま返す)、
     * それ以外の未知のルールは呼び出し側で除外しておくこと(いずれも[current]をそのまま返す)。
     */
    fun nextDueAt(
        current: Long,
        rule: String,
        daysOfWeek: Set<Int>,
        customDates: List<LocalDate> = emptyList(),
        zone: ZoneId = ZoneId.systemDefault()
    ): Long {
        if (rule == CUSTOM_DATES) return nextDueAtCustomDates(current, customDates, zone) ?: current
        val zoned = Instant.ofEpochMilli(current).atZone(zone)
        val next = when (rule) {
            DAILY -> zoned.plusDays(1)
            WEEKLY -> zoned.plusWeeks(1)
            // 一致する曜日が無い(daysOfWeekが空・範囲外のみ)場合も例外にせず、currentをそのまま返す。
            WEEKLY_DAYS -> (1..7)
                .map { zoned.plusDays(it.toLong()) }
                .firstOrNull { it.dayOfWeek.value in daysOfWeek }
                ?: zoned
            MONTHLY -> zoned.plusMonths(1)
            else -> zoned
        }
        return next.toInstant().toEpochMilli()
    }

    /**
     * [AFTER_COMPLETION]の次回の期限。[completedAt]の日付(ローカルタイムゾーン)に[intervalDays]日を
     * 加え、時刻は[currentDueAt](元の期限)の時刻をそのまま引き継ぐ。期限を過ぎてから完了した場合も
     * 実際の完了日を起点にする。
     */
    fun nextDueAtAfterCompletion(
        currentDueAt: Long,
        completedAt: Long,
        intervalDays: Int,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long {
        val dueTime = Instant.ofEpochMilli(currentDueAt).atZone(zone).toLocalTime()
        val completedDate = Instant.ofEpochMilli(completedAt).atZone(zone).toLocalDate()
        return completedDate.plusDays(intervalDays.toLong())
            .atTime(dueTime)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
    }

    /**
     * 祝日スキップ・一時停止期間を使えるルールか。不定期([CUSTOM_DATES])は日付を明示指定しているため対象外。
     */
    fun supportsSkip(rule: String?): Boolean = rule in SKIP_SUPPORTED_RULES

    // バックアップの破損等による未知のルールでは使わないよう、対象ルールを列挙する。
    private val SKIP_SUPPORTED_RULES = setOf(DAILY, WEEKLY, WEEKLY_DAYS, MONTHLY, AFTER_COMPLETION)

    /**
     * [skipToValid]で飛ばす回数の上限(無限ループ防止の保険)。一時停止期間は[MAX_PAUSE_DAYS]日以内に制限しており、
     * 祝日と合わせても毎日の繰り返しで十分に抜けられる回数にしている。
     */
    private const val MAX_SKIP_STEPS = 5_000

    /** 一時停止期間として指定できる最長の日数(両端を含む)。 */
    const val MAX_PAUSE_DAYS = 366L

    /** 一時停止期間として指定・保存できる年の範囲(バックアップの破損等による極端な日付を拒否する)。 */
    private val PAUSE_YEAR_RANGE = 2000..2100

    /**
     * 一時停止期間として有効か。開始<=終了で長さが[MAX_PAUSE_DAYS]日以内、かつ両端が[PAUSE_YEAR_RANGE]内であること。
     * 長さを制限することで、[skipToValid]が上限回数内に必ず期間を抜けられるようにしている。
     */
    fun isValidPause(start: LocalDate, end: LocalDate): Boolean =
        start <= end &&
            start.year in PAUSE_YEAR_RANGE && end.year in PAUSE_YEAR_RANGE &&
            java.time.temporal.ChronoUnit.DAYS.between(start, end) < MAX_PAUSE_DAYS

    /** ISO-8601の`yyyy-MM-dd`を解釈する。null・解釈できない値はnull。 */
    fun parseDate(value: String?): LocalDate? =
        value?.let { runCatching { LocalDate.parse(it.trim()) }.getOrNull() }

    /**
     * [candidate]の日付(ローカルタイムゾーン)が[skip]の対象なら、繰り返しルールに沿って次の回へ進め、
     * 対象外になった最初の期限を返す。[AFTER_COMPLETION]は1日ずつ進める。進められない場合
     * (未知のルール・上限回数に達した場合)はその時点の期限を返す。
     */
    fun skipToValid(
        candidate: Long,
        rule: String,
        daysOfWeek: Set<Int>,
        skip: SkipSettings,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long {
        if (skip.isEmpty || !supportsSkip(rule)) return candidate
        var current = candidate
        repeat(MAX_SKIP_STEPS) {
            val date = Instant.ofEpochMilli(current).atZone(zone).toLocalDate()
            if (!skip.isSkipped(date)) return current
            val next = if (rule == AFTER_COMPLETION) {
                Instant.ofEpochMilli(current).atZone(zone).plusDays(1).toInstant().toEpochMilli()
            } else {
                nextDueAt(current, rule, daysOfWeek, zone = zone)
            }
            if (next <= current) return current
            current = next
        }
        return current
    }
}

/**
 * 繰り返しで飛ばす日付の条件。[holidays]は祝日スキップが有効な場合のみ祝日の集合(無効なら空)、
 * [pauseStart]〜[pauseEnd](両端を含む)は一時停止期間(どちらかがnull、または開始>終了なら無効)。
 */
data class SkipSettings(
    val holidays: Set<LocalDate> = emptySet(),
    val pauseStart: LocalDate? = null,
    val pauseEnd: LocalDate? = null
) {
    private val hasPause: Boolean =
        pauseStart != null && pauseEnd != null && RepeatRule.isValidPause(pauseStart, pauseEnd)

    val isEmpty: Boolean get() = holidays.isEmpty() && !hasPause

    fun isSkipped(date: LocalDate): Boolean =
        date in holidays || (hasPause && date >= pauseStart!! && date <= pauseEnd!!)

    companion object {
        /** [task]の設定から作る。[holidays]はキャッシュ済みの祝日(祝日スキップが無効なら使わない)。 */
        fun of(task: Task, holidays: Set<LocalDate>): SkipSettings =
            if (!RepeatRule.supportsSkip(task.repeatRule)) {
                SkipSettings()
            } else {
                SkipSettings(
                    holidays = if (task.skipHolidays) holidays else emptySet(),
                    pauseStart = RepeatRule.parseDate(task.pauseStartDate),
                    pauseEnd = RepeatRule.parseDate(task.pauseEndDate)
                )
            }
    }
}

/** [EditTaskDialog]で編集可能な項目をまとめたもの。[TaskViewModel.updateTask]に渡す。 */
data class TaskEdits(
    val title: String,
    val listId: Long?,
    val tagIds: String?,
    val dueAt: Long?,
    val repeatRule: String?,
    val repeatDaysOfWeek: String?,
    val repeatIntervalDays: Int?,
    val repeatDates: String?,
    val skipHolidays: Boolean = false,
    val pauseStartDate: String? = null,
    val pauseEndDate: String? = null,
    val locationName: String?,
    val latitude: Double?,
    val longitude: Double?,
    val radiusMeters: Int?,
    val notifyOnArrival: Boolean,
    val notifyOnDeparture: Boolean,
    val url: String?,
    val memo: String?,
    val checklist: String?,
    val autoSnoozeMinutes: Long?,
    val notifyOnlyMode: Boolean,
    val persistentNotification: Boolean,
    val vibrationPatternId: Long?,
    // 添付ファイルの保持件数(nullはすべて保持)。繰り返しタスクでのみ有効(Issue #160)。
    val attachmentKeepCount: Int? = null
)

/** 添付に失敗し、確認ダイアログを出し直して再試行させる撮影済みの写真([TaskViewModel.addCapturedPhoto])。 */
data class CapturedPhotoRetry(val taskId: Long, val path: String)

class TaskViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application
    private val taskDao = AppDatabase.getInstance(application).taskDao()
    private val taskListDao = AppDatabase.getInstance(application).taskListDao()
    private val savedLocationDao = AppDatabase.getInstance(application).savedLocationDao()
    private val taskAttachmentDao = AppDatabase.getInstance(application).taskAttachmentDao()
    private val notificationLogDao = AppDatabase.getInstance(application).notificationLogDao()
    private val locationUpdateLogDao = AppDatabase.getInstance(application).locationUpdateLogDao()
    private val vibrationPatternDao = AppDatabase.getInstance(application).vibrationPatternDao()
    private val operationLogDao = AppDatabase.getInstance(application).operationLogDao()
    private val taskTagDao = AppDatabase.getInstance(application).taskTagDao()
    private val checklistTemplateDao = AppDatabase.getInstance(application).checklistTemplateDao()

    val lists: StateFlow<List<TaskList>> = taskListDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val tags: StateFlow<List<TaskTag>> = taskTagDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val checklistTemplates: StateFlow<List<ChecklistTemplate>> = checklistTemplateDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val savedLocations: StateFlow<List<SavedLocation>> = savedLocationDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val vibrationPatterns: StateFlow<List<VibrationPattern>> = vibrationPatternDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val attachments: StateFlow<List<TaskAttachment>> = taskAttachmentDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val notificationLogs: StateFlow<List<NotificationLog>> = notificationLogDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val locationUpdateLogs: StateFlow<List<LocationUpdateLog>> = locationUpdateLogDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val operationLogs: StateFlow<List<OperationLog>> = operationLogDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** タスクの詳細画面の「操作ログ」用。[taskGroupId]はタスクの[attachmentGroupId]。 */
    fun operationLogsForTaskGroup(taskGroupId: Long): Flow<List<OperationLog>> =
        operationLogDao.getForTaskGroup(taskGroupId)

    /** 操作ログ画面の「ログを消去」ボタン用。 */
    fun clearOperationLogs() {
        viewModelScope.launch { OperationLogger.clearAll(appContext) }
    }

    /** [taskGroupId](対象タスクの[attachmentGroupId])を指定すると、そのタスクの詳細画面の操作ログにも表示される。 */
    private fun logOperation(action: String, detail: String = "", taskGroupId: Long? = null) {
        OperationLogger.logAsync(appContext, OperationLogSource.APP, action, detail, taskGroupId)
    }

    private val _locationTrackingIntervalMinutes =
        MutableStateFlow(LocationTrackingSettings.getIntervalMinutes(application))
    val locationTrackingIntervalMinutes: StateFlow<Int> = _locationTrackingIntervalMinutes

    private val _compressImagesEnabled = MutableStateFlow(AttachmentSettings.isCompressImagesEnabled(application))
    val compressImagesEnabled: StateFlow<Boolean> = _compressImagesEnabled

    private val _completedTaskCleanupEnabled =
        MutableStateFlow(CompletedTaskCleanupSettings.isEnabled(application))
    val completedTaskCleanupEnabled: StateFlow<Boolean> = _completedTaskCleanupEnabled

    private val _completedTaskCleanupRetentionDays =
        MutableStateFlow(CompletedTaskCleanupSettings.getRetentionDays(application))
    val completedTaskCleanupRetentionDays: StateFlow<Int> = _completedTaskCleanupRetentionDays

    private val _recentlyCompletedVisibleMinutes =
        MutableStateFlow(RecentlyCompletedSettings.getVisibleMinutes(application))
    /** 「完了済みを表示」がオフでも、完了直後のタスクを一覧に表示し続ける時間(分)。0なら表示しない。 */
    val recentlyCompletedVisibleMinutes: StateFlow<Int> = _recentlyCompletedVisibleMinutes

    private val _noDueReviewEnabled = MutableStateFlow(NoDueReviewSettings.isEnabled(application))
    /** 期限なしタスクの週次見直し通知の有効/無効(既定は無効)。 */
    val noDueReviewEnabled: StateFlow<Boolean> = _noDueReviewEnabled

    private val _noDueReviewDayOfWeek = MutableStateFlow(NoDueReviewSettings.getDayOfWeek(application))
    val noDueReviewDayOfWeek: StateFlow<DayOfWeek> = _noDueReviewDayOfWeek

    private val _noDueReviewHour = MutableStateFlow(NoDueReviewSettings.getHour(application))
    val noDueReviewHour: StateFlow<Int> = _noDueReviewHour

    private val _noDueReviewMinute = MutableStateFlow(NoDueReviewSettings.getMinute(application))
    val noDueReviewMinute: StateFlow<Int> = _noDueReviewMinute

    private val _dueTimePresets = MutableStateFlow(DueTimePresetSettings.getAll(application))
    /** 期限クイック選択「当日朝/昼/夕/夜」の時刻(0時からの分数)。 */
    val dueTimePresets: StateFlow<Map<DueTimeSlot, Int>> = _dueTimePresets

    private val _postponeHighlightThreshold =
        MutableStateFlow(PostponeCountSettings.getHighlightThreshold(application))
    /** 先送り回数を強調表示する閾値(回)。 */
    val postponeHighlightThreshold: StateFlow<Int> = _postponeHighlightThreshold

    private val _cloudBackupEnabled = MutableStateFlow(CloudBackupSettings.isEnabled(application))
    val cloudBackupEnabled: StateFlow<Boolean> = _cloudBackupEnabled

    private val _cloudBackupFolderUri = MutableStateFlow(CloudBackupSettings.getFolderUri(application))
    val cloudBackupFolderUri: StateFlow<Uri?> = _cloudBackupFolderUri

    private val _cloudBackupRetentionCount =
        MutableStateFlow(CloudBackupSettings.getRetentionCount(application))
    val cloudBackupRetentionCount: StateFlow<Int> = _cloudBackupRetentionCount

    private val _cloudBackupHour = MutableStateFlow(CloudBackupSettings.getBackupHour(application))
    val cloudBackupHour: StateFlow<Int> = _cloudBackupHour

    private val _cloudBackupMinute = MutableStateFlow(CloudBackupSettings.getBackupMinute(application))
    val cloudBackupMinute: StateFlow<Int> = _cloudBackupMinute

    private val _cloudBackupLastBackupAt = MutableStateFlow(CloudBackupSettings.getLastBackupAt(application))
    val cloudBackupLastBackupAt: StateFlow<Long?> = _cloudBackupLastBackupAt

    private val _cloudBackupLastResult = MutableStateFlow(CloudBackupSettings.getLastBackupResult(application))
    val cloudBackupLastResult: StateFlow<CloudBackupResult?> = _cloudBackupLastResult

    private val _cloudBackupLastError = MutableStateFlow(CloudBackupSettings.getLastBackupError(application))
    val cloudBackupLastError: StateFlow<String?> = _cloudBackupLastError

    private val _anonymizedBackupEnabled = MutableStateFlow(CloudBackupSettings.isAnonymizedEnabled(application))
    val anonymizedBackupEnabled: StateFlow<Boolean> = _anonymizedBackupEnabled

    private val _anonymizedBackupLastAt = MutableStateFlow(CloudBackupSettings.getAnonymizedLastAt(application))
    val anonymizedBackupLastAt: StateFlow<Long?> = _anonymizedBackupLastAt

    private val _anonymizedBackupLastResult =
        MutableStateFlow(CloudBackupSettings.getAnonymizedLastResult(application))
    val anonymizedBackupLastResult: StateFlow<CloudBackupResult?> = _anonymizedBackupLastResult

    private val _anonymizedBackupLastError = MutableStateFlow(CloudBackupSettings.getAnonymizedLastError(application))
    val anonymizedBackupLastError: StateFlow<String?> = _anonymizedBackupLastError

    // 「今すぐバックアップ」の実行中かどうか。保存先への書き込みは失敗時に待機を挟んで再試行する
    // ため完了まで数十秒かかることがあり、その間ボタンを無効化して実行中であることを表示する。
    private val _cloudBackupRunning = MutableStateFlow(false)
    val cloudBackupRunning: StateFlow<Boolean> = _cloudBackupRunning

    private val _updateLastCheckedAt = MutableStateFlow(AppUpdateCheckSettings.getLastCheckedAt(application))
    val updateLastCheckedAt: StateFlow<Long?> = _updateLastCheckedAt

    // CloudBackupWorker(定期実行)がrecordResultでSharedPreferencesを更新しても、
    // アプリのプロセスが生きている間はcloudBackupLastBackupAt/cloudBackupLastResultの
    // StateFlowがそれだけでは更新されない(runCloudBackupNowによる明示的な再読込でのみ
    // 更新される)ため、SharedPreferences側の変更を直接購読して同期する。SharedPreferences
    // はリスナーをWeakReferenceでしか保持しないため、フィールドとして保持し続ける必要があり、
    // initブロックで登録・onClearedで解除する。
    private val cloudBackupPrefsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            _cloudBackupLastBackupAt.value = CloudBackupSettings.getLastBackupAt(appContext)
            _cloudBackupLastResult.value = CloudBackupSettings.getLastBackupResult(appContext)
            _cloudBackupLastError.value = CloudBackupSettings.getLastBackupError(appContext)
            _anonymizedBackupLastAt.value = CloudBackupSettings.getAnonymizedLastAt(appContext)
            _anonymizedBackupLastResult.value = CloudBackupSettings.getAnonymizedLastResult(appContext)
            _anonymizedBackupLastError.value = CloudBackupSettings.getAnonymizedLastError(appContext)
        }

    // AppUpdateCheckWorker(定期実行)がrecordCheckedAtでSharedPreferencesを更新しても、
    // アプリのプロセスが生きている間はupdateLastCheckedAtのStateFlowがそれだけでは更新されない
    // ため、cloudBackupPrefsListenerと同じ考え方でSharedPreferences側の変更を直接購読して同期する。
    private val updateCheckPrefsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            _updateLastCheckedAt.value = AppUpdateCheckSettings.getLastCheckedAt(appContext)
        }

    /** 祝日データ(繰り返しの祝日スキップ用)の取得状況。設定画面の「祝日データ」に表示する。 */
    data class HolidayDataState(val fetchedAt: Long?, val holidays: Set<LocalDate>)

    private val _holidayData = MutableStateFlow(
        HolidayDataState(HolidayCalendar.getFetchedAt(application), HolidayCalendar.getHolidays(application))
    )
    val holidayData: StateFlow<HolidayDataState> = _holidayData

    private val _holidayRefreshing = MutableStateFlow(false)
    val holidayRefreshing: StateFlow<Boolean> = _holidayRefreshing

    // 定期実行(HolidaySyncWorker)による更新も反映するため、updateCheckPrefsListenerと同じ考え方で購読する。
    private val holidayPrefsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> reloadHolidayData() }

    private fun reloadHolidayData() {
        _holidayData.value = HolidayDataState(
            HolidayCalendar.getFetchedAt(appContext),
            HolidayCalendar.getHolidays(appContext)
        )
    }

    private val _calendarSyncState = MutableStateFlow(CalendarSyncSettings.getState(application))
    /** カレンダー同期の設定・直近の結果。設定画面の「カレンダー同期」に表示する。 */
    val calendarSyncState: StateFlow<CalendarSyncState> = _calendarSyncState

    // CalendarSyncWorkerによる結果の記録も反映するため、updateCheckPrefsListenerと同じ考え方で購読する。
    private val calendarSyncPrefsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            _calendarSyncState.value = CalendarSyncSettings.getState(appContext)
        }

    /** 書き込み先に選べるカレンダーの一覧。読み込めなければnull。 */
    suspend fun loadWritableCalendars(): List<WritableCalendar>? = withContext(Dispatchers.IO) {
        try {
            CalendarEventStore.writableCalendars(appContext)
        } catch (e: Exception) {
            Log.e("TaskViewModel", "カレンダーの一覧を読み込めませんでした", e)
            null
        }
    }

    fun setCalendarSyncConsentShown() {
        CalendarSyncSettings.setConsentShown(appContext)
    }

    /** [calendar]を書き込み先にしてカレンダー同期を有効にする(有効化中なら書き込み先の変更)。 */
    fun enableCalendarSync(calendar: WritableCalendar) {
        val wasEnabled = CalendarSyncSettings.isEnabled(appContext)
        try {
            CalendarSyncSettings.enable(appContext, calendar)
        } catch (e: IOException) {
            Log.e("TaskViewModel", "カレンダー同期の設定を保存できませんでした", e)
            Toast.makeText(appContext, "設定を保存できませんでした", Toast.LENGTH_SHORT).show()
            return
        }
        logOperation("設定変更", if (wasEnabled) "カレンダー同期の書き込み先を変更" else "カレンダー同期: 有効")
        CalendarSyncScheduler.ensureScheduled(appContext)
    }

    /** カレンダー同期を無効にする。作成済みの予定は、この直後に予約する同期で削除する。 */
    fun disableCalendarSync() {
        CalendarSyncSettings.disable(appContext)
        logOperation("設定変更", "カレンダー同期: 無効")
        CalendarSyncScheduler.ensureScheduled(appContext)
    }

    /** カレンダー同期(無効化後の予定の削除を含む)をやり直す。 */
    fun retryCalendarSync() {
        CalendarSyncScheduler.ensureScheduled(appContext)
    }

    /** 設定画面の「今すぐ更新」。祝日データをAPIから取得し直す。 */
    fun refreshHolidays() {
        if (_holidayRefreshing.value) return
        _holidayRefreshing.value = true
        viewModelScope.launch {
            val ok = try {
                withContext(Dispatchers.IO) { HolidayCalendar.refresh(appContext) }
            } finally {
                _holidayRefreshing.value = false
            }
            reloadHolidayData()
            Toast.makeText(
                appContext,
                if (ok) "祝日データを更新しました" else "祝日データを取得できませんでした",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    init {
        // 選択中のタグが削除された・バックアップのインポートで置き換わった場合は、絞り込みを「すべて」に戻す
        // (存在しないタグで絞り込んだまま一覧が空になり、追加したタスクにも存在しないタグが付くのを防ぐ)。
        viewModelScope.launch {
            taskTagDao.getAll().collect { tags ->
                val selected = _selectedTagId.value
                if (selected != null && selected != UNASSIGNED_TAG_ID && tags.none { it.id == selected }) {
                    _selectedTagId.value = null
                }
            }
        }
        CloudBackupSettings.addLastResultChangeListener(appContext, cloudBackupPrefsListener)
        AppUpdateCheckSettings.addLastCheckedAtChangeListener(appContext, updateCheckPrefsListener)
        HolidayCalendar.addChangeListener(appContext, holidayPrefsListener)
        CalendarSyncSettings.addChangeListener(appContext, calendarSyncPrefsListener)
    }

    override fun onCleared() {
        CloudBackupSettings.removeLastResultChangeListener(appContext, cloudBackupPrefsListener)
        AppUpdateCheckSettings.removeLastCheckedAtChangeListener(appContext, updateCheckPrefsListener)
        HolidayCalendar.removeChangeListener(appContext, holidayPrefsListener)
        CalendarSyncSettings.removeChangeListener(appContext, calendarSyncPrefsListener)
    }

    /** タスク[id]をDBから直接読み直す(通知・ウィジェットからタスク詳細を開く際、削除済みかの判定に使う)。 */
    suspend fun getTask(id: Long): Task? = taskDao.getById(id)

    val allTasks: StateFlow<List<Task>> = taskDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _selectedListId = MutableStateFlow<Long?>(null)
    val selectedListId: StateFlow<Long?> = _selectedListId

    private val _selectedTagId = MutableStateFlow<Long?>(null)
    /** タグの絞り込み。`null`は「すべて」、[UNASSIGNED_TAG_ID]は「タグなし」。 */
    val selectedTagId: StateFlow<Long?> = _selectedTagId

    private val _showCompleted = MutableStateFlow(false)
    val showCompleted: StateFlow<Boolean> = _showCompleted

    private val _activeDisplayFilters = MutableStateFlow<Set<TaskDisplayFilter>>(emptySet())
    val activeDisplayFilters: StateFlow<Set<TaskDisplayFilter>> = _activeDisplayFilters

    fun toggleDisplayFilter(filter: TaskDisplayFilter) {
        _activeDisplayFilters.value = _activeDisplayFilters.value.let {
            if (filter in it) it - filter else it + filter
        }
    }

    /**
     * 一覧に表示するトップレベルのタスク。「完了済みを表示」がオフの場合も、完了から
     * [recentlyCompletedVisibleMinutes]分以内のタスクは表示する。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val tasks: StateFlow<List<Task>> = combine(
        allTasks,
        _selectedListId,
        _selectedTagId,
        _showCompleted,
        _recentlyCompletedVisibleMinutes
    ) { tasks, listId, tagId, showCompleted, visibleMinutes ->
        val byList = tasks.filter {
            it.parentTaskId == null && it.matchesListFilter(listId) && it.matchesTagFilter(tagId)
        }
        // 「完了済みを表示」がオンなら時間で絞り込まない(null)。
        byList to visibleMinutes.takeUnless { showCompleted }
    }.transformLatest { (byList, visibleMinutes) ->
        if (visibleMinutes == null) {
            emit(byList)
            return@transformLatest
        }
        // 表示時間を過ぎたタスクが一覧を開いたままでも消えるよう、対象が無くなるまで判定し直す。
        while (true) {
            val now = System.currentTimeMillis()
            val recent = byList.filter { it.isRecentlyCompleted(now, visibleMinutes) }
            val recentIds = recent.mapTo(HashSet()) { it.id }
            emit(byList.filter { !it.isDone || it.id in recentIds })
            val nextExpiry = recent.minOfOrNull { (it.completedAt ?: now) + visibleMinutes * 60_000L } ?: break
            // delayは端末のスリープ中に進まないため、復帰後に長く残らないよう1分を上限に区切る。
            delay((nextExpiry - now).coerceIn(1L, 60_000L))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun selectList(listId: Long?) {
        _selectedListId.value = listId
    }

    /**
     * 期限なしタスクの見直し通知([com.toshi0907.oboetotte.review.NoDueReviewReceiver])の
     * タップ時に呼ぶ。リスト・タグの絞り込みを「すべて」に戻し、表示フィルタを「期限なし」のみにする
     * (通知の件数と一覧の表示件数を一致させるため)。
     */
    fun showOnlyNoDueTasks() {
        _selectedListId.value = null
        _selectedTagId.value = null
        _activeDisplayFilters.value = setOf(TaskDisplayFilter.NO_DUE)
    }

    fun selectTag(tagId: Long?) {
        _selectedTagId.value = tagId
    }

    fun setShowCompleted(show: Boolean) {
        _showCompleted.value = show
    }

    /**
     * タスクを登録する。登録完了後(IDが確定した状態)のタスクを[onAdded]でメインスレッドに返す。
     * タスク一覧画面はこれを受けて、追加したタスクの編集ダイアログを開く。
     */
    fun addTask(title: String, onAdded: (Task) -> Unit = {}) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        // 追加操作の時点で選択していたリスト・タグを使う(登録待ちの間にドロワーで選び直されても変わらないよう、
        // コルーチンの起動前に読み取る)。
        val selectedListId = _selectedListId.value
        val selectedTagId = _selectedTagId.value
        viewModelScope.launch {
            // 「リスト未登録」フィルタ選択中の追加は、実在しないリストID(UNASSIGNED_LIST_ID)
            // ではなくlistId = nullとして登録する。
            val listId = selectedListId.takeUnless { it == UNASSIGNED_LIST_ID }
            val inserted = tagMutex.withLock {
                // タグも同様に、絞り込み中のタグ(「タグなし」以外。削除済みのものは除く)を付与して登録する。
                val existingTagIds = taskTagDao.getAll().first().map { it.id }.toSet()
                val tagIds = selectedTagId
                    ?.takeIf { it in existingTagIds }
                    ?.let { TaskTags.format(listOf(it)) }
                val newTask = Task(
                    title = trimmed,
                    listId = listId,
                    tagIds = tagIds,
                    dueAt = System.currentTimeMillis() + DEFAULT_DUE_DELAY_MILLIS
                )
                newTask.copy(id = taskDao.insert(newTask))
            }
            ReminderScheduler.schedule(appContext, inserted)
            logOperation("タスク追加", inserted.logLabel(), inserted.attachmentGroupId())
            refreshTaskWidget(appContext)
            onAdded(inserted)
        }
    }

    fun toggleDone(task: Task) {
        viewModelScope.launch {
            if (task.isDone) {
                val updatedRows = taskDao.setDone(task.id, false, null)
                val updated = task.copy(isDone = false, completedAt = null)
                ReminderScheduler.schedule(appContext, updated)
                PersistentReminder.restore(appContext, updated.id)
                LocationReminderManager.register(appContext, updated)
                // 既に未完了に戻っていた・削除済み等で実際には状態が変わらなかった場合は記録しない。
                if (updatedRows > 0) logOperation("タスクを未完了に戻す", task.logLabel(), task.attachmentGroupId())
                refreshTaskWidget(appContext)
            } else {
                // TaskCompletion.completeが自身でウィジェットの再描画・操作ログの記録までまとめて行う。
                TaskCompletion.complete(appContext, task, OperationLogSource.APP)
            }
        }
    }

    fun updateTask(task: Task, edits: TaskEdits) {
        val trimmed = edits.title.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            // 編集ダイアログを開いたまま保持しているtaskスナップショットは、裏で(通知のみタスクの
            // 自動完了・別画面からの操作等により)既に完了・繰り返しの次回分生成が済んでいる可能性が
            // ある。ここでDBから最新の状態を読み直し、それを土台にすることでisDoneを含む状態を
            // 誤って古い値へ巻き戻さない(特にisDoneをtrue→falseへ戻すと、既にTaskCompletion.complete
            // が生成した次回分と合わせてアクティブなインスタンスが重複してしまう)。タスクが
            // 既に削除されていた場合(current == null)も何もせず終了する。
            // 編集ダイアログを開いている間に削除されたタグは付与しない(タグ削除と直列化する)。
            val pause = run {
                val start = RepeatRule.parseDate(edits.pauseStartDate)
                val end = RepeatRule.parseDate(edits.pauseEndDate)
                // 既に終わった一時停止期間は効果が無く表示が残り続けるだけなので保存しない。
                if (start != null && end != null && RepeatRule.supportsSkip(edits.repeatRule) &&
                    RepeatRule.isValidPause(start, end) && end >= LocalDate.now()
                ) {
                    start to end
                } else {
                    null
                }
            }
            // 通知・詳細画面からの期限のずらし(TaskDueShifter)と読み込み→全列の書き込みを直列化し、その間に加算された
            // 先送り回数・期限を古い値で上書きしないようにする(ロックの取得順は常にこの順)。
            val (current, updated) = TaskDueShifter.mutex.withLock { tagMutex.withLock {
                val base = taskDao.getById(task.id) ?: return@launch
                val existingTagIds = taskTagDao.getAll().first().map { it.id }.toSet()
                val edited = base.copy(
                    title = trimmed,
                    listId = edits.listId,
                    tagIds = TaskTags.format(TaskTags.parse(edits.tagIds).filter { it in existingTagIds }),
                    dueAt = edits.dueAt,
                    // 未完了のタスクの期限を後ろへずらした場合は先送り回数を増やす。祝日・一時停止期間の自動補正
                    // (withSkipApplied)による移動は数えないよう、ユーザーが入力した期限で判定する。期限の欄を
                    // 変更していない(ダイアログを開いた時点のまま)保存や、不定期の日付の追加・削除に伴う期限の
                    // 付け替え(予定日の先頭へ揃える)は先送りとみなさない(不定期は同じ日の時刻の後ろ倒しのみ数える)。
                    postponeCount = if (edits.dueAt != task.dueAt &&
                        isPostponeCountedForEdit(base.dueAt, edits.dueAt, edits.repeatRule)
                    ) {
                        base.postponeCountAfterDueChange(edits.dueAt)
                    } else {
                        base.postponeCount
                    },
                    repeatRule = edits.repeatRule,
                    repeatDaysOfWeek = edits.repeatDaysOfWeek,
                    // 間隔は「完了後に繰り返す」の場合のみ保持し、他のルールへ切り替えたら破棄する。
                    repeatIntervalDays = edits.repeatIntervalDays
                        .takeIf { edits.repeatRule == RepeatRule.AFTER_COMPLETION },
                    // 不定期の日付も同様に、不定期以外へ切り替えたら破棄する。
                    repeatDates = edits.repeatDates.takeIf { edits.repeatRule == RepeatRule.CUSTOM_DATES },
                    // 祝日スキップ・一時停止期間は不定期以外の繰り返しでのみ保持する。一時停止期間は
                    // 開始・終了の両方が揃い開始<=終了の場合のみ保持する。
                    skipHolidays = edits.skipHolidays && RepeatRule.supportsSkip(edits.repeatRule),
                    pauseStartDate = pause?.first?.toString(),
                    pauseEndDate = pause?.second?.toString(),
                    locationName = edits.locationName,
                    latitude = edits.latitude,
                    longitude = edits.longitude,
                    radiusMeters = edits.radiusMeters,
                    notifyOnArrival = edits.notifyOnArrival,
                    notifyOnDeparture = edits.notifyOnDeparture,
                    url = edits.url,
                    memo = edits.memo,
                    checklist = edits.checklist,
                    // 通知のみタスクはスヌーズ機能(手動・オート)を併用しないため、有効な場合は
                    // オートスヌーズの間隔設定を強制的にクリアする(EditTaskDialog側で選択UIを
                    // 隠していても、ここで正規化することでデータの整合性を保証する)。
                    autoSnoozeMinutes = if (edits.notifyOnlyMode) null else edits.autoSnoozeMinutes,
                    notifyOnlyMode = edits.notifyOnlyMode,
                    // 通知のみタスクは通知と同時に完了するため、常駐通知とは併用しない。
                    persistentNotification = edits.persistentNotification && !edits.notifyOnlyMode,
                    vibrationPatternId = edits.vibrationPatternId,
                    // 添付ファイルの保持件数は繰り返しタスクでのみ保持し、繰り返しなしへ切り替えたら「すべて保持」に戻す。
                    attachmentKeepCount = AttachmentRetention.normalizeKeepCount(edits.attachmentKeepCount, edits.repeatRule)
                ).let { edited ->
                    // 期限・繰り返し・スキップ設定のいずれかを変えた場合のみ期限を補正する(タイトルの修正等で、
                    // ユーザーがリスケ等で意図的に選んだ祝日・一時停止期間中の期限を勝手に動かさないため)。
                    val skipRelatedChanged = edited.dueAt != base.dueAt ||
                        edited.repeatRule != base.repeatRule ||
                        edited.repeatDaysOfWeek != base.repeatDaysOfWeek ||
                        edited.skipHolidays != base.skipHolidays ||
                        // 一時停止期間は、終了済みの期間を破棄する正規化だけで「変更」とみなさないよう、
                        // 正規化前の送信値と比較する。
                        edits.pauseStartDate != base.pauseStartDate ||
                        edits.pauseEndDate != base.pauseEndDate
                    if (skipRelatedChanged) withSkipApplied(edited) else edited
                }
                // 添付ファイルの保持件数はシリーズ単位の設定のため、過去の完了済み分を含む全インスタンスへ反映する
                // (値が変わっていなくても、インスタンス間で食い違っていた場合に揃えるため常に書き込む)。途中で
                // キャンセルされて編集したインスタンスだけが更新された状態にならないよう、1トランザクションで行う。
                appDatabase.withTransaction {
                    taskDao.update(edited)
                    if (edited.repeatRule != null || base.attachmentKeepCount != null) {
                        taskDao.updateAttachmentKeepCountForGroup(edited.attachmentGroupId(), edited.attachmentKeepCount)
                    }
                }
                base to edited
            } }
            if (updated.dueAt != edits.dueAt && updated.dueAt != null) {
                // 表示中の期限日時通知が残っていると、そのスヌーズで補正前の回の通知が再び出てしまうため消す
                // (rescheduleTaskと同じ)。
                NotificationManagerCompat.from(appContext)
                    .cancel(ReminderScheduler.NOTIFICATION_TAG_DUE, updated.id.toInt())
                // 期限が祝日・一時停止期間にあたっていたため自動で進めた場合は、その旨を知らせる。
                Toast.makeText(
                    appContext,
                    "祝日・一時停止期間を避けて期限を${formatDueAt(updated.dueAt)}にしました",
                    Toast.LENGTH_LONG
                ).show()
            }
            ReminderScheduler.schedule(appContext, updated)
            PersistentReminder.syncAfterEdit(appContext, before = current, after = updated)
            LocationReminderManager.register(appContext, updated)
            val changes = describeTaskChanges(
                before = current,
                after = updated,
                // 名前の引き当てが必要な場合(リスト・バイブレーションパターンを変更した場合)のみ読み込む。
                listNames = if (current.listId != updated.listId) {
                    taskListDao.getAll().first().associate { it.id to it.name }
                } else {
                    emptyMap()
                },
                patternNames = if (current.vibrationPatternId != updated.vibrationPatternId) {
                    vibrationPatternDao.getAll().first().associate { it.id to it.name }
                } else {
                    emptyMap()
                },
                tagNames = if (TaskTags.parse(current.tagIds) != TaskTags.parse(updated.tagIds)) {
                    taskTagDao.getAll().first().associate { it.id to it.name }
                } else {
                    emptyMap()
                }
            )
            // 何も変更せずに保存した場合は記録しない。
            if (changes.isNotEmpty()) {
                logOperation("タスク編集", "${current.logLabel()} ${changes.joinToString("、")}", current.attachmentGroupId())
            }
            refreshTaskWidget(appContext)
        }
    }

    /**
     * 編集の保存時、未完了の今回分の期限が祝日・一時停止期間にあたる場合は、繰り返しルールに沿って
     * 次の有効な回まで期限を進める(完了時の次回分生成と同じ[RepeatRule.skipToValid]を使う)。
     */
    private fun withSkipApplied(task: Task): Task {
        val dueAt = task.dueAt ?: return task
        val rule = task.repeatRule ?: return task
        if (task.isDone || !RepeatRule.supportsSkip(rule)) return task
        val daysOfWeek = RepeatRule.parseDaysOfWeek(task.repeatDaysOfWeek)
        if (rule == RepeatRule.WEEKLY_DAYS && daysOfWeek.isEmpty()) return task
        val skip = SkipSettings.of(
            task,
            if (task.skipHolidays) HolidayCalendar.getHolidays(appContext) else emptySet()
        )
        return task.copy(dueAt = RepeatRule.skipToValid(dueAt, rule, daysOfWeek, skip))
    }

    /**
     * タスクの期限を[option]の分だけ後ろへずらす(元の期限の日付に加算し、時刻は元の期限のまま。詳細は
     * docs/architecture/task-reschedule.md)。[task]はボタンを押した時点の表示上のスナップショットで、
     * DBの最新値と期限が食い違う(既にリスケ済み・編集済み等)場合や完了済みの場合は何もしない。
     */
    fun rescheduleTask(task: Task, option: RescheduleOption) {
        viewModelScope.launch {
            TaskDueShifter.shift(appContext, task, OperationLogSource.APP, "リスケ(${option.label})") { current ->
                current.rescheduled(option)?.dueAt
            }
        }
    }

    /**
     * タスクの期限を[option](「今夜」「明日の朝」)の時刻へ移す(タップ時点の現在日時が基準。時刻は
     * 設定画面「期限のクイック選択」の値)。延期先が現在の期限以前になる場合は何もしない。その他の条件は
     * [rescheduleTask]と同じ。
     */
    fun postponeTask(task: Task, option: PostponeOption) {
        viewModelScope.launch {
            val minutesOfDay = DueTimePresetSettings.getAll(appContext)
            val shifted = TaskDueShifter.shift(appContext, task, OperationLogSource.APP, "延期(${option.label})") { current ->
                option.targetAt(System.currentTimeMillis(), minutesOfDay, current.dueAt)
            }
            if (!shifted) {
                // 押した時点で夜の時刻を過ぎていた・期限が変更済み等(通知のスヌーズ画面と同じ文言で知らせる)。
                Toast.makeText(appContext, "期限を延期できませんでした", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // 詳細画面で項目を素早く連続タップした場合に、読み込み→書き込みが交錯して一方のトグルが
    // 失われないよう直列化する。
    private val checklistMutex = Mutex()

    /**
     * タスクの詳細画面でチェックリストの[index]番目の項目のチェック状態を反転する。[expectedText]は
     * タップした時点の項目のテキストで、表示後に並べ替え等で位置がずれていた場合は同じテキストの
     * 項目を探して反転する(見つからなければ何もしない)。
     */
    fun toggleChecklistItem(task: Task, index: Int, expectedText: String) {
        viewModelScope.launch {
            checklistMutex.withLock {
                // 古いスナップショットではなくDBの最新値を土台にする。
                val current = taskDao.getById(task.id) ?: return@withLock
                val items = Checklist.parse(current.checklist)
                val target = if (items.getOrNull(index)?.text == expectedText) {
                    index
                } else {
                    // 同じテキストの項目が複数ある場合はどれをタップしたか判別できないため何もしない。
                    items.indices.singleOrNull { items[it].text == expectedText } ?: return@withLock
                }
                val item = items[target]
                val toggled = items.toMutableList().apply { set(target, item.copy(checked = !item.checked)) }
                // 他の項目(完了状態等)を古い値で上書きしないよう、checklistカラムだけを更新する。
                taskDao.setChecklist(current.id, Checklist.format(toggled))
                logOperation(
                    if (item.checked) "チェックリスト項目のチェックを外す" else "チェックリスト項目をチェック",
                    "${current.logLabel()} ${item.text.take(MAX_LOG_ITEM_TEXT_LENGTH)}" +
                        if (item.text.length > MAX_LOG_ITEM_TEXT_LENGTH) "…" else "",
                    current.attachmentGroupId()
                )
            }
        }
    }

    fun deleteTask(task: Task) {
        viewModelScope.launch {
            TaskDeletion.delete(appContext, task, OperationLogSource.APP)
            refreshTaskWidget(appContext)
        }
    }

    /**
     * [uri]の内容を端末内にコピーし、[task]の添付ファイルとして登録する。繰り返しタスクの場合、
     * [Task.attachmentGroupId]を使って同じ繰り返しシリーズの全インスタンスと共有する。
     */
    fun addAttachment(task: Task, uri: Uri) {
        viewModelScope.launch {
            registerAttachment(task) { compressImages ->
                AttachmentStorage.copyToStorage(appContext, uri, compressImages)
            }
        }
    }

    // 撮影した写真の添付に失敗し、確認ダイアログを出し直して再試行させたいもの。添付処理中に画面(Activity)が
    // 再生成されても新しい画面が受け取れるよう、Composableの状態ではなくViewModelに置く。
    private val _capturedPhotoRetry = MutableStateFlow<CapturedPhotoRetry?>(null)
    val capturedPhotoRetry: StateFlow<CapturedPhotoRetry?> = _capturedPhotoRetry

    fun consumeCapturedPhotoRetry() {
        _capturedPhotoRetry.value = null
    }

    /**
     * カメラで撮影した写真([AttachmentStorage.createCameraFile]で作った一時ファイル[photo])を[taskId]のタスクに
     * 添付する。表示用のファイル名は追加した時刻から`IMG_yyyyMMdd_HHmmss`(拡張子は実際の画像形式から決める)とする。
     * タスクは(プロセス復元直後はallTasksがまだ空のことがあるため)DBから直接読み直し、削除済みなら写真を破棄する。
     * 一時ファイルは添付の登録まで完了した場合のみ削除し、空き容量不足等で添付できなかった場合は残したまま
     * [capturedPhotoRetry]に積む(画面が確認ダイアログを出し直して再試行できるようにするため)。
     */
    fun addCapturedPhoto(taskId: Long, photo: File) {
        val baseName = "IMG_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        viewModelScope.launch {
            val task = taskDao.getById(taskId)
            if (task == null) {
                Toast.makeText(appContext, "対象のタスクが見つからないため添付できませんでした", Toast.LENGTH_LONG).show()
                withContext(Dispatchers.IO) { deleteCameraFile(photo) }
                return@launch
            }
            registerAttachment(
                task,
                onFailed = { _capturedPhotoRetry.value = CapturedPhotoRetry(taskId, photo.absolutePath) },
                onRegistered = { withContext(Dispatchers.IO) { deleteCameraFile(photo) } }
            ) { compressImages ->
                AttachmentStorage.copyCameraPhotoToStorage(appContext, photo, baseName, compressImages)
            }
        }
    }

    private fun deleteCameraFile(photo: File) {
        if (AttachmentStorage.isCameraFile(appContext, photo)) photo.delete()
    }

    /**
     * [copy](`Dispatchers.IO`上で呼ぶ。引数は画像を縮小するか)で保存したファイルを[task]の添付として登録する。
     * コピーまたはDBへの登録ができなかった場合は理由をToast表示して[onFailed]を呼び(登録に失敗した場合は
     * コピー済みのファイルも削除する)、登録できた場合は[onRegistered]を呼ぶ。
     */
    private suspend fun registerAttachment(
        task: Task,
        onFailed: () -> Unit = {},
        onRegistered: suspend () -> Unit = {},
        copy: (compressImages: Boolean) -> AttachmentStorage.CopiedFile?
    ) {
        val copied = try {
            withContext(Dispatchers.IO) {
                copy(_compressImagesEnabled.value)
            }
        } catch (e: StorageLimitException) {
            Toast.makeText(appContext, "ファイルを添付できませんでした。${e.message}", Toast.LENGTH_LONG).show()
            onFailed()
            return
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "添付ファイルのコピーに失敗しました", e)
            null
        }
        if (copied == null) {
            Toast.makeText(appContext, "ファイルを添付できませんでした", Toast.LENGTH_LONG).show()
            onFailed()
            return
        }
        // 登録後の自動削除・通知の更新等だけが漏れないよう、途中で画面が閉じられても最後まで実行する。
        withContext(NonCancellable) { storeAttachment(task, copied, onFailed, onRegistered) }
    }

    /** コピー済みのファイル[copied]をDBに登録し、保持件数を超えた分の削除・常駐通知の更新・操作ログの記録を行う。 */
    private suspend fun storeAttachment(
        task: Task,
        copied: AttachmentStorage.CopiedFile,
        onFailed: () -> Unit,
        onRegistered: suspend () -> Unit
    ) {
        val groupId = task.attachmentGroupId()
        // 複数ファイルを同時に選んだ場合も、追加と保持件数を超えた分の削除を1件ずつ直列に行う
        // (並行に数えると削除し過ぎたり、超過分が残ったりするため)。nullは登録に失敗したことを表す。
        val pruned = attachmentMutex.withLock {
            try {
                taskAttachmentDao.insert(
                    TaskAttachment(
                        taskId = groupId,
                        fileName = copied.fileName,
                        storedFileName = copied.storedFileName,
                        mimeType = copied.mimeType,
                        sizeBytes = copied.sizeBytes
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "添付ファイルの登録に失敗しました", e)
                return@withLock null
            }
            // 繰り返しシリーズで「最新N件」を選んでいる場合、件数を超えた古い添付をDB行・実体とも削除する。
            val keepCount = taskDao.getAttachmentKeepCountForGroup(groupId) ?: return@withLock emptyList<TaskAttachment>()
            val toPrune = AttachmentRetention.attachmentsToPrune(taskAttachmentDao.getForTask(groupId), keepCount)
            withContext(Dispatchers.IO) {
                toPrune.forEach {
                    taskAttachmentDao.delete(it)
                    AttachmentStorage.delete(appContext, it.storedFileName)
                }
            }
            toPrune
        }
        if (pruned == null) {
            // DBに登録されなかったコピーは参照されないため残さない。
            withContext(Dispatchers.IO) { AttachmentStorage.delete(appContext, copied.storedFileName) }
            Toast.makeText(appContext, "ファイルを添付できませんでした", Toast.LENGTH_LONG).show()
            onFailed()
            return
        }
        onRegistered()
        PersistentReminder.syncAfterAttachmentChange(appContext, groupId)
        logOperation("添付ファイル追加", "${task.logLabel()} ${copied.fileName}", groupId)
        if (pruned.isNotEmpty()) {
            logOperation(
                "添付ファイル自動削除",
                "${task.logLabel()} 保持件数超過: ${pruned.joinToString("、") { it.fileName }}",
                groupId
            )
        }
    }

    // addAttachmentの追加と保持件数による自動削除を直列化する。
    private val attachmentMutex = Mutex()

    fun deleteAttachment(attachment: TaskAttachment) {
        viewModelScope.launch {
            // DB行の削除後に実体の削除や通知の更新だけが漏れないよう、途中で画面が閉じられても最後まで実行する。
            withContext(NonCancellable) {
                taskAttachmentDao.delete(attachment)
                withContext(Dispatchers.IO) {
                    AttachmentStorage.delete(appContext, attachment.storedFileName)
                }
                // 添付ファイルのtaskIdは添付先タスクのattachmentGroupId()。
                PersistentReminder.syncAfterAttachmentChange(appContext, attachment.taskId)
                logOperation("添付ファイル削除", attachment.fileName, attachment.taskId)
            }
        }
    }

    fun addSubtask(parent: Task, title: String) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val newSubtask = Task(
                title = trimmed,
                parentTaskId = parent.id,
                dueAt = System.currentTimeMillis() + DEFAULT_DUE_DELAY_MILLIS
            )
            val id = taskDao.insert(newSubtask)
            ReminderScheduler.schedule(appContext, newSubtask.copy(id = id))
            logOperation("サブタスク追加", "${parent.logLabel()}に「$trimmed」", parent.attachmentGroupId())
            refreshTaskWidget(appContext)
        }
    }

    fun addList(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            taskListDao.insert(TaskList(name = trimmed))
            logOperation("リスト追加", "「$trimmed」")
        }
    }

    fun renameList(list: TaskList, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            taskListDao.update(list.copy(name = trimmed))
            logOperation("リスト名変更", "「${list.name}」→「$trimmed」")
        }
    }

    fun deleteList(list: TaskList) {
        viewModelScope.launch {
            taskDao.clearListId(list.id)
            taskListDao.delete(list)
            if (_selectedListId.value == list.id) {
                _selectedListId.value = null
            }
            logOperation("リスト削除", "「${list.name}」")
        }
    }

    fun addTag(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            taskTagDao.insert(TaskTag(name = trimmed))
            logOperation("タグ追加", "「$trimmed」")
        }
    }

    fun renameTag(tag: TaskTag, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            taskTagDao.setName(tag.id, trimmed)
            logOperation("タグ名変更", "「${tag.name}」→「$trimmed」")
            // タイトル先頭のタグ名表示をウィジェットにも反映する。
            refreshTaskWidget(appContext)
        }
    }

    /** タグの色を変更する。[color]の形式は[TagColors]を参照(`null`は色なし)。 */
    fun setTagColor(tag: TaskTag, color: String?) {
        val normalized = TagColors.normalize(color)
        viewModelScope.launch {
            // [tag]はダイアログを開いた時点の値で古い場合があるため、変更の有無はDBの値で判定する。
            val current = tagMutex.withLock {
                val saved = taskTagDao.getAll().first().find { it.id == tag.id }
                if (saved == null || saved.color == normalized) return@launch
                taskTagDao.setColor(saved.id, normalized)
                saved
            }
            logOperation(
                "タグの色変更",
                "「${current.name}」${TagColors.label(current.color)} → ${TagColors.label(normalized)}"
            )
            refreshTaskWidget(appContext)
        }
    }

    // タグ削除時の各タスクからのID除去(読み込み→書き込み)と、タスクの追加・編集時のタグの存在確認→書き込みが
    // 交錯して、削除済みのタグIDがタスクに残らないよう直列化する。
    private val tagMutex = Mutex()

    fun deleteTag(tag: TaskTag) {
        viewModelScope.launch {
            tagMutex.withLock {
                // 削除したタグを各タスクのtagIdsから取り除く(タグID以外の列は更新しない)。
                taskDao.getAll().first()
                    .filter { tag.id in TaskTags.parse(it.tagIds) }
                    .forEach { task ->
                        val current = taskDao.getById(task.id) ?: return@forEach
                        taskDao.setTagIds(current.id, TaskTags.format(TaskTags.parse(current.tagIds) - tag.id))
                    }
                taskTagDao.delete(tag)
            }
            if (_selectedTagId.value == tag.id) {
                _selectedTagId.value = null
            }
            logOperation("タグ削除", "「${tag.name}」")
            refreshTaskWidget(appContext)
        }
    }

    // 同名テンプレートの有無の確認→追加/上書きが交錯して同名のテンプレートが重複しないよう直列化する。
    // バックアップのインポート(BackupManager)とも交錯しないよう、確認と書き込みは1つのDBトランザクションで行う
    // (インポート側の置き換えもwithTransactionのため、SQLiteの書き込みロックで直列化される)。
    private val checklistTemplateMutex = Mutex()
    private val appDatabase = AppDatabase.getInstance(application)

    /**
     * タスクの編集画面の「テンプレートとして保存」。[overwrite]が`false`で同名([Checklist.normalizeText]後の
     * 名前で比較)のテンプレートが既にあれば保存せず[ChecklistTemplateSaveResult.NAME_EXISTS]を返す(UI側で
     * 上書きを確認してから[overwrite]=`true`で呼び直す)。チェック状態は保存しない。結果は[onResult]で
     * メインスレッドに返す。
     */
    fun saveChecklistTemplate(
        name: String,
        items: List<ChecklistItem>,
        overwrite: Boolean,
        onResult: (ChecklistTemplateSaveResult) -> Unit
    ) {
        val trimmed = Checklist.normalizeText(name)
        val formatted = Checklist.formatTemplate(items)
        if (trimmed.isEmpty() || formatted == null) {
            onResult(ChecklistTemplateSaveResult.INVALID)
            return
        }
        viewModelScope.launch {
            val result = checklistTemplateMutex.withLock { appDatabase.withTransaction {
                val existing = checklistTemplateDao.findByName(trimmed)
                when {
                    // 上書きの確認中に対象が削除された場合は、勝手に作り直さず呼び出し元に知らせる。
                    existing == null && overwrite -> ChecklistTemplateSaveResult.NOT_FOUND
                    existing == null -> {
                        checklistTemplateDao.insert(ChecklistTemplate(name = trimmed, items = formatted))
                        ChecklistTemplateSaveResult.SAVED
                    }
                    !overwrite -> ChecklistTemplateSaveResult.NAME_EXISTS
                    checklistTemplateDao.update(existing.copy(items = formatted)) > 0 ->
                        ChecklistTemplateSaveResult.OVERWRITTEN
                    else -> ChecklistTemplateSaveResult.NOT_FOUND
                }
            } }
            val count = Checklist.parse(formatted).size
            when (result) {
                ChecklistTemplateSaveResult.SAVED ->
                    logOperation("チェックリストのテンプレート追加", "「$trimmed」(${count}項目)")
                ChecklistTemplateSaveResult.OVERWRITTEN ->
                    logOperation("チェックリストのテンプレート上書き", "「$trimmed」(${count}項目)")
                else -> {}
            }
            onResult(result)
        }
    }

    /**
     * 設定画面からのテンプレートの新規作成([template]が`null`)・編集。他のテンプレートと同名になる場合は
     * 保存せず[ChecklistTemplateSaveResult.NAME_EXISTS]、編集対象が削除済みなら[ChecklistTemplateSaveResult.NOT_FOUND]を
     * [onResult]で返す(UI側でも同名を弾いているが、確認と書き込みの間の変更に備えて再確認する)。
     */
    fun upsertChecklistTemplate(
        template: ChecklistTemplate?,
        name: String,
        items: List<ChecklistItem>,
        onResult: (ChecklistTemplateSaveResult) -> Unit
    ) {
        val trimmed = Checklist.normalizeText(name)
        val formatted = Checklist.formatTemplate(items)
        if (trimmed.isEmpty() || formatted == null) {
            onResult(ChecklistTemplateSaveResult.INVALID)
            return
        }
        viewModelScope.launch {
            val result = checklistTemplateMutex.withLock { appDatabase.withTransaction {
                val sameName = checklistTemplateDao.findByName(trimmed)
                when {
                    sameName != null && sameName.id != template?.id -> ChecklistTemplateSaveResult.NAME_EXISTS
                    template == null -> {
                        checklistTemplateDao.insert(ChecklistTemplate(name = trimmed, items = formatted))
                        ChecklistTemplateSaveResult.SAVED
                    }
                    checklistTemplateDao.update(template.copy(name = trimmed, items = formatted)) > 0 ->
                        ChecklistTemplateSaveResult.OVERWRITTEN
                    else -> ChecklistTemplateSaveResult.NOT_FOUND
                }
            } }
            val count = Checklist.parse(formatted).size
            when (result) {
                ChecklistTemplateSaveResult.SAVED ->
                    logOperation("チェックリストのテンプレート追加", "「$trimmed」(${count}項目)")
                ChecklistTemplateSaveResult.OVERWRITTEN -> {
                    val nameChange = if (template?.name != trimmed) "「${template?.name}」→「$trimmed」" else "「$trimmed」"
                    logOperation("チェックリストのテンプレート変更", "$nameChange(${count}項目)")
                }
                else -> {}
            }
            onResult(result)
        }
    }

    fun deleteChecklistTemplate(template: ChecklistTemplate) {
        viewModelScope.launch {
            checklistTemplateMutex.withLock { checklistTemplateDao.delete(template) }
            logOperation("チェックリストのテンプレート削除", "「${template.name}」")
        }
    }

    fun addSavedLocation(name: String, latitude: Double, longitude: Double, radiusMeters: Int) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            savedLocationDao.insert(
                SavedLocation(name = trimmed, latitude = latitude, longitude = longitude, radiusMeters = radiusMeters)
            )
            logOperation("場所追加", "「$trimmed」半径${radiusMeters}m")
        }
    }

    fun updateSavedLocation(location: SavedLocation, name: String, radiusMeters: Int) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            savedLocationDao.update(location.copy(name = trimmed, radiusMeters = radiusMeters))
            logOperation(
                "場所編集",
                "「${location.name}」→「$trimmed」半径${location.radiusMeters}m→${radiusMeters}m"
            )
        }
    }

    fun deleteSavedLocation(location: SavedLocation) {
        viewModelScope.launch {
            savedLocationDao.delete(location)
            logOperation("場所削除", "「${location.name}」")
        }
    }

    fun addVibrationPattern(name: String, onMs: Long, offMs: Long, durationMs: Long) {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || !VibrationPatternPlayer.isValid(onMs, offMs, durationMs)) return
        viewModelScope.launch {
            vibrationPatternDao.insert(
                VibrationPattern(name = trimmed, onMs = onMs, offMs = offMs, durationMs = durationMs)
            )
            logOperation("バイブレーションパターン追加", "「$trimmed」${vibrationSummary(onMs, offMs, durationMs)}")
        }
    }

    fun updateVibrationPattern(pattern: VibrationPattern, name: String, onMs: Long, offMs: Long, durationMs: Long) {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || !VibrationPatternPlayer.isValid(onMs, offMs, durationMs)) return
        viewModelScope.launch {
            vibrationPatternDao.update(
                pattern.copy(name = trimmed, onMs = onMs, offMs = offMs, durationMs = durationMs)
            )
            logOperation(
                "バイブレーションパターン編集",
                "「${pattern.name}」→「$trimmed」" +
                    "${vibrationSummary(pattern.onMs, pattern.offMs, pattern.durationMs)}→" +
                    vibrationSummary(onMs, offMs, durationMs)
            )
        }
    }

    /** パターンを削除し、それを使っていたタスクはパターン未使用(標準のバイブレーション)に戻す。 */
    fun deleteVibrationPattern(pattern: VibrationPattern) {
        viewModelScope.launch {
            taskDao.clearVibrationPatternId(pattern.id)
            vibrationPatternDao.delete(pattern)
            logOperation("バイブレーションパターン削除", "「${pattern.name}」")
        }
    }

    /** 設定画面の「試す」ボタン用。保存前の入力値でもそのまま再生できるよう値で受け取る。 */
    fun previewVibrationPattern(onMs: Long, offMs: Long, durationMs: Long) {
        if (!VibrationPatternPlayer.isValid(onMs, offMs, durationMs)) return
        VibrationPatternPlayer.play(
            appContext,
            VibrationPattern(name = "", onMs = onMs, offMs = offMs, durationMs = durationMs)
        )
    }

    /** 連続追跡方式の更新頻度(分)を変更する。1〜60分の範囲に丸められる。 */
    fun setLocationTrackingIntervalMinutes(minutes: Int) {
        viewModelScope.launch {
            LocationReminderManager.updateContinuousTrackingInterval(appContext, minutes)
            _locationTrackingIntervalMinutes.value = LocationTrackingSettings.getIntervalMinutes(appContext)
            logOperation("設定変更", "連続追跡の更新頻度: ${_locationTrackingIntervalMinutes.value}分")
        }
    }

    /** 添付する画像を縮小して保存するかを切り替える(既存の添付ファイルはさかのぼって縮小しない)。 */
    fun setCompressImagesEnabled(enabled: Boolean) {
        AttachmentSettings.setCompressImagesEnabled(appContext, enabled)
        _compressImagesEnabled.value = enabled
        logOperation("設定変更", "画像を縮小して保存: ${if (enabled) "有効" else "無効"}")
    }

    /**
     * 完了済みタスクの自動削除の有効/無効を切り替える。有効にした場合は、その時点で既に削除日数を
     * 経過している完了済みタスクを(次回の定期実行を待たずに)すぐ削除する。
     */
    fun setCompletedTaskCleanupEnabled(enabled: Boolean) {
        CompletedTaskCleanupSettings.setEnabled(appContext, enabled)
        _completedTaskCleanupEnabled.value = enabled
        logOperation("設定変更", "完了タスクの自動削除: ${if (enabled) "有効" else "無効"}")
        viewModelScope.launch { CompletedTaskCleanup.run(appContext) }
    }

    /**
     * 完了から自動削除までの日数を変更する。1〜3650日の範囲に丸められる。日数を短くした場合に
     * 新たに対象となった完了済みタスクは、次回の定期実行を待たずにすぐ削除する。
     */
    fun setCompletedTaskCleanupRetentionDays(days: Int) {
        CompletedTaskCleanupSettings.setRetentionDays(appContext, days)
        _completedTaskCleanupRetentionDays.value = CompletedTaskCleanupSettings.getRetentionDays(appContext)
        logOperation("設定変更", "完了タスクの自動削除までの日数: ${_completedTaskCleanupRetentionDays.value}日")
        viewModelScope.launch { CompletedTaskCleanup.run(appContext) }
    }

    /** 完了直後のタスクを一覧に表示し続ける時間を変更する。0〜1440分の範囲に丸められる。 */
    fun setRecentlyCompletedVisibleMinutes(minutes: Int) {
        RecentlyCompletedSettings.setVisibleMinutes(appContext, minutes)
        _recentlyCompletedVisibleMinutes.value = RecentlyCompletedSettings.getVisibleMinutes(appContext)
        logOperation("設定変更", "完了後に表示する時間: ${_recentlyCompletedVisibleMinutes.value}分")
    }

    /**
     * 期限なしタスクの週次見直し通知の有効/無効を切り替える。有効化時は保存済みの曜日・時刻
     * (未設定なら日曜20:00)で次回のアラームを予約し、無効化時はキャンセルする。
     */
    fun setNoDueReviewEnabled(enabled: Boolean) {
        NoDueReviewSettings.setEnabled(appContext, enabled)
        _noDueReviewEnabled.value = enabled
        logOperation("設定変更", "期限なしタスクの見直し通知: ${if (enabled) "有効" else "無効"}")
        NoDueReviewScheduler.reschedule(appContext)
    }

    /** 見直し通知の曜日を変更する。有効化中なら次回のアラームを新しい設定で予約し直す。 */
    fun setNoDueReviewDayOfWeek(dayOfWeek: DayOfWeek) {
        NoDueReviewSettings.setDayOfWeek(appContext, dayOfWeek)
        _noDueReviewDayOfWeek.value = NoDueReviewSettings.getDayOfWeek(appContext)
        logOperation("設定変更", "期限なしタスクの見直し通知の曜日: ${dayOfWeek.japaneseLabel}曜日")
        NoDueReviewScheduler.reschedule(appContext)
    }

    /** 見直し通知の時刻を変更する。有効化中なら次回のアラームを新しい設定で予約し直す。 */
    fun setNoDueReviewTime(hour: Int, minute: Int) {
        NoDueReviewSettings.setTime(appContext, hour, minute)
        _noDueReviewHour.value = NoDueReviewSettings.getHour(appContext)
        _noDueReviewMinute.value = NoDueReviewSettings.getMinute(appContext)
        logOperation(
            "設定変更",
            "期限なしタスクの見直し通知の時刻: %02d:%02d".format(_noDueReviewHour.value, _noDueReviewMinute.value)
        )
        NoDueReviewScheduler.reschedule(appContext)
    }

    /**
     * クラウド自動バックアップの保存先フォルダを設定する。takePersistableUriPermissionは
     * SAFプロバイダが永続権限を提供しない場合等にSecurityExceptionを送出しうるため、ここで
     * 捕捉し戻り値のfalseで呼び出し元(UI)に伝える。例外を外へ伝播させたままだと、フォルダ選択
     * 結果のコールバックからそのままアプリがクラッシュしてしまうため。
     */
    fun setCloudBackupFolder(uri: Uri): Boolean {
        val previousUri = CloudBackupSettings.getFolderUri(appContext)
        // 先に新しいURIの権限を取得・保存する。失敗した場合は以降の設定保存・旧URIの権限解放は
        // 行わず、既存の保存先(previousUri)は使える状態のまま保たれる。
        try {
            appContext.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (e: SecurityException) {
            return false
        }
        CloudBackupSettings.setFolderUri(appContext, uri)
        _cloudBackupFolderUri.value = uri
        logOperation("設定変更", "クラウドバックアップの保存先: ${Uri.decode(uri.lastPathSegment ?: uri.toString())}")
        // 新しい権限の取得・保存が成功した後にのみ、以前選択していたフォルダの権限を解放する。
        // 解放せずに保存先を切り替え続けると、永続化されたURI権限が増え続け、Android側の上限
        // (端末により異なるが歴史的に128件)に達して以降のtakePersistableUriPermissionが
        // SecurityExceptionで失敗するようになるため。
        if (previousUri != null && previousUri != uri) {
            try {
                appContext.contentResolver.releasePersistableUriPermission(
                    previousUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (e: SecurityException) {
                // 既に解放済み・提供元アプリのアンインストール等で権限が残っていない場合。
            }
        }
        return true
    }

    /** クラウド自動バックアップの有効/無効を切り替える。保存先フォルダが未設定の場合は有効化できない。 */
    fun setCloudBackupEnabled(enabled: Boolean) {
        if (enabled && CloudBackupSettings.getFolderUri(appContext) == null) return
        CloudBackupSettings.setEnabled(appContext, enabled)
        _cloudBackupEnabled.value = enabled
        logOperation("設定変更", "クラウド自動バックアップ: ${if (enabled) "有効" else "無効"}")
        if (enabled) {
            // 有効化のたびに現在の保存時刻設定で初回遅延を計算し直す(ensureScheduledのKEEPだと
            // 過去に別の時刻設定で登録済みの定期実行が残っていた場合に反映されないため)。
            CloudBackupScheduler.reschedule(appContext)
        } else {
            CloudBackupScheduler.cancel(appContext)
        }
    }

    /** クラウド自動バックアップの保持件数を変更する。1〜90件の範囲に丸められる。 */
    fun setCloudBackupRetentionCount(count: Int) {
        CloudBackupSettings.setRetentionCount(appContext, count)
        _cloudBackupRetentionCount.value = CloudBackupSettings.getRetentionCount(appContext)
        logOperation("設定変更", "クラウドバックアップの保持件数: ${_cloudBackupRetentionCount.value}件")
    }

    /**
     * クラウド自動バックアップの実行時に匿名化バックアップも作成するかを切り替える(Issue #168)。
     * 定期実行の登録はクラウド自動バックアップ側のものをそのまま使うため、スケジュールは変更しない。
     */
    fun setAnonymizedBackupEnabled(enabled: Boolean) {
        CloudBackupSettings.setAnonymizedEnabled(appContext, enabled)
        _anonymizedBackupEnabled.value = enabled
        logOperation("設定変更", "匿名化バックアップの定期作成: ${if (enabled) "有効" else "無効"}")
    }

    /** 期限クイック選択「当日朝/昼/夕/夜」のうち[slot]の時刻を変更する。 */
    fun setDueTimePreset(slot: DueTimeSlot, hour: Int, minute: Int) {
        DueTimePresetSettings.setTime(appContext, slot, hour, minute)
        _dueTimePresets.value = DueTimePresetSettings.getAll(appContext)
        logOperation(
            "設定変更",
            "期限のクイック選択(${slot.label}): ${_dueTimePresets.value[slot]?.let(::formatMinuteOfDay).orEmpty()}"
        )
    }

    /** 先送り回数を強調表示する閾値を変更する。1〜99回の範囲に丸められる。 */
    fun setPostponeHighlightThreshold(threshold: Int) {
        PostponeCountSettings.setHighlightThreshold(appContext, threshold)
        _postponeHighlightThreshold.value = PostponeCountSettings.getHighlightThreshold(appContext)
        logOperation("設定変更", "先送り回数の強調表示: ${_postponeHighlightThreshold.value}回以上")
    }

    /**
     * クラウド自動バックアップの保存時刻(時:分)を変更する。有効化中であれば、次回実行時刻を
     * 新しい設定に基づいてすぐに再計算する([CloudBackupScheduler.reschedule])。無効化中は
     * 設定を保存するだけで、実際のスケジュール登録は次回有効化時に行われる。
     */
    fun setCloudBackupTime(hour: Int, minute: Int) {
        CloudBackupSettings.setBackupTime(appContext, hour, minute)
        _cloudBackupHour.value = CloudBackupSettings.getBackupHour(appContext)
        _cloudBackupMinute.value = CloudBackupSettings.getBackupMinute(appContext)
        logOperation(
            "設定変更",
            "クラウドバックアップの保存時刻: %02d:%02d".format(_cloudBackupHour.value, _cloudBackupMinute.value)
        )
        if (_cloudBackupEnabled.value) {
            CloudBackupScheduler.reschedule(appContext)
        }
    }

    /**
     * 設定画面の「今すぐバックアップ」ボタンから呼ぶ。定期実行([CloudBackupWorker])と同じ処理を
     * 即座に1回行う。実行結果の[cloudBackupLastBackupAt]/[cloudBackupLastResult]への反映は
     * [cloudBackupPrefsListener]がSharedPreferencesの変更を検知して自動的に行う。
     */
    fun runCloudBackupNow(onResult: (Boolean) -> Unit = {}) {
        if (_cloudBackupRunning.value) return
        _cloudBackupRunning.value = true
        viewModelScope.launch {
            try {
                val success = CloudBackupRunner.run(appContext, OperationLogSource.APP)
                // 通常バックアップの結果は匿名化バックアップの作成を待たずに知らせる。
                onResult(success)
                CloudBackupRunner.runAnonymizedIfEnabled(appContext, OperationLogSource.APP)
            } finally {
                _cloudBackupRunning.value = false
            }
        }
    }

    companion object {
        private const val TAG = "TaskViewModel"

        // 操作ログに記録するチェックリスト項目のテキストの最大文字数(TaskChangeDescriberと同じ)。
        private const val MAX_LOG_ITEM_TEXT_LENGTH = 30

        /**
         * [selectedListId]に渡すと「リスト未登録」(`listId == null`のタスクのみ)を表す特別な値。
         * Roomの`TaskList.id`は`autoGenerate`で1から始まるため、負の値であれば実際のリストIDと
         * 衝突しない。`null`は引き続き「すべて」を表す。
         */
        const val UNASSIGNED_LIST_ID = -1L

        /**
         * [selectedTagId]に渡すと「タグなし」(タグが1つも付いていないタスクのみ)を表す特別な値。
         * [UNASSIGNED_LIST_ID]と同じ考え方で、`null`は「すべて」を表す。
         */
        const val UNASSIGNED_TAG_ID = -1L

        /**
         * タスク・サブタスク登録時にデフォルトで設定する期限までの猶予(1時間)。
         * [com.toshi0907.oboetotte.share.ShareReceiverActivity]も共有によるタスク追加時に
         * 同じデフォルト値を使うため公開している。
         */
        const val DEFAULT_DUE_DELAY_MILLIS = 60 * 60 * 1000L
    }
}

private fun vibrationSummary(onMs: Long, offMs: Long, durationMs: Long): String =
    "(オン${onMs}ms・オフ${offMs}ms・継続${durationMs}ms)"

/**
 * タスク一覧の表示フィルタ。複数選択時はOR条件(いずれか1つでも合致すれば表示)。
 * トップレベルのタスクにのみ適用し、判定結果に応じてサブタスクツリーごと表示/非表示を切り替える
 * (`selectedListId`/`showCompleted`と同じ考え方。サブタスク単体の合致では表示されない)。
 */
enum class TaskDisplayFilter {
    /** URLが設定されている項目 */
    HAS_URL,

    /** 未完了かつ期限が今日、または期限切れの項目 */
    DUE_TODAY_OR_OVERDUE,

    /** 未完了かつ期限([Task.dueAt])が設定されていない項目(「いつか」やるタスク) */
    NO_DUE
}

/**
 * [task]が表示フィルタ([this])に合致するか。メイン画面(`TaskScreen`)とホーム画面ウィジェットの
 * 両方から共通で使う判定ロジック。[nowMillis]は[DUE_TODAY_OR_OVERDUE]の判定基準となる
 * 「現在時刻」で、呼び出し側が用意する([Task.isOverdue]/[Task.isDueToday]と同じ考え方)。
 */
fun TaskDisplayFilter.matches(task: Task, nowMillis: Long): Boolean = when (this) {
    TaskDisplayFilter.HAS_URL -> !task.url.isNullOrBlank()
    TaskDisplayFilter.DUE_TODAY_OR_OVERDUE -> task.isOverdue(nowMillis) || task.isDueToday(nowMillis)
    TaskDisplayFilter.NO_DUE -> !task.isDone && task.dueAt == null
}

/**
 * [task]がリストの絞り込み([listId]。`null`は「すべて」、[TaskViewModel.UNASSIGNED_LIST_ID]は
 * 「リスト未登録」)に合致するか。メイン画面の一覧とカレンダー表示の両方から共通で使う。
 */
fun Task.matchesListFilter(listId: Long?): Boolean = when (listId) {
    null -> true
    TaskViewModel.UNASSIGNED_LIST_ID -> this.listId == null
    else -> this.listId == listId
}

/** チェックリストのテンプレートの保存結果。 */
enum class ChecklistTemplateSaveResult {
    /** 新規に追加した。 */
    SAVED,

    /** 既存のテンプレートを上書き・変更した。 */
    OVERWRITTEN,

    /** 同名のテンプレートが既にあるため保存しなかった。 */
    NAME_EXISTS,

    /** 編集・上書き対象のテンプレートが削除済みだった。 */
    NOT_FOUND,

    /** 名前・項目が空のため保存しなかった。 */
    INVALID
}

/**
 * [task]がタグの絞り込み([tagId]。`null`は「すべて」、[TaskViewModel.UNASSIGNED_TAG_ID]は「タグなし」)に
 * 合致するか。メイン画面の一覧・カレンダー表示・ホーム画面ウィジェットから共通で使う。
 */
fun Task.matchesTagFilter(tagId: Long?): Boolean = when (tagId) {
    null -> true
    TaskViewModel.UNASSIGNED_TAG_ID -> TaskTags.parse(tagIds).isEmpty()
    else -> tagId in TaskTags.parse(tagIds)
}
