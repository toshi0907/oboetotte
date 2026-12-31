package com.toshi0907.oboetotte

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.Log
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import com.toshi0907.oboetotte.attachment.AttachmentRetention
import com.toshi0907.oboetotte.attachment.AttachmentStorage
import com.toshi0907.oboetotte.attachment.ImageCompressor
import com.toshi0907.oboetotte.attachment.StorageLimitException
import com.toshi0907.oboetotte.backup.AnonymizedBackup
import com.toshi0907.oboetotte.backup.AnonymizedBackupImportException
import com.toshi0907.oboetotte.backup.BackupManager
import com.toshi0907.oboetotte.backup.CloudBackupResult
import com.toshi0907.oboetotte.backup.CloudBackupScheduler
import com.toshi0907.oboetotte.backup.CloudBackupSettings
import com.toshi0907.oboetotte.calendarsync.CalendarSyncScheduler
import com.toshi0907.oboetotte.calendarsync.CalendarSyncSection
import com.toshi0907.oboetotte.calendarsync.CalendarSyncState
import com.toshi0907.oboetotte.calendarsync.WritableCalendar
import com.toshi0907.oboetotte.cleanup.CompletedTaskCleanup
import com.toshi0907.oboetotte.cleanup.CompletedTaskCleanupScheduler
import com.toshi0907.oboetotte.cleanup.CompletedTaskCleanupSettings
import com.toshi0907.oboetotte.data.ChecklistTemplate
import com.toshi0907.oboetotte.data.LocationUpdateLog
import com.toshi0907.oboetotte.data.LocationUpdateType
import com.toshi0907.oboetotte.data.NotificationLog
import com.toshi0907.oboetotte.data.SavedLocation
import com.toshi0907.oboetotte.data.Task
import com.toshi0907.oboetotte.data.TaskAttachment
import com.toshi0907.oboetotte.data.TaskList
import com.toshi0907.oboetotte.data.TaskTag
import com.toshi0907.oboetotte.data.TaskTags
import com.toshi0907.oboetotte.data.VibrationPattern
import com.toshi0907.oboetotte.data.OperationLog
import com.toshi0907.oboetotte.data.attachmentGroupId
import com.toshi0907.oboetotte.notification.LocationReminderManager
import com.toshi0907.oboetotte.notification.LocationTrackingSettings
import com.toshi0907.oboetotte.notification.PersistentReminder
import com.toshi0907.oboetotte.notification.ReminderScheduler
import com.toshi0907.oboetotte.notification.VibrationPatternPlayer
import com.toshi0907.oboetotte.oplog.OperationLogSource
import com.toshi0907.oboetotte.oplog.OperationLogger
import com.toshi0907.oboetotte.ui.theme.Green40
import com.toshi0907.oboetotte.ui.theme.Green80
import com.toshi0907.oboetotte.ui.theme.OboetotteTheme
import com.toshi0907.oboetotte.update.AppUpdateChecker
import com.toshi0907.oboetotte.holiday.HolidaySyncScheduler
import com.toshi0907.oboetotte.review.NoDueReviewScheduler
import com.toshi0907.oboetotte.review.NoDueReviewSettings
import com.toshi0907.oboetotte.review.japaneseLabel
import com.toshi0907.oboetotte.update.AppUpdateCheckScheduler
import com.toshi0907.oboetotte.update.AppUpdateCheckSettings
import com.toshi0907.oboetotte.update.AppUpdateInstaller
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [MainActivity]がナビゲーションライブラリ無しで切り替える画面。 */
private enum class MainScreen { Tasks, Settings, OperationLog }

/**
 * 通知・ウィジェットのタップ等、アプリ外から特定タスクの詳細ダイアログを開く要求。
 * `equals`をあえて実装しない(参照で比較する)ことで、同じタスクを続けて開く要求も別の要求として扱い、
 * [TaskScreen]側で表示中のダイアログを作り直す`key`にも使う。
 */
class OpenTaskRequest(val task: Task)

/**
 * アプリ外(期限なしタスクの見直し通知)から、カレンダー表示・ダイアログを閉じてタスク一覧を表示させる要求。
 * 同じ要求の連続でも[TaskScreen]の`LaunchedEffect`が再実行されるよう、要求ごとに別インスタンスを作る。
 */
class ShowTaskListRequest

class MainActivity : ComponentActivity() {
    private val taskViewModel: TaskViewModel by viewModels()

    /**
     * アプリ外([openTaskIntent])から渡された、詳細ダイアログを開くタスクのID。`setContent`内で
     * DBから読み直して[OpenTaskRequest]に変換した後`null`に戻す。
     */
    private var pendingOpenTaskId by mutableStateOf<Long?>(null)

    /**
     * アプリ外([noDueReviewIntent])から「期限なし」フィルタのみを適用したタスク一覧を開く要求が
     * 来ているか。`setContent`内で[TaskViewModel.showOnlyNoDueTasks]を適用した後`false`に戻す。
     */
    private var pendingNoDueReview by mutableStateOf(false)

    private val requestNotificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* 拒否されてもアプリは通常通り使えるため、明示的なハンドリングは不要 */ }

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                try {
                    BackupManager.export(this@MainActivity, uri)
                    OperationLogger.log(this@MainActivity, OperationLogSource.APP, "エクスポート", "成功")
                    Toast.makeText(this@MainActivity, "エクスポートしました", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    OperationLogger.log(this@MainActivity, OperationLogSource.APP, "エクスポート", "失敗")
                    Toast.makeText(this@MainActivity, "エクスポートに失敗しました", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                try {
                    BackupManager.import(this@MainActivity, uri)
                    // 常駐通知を取り込んだタスクに合わせる(置き換えられたタスクの分は消す)。
                    PersistentReminder.syncAll(applicationContext, repostActive = true)
                    OperationLogger.log(this@MainActivity, OperationLogSource.APP, "インポート", "成功")
                    Toast.makeText(this@MainActivity, "インポートしました", Toast.LENGTH_SHORT).show()
                } catch (e: AnonymizedBackupImportException) {
                    // 匿名化バックアップは復元の対象外(既存データには触れずに中断している)。
                    OperationLogger.log(this@MainActivity, OperationLogSource.APP, "インポート", "失敗(${e.message})")
                    Toast.makeText(this@MainActivity, "${e.message}", Toast.LENGTH_LONG).show()
                } catch (e: StorageLimitException) {
                    // サイズ上限・空き容量不足は「ファイル形式を確認」では原因が伝わらないため、理由を表示する。
                    OperationLogger.log(this@MainActivity, OperationLogSource.APP, "インポート", "失敗(${e.message})")
                    Toast.makeText(this@MainActivity, "インポートに失敗しました。${e.message}", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    OperationLogger.log(this@MainActivity, OperationLogSource.APP, "インポート", "失敗")
                    Toast.makeText(this@MainActivity, "インポートに失敗しました。ファイル形式を確認してください", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // 匿名化バックアップ(Issue #168)の手動作成。通常のエクスポートと同じく保存先は毎回SAFで選ぶ。
    private val exportAnonymizedBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                try {
                    AnonymizedBackup.export(this@MainActivity, uri)
                    OperationLogger.log(this@MainActivity, OperationLogSource.APP, "匿名化バックアップの作成", "成功")
                    Toast.makeText(this@MainActivity, "匿名化バックアップを作成しました", Toast.LENGTH_SHORT).show()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("MainActivity", "匿名化バックアップの作成に失敗しました", e)
                    OperationLogger.log(
                        this@MainActivity,
                        OperationLogSource.APP,
                        "匿名化バックアップの作成",
                        "失敗: ${e.javaClass.simpleName}${e.message?.let { " $it" }.orEmpty()}"
                    )
                    Toast.makeText(this@MainActivity, "匿名化バックアップの作成に失敗しました", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // クラウド自動バックアップの保存先フォルダ選択。Dropbox等、SAFのドキュメントプロバイダを
    // 公開しているクラウドストレージアプリがインストールされていれば、その中のフォルダも
    // 選択肢に表示される(アプリ固有のAPIキー・OAuth認証は不要)。
    private val selectCloudBackupFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val success = taskViewModel.setCloudBackupFolder(uri)
            val message = if (success) {
                "バックアップ先フォルダを設定しました"
            } else {
                "バックアップ先フォルダの設定に失敗しました"
            }
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 画面回転等による再生成(savedInstanceState != null)では、起動時のIntentを再処理すると
        // 既に閉じた詳細ダイアログが再び開いてしまうため処理しない。
        // 処理待ちの要求(DB読み直し中に再生成された場合)はsavedInstanceStateから引き継ぐ。
        if (savedInstanceState == null) {
            consumeOpenTaskIntent(intent)
            consumeNoDueReviewIntent(intent)
        } else {
            if (savedInstanceState.containsKey(STATE_PENDING_OPEN_TASK_ID)) {
                pendingOpenTaskId = savedInstanceState.getLong(STATE_PENDING_OPEN_TASK_ID)
            }
            pendingNoDueReview = savedInstanceState.getBoolean(STATE_PENDING_NO_DUE_REVIEW, false)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            OboetotteTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    val tasks by taskViewModel.tasks.collectAsState()
                    val allTasks by taskViewModel.allTasks.collectAsState()
                    val capturedPhotoRetry by taskViewModel.capturedPhotoRetry.collectAsState()
                    val lists by taskViewModel.lists.collectAsState()
                    val savedLocations by taskViewModel.savedLocations.collectAsState()
                    val vibrationPatterns by taskViewModel.vibrationPatterns.collectAsState()
                    val attachments by taskViewModel.attachments.collectAsState()
                    val notificationLogs by taskViewModel.notificationLogs.collectAsState()
                    val locationUpdateLogs by taskViewModel.locationUpdateLogs.collectAsState()
                    val operationLogs by taskViewModel.operationLogs.collectAsState()
                    val completedTaskCleanupEnabled by taskViewModel.completedTaskCleanupEnabled.collectAsState()
                    val compressImagesEnabled by taskViewModel.compressImagesEnabled.collectAsState()
                    val recentlyCompletedVisibleMinutes by
                        taskViewModel.recentlyCompletedVisibleMinutes.collectAsState()
                    val completedTaskCleanupRetentionDays by
                        taskViewModel.completedTaskCleanupRetentionDays.collectAsState()
                    val locationTrackingIntervalMinutes by
                        taskViewModel.locationTrackingIntervalMinutes.collectAsState()
                    val dueTimePresets by taskViewModel.dueTimePresets.collectAsState()
                    val postponeHighlightThreshold by taskViewModel.postponeHighlightThreshold.collectAsState()
                    val noDueReviewEnabled by taskViewModel.noDueReviewEnabled.collectAsState()
                    val noDueReviewDayOfWeek by taskViewModel.noDueReviewDayOfWeek.collectAsState()
                    val noDueReviewHour by taskViewModel.noDueReviewHour.collectAsState()
                    val noDueReviewMinute by taskViewModel.noDueReviewMinute.collectAsState()
                    val cloudBackupEnabled by taskViewModel.cloudBackupEnabled.collectAsState()
                    val cloudBackupFolderUri by taskViewModel.cloudBackupFolderUri.collectAsState()
                    val cloudBackupRetentionCount by taskViewModel.cloudBackupRetentionCount.collectAsState()
                    val cloudBackupHour by taskViewModel.cloudBackupHour.collectAsState()
                    val cloudBackupMinute by taskViewModel.cloudBackupMinute.collectAsState()
                    val cloudBackupLastBackupAt by taskViewModel.cloudBackupLastBackupAt.collectAsState()
                    val cloudBackupLastResult by taskViewModel.cloudBackupLastResult.collectAsState()
                    val cloudBackupLastError by taskViewModel.cloudBackupLastError.collectAsState()
                    val cloudBackupRunning by taskViewModel.cloudBackupRunning.collectAsState()
                    val anonymizedBackupEnabled by taskViewModel.anonymizedBackupEnabled.collectAsState()
                    val anonymizedBackupLastAt by taskViewModel.anonymizedBackupLastAt.collectAsState()
                    val anonymizedBackupLastResult by taskViewModel.anonymizedBackupLastResult.collectAsState()
                    val anonymizedBackupLastError by taskViewModel.anonymizedBackupLastError.collectAsState()
                    val updateLastCheckedAt by taskViewModel.updateLastCheckedAt.collectAsState()
                    val holidayData by taskViewModel.holidayData.collectAsState()
                    val holidayRefreshing by taskViewModel.holidayRefreshing.collectAsState()
                    val calendarSyncState by taskViewModel.calendarSyncState.collectAsState()
                    val selectedListId by taskViewModel.selectedListId.collectAsState()
                    val tags by taskViewModel.tags.collectAsState()
                    val checklistTemplates by taskViewModel.checklistTemplates.collectAsState()
                    val selectedTagId by taskViewModel.selectedTagId.collectAsState()
                    val showCompleted by taskViewModel.showCompleted.collectAsState()
                    val activeDisplayFilters by taskViewModel.activeDisplayFilters.collectAsState()
                    val context = LocalContext.current
                    val lifecycleOwner = LocalLifecycleOwner.current
                    var currentScreen by remember { mutableStateOf(MainScreen.Tasks) }
                    var openTaskRequest by remember { mutableStateOf<OpenTaskRequest?>(null) }
                    val openTaskId = pendingOpenTaskId
                    LaunchedEffect(openTaskId) {
                        if (openTaskId == null) return@LaunchedEffect
                        // 削除済み等を判定するため、allTasks(初期値が空リスト)ではなくDBから直接読み直す。
                        val task = taskViewModel.getTask(openTaskId)
                        if (task == null) {
                            Toast.makeText(context, "タスクが見つかりません", Toast.LENGTH_SHORT).show()
                        } else {
                            currentScreen = MainScreen.Tasks
                            openTaskRequest = OpenTaskRequest(task)
                        }
                        // 最後に戻す(先に戻すとこのLaunchedEffect自体がキャンセルされるため)。
                        pendingOpenTaskId = null
                    }
                    var showTaskListRequest by remember { mutableStateOf<ShowTaskListRequest?>(null) }
                    val noDueReview = pendingNoDueReview
                    LaunchedEffect(noDueReview) {
                        if (!noDueReview) return@LaunchedEffect
                        // 先に届いていたタスク詳細を開く要求(DB読み直し中・表示待ち)は破棄し、
                        // 後から古い詳細ダイアログが一覧の上に開かないようにする。
                        pendingOpenTaskId = null
                        openTaskRequest = null
                        // 期限なしタスクの見直し通知のタップ: リスト・タグの絞り込みを解除し、
                        // 表示フィルタを「期限なし」のみにした一覧を表示する。
                        taskViewModel.showOnlyNoDueTasks()
                        currentScreen = MainScreen.Tasks
                        showTaskListRequest = ShowTaskListRequest()
                        pendingNoDueReview = false
                    }
                    var exactAlarmPermissionGranted by remember {
                        mutableStateOf(ReminderScheduler.canScheduleExactAlarms(context))
                    }
                    var locationPermissionGranted by remember {
                        mutableStateOf(LocationReminderManager.hasLocationPermission(context))
                    }
                    val coroutineScope = rememberCoroutineScope()
                    var updateCheckResult by remember { mutableStateOf<AppUpdateChecker.Result?>(null) }
                    var isDownloadingUpdate by remember { mutableStateOf(false) }
                    fun checkForUpdate() {
                        coroutineScope.launch {
                            updateCheckResult = withContext(Dispatchers.IO) { AppUpdateChecker.check() }
                            // taskViewModel.updateLastCheckedAtへの反映は、SharedPreferencesの
                            // 変更を直接購読しているTaskViewModel側のリスナーが自動的に行う。
                            AppUpdateCheckSettings.recordCheckedAt(context, System.currentTimeMillis())
                        }
                    }
                    fun downloadAndInstallUpdate(downloadUrl: String) {
                        if (!AppUpdateInstaller.hasInstallPermission(context)) {
                            startActivity(AppUpdateInstaller.unknownSourcesSettingsIntent(context))
                            return
                        }
                        if (isDownloadingUpdate) return
                        isDownloadingUpdate = true
                        coroutineScope.launch {
                            var downloaded = false
                            try {
                                val file = withContext(Dispatchers.IO) {
                                    AppUpdateInstaller.download(context, downloadUrl)
                                }
                                downloaded = true
                                startActivity(AppUpdateInstaller.installIntent(context, file))
                                OperationLogger.log(context, OperationLogSource.APP, "アップデートのインストール開始")
                            } catch (e: Exception) {
                                // ダウンロード中の通信エラーや、パッケージインストーラーが
                                // 見つからない端末など、失敗してもアプリ全体をクラッシュさせない。
                                OperationLogger.log(
                                    context,
                                    OperationLogSource.APP,
                                    "アップデート",
                                    if (downloaded) "インストーラーの起動に失敗" else "ダウンロードに失敗"
                                )
                                Toast.makeText(context, "更新のダウンロードに失敗しました", Toast.LENGTH_SHORT).show()
                            } finally {
                                isDownloadingUpdate = false
                            }
                        }
                    }
                    LaunchedEffect(Unit) {
                        // アプリ起動のたびに、権限がある位置情報タスクの連続追跡サービス・
                        // 定期取得ジョブが確実に動いているか確認する(WorkManager自体は再起動を
                        // 越えて永続化されるが、初回の登録が権限不足でスキップされたまま
                        // 取り残されているケースの保険)。
                        LocationReminderManager.reconcileAll(context)
                    }
                    LaunchedEffect(Unit) {
                        // 起動のたびに新しいビルドが公開されていないか自動チェックする。
                        checkForUpdate()
                        // アプリを開いていない間も定期的にチェックできるよう、バックグラウンドの
                        // 定期実行(AppUpdateCheckWorker)を起動する。既に動作中なら何もしない。
                        AppUpdateCheckScheduler.ensureScheduled(context)
                    }
                    LaunchedEffect(Unit) {
                        // 繰り返しの祝日スキップ用の祝日データを週1回取得する定期実行を起動する
                        // (初回は登録直後に実行される)。既に動作中なら何もしない。
                        HolidaySyncScheduler.ensureScheduled(context)
                    }
                    LaunchedEffect(Unit) {
                        // カレンダー同期が有効なら、起動のたびに1回同期し、1日1回の定期実行を起動する
                        // (無効でも、作成済みの予定の削除が終わっていなければやり直す)。
                        CalendarSyncScheduler.ensureScheduled(context)
                    }
                    LaunchedEffect(Unit) {
                        // 完了から設定日数を経過した完了済みタスクを起動のたびに削除し、アプリを
                        // 開いていない間も削除が進むよう1日1回の定期実行(CompletedTaskCleanupWorker)
                        // を起動する。既に動作中なら何もしない。
                        CompletedTaskCleanup.run(context)
                        CompletedTaskCleanupScheduler.ensureScheduled(context)
                    }
                    LaunchedEffect(Unit) {
                        // 期限なしタスクの週次見直し通知が有効なら、アラームが確実に予約されているよう
                        // 起動のたびに保存済みの発火時刻で立て直す(強制停止等でアラームが消えた場合の保険。
                        // 無効ならキャンセルのみ)。
                        NoDueReviewScheduler.ensureScheduled(context)
                    }
                    LaunchedEffect(Unit) {
                        // しばらく操作が無く記録時の自動削除が走っていない場合に備え、起動のたびに
                        // 保存期間を過ぎた操作ログを削除する。
                        OperationLogger.purgeExpired(context)
                    }
                    LaunchedEffect(Unit) {
                        // クラウド自動バックアップが有効なら、定期実行(CloudBackupWorker)が
                        // 確実に動いているか毎回確認する(WorkManager自体は再起動を越えて
                        // 永続化されるが、念のための保険)。
                        if (CloudBackupSettings.isEnabled(context) && CloudBackupSettings.getFolderUri(context) != null) {
                            CloudBackupScheduler.ensureScheduled(context)
                        }
                    }
                    DisposableEffect(lifecycleOwner) {
                        val observer = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_RESUME) {
                                exactAlarmPermissionGranted =
                                    ReminderScheduler.canScheduleExactAlarms(context)
                                val nowLocationPermissionGranted =
                                    LocationReminderManager.hasLocationPermission(context)
                                if (nowLocationPermissionGranted && !locationPermissionGranted) {
                                    // 権限が新たに許可された場合、権限不足でスキップされていた
                                    // 連続追跡サービス・定期取得ジョブの起動をまとめてやり直す。
                                    coroutineScope.launch { LocationReminderManager.reconcileAll(context) }
                                }
                                locationPermissionGranted = nowLocationPermissionGranted
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                    }
                    // タグ一覧はタスクのタイトル表示(先頭のタグ名)・詳細/編集ダイアログ等、画面の深い階層で
                    // 広く参照するため、引数でのバケツリレーではなくCompositionLocalで渡す。
                    CompositionLocalProvider(
                        LocalTaskTags provides tags,
                        LocalPostponeHighlightThreshold provides postponeHighlightThreshold,
                        LocalHolidays provides holidayData.holidays,
                        LocalChecklistTemplates provides ChecklistTemplateSupport(
                            templates = checklistTemplates,
                            onSave = taskViewModel::saveChecklistTemplate
                        )
                    ) {
                        CameraAttachmentHost(
                            retryRequest = capturedPhotoRetry,
                            onRetryConsumed = taskViewModel::consumeCapturedPhotoRetry,
                            onAddCapturedPhoto = taskViewModel::addCapturedPhoto
                        ) { onLaunchCamera ->
                            when (currentScreen) {
                                MainScreen.Tasks -> TaskScreen(
                                    tasks = tasks,
                                    allTasks = allTasks,
                                    lists = lists,
                                    selectedListId = selectedListId,
                                    onSelectList = taskViewModel::selectList,
                                    selectedTagId = selectedTagId,
                                    onSelectTag = taskViewModel::selectTag,
                                    showCompleted = showCompleted,
                                    onSetShowCompleted = taskViewModel::setShowCompleted,
                                    activeDisplayFilters = activeDisplayFilters,
                                    onToggleDisplayFilter = taskViewModel::toggleDisplayFilter,
                                    onAddTask = taskViewModel::addTask,
                                    onToggleDone = taskViewModel::toggleDone,
                                    onUpdateTask = taskViewModel::updateTask,
                                    onRescheduleTask = taskViewModel::rescheduleTask,
                                    onPostponeTask = taskViewModel::postponeTask,
                                    onDeleteTask = taskViewModel::deleteTask,
                                    onAddSubtask = taskViewModel::addSubtask,
                                    onToggleChecklistItem = taskViewModel::toggleChecklistItem,
                                    savedLocations = savedLocations,
                                    vibrationPatterns = vibrationPatterns,
                                    allAttachments = attachments,
                                    operationLogsForTaskGroup = taskViewModel::operationLogsForTaskGroup,
                                    onAddAttachment = taskViewModel::addAttachment,
                                    onLaunchCamera = onLaunchCamera,
                                    onDeleteAttachment = taskViewModel::deleteAttachment,
                                    showExactAlarmBanner = !exactAlarmPermissionGranted,
                                    onRequestExactAlarmPermission = {
                                        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                            data = Uri.parse("package:$packageName")
                                        }
                                        startActivity(intent)
                                    },
                                    locationPermissionGranted = locationPermissionGranted,
                                    onRequestLocationSettings = {
                                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                            data = Uri.fromParts("package", packageName, null)
                                        }
                                        startActivity(intent)
                                    },
                                    updateCheckResult = updateCheckResult,
                                    isDownloadingUpdate = isDownloadingUpdate,
                                    onDownloadUpdate = ::downloadAndInstallUpdate,
                                    onOpenSettings = { currentScreen = MainScreen.Settings },
                                    openTaskRequest = openTaskRequest,
                                    onOpenTaskRequestHandled = { openTaskRequest = null },
                                    showTaskListRequest = showTaskListRequest,
                                    onShowTaskListRequestHandled = { showTaskListRequest = null },
                                    modifier = Modifier.padding(innerPadding)
                                )
                                MainScreen.Settings -> SettingsScreen(
                                    lists = lists,
                                    onAddList = taskViewModel::addList,
                                    onRenameList = taskViewModel::renameList,
                                    onDeleteList = taskViewModel::deleteList,
                                    tags = tags,
                                    onAddTag = taskViewModel::addTag,
                                    onRenameTag = taskViewModel::renameTag,
                                    onSetTagColor = taskViewModel::setTagColor,
                                    onDeleteTag = taskViewModel::deleteTag,
                                    savedLocations = savedLocations,
                                    onAddSavedLocation = taskViewModel::addSavedLocation,
                                    onUpdateSavedLocation = taskViewModel::updateSavedLocation,
                                    onDeleteSavedLocation = taskViewModel::deleteSavedLocation,
                                    checklistTemplates = checklistTemplates,
                                    onSaveChecklistTemplate = taskViewModel::upsertChecklistTemplate,
                                    onDeleteChecklistTemplate = taskViewModel::deleteChecklistTemplate,
                                    vibrationPatterns = vibrationPatterns,
                                    onAddVibrationPattern = taskViewModel::addVibrationPattern,
                                    onUpdateVibrationPattern = taskViewModel::updateVibrationPattern,
                                    onDeleteVibrationPattern = taskViewModel::deleteVibrationPattern,
                                    onPreviewVibrationPattern = taskViewModel::previewVibrationPattern,
                                    allTasks = allTasks,
                                    notificationLogs = notificationLogs,
                                    locationUpdateLogs = locationUpdateLogs,
                                    locationTrackingIntervalMinutes = locationTrackingIntervalMinutes,
                                    onSetLocationTrackingIntervalMinutes = taskViewModel::setLocationTrackingIntervalMinutes,
                                    onSendTestNotification = {
                                        val scheduled = ReminderScheduler.scheduleTestNotification(context)
                                        OperationLogger.logAsync(
                                            context,
                                            OperationLogSource.APP,
                                            "テスト通知",
                                            if (scheduled) "送信予約" else "権限が無いため送信できず"
                                        )
                                        val message = if (scheduled) {
                                            "${ReminderScheduler.TEST_DELAY_SECONDS}秒後にテスト通知が届きます"
                                        } else {
                                            "「アラームとリマインダー」の権限が無いため送信できません"
                                        }
                                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                    },
                                    onExportRequested = {
                                        val zoned = ZonedDateTime.now()
                                        val fileName = "oboetotte_backup_%04d%02d%02d_%02d%02d%02d.zip".format(
                                            zoned.year, zoned.monthValue, zoned.dayOfMonth,
                                            zoned.hour, zoned.minute, zoned.second
                                        )
                                        exportBackupLauncher.launch(fileName)
                                    },
                                    onImportRequested = {
                                        // ZIP(添付あり)・旧形式のプレーンJSON(添付なし)の両方を受け付ける。
                                        // 実際の形式判定はBackupManager.import側でマジックナンバーを見て行う。
                                        importBackupLauncher.launch(arrayOf("*/*"))
                                    },
                                    cloudBackupEnabled = cloudBackupEnabled,
                                    onSetCloudBackupEnabled = taskViewModel::setCloudBackupEnabled,
                                    cloudBackupFolderUri = cloudBackupFolderUri,
                                    onSelectCloudBackupFolder = { selectCloudBackupFolderLauncher.launch(null) },
                                    cloudBackupRetentionCount = cloudBackupRetentionCount,
                                    onSetCloudBackupRetentionCount = taskViewModel::setCloudBackupRetentionCount,
                                    cloudBackupHour = cloudBackupHour,
                                    cloudBackupMinute = cloudBackupMinute,
                                    onSetCloudBackupTime = taskViewModel::setCloudBackupTime,
                                    dueTimePresets = dueTimePresets,
                                    onSetDueTimePreset = taskViewModel::setDueTimePreset,
                                    postponeHighlightThreshold = postponeHighlightThreshold,
                                    onSetPostponeHighlightThreshold = taskViewModel::setPostponeHighlightThreshold,
                                    compressImagesEnabled = compressImagesEnabled,
                                    onSetCompressImagesEnabled = taskViewModel::setCompressImagesEnabled,
                                    completedTaskCleanupEnabled = completedTaskCleanupEnabled,
                                    onSetCompletedTaskCleanupEnabled = taskViewModel::setCompletedTaskCleanupEnabled,
                                    completedTaskCleanupRetentionDays = completedTaskCleanupRetentionDays,
                                    onSetCompletedTaskCleanupRetentionDays = taskViewModel::setCompletedTaskCleanupRetentionDays,
                                    recentlyCompletedVisibleMinutes = recentlyCompletedVisibleMinutes,
                                    onSetRecentlyCompletedVisibleMinutes = taskViewModel::setRecentlyCompletedVisibleMinutes,
                                    noDueReviewEnabled = noDueReviewEnabled,
                                    onSetNoDueReviewEnabled = taskViewModel::setNoDueReviewEnabled,
                                    noDueReviewDayOfWeek = noDueReviewDayOfWeek,
                                    onSetNoDueReviewDayOfWeek = taskViewModel::setNoDueReviewDayOfWeek,
                                    noDueReviewHour = noDueReviewHour,
                                    noDueReviewMinute = noDueReviewMinute,
                                    onSetNoDueReviewTime = taskViewModel::setNoDueReviewTime,
                                    cloudBackupLastBackupAt = cloudBackupLastBackupAt,
                                    cloudBackupLastResult = cloudBackupLastResult,
                                    cloudBackupLastError = cloudBackupLastError,
                                    cloudBackupRunning = cloudBackupRunning,
                                    onExportAnonymizedRequested = {
                                        val zoned = ZonedDateTime.now()
                                        val fileName = "${AnonymizedBackup.MANUAL_FILE_PREFIX}%04d%02d%02d_%02d%02d%02d.json".format(
                                            zoned.year, zoned.monthValue, zoned.dayOfMonth,
                                            zoned.hour, zoned.minute, zoned.second
                                        )
                                        exportAnonymizedBackupLauncher.launch(fileName)
                                    },
                                    anonymizedBackupEnabled = anonymizedBackupEnabled,
                                    onSetAnonymizedBackupEnabled = taskViewModel::setAnonymizedBackupEnabled,
                                    anonymizedBackupLastAt = anonymizedBackupLastAt,
                                    anonymizedBackupLastResult = anonymizedBackupLastResult,
                                    anonymizedBackupLastError = anonymizedBackupLastError,
                                    onRunCloudBackupNow = {
                                        taskViewModel.runCloudBackupNow { success ->
                                            val message = if (success) "バックアップしました" else "バックアップに失敗しました"
                                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    updateCheckResult = updateCheckResult,
                                    updateLastCheckedAt = updateLastCheckedAt,
                                    isDownloadingUpdate = isDownloadingUpdate,
                                    onCheckForUpdate = {
                                        OperationLogger.logAsync(context, OperationLogSource.APP, "更新を確認")
                                        checkForUpdate()
                                    },
                                    onDownloadUpdate = ::downloadAndInstallUpdate,
                                    holidayData = holidayData,
                                    holidayRefreshing = holidayRefreshing,
                                    onRefreshHolidays = taskViewModel::refreshHolidays,
                                    calendarSyncState = calendarSyncState,
                                    loadWritableCalendars = taskViewModel::loadWritableCalendars,
                                    onCalendarSyncConsent = taskViewModel::setCalendarSyncConsentShown,
                                    onEnableCalendarSync = taskViewModel::enableCalendarSync,
                                    onDisableCalendarSync = taskViewModel::disableCalendarSync,
                                    onRetryCalendarSync = taskViewModel::retryCalendarSync,
                                    onOpenOperationLogs = { currentScreen = MainScreen.OperationLog },
                                    onBack = { currentScreen = MainScreen.Tasks },
                                    modifier = Modifier.padding(innerPadding)
                                )
                                MainScreen.OperationLog -> OperationLogScreen(
                                    logs = operationLogs,
                                    onClear = taskViewModel::clearOperationLogs,
                                    onBack = { currentScreen = MainScreen.Settings },
                                    modifier = Modifier.padding(innerPadding)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingOpenTaskId?.let { outState.putLong(STATE_PENDING_OPEN_TASK_ID, it) }
        outState.putBoolean(STATE_PENDING_NO_DUE_REVIEW, pendingNoDueReview)
    }

    override fun onResume() {
        super.onResume()
        // 強制停止・通知の権限変更等で消えていた常駐通知を表示し直す(表示中のものには触れない)。
        lifecycleScope.launch(Dispatchers.IO) { PersistentReminder.syncAll(applicationContext) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeOpenTaskIntent(intent)
        consumeNoDueReviewIntent(intent)
    }

    /**
     * [ACTION_NO_DUE_REVIEW]のIntentであれば[pendingNoDueReview]を立て、以降の再処理で同じ要求が
     * 繰り返されないようIntentのactionを外す。履歴(最近使ったアプリ)からの起動では処理しない
     * ([consumeOpenTaskIntent]と同じ考え方)。
     */
    private fun consumeNoDueReviewIntent(intent: Intent?) {
        if (intent == null || intent.action != ACTION_NO_DUE_REVIEW) return
        intent.action = null
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        pendingNoDueReview = true
    }

    /**
     * [ACTION_OPEN_TASK]+[EXTRA_OPEN_TASK_ID]のIntentであれば[pendingOpenTaskId]に積み、Intentからは
     * 取り除く(以降の再処理で同じ詳細ダイアログが再び開かないようにするため)。履歴(最近使ったアプリ)
     * からの起動では、当時のIntentがそのまま再配送されるため処理しない。[MainActivity]はランチャー用に
     * exportedのため、他アプリから偶然・意図的に送られたextraだけのIntentで動作しないようactionも確認する。
     */
    private fun consumeOpenTaskIntent(intent: Intent?) {
        if (intent == null || intent.action != ACTION_OPEN_TASK || !intent.hasExtra(EXTRA_OPEN_TASK_ID)) return
        val taskId = intent.getLongExtra(EXTRA_OPEN_TASK_ID, -1L)
        intent.removeExtra(EXTRA_OPEN_TASK_ID)
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        if (taskId <= 0L) return
        pendingOpenTaskId = taskId
    }

    companion object {
        const val EXTRA_OPEN_TASK_ID = "open_task_id"
        private const val STATE_PENDING_OPEN_TASK_ID = "pending_open_task_id"
        private const val STATE_PENDING_NO_DUE_REVIEW = "pending_no_due_review"

        /** 期限なしタスクの見直し通知のタップ用。[ACTION_OPEN_TASK]と同じく専用のactionで区別する。 */
        const val ACTION_NO_DUE_REVIEW = "com.toshi0907.oboetotte.action.NO_DUE_REVIEW"

        /**
         * 「期限なし」フィルタのみを適用したタスク一覧を表示した状態で[MainActivity]を起動するIntent
         * ([com.toshi0907.oboetotte.review.NoDueReviewReceiver]の通知タップ用)。
         */
        fun noDueReviewIntent(context: Context): Intent =
            Intent(context, MainActivity::class.java).apply {
                action = ACTION_NO_DUE_REVIEW
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            }

        /**
         * 他の`MainActivity`宛の`PendingIntent`(位置情報追跡・アップデート通知等。actionなし)と
         * リクエストコードが偶然一致しても同一の`PendingIntent`として`FLAG_UPDATE_CURRENT`で
         * extrasを上書きし合わないよう、専用のactionを付ける。
         */
        const val ACTION_OPEN_TASK = "com.toshi0907.oboetotte.action.OPEN_TASK"

        /**
         * タスク[taskId]の詳細ダイアログを開いた状態で[MainActivity]を起動するIntent。
         * `SINGLE_TOP`により、既に[MainActivity]が前面にある場合は作り直さず[onNewIntent]で受け取る。
         */
        fun openTaskIntent(context: Context, taskId: Long): Intent =
            Intent(context, MainActivity::class.java).apply {
                action = ACTION_OPEN_TASK
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_OPEN_TASK_ID, taskId)
            }
    }
}

private fun combineDateAndTime(dateMillisUtc: Long, hour: Int, minute: Int): Long {
    val localDate = Instant.ofEpochMilli(dateMillisUtc).atZone(ZoneId.of("UTC")).toLocalDate()
    return localDate.atTime(LocalTime.of(hour, minute))
        .atZone(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli()
}

// DatePickerの`initialSelectedDateMillis`はUTC 0時基準の値を期待するため、
// 端末のローカルタイムゾーンでの「今日」をそのままepoch millisにするとズレる。
private fun todayAsDatePickerMillis(): Long {
    return LocalDate.now(ZoneId.systemDefault())
        .atStartOfDay(ZoneId.of("UTC"))
        .toInstant()
        .toEpochMilli()
}

internal fun formatDueAt(millis: Long): String {
    val zoned = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    return "%04d/%02d/%02d %02d:%02d".format(
        zoned.year,
        zoned.monthValue,
        zoned.dayOfMonth,
        zoned.hour,
        zoned.minute
    )
}

/** 設定画面の「期限なしタスクの見直し」の曜日チップの並び(日曜始まり)。 */
private val NO_DUE_REVIEW_DAY_ORDER = listOf(
    DayOfWeek.SUNDAY,
    DayOfWeek.MONDAY,
    DayOfWeek.TUESDAY,
    DayOfWeek.WEDNESDAY,
    DayOfWeek.THURSDAY,
    DayOfWeek.FRIDAY,
    DayOfWeek.SATURDAY
)

private val WEEKDAY_LABELS = listOf(1 to "月", 2 to "火", 3 to "水", 4 to "木", 5 to "金", 6 to "土", 7 to "日")

/** タップ時点の現在時刻(epoch millis)から分数を加算した期限を返す。[DUE_QUICK_OPTIONS]用。 */
private fun addMinutes(minutes: Long): (Long) -> Long = { now -> now + minutes * 60_000 }

/** タップ時点の現在時刻(epoch millis)からカレンダー月単位で加算した期限を返す。[DUE_QUICK_OPTIONS]用。 */
private fun addMonths(months: Long): (Long) -> Long = { now ->
    Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).plusMonths(months).toInstant().toEpochMilli()
}

/**
 * [EditTaskDialog]の期限クイック選択チップ用。ラベルと、タップ時点の現在時刻(epoch millis)から
 * 期限(epoch millis)を計算する関数のペア。日・週は固定長のため分加算、月はカレンダー月単位で
 * 加算する([TaskCompletion.nextDueAt]の繰り返しタスクの月加算と同じ考え方)。
 */
private val DUE_QUICK_OPTIONS: List<Pair<String, (Long) -> Long>> = listOf(
    "5分後" to addMinutes(5),
    "15分後" to addMinutes(15),
    "30分後" to addMinutes(30),
    "1時間後" to addMinutes(60),
    "3時間後" to addMinutes(180),
    "6時間後" to addMinutes(360),
    "1日後" to addMinutes(1440),
    "1週間後" to addMinutes(10080),
    "1ヶ月後" to addMonths(1)
)

private fun radiusLabel(meters: Int): String =
    if (meters >= 1000) "${meters / 1000}km" else "${meters}m"

internal fun locationLabel(task: Task): String? {
    val name = task.locationName ?: return null
    val radius = task.radiusMeters ?: return null
    val timing = when {
        task.notifyOnArrival && task.notifyOnDeparture -> "到着/離脱"
        task.notifyOnArrival -> "到着時"
        task.notifyOnDeparture -> "離脱時"
        else -> return null
    }
    return "📍$name ${radiusLabel(radius)}・$timing"
}

internal fun repeatRuleLabel(task: Task): String? {
    val base = baseRepeatRuleLabel(task) ?: return null
    if (!RepeatRule.supportsSkip(task.repeatRule)) return base
    val suffix = buildList {
        if (task.skipHolidays) add("祝日休み")
        val start = RepeatRule.parseDate(task.pauseStartDate)
        val end = RepeatRule.parseDate(task.pauseEndDate)
        if (start != null && end != null) add("停止 ${formatShortDateWithDay(start)}〜${formatShortDateWithDay(end)}")
    }
    return if (suffix.isEmpty()) base else "$base・${suffix.joinToString("・")}"
}

private fun baseRepeatRuleLabel(task: Task): String? {
    val rule = task.repeatRule ?: return null
    return when (rule) {
        RepeatRule.DAILY -> "毎日"
        RepeatRule.WEEKLY -> "毎週"
        RepeatRule.WEEKLY_DAYS -> {
            val days = RepeatRule.parseDaysOfWeek(task.repeatDaysOfWeek)
            val labels = WEEKDAY_LABELS.filter { it.first in days }.joinToString("・") { it.second }
            "毎週($labels)"
        }
        RepeatRule.MONTHLY -> "毎月"
        RepeatRule.AFTER_COMPLETION -> "完了から${task.repeatIntervalDays ?: "?"}日後"
        RepeatRule.CUSTOM_DATES -> {
            // 現在の期限より後に残っている日付(今回分を除く)を表示する。
            val dueDate = task.dueAt?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }
            val rest = RepeatRule.parseDates(task.repeatDates).filter { dueDate == null || it > dueDate }
            val next = rest.firstOrNull()
            when {
                next == null -> "不定期(最終回)"
                rest.size == 1 -> "不定期(次: ${formatShortDateWithDay(next)})"
                else -> "不定期(次: ${formatShortDateWithDay(next)} ほか${rest.size - 1}件)"
            }
        }
        else -> rule
    }
}

private val REPEAT_RULE_OPTIONS = listOf(
    null to "なし",
    RepeatRule.DAILY to "毎日",
    RepeatRule.WEEKLY to "毎週",
    RepeatRule.WEEKLY_DAYS to "毎週(曜日)",
    RepeatRule.MONTHLY to "毎月",
    RepeatRule.AFTER_COMPLETION to "完了後",
    RepeatRule.CUSTOM_DATES to "不定期"
)

/** 「完了後に繰り返す」の日数入力を解釈する。範囲外・未入力ならnull。 */
private fun parseRepeatIntervalDays(input: String): Int? =
    input.toIntOrNull()?.takeIf { it in RepeatRule.INTERVAL_DAYS_RANGE }

private fun autoSnoozeLabel(task: Task): String? {
    val minutes = task.autoSnoozeMinutes ?: return null
    val label = ReminderScheduler.SNOOZE_OPTIONS.find { it.minutes == minutes }?.label ?: "${minutes}分後"
    return "オートスヌーズ: $label"
}

private fun vibrationPatternSummary(pattern: VibrationPattern): String =
    "オン${pattern.onMs}ms・オフ${pattern.offMs}ms・継続${pattern.durationMs}ms"

private val URL_SCHEME_PREFIX = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")

/**
 * スキーマ(http(s)://)が省略された入力(例: "example.com")でも通知から正しく開けるよう補う。
 * 共有機能からも利用するため公開。共有テキストは`Patterns.WEB_URL`(大文字小文字を区別せず、
 * rtsp等のスキームも許容)で判定しているため、スキーム自体は大文字小文字を問わず既存のものを
 * そのまま保持し、無い場合のみ`https://`を補う(例: "Http://example.com"を
 * "https://Http://example.com"にしてしまわないため)。
 */
fun normalizeUrl(input: String): String? {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) return null
    return if (URL_SCHEME_PREFIX.containsMatchIn(trimmed)) {
        trimmed
    } else {
        "https://$trimmed"
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TaskScreen(
    tasks: List<Task>,
    allTasks: List<Task>,
    lists: List<TaskList>,
    selectedListId: Long?,
    onSelectList: (Long?) -> Unit,
    selectedTagId: Long? = null,
    onSelectTag: (Long?) -> Unit = {},
    showCompleted: Boolean,
    onSetShowCompleted: (Boolean) -> Unit,
    activeDisplayFilters: Set<TaskDisplayFilter>,
    onToggleDisplayFilter: (TaskDisplayFilter) -> Unit,
    onAddTask: (title: String, onAdded: (Task) -> Unit) -> Unit,
    onToggleDone: (Task) -> Unit,
    onUpdateTask: (Task, TaskEdits) -> Unit,
    onDeleteTask: (Task) -> Unit,
    onAddSubtask: (Task, String) -> Unit,
    onToggleChecklistItem: (Task, Int, String) -> Unit = { _, _, _ -> },
    onRescheduleTask: (Task, RescheduleOption) -> Unit = { _, _ -> },
    onPostponeTask: (Task, PostponeOption) -> Unit = { _, _ -> },
    savedLocations: List<SavedLocation> = emptyList(),
    vibrationPatterns: List<VibrationPattern> = emptyList(),
    allAttachments: List<TaskAttachment> = emptyList(),
    operationLogsForTaskGroup: (Long) -> Flow<List<OperationLog>> = { flowOf(emptyList()) },
    onAddAttachment: (Task, Uri) -> Unit = { _, _ -> },
    onLaunchCamera: (Task) -> Unit = {},
    onDeleteAttachment: (TaskAttachment) -> Unit = {},
    showExactAlarmBanner: Boolean = false,
    onRequestExactAlarmPermission: () -> Unit = {},
    locationPermissionGranted: Boolean = true,
    onRequestLocationSettings: () -> Unit = {},
    updateCheckResult: AppUpdateChecker.Result? = null,
    isDownloadingUpdate: Boolean = false,
    onDownloadUpdate: (String) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    openTaskRequest: OpenTaskRequest? = null,
    onOpenTaskRequestHandled: () -> Unit = {},
    showTaskListRequest: ShowTaskListRequest? = null,
    onShowTaskListRequestHandled: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var input by remember { mutableStateOf("") }
    var viewingTask by remember { mutableStateOf<Task?>(null) }
    // 詳細ダイアログ(内部の編集ダイアログ・入れ子の詳細ダイアログを含む)を作り直すためのキー。
    // アプリ外からの要求([openTaskRequest])のたびに差し替え、表示中のダイアログを置き換える。
    var viewingTaskKey by remember { mutableStateOf<Any>(Unit) }
    // 追加ボタン(またはキーボードの確定キー)で登録した直後のタスク。登録完了後にその編集ダイアログを開く。
    var addedTask by remember { mutableStateOf<Task?>(null) }
    val addTaskAndEdit: () -> Unit = {
        onAddTask(input) { addedTask = it }
        input = ""
    }
    var deletingTask by remember { mutableStateOf<Task?>(null) }
    // 期日が翌日以降のタスクを完了しようとした際の確認ダイアログの対象。一覧・カレンダー・詳細・編集
    // ダイアログ(サブタスク表示を含む)のチェックボックスはすべてtoggleDoneWithConfirmationを経由する。
    // 画面回転等の再生成でダイアログが消えないよう、IDをrememberSaveableで保持してallTasksから引き当てる。
    var confirmingCompleteTaskId by rememberSaveable { mutableStateOf<Long?>(null) }
    val toggleDoneWithConfirmation: (Task) -> Unit = { task ->
        if (!task.isDone && isDueAfterToday(task.dueAt)) {
            confirmingCompleteTaskId = task.id
        } else {
            onToggleDone(task)
        }
    }
    // 一覧表示とカレンダー表示の切り替え(ドロワーの「表示」セクションで切り替える)。
    var showCalendar by rememberSaveable { mutableStateOf(false) }
    // リスト選択・表示フィルタ・表示切り替え・設定への遷移は、左上の☰ボタンで開くドロワーにまとめる。
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()
    val closeDrawer: () -> Unit = { drawerScope.launch { drawerState.close() } }
    val hasLocationTasks = allTasks.any {
        !it.isDone && it.latitude != null && it.longitude != null && it.radiusMeters != null &&
            (it.notifyOnArrival || it.notifyOnDeparture)
    }

    // ドロワーが開いている(開くアニメーション中・ドラッグ中を含む)間は、システムの「戻る」操作で
    // まずドロワーを閉じる。
    BackHandler(enabled = drawerState.isOpen || drawerState.targetValue == DrawerValue.Open) {
        closeDrawer()
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        // カレンダーは左右スワイプで月を移動するため、カレンダー表示中はスワイプでドロワーを
        // 開かない(☰ボタンからは開ける。開いた後はスワイプで閉じられる)。
        gesturesEnabled = drawerState.isOpen || !showCalendar,
        // ScaffoldのinnerPadding(modifier)は本体側にだけ適用する。ModalDrawerSheetは自前で
        // システムバーのinsetsを適用するため、ドロワー全体に掛けると二重に余白が付く。
        modifier = Modifier.fillMaxSize(),
        drawerContent = {
            TaskScreenDrawer(
                lists = lists,
                selectedListId = selectedListId,
                onSelectList = {
                    onSelectList(it)
                    closeDrawer()
                },
                tags = LocalTaskTags.current,
                selectedTagId = selectedTagId,
                onSelectTag = {
                    onSelectTag(it)
                    closeDrawer()
                },
                activeDisplayFilters = activeDisplayFilters,
                onToggleDisplayFilter = onToggleDisplayFilter,
                showCompleted = showCompleted,
                onSetShowCompleted = onSetShowCompleted,
                showCalendar = showCalendar,
                onSetShowCalendar = { showCalendar = it },
                onOpenSettings = {
                    closeDrawer()
                    onOpenSettings()
                }
            )
        }
    ) {
        Surface(modifier = modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                TaskScreenHeader(
                    lists = lists,
                    selectedListId = selectedListId,
                    tags = LocalTaskTags.current,
                    selectedTagId = selectedTagId,
                    activeDisplayFilters = activeDisplayFilters,
                    showCalendar = showCalendar,
                    onOpenDrawer = { drawerScope.launch { drawerState.open() } }
                )

                if (showExactAlarmBanner) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "リマインダー通知を正確な時刻に届けるには、「アラームとリマインダー」の権限が必要です。",
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            TextButton(onClick = onRequestExactAlarmPermission) {
                                Text("設定を開く")
                            }
                        }
                    }
                }

                if (hasLocationTasks && !locationPermissionGranted) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "位置による通知を届けるには、位置情報の権限(常に許可)が必要です。",
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            TextButton(onClick = onRequestLocationSettings) {
                                Text("設定を開く")
                            }
                        }
                    }
                }

                if (updateCheckResult is AppUpdateChecker.Result.UpdateAvailable) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "新しいバージョンが利用可能です。",
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            TextButton(
                                onClick = { onDownloadUpdate(updateCheckResult.downloadUrl) },
                                enabled = !isDownloadingUpdate
                            ) {
                                Text(if (isDownloadingUpdate) "ダウンロード中…" else "更新する")
                            }
                        }
                    }
                }

                // isOverdue/isDueTodayの判定基準となる「現在時刻」。タスク一覧を開いたままにしていても
                // 期限切れ・当日期限の色分け・「今日期限・期限切れ」フィルタが更新されるよう、
                // 1分おきに再コンポーズをトリガーする(カレンダー表示の「今日」の判定にも使う)。
                val nowMillis by produceState(initialValue = System.currentTimeMillis()) {
                    while (true) {
                        delay(60_000L)
                        value = System.currentTimeMillis()
                    }
                }

                if (showCalendar) {
                    TaskCalendar(
                        tasks = allTasks,
                        selectedListId = selectedListId,
                        selectedTagId = selectedTagId,
                        nowMillis = nowMillis,
                        onViewTask = { viewingTask = it },
                        modifier = Modifier
                            .weight(1f)
                            .padding(top = 8.dp)
                    )
                }
                if (!showCalendar) Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp)
                ) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.weight(1f),
                        label = { Text("タスクを入力") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { addTaskAndEdit() })
                    )
                    Button(
                        onClick = addTaskAndEdit,
                        modifier = Modifier.padding(start = 8.dp)
                    ) {
                        Text("追加")
                    }
                }

                // 表示フィルタはトップレベルのタスクにのみ適用する(selectedListId/showCompletedと同じ考え方)。
                // 合致したトップレベルタスクは、そのサブタスクツリーごとそのまま表示する。
                val displayedTasks = if (activeDisplayFilters.isEmpty()) {
                    tasks
                } else {
                    tasks.filter { task ->
                        activeDisplayFilters.any { filter -> filter.matches(task, nowMillis) }
                    }
                }

                if (!showCalendar) LazyColumn {
                    items(displayedTasks, key = { it.id }) { task ->
                        TaskTreeRow(
                            task = task,
                            allTasks = allTasks,
                            depth = 0,
                            nowMillis = nowMillis,
                            onToggleDone = toggleDoneWithConfirmation,
                            onViewTask = { viewingTask = it },
                            onDeleteTask = { deletingTask = it }
                        )
                    }
                }
            }
        }
    }

    // 通知・ウィジェットのタップ等、アプリ外からの要求でタスクの詳細ダイアログを開く。
    // 表示中の他のダイアログ(編集中の内容を含む)は破棄して置き換える。
    LaunchedEffect(openTaskRequest) {
        val request = openTaskRequest ?: return@LaunchedEffect
        addedTask = null
        deletingTask = null
        confirmingCompleteTaskId = null
        viewingTask = request.task
        viewingTaskKey = request
        // snapToの途中でキャンセルされても要求が消費されず残り続ける(画面復帰時に再度開く)ことがないよう、
        // 消費の通知はfinallyで必ず行う。
        try {
            drawerState.snapTo(DrawerValue.Closed)
        } finally {
            onOpenTaskRequestHandled()
        }
    }

    // 期限なしタスクの見直し通知のタップ等、アプリ外からの要求で一覧表示に戻す。表示中のダイアログ・
    // カレンダー表示・ドロワーを閉じ、(呼び出し元で絞り込み済みの)タスク一覧を見せる。
    LaunchedEffect(showTaskListRequest) {
        if (showTaskListRequest == null) return@LaunchedEffect
        addedTask = null
        deletingTask = null
        confirmingCompleteTaskId = null
        viewingTask = null
        showCalendar = false
        try {
            drawerState.snapTo(DrawerValue.Closed)
        } finally {
            onShowTaskListRequestHandled()
        }
    }

    viewingTask?.let { task ->
        key(viewingTaskKey) {
            TaskDetailDialog(
                task = task,
                allTasks = allTasks,
                lists = lists,
                savedLocations = savedLocations,
                vibrationPatterns = vibrationPatterns,
                allAttachments = allAttachments,
                operationLogsForTaskGroup = operationLogsForTaskGroup,
                onToggleDone = toggleDoneWithConfirmation,
                onUpdateTask = onUpdateTask,
                onAddSubtask = onAddSubtask,
                onToggleChecklistItem = onToggleChecklistItem,
                onRescheduleTask = onRescheduleTask,
                onPostponeTask = onPostponeTask,
                onAddAttachment = onAddAttachment,
                onLaunchCamera = onLaunchCamera,
                onDeleteAttachment = onDeleteAttachment,
                onDismiss = { viewingTask = null }
            )
        }
    }

    // 追加直後の編集ダイアログ。キャンセルしてもタスク自体は登録済みのまま残る。
    addedTask?.let { task ->
        EditTaskDialog(
            task = allTasks.find { it.id == task.id } ?: task,
            allTasks = allTasks,
            lists = lists,
            savedLocations = savedLocations,
            vibrationPatterns = vibrationPatterns,
            allAttachments = allAttachments,
            onConfirm = { t, edits ->
                onUpdateTask(t, edits)
                addedTask = null
            },
            onAddSubtask = onAddSubtask,
            onToggleDone = toggleDoneWithConfirmation,
            onAddAttachment = onAddAttachment,
            onLaunchCamera = onLaunchCamera,
            onDeleteAttachment = onDeleteAttachment,
            onDismiss = { addedTask = null }
        )
    }

    deletingTask?.let { task ->
        DeleteTaskDialog(
            task = task,
            onConfirm = {
                onDeleteTask(task)
                deletingTask = null
            },
            onDismiss = { deletingTask = null }
        )
    }

    // 削除済み・完了済み(別経路で完了された)になった場合は確認ダイアログ自体を出さない。
    confirmingCompleteTaskId?.let { id -> allTasks.find { it.id == id && !it.isDone } }?.let { task ->
        AlertDialog(
            onDismissRequest = { confirmingCompleteTaskId = null },
            title = { Text("タスクを完了") },
            text = {
                Text("「${task.title}」\n" + futureDueConfirmationMessage(task.dueAt ?: 0L))
            },
            confirmButton = {
                TextButton(onClick = {
                    onToggleDone(task)
                    confirmingCompleteTaskId = null
                }) {
                    Text("完了にする")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmingCompleteTaskId = null }) {
                    Text("キャンセル")
                }
            }
        )
    }
}

/**
 * タグの一覧。[MainActivity]の`setContent`で[TaskViewModel.tags]を提供する。タスクのタイトル先頭の
 * タグ名表示や、詳細・編集ダイアログでのタグ表示・選択に使う(プレビュー等で未提供の場合は空)。
 */
val LocalTaskTags = compositionLocalOf<List<TaskTag>> { emptyList() }

/** 先送り回数を強調表示する閾値(設定画面で変更。一覧の行・詳細画面で参照するためCompositionLocalで渡す)。 */
val LocalPostponeHighlightThreshold = compositionLocalOf { PostponeCountSettings.DEFAULT_HIGHLIGHT_THRESHOLD }

/**
 * 先送り回数「↷N」(0回なら何も表示しない)。閾値([LocalPostponeHighlightThreshold])以上ならエラー色・太字で強調する。
 * 未完了のタスクのみ強調し、完了済みは通常の補助色で表示する。
 */
@Composable
fun PostponeCountText(task: Task, style: TextStyle = MaterialTheme.typography.bodySmall) {
    val label = task.postponeCountLabel() ?: return
    val highlighted = !task.isDone && task.isPostponeHighlighted(LocalPostponeHighlightThreshold.current)
    Text(
        text = label,
        style = style,
        color = if (highlighted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = if (highlighted) FontWeight.Bold else null
    )
}

/** チェックリストのテンプレート一覧と、編集画面の「テンプレートとして保存」の処理([TaskViewModel.saveChecklistTemplate])。 */
data class ChecklistTemplateSupport(
    val templates: List<ChecklistTemplate> = emptyList(),
    val onSave: (
        name: String,
        items: List<ChecklistItem>,
        overwrite: Boolean,
        onResult: (ChecklistTemplateSaveResult) -> Unit
    ) -> Unit = { _, _, _, _ -> }
)

/**
 * [EditTaskDialog]から参照するチェックリストのテンプレート。[EditTaskDialog]は複数の画面から開かれるため、
 * タグと同様に引数のバケツリレーではなくCompositionLocalで渡す(未提供の場合はテンプレート無し)。
 */
val LocalChecklistTemplates = compositionLocalOf { ChecklistTemplateSupport() }

/**
 * キャッシュ済みの日本の祝日([TaskViewModel.holidayData])。カレンダー表示の将来の予定で、
 * 祝日スキップが有効な繰り返しの回を飛ばすのに使う(未提供・未取得の場合は空)。
 */
val LocalHolidays = compositionLocalOf<Set<LocalDate>> { emptySet() }

/** 表示フィルタのメイン画面上での表示名。 */
internal val TaskDisplayFilter.label: String
    get() = when (this) {
        TaskDisplayFilter.HAS_URL -> "リンクを含む"
        TaskDisplayFilter.DUE_TODAY_OR_OVERDUE -> "今日期限・期限切れ"
        TaskDisplayFilter.NO_DUE -> "期限なし"
    }

/**
 * [TaskScreen]上部のヘッダー。☰ボタン(ドロワーを開く)と、ドロワーに隠れている絞り込み状態
 * (選択中のリスト名・有効な表示フィルタ)を表示する。
 */
@Composable
private fun TaskScreenHeader(
    lists: List<TaskList>,
    selectedListId: Long?,
    tags: List<TaskTag>,
    selectedTagId: Long?,
    activeDisplayFilters: Set<TaskDisplayFilter>,
    showCalendar: Boolean,
    onOpenDrawer: () -> Unit
) {
    val selectedListName = when (selectedListId) {
        null -> "すべて"
        TaskViewModel.UNASSIGNED_LIST_ID -> "リスト未登録"
        else -> lists.find { it.id == selectedListId }?.name ?: "すべて"
    }
    // タグで絞り込み中の場合のみ、リスト名の下に表示する(「すべて」の場合は出さない)。
    val selectedTagName = when (selectedTagId) {
        null -> null
        TaskViewModel.UNASSIGNED_TAG_ID -> "タグなし"
        else -> tags.find { it.id == selectedTagId }?.name
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onOpenDrawer,
            modifier = Modifier.semantics { contentDescription = "メニューを開く" }
        ) {
            Text(text = "☰", style = MaterialTheme.typography.titleLarge)
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp)
        ) {
            Text(
                text = selectedListName,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (selectedTagName != null) {
                Text(
                    text = "🏷 $selectedTagName",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            // 表示フィルタはカレンダー表示には適用しないため、カレンダー表示中は出さない。
            if (!showCalendar && activeDisplayFilters.isNotEmpty()) {
                Text(
                    text = "🔍 " + TaskDisplayFilter.entries
                        .filter { it in activeDisplayFilters }
                        .joinToString("・") { it.label },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (showCalendar) {
            Text(
                text = "📅 カレンダー",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * [TaskScreen]の☰ボタンで開くドロワーの中身。リスト選択(単一選択)・タグ選択(単一選択)・表示フィルタ(複数選択)・
 * 表示切り替え(完了済みの表示/カレンダー表示)・設定画面への遷移をまとめる。
 */
@Composable
private fun TaskScreenDrawer(
    lists: List<TaskList>,
    selectedListId: Long?,
    onSelectList: (Long?) -> Unit,
    tags: List<TaskTag>,
    selectedTagId: Long?,
    onSelectTag: (Long?) -> Unit,
    activeDisplayFilters: Set<TaskDisplayFilter>,
    onToggleDisplayFilter: (TaskDisplayFilter) -> Unit,
    showCompleted: Boolean,
    onSetShowCompleted: (Boolean) -> Unit,
    showCalendar: Boolean,
    onSetShowCalendar: (Boolean) -> Unit,
    onOpenSettings: () -> Unit
) {
    ModalDrawerSheet {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(vertical = 16.dp)
        ) {
            Text(
                text = "Oboetotte",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
            )

            DrawerSectionLabel("リスト")
            DrawerRadioRow("すべて", selectedListId == null) { onSelectList(null) }
            DrawerRadioRow("リスト未登録", selectedListId == TaskViewModel.UNASSIGNED_LIST_ID) {
                onSelectList(TaskViewModel.UNASSIGNED_LIST_ID)
            }
            lists.forEach { list ->
                DrawerRadioRow(list.name, selectedListId == list.id) { onSelectList(list.id) }
            }

            // タグの絞り込み(単一選択)。リストの絞り込みとはAND条件で併用する。
            HorizontalDivider(modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            DrawerSectionLabel("タグ")
            DrawerRadioRow("すべて", selectedTagId == null) { onSelectTag(null) }
            DrawerRadioRow("タグなし", selectedTagId == TaskViewModel.UNASSIGNED_TAG_ID) {
                onSelectTag(TaskViewModel.UNASSIGNED_TAG_ID)
            }
            tags.forEach { tag ->
                DrawerRadioRow(tag.name, selectedTagId == tag.id) { onSelectTag(tag.id) }
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            // 表示フィルタ・完了済みの表示はカレンダー表示には適用しないため、カレンダー表示中は無効化する。
            DrawerSectionLabel(if (showCalendar) "フィルタ(カレンダー表示中は無効)" else "フィルタ")
            TaskDisplayFilter.entries.forEach { filter ->
                DrawerCheckboxRow(
                    label = filter.label,
                    checked = filter in activeDisplayFilters,
                    enabled = !showCalendar,
                    onToggle = { onToggleDisplayFilter(filter) }
                )
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            DrawerSectionLabel("表示")
            DrawerSwitchRow(
                label = "完了済みを表示",
                checked = showCompleted,
                enabled = !showCalendar,
                onCheckedChange = onSetShowCompleted
            )
            DrawerSwitchRow(
                label = "📅 カレンダー表示",
                checked = showCalendar,
                onCheckedChange = onSetShowCalendar
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            NavigationDrawerItem(
                label = { Text("⚙ 設定") },
                selected = false,
                onClick = onOpenSettings,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
        }
    }
}

@Composable
private fun DrawerSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
    )
}

@Composable
private fun DrawerRadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(12.dp))
        Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DrawerCheckboxRow(label: String, checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.padding(12.dp))
        Text(
            text = label,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            }
        )
    }
}

@Composable
private fun DrawerSwitchRow(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            }
        )
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** 未完了かつ期限([Task.dueAt])が[nowMillis]より過去のタスクか。 */
fun Task.isOverdue(nowMillis: Long): Boolean =
    dueAt != null && !isDone && dueAt < nowMillis

/** 未完了・期限切れではなく、かつ期限が[nowMillis]と同じ日(端末のタイムゾーン基準)のタスクか。 */
fun Task.isDueToday(nowMillis: Long): Boolean =
    dueAt != null && !isDone && !isOverdue(nowMillis) &&
        Instant.ofEpochMilli(dueAt).atZone(ZoneId.systemDefault()).toLocalDate() ==
            Instant.ofEpochMilli(nowMillis).atZone(ZoneId.systemDefault()).toLocalDate()

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TaskTreeRow(
    task: Task,
    allTasks: List<Task>,
    depth: Int,
    nowMillis: Long,
    onToggleDone: (Task) -> Unit,
    onViewTask: (Task) -> Unit,
    onDeleteTask: (Task) -> Unit
) {
    val children = allTasks.filter { it.parentTaskId == task.id }
    val isOverdue = task.isOverdue(nowMillis)
    val isDueToday = task.isDueToday(nowMillis)

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = { onViewTask(task) },
                    onLongClick = { onDeleteTask(task) }
                )
                .padding(start = (depth * 20).dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 一覧に多くの項目を表示できるよう、行の上下余白を無くしチェックボックスの最小タップ領域
            // (既定48dp)も縮めて行間を詰める。
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 32.dp) {
                Checkbox(
                    checked = task.isDone,
                    onCheckedChange = { onToggleDone(task) }
                )
            }
            Column {
                Text(
                    // タイトルの先頭に付与されたタグ名を表示する(例: `[太郎] 買い物`。タグ名にはタグの色を付ける)。
                    text = taskTitleText(task),
                    textDecoration = if (task.isDone) TextDecoration.LineThrough else null,
                    color = if (task.isDone) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
                if (task.dueAt != null || task.repeatRule != null || locationLabel(task) != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        // 先送り回数「↷N」は期限の行の末尾に表示する(期限の色とは別に、閾値以上なら強調)。
                        val dueText = listOfNotNull(
                            task.dueAt?.let { formatDueAt(it) },
                            repeatRuleLabel(task),
                            locationLabel(task)
                        ).joinToString(" ・ ")
                        if (dueText.isNotEmpty()) {
                            Text(
                                text = dueText,
                                style = MaterialTheme.typography.bodySmall,
                                color = when {
                                    isOverdue -> MaterialTheme.colorScheme.error
                                    isDueToday -> if (isSystemInDarkTheme()) Green80 else Green40
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                        PostponeCountText(task)
                    }
                }
                if (children.isNotEmpty()) {
                    Text(
                        text = "${children.count { it.isDone }}/${children.size}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ChecklistProgressText(task)
            }
        }
        children.forEach { child ->
            TaskTreeRow(
                task = child,
                allTasks = allTasks,
                depth = depth + 1,
                nowMillis = nowMillis,
                onToggleDone = onToggleDone,
                onViewTask = onViewTask,
                onDeleteTask = onDeleteTask
            )
        }
    }
}

/** チェックリストがあれば一覧の行に「☑ 完了数/全体数」を表示する([TaskTreeRow]・[SubtaskTreeRow]共通)。 */
@Composable
private fun ChecklistProgressText(task: Task) {
    val items = remember(task.checklist) { Checklist.parse(task.checklist) }
    if (items.isNotEmpty()) {
        Text(
            text = "☑ ${items.count { it.checked }}/${items.size}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** [EditTaskDialog]での編集中のチェックリスト項目。並べ替え・削除時に入力欄の状態が別の項目へ移らないよう、[key]で識別する。 */
private data class EditingChecklistItem(val key: Int, val item: ChecklistItem)

/**
 * [url]を`ACTION_VIEW`で開く。スキームは小文字に正規化する(`HTTPS://`等だとブラウザの
 * intent-filterにマッチしないため)。開けるアプリが無ければトーストを表示する。
 */
private fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url).normalizeScheme()))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "開けるアプリが見つかりません", Toast.LENGTH_SHORT).show()
    }
}

/**
 * メモ本文を表示する。本文中の`http://`/`https://`のURL([findMemoUrlRanges])はリンク色+下線で
 * 表示しタップでブラウザ等を開く。[SelectionContainer]で囲んでいるため長押しで範囲選択・コピーもできる。
 */
@Composable
private fun LinkifiedMemoText(memo: String) {
    val context = LocalContext.current
    val linkStyles = TextLinkStyles(
        style = SpanStyle(
            color = MaterialTheme.colorScheme.primary,
            textDecoration = TextDecoration.Underline
        )
    )
    val annotated = remember(memo, linkStyles, context) {
        buildAnnotatedString {
            var last = 0
            findMemoUrlRanges(memo).forEach { range ->
                append(memo.substring(last, range.first))
                val url = memo.substring(range)
                withLink(
                    LinkAnnotation.Clickable(tag = url, styles = linkStyles) { openUrl(context, url) }
                ) {
                    append(url)
                }
                last = range.last + 1
            }
            append(memo.substring(last))
        }
    }
    SelectionContainer {
        Text(text = annotated)
    }
}

/**
 * タスク行タップで最初に開く読み取り専用の確認ダイアログ。[EditTaskDialog]と同じ項目
 * (タイトル・リスト・期限・繰り返し・位置情報・URL・メモ・添付ファイル・サブタスク一覧)を
 * すべて表示するが、値を書き換える操作は上部の「編集」ボタンから[EditTaskDialog]を開いた
 * 先でのみ行う(添付ファイルの追加・削除、サブタスクの追加もここには置かない)。チェックボックスに
 * よる完了/未完了の切り替えと添付ファイルを開く操作は、一覧行と同様にここでも直接行える。
 * サブタスク行をタップすると、そのサブタスクの[TaskDetailDialog]がこの上に重ねて開く
 * ([EditTaskDialog]の`nestedTask`と同じ、自分自身を再帰的に呼び出す入れ子構造)。
 * 表示中に編集が保存されても`task`引数自体は古いスナップショットのままなので、
 * 常に`allTasks`から最新の値(`current`)を探し直して表示する。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskDetailDialog(
    task: Task,
    allTasks: List<Task>,
    lists: List<TaskList> = emptyList(),
    savedLocations: List<SavedLocation> = emptyList(),
    vibrationPatterns: List<VibrationPattern> = emptyList(),
    allAttachments: List<TaskAttachment> = emptyList(),
    operationLogsForTaskGroup: (Long) -> Flow<List<OperationLog>> = { flowOf(emptyList()) },
    onToggleDone: (Task) -> Unit,
    onUpdateTask: (Task, TaskEdits) -> Unit,
    onAddSubtask: (Task, String) -> Unit,
    onToggleChecklistItem: (Task, Int, String) -> Unit = { _, _, _ -> },
    onRescheduleTask: (Task, RescheduleOption) -> Unit = { _, _ -> },
    onPostponeTask: (Task, PostponeOption) -> Unit = { _, _ -> },
    onAddAttachment: (Task, Uri) -> Unit = { _, _ -> },
    onLaunchCamera: (Task) -> Unit = {},
    onDeleteAttachment: (TaskAttachment) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val current = allTasks.find { it.id == task.id } ?: task
    // 延期ボタンの有効判定の基準時刻。開いたまま設定の夜の時刻を過ぎた場合にも「今夜」が無効化されるよう1分おきに更新する。
    val nowMillis by produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            delay(60_000L)
            value = System.currentTimeMillis()
        }
    }
    // 延期ボタンの時刻(設定画面「期限のクイック選択」)。ダイアログを開いた時点で読み込む(EditTaskDialogと同じ)。
    val dueTimePresets = remember { DueTimePresetSettings.getAll(context) }
    var editing by remember(task.id) { mutableStateOf(false) }
    var nestedViewTask by remember { mutableStateOf<Task?>(null) }
    // 全画面ビューアで表示中の添付ファイルと、開いたときのPDFのページ番号(画像は0)
    var viewerTarget by remember { mutableStateOf<Pair<TaskAttachment, Int>?>(null) }
    // 操作ログは初期状態では折りたたみ、見出しのタップで展開する。
    var showOperationLogs by remember(task.id) { mutableStateOf(false) }
    val subtasks = allTasks.filter { it.parentTaskId == current.id }
    val attachments = allAttachments.filter { it.taskId == current.attachmentGroupId() }
    // 繰り返しタスクはシリーズ全体(attachmentGroupIdが共通)の操作ログを表示する。サブタスクへの
    // 操作はそのサブタスク自身の詳細にのみ表示する(サブタスク追加は親タスクへの操作として記録)。
    val taskGroupId = current.attachmentGroupId()
    val taskOperationLogs by remember(taskGroupId) { operationLogsForTaskGroup(taskGroupId) }
        .collectAsState(initial = emptyList())
    val listName = lists.find { it.id == current.listId }?.name
    val tagIdSet = TaskTags.parse(current.tagIds).toSet()
    val tagNames = LocalTaskTags.current.filter { it.id in tagIdSet }.map { it.name }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("タスクの詳細")
                TextButton(onClick = { editing = true }) {
                    Text("編集")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Checkbox(
                        checked = current.isDone,
                        onCheckedChange = { onToggleDone(current) }
                    )
                    Text(
                        text = current.title,
                        style = MaterialTheme.typography.titleMedium,
                        textDecoration = if (current.isDone) TextDecoration.LineThrough else null
                    )
                }
                if (listName != null) {
                    Text(text = "リスト: $listName", style = MaterialTheme.typography.bodyMedium)
                }
                if (tagNames.isNotEmpty()) {
                    Text(text = "タグ: ${tagNames.joinToString("、")}", style = MaterialTheme.typography.bodyMedium)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = current.dueAt?.let { formatDueAt(it) } ?: "期限なし",
                        // 大きな文字サイズでも「↷N」の幅を残す。
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    // 先送り回数「↷N」(0回は非表示。docs/architecture/postpone-count.md)。
                    PostponeCountText(current, style = MaterialTheme.typography.bodyMedium)
                }
                // 未完了で期限のあるタスク(不定期以外)には、期限切れかどうかに関わらずワンタップ延期
                // (「今夜」「明日の朝」、タップ時点基準)と、元の期限の日付を後ろへずらすリスケボタン
                // (時刻は元のまま)を表示する(docs/architecture/task-reschedule.md)。
                if (!current.isDone && current.canReschedule()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        PostponeOption.entries.forEach { option ->
                            OutlinedButton(
                                onClick = { onPostponeTask(current, option) },
                                // 「今夜」は設定の夜の時刻を過ぎたら、また延期先が現在の期限以前(前倒し)になる
                                // 場合は選べない(nowMillisは1分おきに更新)。
                                enabled = option.targetAt(nowMillis, dueTimePresets, current.dueAt) != null,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(text = option.label, maxLines = 1)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        RescheduleOption.entries.forEach { option ->
                            OutlinedButton(
                                onClick = { onRescheduleTask(current, option) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(text = option.label, maxLines = 1)
                            }
                        }
                    }
                }
                repeatRuleLabel(current)?.let { Text(text = "繰り返し: $it") }
                if (current.notifyOnlyMode) {
                    Text(text = "通知のみタスク(通知表示で自動完了・スヌーズ不可)")
                }
                if (PersistentReminder.isEnabled(current)) {
                    Text(text = "通知方法: 常駐(完了するまで表示)")
                }
                autoSnoozeLabel(current)?.let { Text(text = it) }
                current.vibrationPatternId?.let { patternId ->
                    val pattern = vibrationPatterns.find { it.id == patternId }
                    if (pattern != null) {
                        Text(text = "バイブレーション: ${pattern.name}(${vibrationPatternSummary(pattern)})")
                    }
                }
                locationLabel(current)?.let { Text(text = it) }
                current.url?.let { url ->
                    Text(
                        text = url,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { openUrl(context, url) }
                    )
                }
                if (!current.memo.isNullOrBlank()) {
                    Text(text = "メモ", style = MaterialTheme.typography.titleSmall)
                    LinkifiedMemoText(memo = current.memo)
                }
                val checklistItems = remember(current.checklist) { Checklist.parse(current.checklist) }
                if (checklistItems.isNotEmpty()) {
                    Text(
                        text = "チェックリスト(${checklistItems.count { it.checked }}/${checklistItems.size})",
                        style = MaterialTheme.typography.titleSmall
                    )
                    checklistItems.forEachIndexed { index, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleChecklistItem(current, index, item.text) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = item.checked,
                                onCheckedChange = { onToggleChecklistItem(current, index, item.text) }
                            )
                            Text(
                                text = item.text,
                                style = MaterialTheme.typography.bodyMedium,
                                textDecoration = if (item.checked) TextDecoration.LineThrough else null,
                                color = if (item.checked) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                }
                if (attachments.isNotEmpty()) {
                    Text(text = "添付ファイル", style = MaterialTheme.typography.titleSmall)
                    attachments.forEach { attachment ->
                        AttachmentRow(
                            attachment = attachment,
                            onOpen = {
                                try {
                                    context.startActivity(AttachmentStorage.openIntent(context, attachment))
                                } catch (e: ActivityNotFoundException) {
                                    Toast.makeText(context, "開けるアプリが見つかりません", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onDelete = {},
                            showDelete = false
                        )
                        AttachmentPreview(
                            attachment = attachment,
                            onOpenViewer = { page -> viewerTarget = attachment to page }
                        )
                    }
                }
                if (subtasks.isNotEmpty()) {
                    Text(text = "サブタスク", style = MaterialTheme.typography.titleSmall)
                    subtasks.forEach { subtask ->
                        SubtaskTreeRow(
                            task = subtask,
                            allTasks = allTasks,
                            depth = 0,
                            onToggleDone = onToggleDone,
                            onOpenTask = { nestedViewTask = it }
                        )
                    }
                }
                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showOperationLogs = !showOperationLogs }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "操作ログ(${taskOperationLogs.size}件)",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    Text(text = if (showOperationLogs) "▲" else "▼")
                }
                if (showOperationLogs) {
                    if (taskOperationLogs.isEmpty()) {
                        Text(
                            text = "このタスクの操作ログはありません",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        taskOperationLogs.forEach { log ->
                            OperationLogRow(log)
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("閉じる")
            }
        }
    )

    viewerTarget?.let { (attachment, page) ->
        AttachmentViewerDialog(
            attachment = attachment,
            initialPage = page,
            onDismiss = { viewerTarget = null }
        )
    }

    if (editing) {
        EditTaskDialog(
            task = current,
            allTasks = allTasks,
            lists = lists,
            savedLocations = savedLocations,
            vibrationPatterns = vibrationPatterns,
            allAttachments = allAttachments,
            onConfirm = { t, edits ->
                onUpdateTask(t, edits)
                editing = false
            },
            onAddSubtask = onAddSubtask,
            onToggleDone = onToggleDone,
            onAddAttachment = onAddAttachment,
            onLaunchCamera = onLaunchCamera,
            onDeleteAttachment = onDeleteAttachment,
            onDismiss = { editing = false }
        )
    }

    nestedViewTask?.let { nested ->
        TaskDetailDialog(
            task = nested,
            allTasks = allTasks,
            lists = lists,
            savedLocations = savedLocations,
            vibrationPatterns = vibrationPatterns,
            allAttachments = allAttachments,
            operationLogsForTaskGroup = operationLogsForTaskGroup,
            onToggleDone = onToggleDone,
            onUpdateTask = onUpdateTask,
            onAddSubtask = onAddSubtask,
            onToggleChecklistItem = onToggleChecklistItem,
            onRescheduleTask = onRescheduleTask,
            onPostponeTask = onPostponeTask,
            onAddAttachment = onAddAttachment,
            onLaunchCamera = onLaunchCamera,
            onDeleteAttachment = onDeleteAttachment,
            onDismiss = { nestedViewTask = null }
        )
    }
}

/**
 * メイン画面(タスク一覧)を置き換える形で表示する設定用の全画面。ナビゲーション用のライブラリは
 * 導入せず、[MainActivity]側の`currentScreen`状態で[TaskScreen]とどちらを描画するか切り替える
 * だけのシンプルな構成。[BackHandler]でシステムの「戻る」操作もタスク一覧への復帰として扱う。
 * リスト編集・場所編集・テスト通知・位置情報デバッグなど、以前メイン画面のチップに散らばっていた
 * 補助的な操作をここに集約している。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    lists: List<TaskList>,
    onAddList: (String) -> Unit,
    onRenameList: (TaskList, String) -> Unit,
    onDeleteList: (TaskList) -> Unit,
    tags: List<TaskTag> = emptyList(),
    onAddTag: (String) -> Unit = {},
    onRenameTag: (TaskTag, String) -> Unit = { _, _ -> },
    onSetTagColor: (TaskTag, String?) -> Unit = { _, _ -> },
    onDeleteTag: (TaskTag) -> Unit = {},
    savedLocations: List<SavedLocation>,
    onAddSavedLocation: (String, Double, Double, Int) -> Unit,
    onUpdateSavedLocation: (SavedLocation, String, Int) -> Unit,
    onDeleteSavedLocation: (SavedLocation) -> Unit,
    checklistTemplates: List<ChecklistTemplate> = emptyList(),
    onSaveChecklistTemplate: (
        ChecklistTemplate?,
        String,
        List<ChecklistItem>,
        (ChecklistTemplateSaveResult) -> Unit
    ) -> Unit = { _, _, _, _ -> },
    onDeleteChecklistTemplate: (ChecklistTemplate) -> Unit = {},
    vibrationPatterns: List<VibrationPattern> = emptyList(),
    onAddVibrationPattern: (String, Long, Long, Long) -> Unit = { _, _, _, _ -> },
    onUpdateVibrationPattern: (VibrationPattern, String, Long, Long, Long) -> Unit = { _, _, _, _, _ -> },
    onDeleteVibrationPattern: (VibrationPattern) -> Unit = {},
    onPreviewVibrationPattern: (Long, Long, Long) -> Unit = { _, _, _ -> },
    allTasks: List<Task>,
    notificationLogs: List<NotificationLog> = emptyList(),
    locationUpdateLogs: List<LocationUpdateLog> = emptyList(),
    locationTrackingIntervalMinutes: Int = LocationTrackingSettings.DEFAULT_INTERVAL_MINUTES,
    onSetLocationTrackingIntervalMinutes: (Int) -> Unit = {},
    dueTimePresets: Map<DueTimeSlot, Int> = emptyMap(),
    onSetDueTimePreset: (DueTimeSlot, Int, Int) -> Unit = { _, _, _ -> },
    postponeHighlightThreshold: Int = PostponeCountSettings.DEFAULT_HIGHLIGHT_THRESHOLD,
    onSetPostponeHighlightThreshold: (Int) -> Unit = {},
    onSendTestNotification: () -> Unit,
    onExportRequested: () -> Unit,
    onImportRequested: () -> Unit,
    cloudBackupEnabled: Boolean = false,
    onSetCloudBackupEnabled: (Boolean) -> Unit = {},
    cloudBackupFolderUri: Uri? = null,
    onSelectCloudBackupFolder: () -> Unit = {},
    cloudBackupRetentionCount: Int = CloudBackupSettings.DEFAULT_RETENTION_COUNT,
    onSetCloudBackupRetentionCount: (Int) -> Unit = {},
    cloudBackupHour: Int = CloudBackupSettings.DEFAULT_BACKUP_HOUR,
    cloudBackupMinute: Int = CloudBackupSettings.DEFAULT_BACKUP_MINUTE,
    onSetCloudBackupTime: (Int, Int) -> Unit = { _, _ -> },
    cloudBackupLastBackupAt: Long? = null,
    cloudBackupLastResult: CloudBackupResult? = null,
    cloudBackupLastError: String? = null,
    cloudBackupRunning: Boolean = false,
    onExportAnonymizedRequested: () -> Unit = {},
    anonymizedBackupEnabled: Boolean = false,
    onSetAnonymizedBackupEnabled: (Boolean) -> Unit = {},
    anonymizedBackupLastAt: Long? = null,
    anonymizedBackupLastResult: CloudBackupResult? = null,
    anonymizedBackupLastError: String? = null,
    onRunCloudBackupNow: () -> Unit = {},
    compressImagesEnabled: Boolean = true,
    onSetCompressImagesEnabled: (Boolean) -> Unit = {},
    completedTaskCleanupEnabled: Boolean = true,
    onSetCompletedTaskCleanupEnabled: (Boolean) -> Unit = {},
    completedTaskCleanupRetentionDays: Int = CompletedTaskCleanupSettings.DEFAULT_RETENTION_DAYS,
    onSetCompletedTaskCleanupRetentionDays: (Int) -> Unit = {},
    recentlyCompletedVisibleMinutes: Int = RecentlyCompletedSettings.DEFAULT_VISIBLE_MINUTES,
    onSetRecentlyCompletedVisibleMinutes: (Int) -> Unit = {},
    noDueReviewEnabled: Boolean = false,
    onSetNoDueReviewEnabled: (Boolean) -> Unit = {},
    noDueReviewDayOfWeek: DayOfWeek = NoDueReviewSettings.DEFAULT_DAY_OF_WEEK,
    onSetNoDueReviewDayOfWeek: (DayOfWeek) -> Unit = {},
    noDueReviewHour: Int = NoDueReviewSettings.DEFAULT_HOUR,
    noDueReviewMinute: Int = NoDueReviewSettings.DEFAULT_MINUTE,
    onSetNoDueReviewTime: (Int, Int) -> Unit = { _, _ -> },
    updateCheckResult: AppUpdateChecker.Result? = null,
    updateLastCheckedAt: Long? = null,
    isDownloadingUpdate: Boolean = false,
    onCheckForUpdate: () -> Unit = {},
    onDownloadUpdate: (String) -> Unit = {},
    holidayData: TaskViewModel.HolidayDataState? = null,
    holidayRefreshing: Boolean = false,
    onRefreshHolidays: () -> Unit = {},
    calendarSyncState: CalendarSyncState = CalendarSyncState(),
    loadWritableCalendars: suspend () -> List<WritableCalendar>? = { null },
    onCalendarSyncConsent: () -> Unit = {},
    onEnableCalendarSync: (WritableCalendar) -> Unit = {},
    onDisableCalendarSync: () -> Unit = {},
    onRetryCalendarSync: () -> Unit = {},
    onOpenOperationLogs: () -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showManageLists by remember { mutableStateOf(false) }
    var showManageTags by remember { mutableStateOf(false) }
    var showManageChecklistTemplates by remember { mutableStateOf(false) }
    var showManageLocations by remember { mutableStateOf(false) }
    var showManageVibrationPatterns by remember { mutableStateOf(false) }
    var showLocationDebug by remember { mutableStateOf(false) }
    var showNotificationLogs by remember { mutableStateOf(false) }
    var showBackupTimePicker by remember { mutableStateOf(false) }
    var showNoDueReviewTimePicker by remember { mutableStateOf(false) }
    var editingDueTimeSlot by remember { mutableStateOf<DueTimeSlot?>(null) }

    BackHandler(onBack = onBack)

    Surface(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) {
                    Text("← 戻る")
                }
                Text(text = "設定", style = MaterialTheme.typography.headlineMedium)
            }

            Text(
                text = "アップデート",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 16.dp)
            )
            Text(
                text = "現在のビルド: ${BuildConfig.GIT_COMMIT_SHA.take(7)}",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = if (updateLastCheckedAt != null) {
                    "最終確認: ${formatDueAt(updateLastCheckedAt)}"
                } else {
                    "最終確認: まだ確認していません"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            when (updateCheckResult) {
                is AppUpdateChecker.Result.UpdateAvailable -> {
                    Text(
                        text = "新しいバージョンが利用可能です。",
                        style = MaterialTheme.typography.bodySmall
                    )
                    TextButton(
                        onClick = { onDownloadUpdate(updateCheckResult.downloadUrl) },
                        enabled = !isDownloadingUpdate
                    ) {
                        Text(if (isDownloadingUpdate) "ダウンロード中…" else "ダウンロードしてインストール")
                    }
                }
                AppUpdateChecker.Result.UpToDate -> Text(
                    text = "最新版です。",
                    style = MaterialTheme.typography.bodySmall
                )
                AppUpdateChecker.Result.CheckFailed -> Text(
                    text = "確認できませんでした。通信環境を確認してください。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                null -> {}
            }
            TextButton(onClick = onCheckForUpdate) {
                Text("更新を確認")
            }

            Text(
                text = "リスト",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 8.dp)
            )
            TextButton(onClick = { showManageLists = true }) {
                Text("リストを編集")
            }

            Text(
                text = "タグ",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 8.dp)
            )
            TextButton(onClick = { showManageTags = true }) {
                Text("タグを編集")
            }

            Text(
                text = "チェックリストのテンプレート",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 8.dp)
            )
            TextButton(onClick = { showManageChecklistTemplates = true }) {
                Text("テンプレートを編集")
            }

            Text(
                text = "場所",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 8.dp)
            )
            TextButton(onClick = { showManageLocations = true }) {
                Text("場所を編集")
            }

            Text(
                text = "バイブレーション",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 8.dp)
            )
            TextButton(onClick = { showManageVibrationPatterns = true }) {
                Text("バイブレーションパターンを編集")
            }

            Text(
                text = "位置情報",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 8.dp)
            )
            var intervalInput by remember(locationTrackingIntervalMinutes) {
                mutableStateOf(locationTrackingIntervalMinutes.toString())
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                OutlinedTextField(
                    value = intervalInput,
                    onValueChange = { intervalInput = it.filter { c -> c.isDigit() } },
                    label = { Text("更新頻度(分)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(140.dp)
                )
                TextButton(onClick = {
                    val minutes = intervalInput.toIntOrNull()?.coerceIn(
                        LocationTrackingSettings.MIN_INTERVAL_MINUTES,
                        LocationTrackingSettings.MAX_INTERVAL_MINUTES
                    )
                    if (minutes != null) {
                        onSetLocationTrackingIntervalMinutes(minutes)
                        intervalInput = minutes.toString()
                    }
                }) {
                    Text("保存")
                }
            }

            Text(
                text = "期限のクイック選択",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 8.dp)
            )
            DueTimeSlot.entries.forEach { slot ->
                val minuteOfDay = dueTimePresets[slot] ?: slot.defaultMinuteOfDay
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${slot.label}: ${formatMinuteOfDay(minuteOfDay)}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    TextButton(onClick = { editingDueTimeSlot = slot }) {
                        Text("変更")
                    }
                }
            }

            Text(
                text = "先送り回数",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 8.dp)
            )
            var postponeThresholdInput by remember(postponeHighlightThreshold) {
                mutableStateOf(postponeHighlightThreshold.toString())
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                OutlinedTextField(
                    value = postponeThresholdInput,
                    onValueChange = { postponeThresholdInput = it.filter { c -> c.isDigit() }.take(2) },
                    label = { Text("強調表示(回以上)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(160.dp)
                )
                TextButton(onClick = {
                    val threshold = postponeThresholdInput.toIntOrNull()?.coerceIn(
                        PostponeCountSettings.MIN_HIGHLIGHT_THRESHOLD,
                        PostponeCountSettings.MAX_HIGHLIGHT_THRESHOLD
                    )
                    if (threshold != null) {
                        onSetPostponeHighlightThreshold(threshold)
                        postponeThresholdInput = threshold.toString()
                    }
                }) {
                    Text("保存")
                }
            }

            Text(
                text = "祝日データ",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 8.dp)
            )
            val holidays = holidayData?.holidays.orEmpty()
            val holidayFetchedAt = holidayData?.fetchedAt
            Text(
                text = when {
                    holidayFetchedAt == null -> "最終取得: まだ取得していません"
                    holidays.isEmpty() -> "最終取得: ${formatDueAt(holidayFetchedAt)}"
                    else -> "最終取得: ${formatDueAt(holidayFetchedAt)}" +
                        "(${holidays.min()}〜${holidays.max()}、${holidays.size}日)"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onRefreshHolidays, enabled = !holidayRefreshing) {
                Text(if (holidayRefreshing) "取得中…" else "今すぐ更新")
            }

            CalendarSyncSection(
                state = calendarSyncState,
                loadCalendars = loadWritableCalendars,
                onConsent = onCalendarSyncConsent,
                onEnable = onEnableCalendarSync,
                onDisable = onDisableCalendarSync,
                onRetry = onRetryCalendarSync
            )

            Text(
                text = "添付ファイル",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 8.dp)
            )
            FilterChip(
                selected = compressImagesEnabled,
                onClick = { onSetCompressImagesEnabled(!compressImagesEnabled) },
                label = { Text("画像を縮小して保存") }
            )

            Text(
                text = "バックアップ",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 8.dp)
            )
            Row {
                TextButton(onClick = onExportRequested) {
                    Text("エクスポート")
                }
                TextButton(onClick = onImportRequested) {
                    Text("インポート")
                }
            }

            Text(
                text = "クラウド自動バックアップ",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 8.dp)
            )
            TextButton(onClick = onSelectCloudBackupFolder) {
                Text(if (cloudBackupFolderUri == null) "保存先フォルダを選択" else "保存先フォルダを変更")
            }
            if (cloudBackupFolderUri != null) {
                val context = LocalContext.current
                // DocumentFile.fromTreeUri(...).nameはドキュメントプロバイダへのIPCを伴い、
                // 応答が遅いプロバイダだとメインスレッドをブロックしうる(AttachmentThumbnail等
                // 既存のSAF/ファイルアクセスと同様にDispatchers.IOへ逃がす)。
                val folderLabel by produceState(
                    initialValue = cloudBackupFolderUri.toString(),
                    cloudBackupFolderUri
                ) {
                    value = withContext(Dispatchers.IO) {
                        DocumentFile.fromTreeUri(context, cloudBackupFolderUri)?.name ?: cloudBackupFolderUri.toString()
                    }
                }
                Text(
                    text = "保存先: $folderLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilterChip(
                    selected = cloudBackupEnabled,
                    onClick = { onSetCloudBackupEnabled(!cloudBackupEnabled) },
                    label = { Text("自動バックアップ(毎日1回)") }
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Text(
                        text = "保存時刻: %02d:%02d".format(cloudBackupHour, cloudBackupMinute),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    TextButton(onClick = { showBackupTimePicker = true }) {
                        Text("変更")
                    }
                }
                var retentionInput by remember(cloudBackupRetentionCount) {
                    mutableStateOf(cloudBackupRetentionCount.toString())
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    OutlinedTextField(
                        value = retentionInput,
                        onValueChange = { retentionInput = it.filter { c -> c.isDigit() } },
                        label = { Text("保持件数") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(140.dp)
                    )
                    TextButton(onClick = {
                        val count = retentionInput.toIntOrNull()?.coerceIn(
                            CloudBackupSettings.MIN_RETENTION_COUNT,
                            CloudBackupSettings.MAX_RETENTION_COUNT
                        )
                        if (count != null) {
                            onSetCloudBackupRetentionCount(count)
                            // クランプ後の値が保存済みの値と同じ場合、StateFlowが変化を発行せず
                            // remember(cloudBackupRetentionCount)がリセットされないため、
                            // 入力欄側も明示的にクランプ後の値へ合わせておく。
                            retentionInput = count.toString()
                        }
                    }) {
                        Text("保存")
                    }
                }
                TextButton(onClick = onRunCloudBackupNow, enabled = !cloudBackupRunning) {
                    Text(if (cloudBackupRunning) "バックアップ中…" else "今すぐバックアップ")
                }
                if (cloudBackupLastBackupAt != null) {
                    val resultLabel = when (cloudBackupLastResult) {
                        CloudBackupResult.SUCCESS -> "成功"
                        CloudBackupResult.FAILURE -> "失敗"
                        null -> ""
                    }
                    Text(
                        text = "最終実行: ${formatDueAt(cloudBackupLastBackupAt)}($resultLabel)",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (cloudBackupLastResult == CloudBackupResult.FAILURE) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    if (cloudBackupLastResult == CloudBackupResult.FAILURE && cloudBackupLastError != null) {
                        Text(
                            text = "失敗理由: $cloudBackupLastError",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Text(
                text = "匿名化バックアップ",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 8.dp)
            )
            TextButton(onClick = onExportAnonymizedRequested) {
                Text("匿名化バックアップを作成")
            }
            FilterChip(
                selected = anonymizedBackupEnabled,
                onClick = { onSetAnonymizedBackupEnabled(!anonymizedBackupEnabled) },
                label = { Text("クラウド自動バックアップ時にも作成") },
                // 定期作成はクラウド自動バックアップの保存先フォルダへ行うため、未設定の間は切り替えられない
                // (ONのまま保存先が解除されることは無いが、念のためOFFへ戻す操作は常にできるようにする)。
                enabled = cloudBackupFolderUri != null || anonymizedBackupEnabled
            )
            if (anonymizedBackupLastAt != null) {
                val resultLabel = when (anonymizedBackupLastResult) {
                    CloudBackupResult.SUCCESS -> "成功"
                    CloudBackupResult.FAILURE -> "失敗"
                    null -> ""
                }
                Text(
                    text = "最終作成(自動): ${formatDueAt(anonymizedBackupLastAt)}($resultLabel)",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (anonymizedBackupLastResult == CloudBackupResult.FAILURE) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                if (anonymizedBackupLastResult == CloudBackupResult.FAILURE && anonymizedBackupLastError != null) {
                    Text(
                        text = "失敗理由: $anonymizedBackupLastError",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            Text(
                text = "完了タスク",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 8.dp)
            )
            var visibleMinutesInput by remember(recentlyCompletedVisibleMinutes) {
                mutableStateOf(recentlyCompletedVisibleMinutes.toString())
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                OutlinedTextField(
                    value = visibleMinutesInput,
                    onValueChange = { visibleMinutesInput = it.filter { c -> c.isDigit() } },
                    label = { Text("完了後に表示する時間(分)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.width(220.dp)
                )
                TextButton(onClick = {
                    val minutes = visibleMinutesInput.toIntOrNull()?.coerceIn(
                        RecentlyCompletedSettings.MIN_VISIBLE_MINUTES,
                        RecentlyCompletedSettings.MAX_VISIBLE_MINUTES
                    )
                    if (minutes != null) {
                        // 自動削除の日数と同じく、丸めた値を入力欄へ明示的に反映する。
                        visibleMinutesInput = minutes.toString()
                        onSetRecentlyCompletedVisibleMinutes(minutes)
                    }
                }) {
                    Text("保存")
                }
            }
            FilterChip(
                selected = completedTaskCleanupEnabled,
                onClick = { onSetCompletedTaskCleanupEnabled(!completedTaskCleanupEnabled) },
                label = { Text("完了タスクを自動削除") }
            )
            if (completedTaskCleanupEnabled) {
                var retentionDaysInput by remember(completedTaskCleanupRetentionDays) {
                    mutableStateOf(completedTaskCleanupRetentionDays.toString())
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    OutlinedTextField(
                        value = retentionDaysInput,
                        onValueChange = { retentionDaysInput = it.filter { c -> c.isDigit() } },
                        label = { Text("削除までの日数") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(140.dp)
                    )
                    TextButton(onClick = {
                        val days = retentionDaysInput.toIntOrNull()?.coerceIn(
                            CompletedTaskCleanupSettings.MIN_RETENTION_DAYS,
                            CompletedTaskCleanupSettings.MAX_RETENTION_DAYS
                        )
                        if (days != null) {
                            // 範囲外の値を丸めた結果が保存済みの値と同じだとrememberのキーが変わらず
                            // 入力欄が更新されないため、丸めた値を明示的に反映する。
                            retentionDaysInput = days.toString()
                            onSetCompletedTaskCleanupRetentionDays(days)
                        }
                    }) {
                        Text("保存")
                    }
                }
            }

            Text(
                text = "期限なしタスクの見直し",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 8.dp)
            )
            FilterChip(
                selected = noDueReviewEnabled,
                onClick = { onSetNoDueReviewEnabled(!noDueReviewEnabled) },
                label = { Text("週1回の見直し通知") }
            )
            if (noDueReviewEnabled) {
                // 日曜始まりで並べる(カレンダー表示と同じ並び)。7個のチップが狭い画面でもはみ出さないよう
                // 横スクロール可能にする。
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    NO_DUE_REVIEW_DAY_ORDER.forEach { day ->
                        FilterChip(
                            selected = day == noDueReviewDayOfWeek,
                            onClick = { if (day != noDueReviewDayOfWeek) onSetNoDueReviewDayOfWeek(day) },
                            label = { Text(day.japaneseLabel) }
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "通知時刻: %02d:%02d".format(noDueReviewHour, noDueReviewMinute),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    TextButton(onClick = { showNoDueReviewTimePicker = true }) {
                        Text("変更")
                    }
                }
            }

            Text(
                text = "操作ログ",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 8.dp)
            )
            TextButton(onClick = onOpenOperationLogs) {
                Text("操作ログ")
            }

            Text(
                text = "デバッグ",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 8.dp)
            )
            TextButton(onClick = onSendTestNotification) {
                Text("テスト通知")
            }
            TextButton(onClick = { showLocationDebug = true }) {
                Text("位置情報デバッグ")
            }
            TextButton(onClick = { showNotificationLogs = true }) {
                Text("通知履歴")
            }
        }
    }

    if (showManageLists) {
        ManageListsDialog(
            lists = lists,
            onAddList = onAddList,
            onRenameList = onRenameList,
            onDeleteList = onDeleteList,
            onDismiss = { showManageLists = false }
        )
    }

    if (showManageTags) {
        ManageTagsDialog(
            tags = tags,
            onAddTag = onAddTag,
            onRenameTag = onRenameTag,
            onSetTagColor = onSetTagColor,
            onDeleteTag = onDeleteTag,
            onDismiss = { showManageTags = false }
        )
    }

    if (showManageChecklistTemplates) {
        ManageChecklistTemplatesDialog(
            templates = checklistTemplates,
            onSave = onSaveChecklistTemplate,
            onDelete = onDeleteChecklistTemplate,
            onDismiss = { showManageChecklistTemplates = false }
        )
    }

    if (showManageLocations) {
        ManageLocationsDialog(
            savedLocations = savedLocations,
            onAddSavedLocation = onAddSavedLocation,
            onUpdateSavedLocation = onUpdateSavedLocation,
            onDeleteSavedLocation = onDeleteSavedLocation,
            onDismiss = { showManageLocations = false }
        )
    }

    if (showManageVibrationPatterns) {
        ManageVibrationPatternsDialog(
            patterns = vibrationPatterns,
            onAdd = onAddVibrationPattern,
            onUpdate = onUpdateVibrationPattern,
            onDelete = onDeleteVibrationPattern,
            onPreview = onPreviewVibrationPattern,
            onDismiss = { showManageVibrationPatterns = false }
        )
    }

    if (showLocationDebug) {
        LocationDebugDialog(
            allTasks = allTasks,
            updateLogs = locationUpdateLogs,
            onDismiss = { showLocationDebug = false }
        )
    }

    if (showNotificationLogs) {
        NotificationLogDialog(
            logs = notificationLogs,
            onDismiss = { showNotificationLogs = false }
        )
    }

    if (showNoDueReviewTimePicker) {
        val timeState = rememberTimePickerState(
            initialHour = noDueReviewHour,
            initialMinute = noDueReviewMinute,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { showNoDueReviewTimePicker = false },
            title = { Text("見直し通知の時刻") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = {
                    onSetNoDueReviewTime(timeState.hour, timeState.minute)
                    showNoDueReviewTimePicker = false
                }) {
                    Text("設定")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNoDueReviewTimePicker = false }) {
                    Text("キャンセル")
                }
            }
        )
    }

    if (showBackupTimePicker) {
        val timeState = rememberTimePickerState(
            initialHour = cloudBackupHour,
            initialMinute = cloudBackupMinute,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { showBackupTimePicker = false },
            title = { Text("自動バックアップの保存時刻") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = {
                    onSetCloudBackupTime(timeState.hour, timeState.minute)
                    showBackupTimePicker = false
                }) {
                    Text("設定")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBackupTimePicker = false }) {
                    Text("キャンセル")
                }
            }
        )
    }

    editingDueTimeSlot?.let { slot ->
        val minuteOfDay = dueTimePresets[slot] ?: slot.defaultMinuteOfDay
        val timeState = rememberTimePickerState(
            initialHour = minuteOfDay / 60,
            initialMinute = minuteOfDay % 60,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { editingDueTimeSlot = null },
            title = { Text("${slot.label}の時刻") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = {
                    onSetDueTimePreset(slot, timeState.hour, timeState.minute)
                    editingDueTimeSlot = null
                }) {
                    Text("設定")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingDueTimeSlot = null }) {
                    Text("キャンセル")
                }
            }
        )
    }
}

@Composable
fun LocationDebugDialog(
    allTasks: List<Task>,
    updateLogs: List<LocationUpdateLog> = emptyList(),
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var currentLocation by remember { mutableStateOf<GeocodeResult?>(null) }
    var isLocating by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val foregroundGranted = LocationReminderManager.hasForegroundPermission(context)
    val backgroundGranted = LocationReminderManager.hasBackgroundPermission(context)
    val locationTasks = allTasks.filter {
        !it.isDone && it.latitude != null && it.longitude != null && it.radiusMeters != null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("位置情報デバッグ") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "権限: 前面(${if (foregroundGranted) "許可" else "未許可"}) / " +
                        "常に許可(${if (backgroundGranted) "許可" else "未許可"})",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (foregroundGranted && backgroundGranted) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )
                if (!backgroundGranted) {
                    Text(
                        text = "「常に許可」が無いと、アプリを閉じている間は位置情報リマインダーが動作しません。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                TextButton(onClick = {
                    isLocating = true
                    errorText = null
                    coroutineScope.launch {
                        val result = getCurrentLocationResult(context)
                        isLocating = false
                        if (result != null) {
                            currentLocation = result
                        } else {
                            errorText = "現在地を取得できませんでした"
                        }
                    }
                }) {
                    Text(if (isLocating) "取得中…" else "現在地を取得")
                }
                currentLocation?.let { location ->
                    Text(
                        text = "現在地: %.5f, %.5f".format(location.latitude, location.longitude),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                errorText?.let { error ->
                    Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                Text(text = "位置情報を設定したタスク", style = MaterialTheme.typography.titleSmall)
                if (locationTasks.isEmpty()) {
                    Text(
                        "位置情報が設定された未完了タスクはありません",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    locationTasks.forEach { task ->
                        val lat = task.latitude!!
                        val lng = task.longitude!!
                        val radius = task.radiusMeters!!
                        val timing = listOfNotNull(
                            if (task.notifyOnArrival) "到着時" else null,
                            if (task.notifyOnDeparture) "離脱時" else null
                        ).joinToString("/")
                        Column(modifier = Modifier.padding(top = 4.dp)) {
                            Text(task.title, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "登録座標: %.5f, %.5f ・ 半径%s ・ %s".format(
                                    lat,
                                    lng,
                                    radiusLabel(radius),
                                    timing
                                ),
                                style = MaterialTheme.typography.bodySmall
                            )
                            currentLocation?.let { current ->
                                val distance = metersBetween(current.latitude, current.longitude, lat, lng)
                                val inside = distance <= radius
                                Text(
                                    text = "現在地からの距離: %.1fm (%s)".format(
                                        distance,
                                        if (inside) "圏内" else "圏外"
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (inside) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "更新履歴(直近6時間)",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 8.dp)
                )
                if (updateLogs.isEmpty()) {
                    Text(
                        "まだ位置情報の更新は記録されていません",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    updateLogs.forEach { log -> LocationUpdateLogRow(log) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("閉じる")
            }
        }
    )
}

/**
 * [LocationDebugDialog]の「更新履歴」1行分。[LocationUpdateLog.type]に応じてラベルを出し分け、
 * 座標が記録されていれば併せて表示する(ジオフェンスイベントは[android.location.Location]を
 * 取得できない端末・状況もあるためnullになりうる)。ENTER/EXITで[LocationUpdateLog.distanceMeters]・
 * [LocationUpdateLog.radiusMeters]が記録されていれば、例えば「距離8m/半径15m」のように
 * 表示し、実際には圏内のままGPS誤差でEXITが誤検知されたようなケースを直接判別できるようにする。
 */
@Composable
private fun LocationUpdateLogRow(log: LocationUpdateLog) {
    val typeLabel = when (log.type) {
        LocationUpdateType.ENTER -> "到着"
        LocationUpdateType.EXIT -> "離脱"
        LocationUpdateType.PERIODIC -> "定期取得"
        else -> log.type
    }
    Column(modifier = Modifier.padding(top = 4.dp)) {
        Text(
            text = "${formatDueAt(log.timestamp)} ・ $typeLabel" + (log.taskTitle?.let { " ・ $it" } ?: ""),
            style = MaterialTheme.typography.bodyMedium
        )
        val coordinateText = if (log.latitude != null && log.longitude != null) {
            "%.5f, %.5f".format(log.latitude, log.longitude) +
                (log.accuracy?.let { " (精度%.0fm)".format(it) } ?: "")
        } else {
            "座標なし"
        }
        val distanceText = if (log.distanceMeters != null && log.radiusMeters != null) {
            val inside = log.distanceMeters <= log.radiusMeters
            "距離%.1fm/半径%dm (%s)".format(log.distanceMeters, log.radiusMeters, if (inside) "圏内" else "圏外")
        } else {
            null
        }
        Text(
            text = listOfNotNull(coordinateText, distanceText, log.detail).joinToString(" ・ "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * デバッグ用に、実際に発火した通知の履歴(発動時刻・対象タスク名・トリガ条件)を新しい順に
 * 一覧表示する。記録自体は[com.toshi0907.oboetotte.notification.ReminderReceiver]/
 * [com.toshi0907.oboetotte.notification.LocationReminderNotifier]が通知表示時に行っている。
 */
@Composable
fun NotificationLogDialog(
    logs: List<NotificationLog>,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("通知履歴") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (logs.isEmpty()) {
                    Text("まだ通知は発火していません", style = MaterialTheme.typography.bodySmall)
                } else {
                    logs.forEach { log ->
                        Column {
                            Text(formatDueAt(log.triggeredAt), style = MaterialTheme.typography.bodySmall)
                            Text(log.taskTitle, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                log.triggerCondition,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("閉じる")
            }
        }
    )
}

@Composable
fun ManageListsDialog(
    lists: List<TaskList>,
    onAddList: (String) -> Unit,
    onRenameList: (TaskList, String) -> Unit,
    onDeleteList: (TaskList) -> Unit,
    onDismiss: () -> Unit
) {
    ManageNamedItemsDialog(
        title = "リストを編集",
        newNameLabel = "新しいリスト名",
        items = lists,
        idOf = { it.id },
        nameOf = { it.name },
        onAdd = onAddList,
        onRename = onRenameList,
        onDelete = onDeleteList,
        onDismiss = onDismiss
    )
}

/** 設定画面の「タグを編集」。各行の丸のタップで色を変更できる([TagColorDialog])。タグを削除すると、各タスクからもそのタグが外れる。 */
@Composable
fun ManageTagsDialog(
    tags: List<TaskTag>,
    onAddTag: (String) -> Unit,
    onRenameTag: (TaskTag, String) -> Unit,
    onSetTagColor: (TaskTag, String?) -> Unit,
    onDeleteTag: (TaskTag) -> Unit,
    onDismiss: () -> Unit
) {
    var coloringTag by remember { mutableStateOf<TaskTag?>(null) }

    ManageNamedItemsDialog(
        title = "タグを編集",
        newNameLabel = "新しいタグ名",
        items = tags,
        idOf = { it.id },
        nameOf = { it.name },
        onAdd = onAddTag,
        onRename = onRenameTag,
        onDelete = onDeleteTag,
        onDismiss = onDismiss,
        itemAction = { tag -> TagColorButton(tag = tag, onClick = { coloringTag = tag }) }
    )
    coloringTag?.let { tag ->
        TagColorDialog(
            tag = tag,
            onSave = { color -> onSetTagColor(tag, color) },
            onDismiss = { coloringTag = null }
        )
    }
}

/**
 * 設定画面の「テンプレートを編集」。チェックリストのテンプレートの一覧を表示し、名前のタップで編集、
 * 「削除」で削除、「新規作成」で追加する(編集・新規作成は[EditChecklistTemplateDialog])。
 */
@Composable
fun ManageChecklistTemplatesDialog(
    templates: List<ChecklistTemplate>,
    onSave: (ChecklistTemplate?, String, List<ChecklistItem>, (ChecklistTemplateSaveResult) -> Unit) -> Unit,
    onDelete: (ChecklistTemplate) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    // 編集中のテンプレート。新規作成中はcreatingをtrueにする。
    var editing by remember { mutableStateOf<ChecklistTemplate?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<ChecklistTemplate?>(null) }
    // 編集ダイアログを開くたびに進める番号。保存結果が返る前に閉じて別のテンプレートを開いた場合、
    // 古い保存結果で新しい編集ダイアログを閉じないようにする。
    var editorSession by remember { mutableIntStateOf(0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("テンプレートを編集") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (templates.isEmpty()) {
                    Text(
                        text = "テンプレートはありません。タスクの編集画面の「テンプレートとして保存」からも作成できます",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                templates.forEach { template ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ChecklistTemplateSummary(
                            template = template,
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    editorSession++
                                    editing = template
                                }
                        )
                        TextButton(onClick = { deleting = template }) {
                            Text("削除")
                        }
                    }
                }
                TextButton(onClick = {
                    editorSession++
                    creating = true
                }) {
                    Text("新規作成")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("閉じる")
            }
        }
    )

    val target = editing
    if (target != null || creating) {
        EditChecklistTemplateDialog(
            template = target,
            otherNames = templates.filter { it.id != target?.id }.map { it.name }.toSet(),
            onConfirm = { name, items ->
                val session = editorSession
                onSave(target, name, items) { result ->
                    // 保存結果が返る前に別の編集ダイアログへ切り替わっていたら、新しい方を閉じない。
                    if (session == editorSession) {
                        when (result) {
                            ChecklistTemplateSaveResult.SAVED, ChecklistTemplateSaveResult.OVERWRITTEN -> {
                                editing = null
                                creating = false
                            }
                            // 一覧の表示後に同名のテンプレートが追加された場合等。編集中の内容を残すためダイアログは閉じない。
                            ChecklistTemplateSaveResult.NAME_EXISTS ->
                                Toast.makeText(context, "同じ名前のテンプレートがあります", Toast.LENGTH_SHORT).show()
                            ChecklistTemplateSaveResult.NOT_FOUND -> {
                                Toast.makeText(context, "テンプレートは削除されています", Toast.LENGTH_SHORT).show()
                                editing = null
                                creating = false
                            }
                            ChecklistTemplateSaveResult.INVALID -> {}
                        }
                    }
                }
            },
            onDismiss = {
                editing = null
                creating = false
            }
        )
    }

    deleting?.let { template ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("テンプレートを削除") },
            text = { Text("「${template.name}」を削除しますか？(タスクのチェックリストには影響しません)") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(template)
                    deleting = null
                }) {
                    Text("削除")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) {
                    Text("キャンセル")
                }
            }
        )
    }
}

/** テンプレートの名前と項目(先頭の数件)の表示。設定画面の一覧・編集画面の「テンプレートから追加」で共通。 */
@Composable
private fun ChecklistTemplateSummary(template: ChecklistTemplate, modifier: Modifier = Modifier) {
    val items = Checklist.parse(template.items)
    Column(modifier = modifier) {
        Text(text = "${template.name}(${items.size}項目)")
        Text(
            text = items.take(5).joinToString("、") { it.text } + if (items.size > 5) "…" else "",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * テンプレートの新規作成([template]が`null`)・編集。項目は1行1項目の複数行入力で編集する。
 * [otherNames]と同名(前後の空白を除いて比較)の場合は保存できない。
 */
@Composable
private fun EditChecklistTemplateDialog(
    template: ChecklistTemplate?,
    otherNames: Set<String>,
    onConfirm: (String, List<ChecklistItem>) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(template?.id) { mutableStateOf(template?.name ?: "") }
    var itemsText by remember(template?.id) {
        mutableStateOf(Checklist.parse(template?.items).joinToString("\n") { it.text })
    }
    val normalizedName = Checklist.normalizeText(name)
    val items = Checklist.itemsFromInput(itemsText)
    val duplicated = normalizedName in otherNames

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (template == null) "テンプレートを作成" else "テンプレートを編集") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = Checklist.toSingleLine(it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("テンプレート名") },
                    singleLine = true,
                    isError = duplicated,
                    supportingText = if (duplicated) {
                        { Text("同じ名前のテンプレートがあります") }
                    } else {
                        null
                    }
                )
                OutlinedTextField(
                    value = itemsText,
                    onValueChange = { itemsText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("項目(1行に1項目)") },
                    minLines = 4
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(normalizedName, items) },
                enabled = normalizedName.isNotEmpty() && items.isNotEmpty() && !duplicated
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("キャンセル")
            }
        }
    )
}

/** 編集画面の「テンプレートから追加」。タップしたテンプレートの項目をチェックリストの末尾に追加する。 */
@Composable
private fun ChecklistTemplatePickerDialog(
    templates: List<ChecklistTemplate>,
    onSelect: (ChecklistTemplate) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("テンプレートから追加") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (templates.isEmpty()) {
                    Text(
                        text = "テンプレートはありません。「テンプレートとして保存」または設定画面の「テンプレートを編集」から作成できます",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                templates.forEach { template ->
                    ChecklistTemplateSummary(
                        template = template,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(template) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("閉じる")
            }
        }
    )
}

/**
 * 編集画面の「テンプレートとして保存」。テンプレート名を入力させ、[existingNames]に同名(前後の空白を除いて比較)が
 * あれば上書きの確認を挟む。[existingNames]は表示時点の一覧のため、保存時に同名が見つかった場合
 * ([ChecklistTemplateSaveResult.NAME_EXISTS])も上書きの確認を表示する。保存できたら[onSaved]を呼ぶ。
 */
@Composable
private fun SaveChecklistTemplateDialog(
    existingNames: Set<String>,
    onSave: (name: String, overwrite: Boolean, onResult: (ChecklistTemplateSaveResult) -> Unit) -> Unit,
    onSaved: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var confirmingOverwrite by remember { mutableStateOf(false) }
    val normalizedName = Checklist.normalizeText(name)
    val save: (Boolean) -> Unit = { overwrite ->
        val savingName = normalizedName
        onSave(savingName, overwrite) { result ->
            when (result) {
                ChecklistTemplateSaveResult.SAVED, ChecklistTemplateSaveResult.OVERWRITTEN -> onSaved(savingName)
                ChecklistTemplateSaveResult.NAME_EXISTS -> confirmingOverwrite = true
                // 上書きの確認中に対象が削除された場合。名前入力に戻し、もう一度「保存」で新規に保存できるようにする。
                ChecklistTemplateSaveResult.NOT_FOUND -> {
                    confirmingOverwrite = false
                    Toast.makeText(context, "上書き対象のテンプレートが削除されました", Toast.LENGTH_SHORT).show()
                }
                ChecklistTemplateSaveResult.INVALID -> {}
            }
        }
    }

    if (confirmingOverwrite) {
        AlertDialog(
            onDismissRequest = { confirmingOverwrite = false },
            title = { Text("テンプレートを上書き") },
            text = { Text("「$normalizedName」は既にあります。内容を上書きしますか？") },
            confirmButton = {
                TextButton(onClick = { save(true) }) {
                    Text("上書き")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmingOverwrite = false }) {
                    Text("キャンセル")
                }
            }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("テンプレートとして保存") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "現在のチェックリストの項目を保存します(チェック状態は保存しません)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = Checklist.toSingleLine(it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("テンプレート名") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (normalizedName in existingNames) confirmingOverwrite = true else save(false)
                },
                enabled = normalizedName.isNotEmpty()
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("キャンセル")
            }
        }
    )
}

/**
 * 名前を持つ項目(リスト・タグ)の追加・名前変更(名前のタップで編集)・削除を行う共通ダイアログ。
 * [itemAction]には、名前と「削除」の間に置く項目固有の操作(タグの色等)を渡す。
 */
@Composable
private fun <T> ManageNamedItemsDialog(
    title: String,
    newNameLabel: String,
    items: List<T>,
    idOf: (T) -> Long,
    nameOf: (T) -> String,
    onAdd: (String) -> Unit,
    onRename: (T, String) -> Unit,
    onDelete: (T) -> Unit,
    onDismiss: () -> Unit,
    itemAction: @Composable (T) -> Unit = {}
) {
    var newName by remember { mutableStateOf("") }
    var renamingId by remember { mutableStateOf<Long?>(null) }
    var renameText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            // 項目が多くても末尾の追加欄まで届くよう、本文をスクロール可能にする。
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (renamingId == idOf(item)) {
                            OutlinedTextField(
                                value = renameText,
                                onValueChange = { renameText = it },
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )
                            TextButton(onClick = {
                                onRename(item, renameText)
                                renamingId = null
                            }) {
                                Text("保存")
                            }
                        } else {
                            Text(
                                text = nameOf(item),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        renamingId = idOf(item)
                                        renameText = nameOf(item)
                                    }
                            )
                            itemAction(item)
                            TextButton(onClick = { onDelete(item) }) {
                                Text("削除")
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        modifier = Modifier.weight(1f),
                        label = { Text(newNameLabel) },
                        singleLine = true
                    )
                    TextButton(onClick = {
                        onAdd(newName)
                        newName = ""
                    }) {
                        Text("追加")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("閉じる")
            }
        }
    )
}

@Composable
fun SubtaskTreeRow(
    task: Task,
    allTasks: List<Task>,
    depth: Int,
    onToggleDone: (Task) -> Unit,
    onOpenTask: (Task) -> Unit
) {
    val children = allTasks.filter { it.parentTaskId == task.id }

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = (depth * 20).dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Checkbox(
                checked = task.isDone,
                onCheckedChange = { onToggleDone(task) }
            )
            Column(modifier = Modifier.clickable { onOpenTask(task) }) {
                Text(
                    text = task.title,
                    textDecoration = if (task.isDone) TextDecoration.LineThrough else null
                )
                if (children.isNotEmpty()) {
                    Text(
                        text = "${children.count { it.isDone }}/${children.size}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ChecklistProgressText(task)
            }
        }
        children.forEach { child ->
            SubtaskTreeRow(
                task = child,
                allTasks = allTasks,
                depth = depth + 1,
                onToggleDone = onToggleDone,
                onOpenTask = onOpenTask
            )
        }
    }
}

private enum class LocationSourceTab { ADDRESS, CURRENT, SAVED }

private enum class LocationInputMode { ADDRESS, CURRENT }

/**
 * 住所検索または現在地取得による位置の入力UI。[EditTaskDialog]と[ManageLocationsDialog]の
 * 両方から使う共通部品(登録済みの場所から選ぶタブは呼び出し側でそれぞれ個別に描画する)。
 */
@Composable
private fun LocationPicker(
    mode: LocationInputMode,
    addressInput: String,
    onAddressInputChange: (String) -> Unit,
    onResolved: (GeocodeResult) -> Unit,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var isLocating by remember { mutableStateOf(false) }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.any { it }) {
            isLocating = true
            coroutineScope.launch {
                val result = getCurrentLocationResult(context)
                isLocating = false
                if (result != null) onResolved(result) else onError("現在地を取得できませんでした")
            }
        }
    }

    when (mode) {
        LocationInputMode.ADDRESS -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            OutlinedTextField(
                value = addressInput,
                onValueChange = onAddressInputChange,
                modifier = Modifier.weight(1f),
                label = { Text("住所または場所名") },
                singleLine = true
            )
            TextButton(onClick = {
                val query = addressInput
                coroutineScope.launch {
                    val result = geocodeAddress(context, query)
                    if (result != null) {
                        onResolved(result)
                    } else {
                        onError("住所が見つかりませんでした。もう少し詳しい住所を入力してください。")
                    }
                }
            }) {
                Text("検索")
            }
        }
        LocationInputMode.CURRENT -> TextButton(onClick = {
            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPermission) {
                isLocating = true
                coroutineScope.launch {
                    val result = getCurrentLocationResult(context)
                    isLocating = false
                    if (result != null) onResolved(result) else onError("現在地を取得できませんでした")
                }
            } else {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            }
        }) {
            Text(if (isLocating) "取得中…" else "📍 現在地を取得")
        }
    }
}

@Composable
fun ManageLocationsDialog(
    savedLocations: List<SavedLocation>,
    onAddSavedLocation: (String, Double, Double, Int) -> Unit,
    onUpdateSavedLocation: (SavedLocation, String, Int) -> Unit,
    onDeleteSavedLocation: (SavedLocation) -> Unit,
    onDismiss: () -> Unit
) {
    var locationTab by remember { mutableStateOf(LocationInputMode.ADDRESS) }
    var addressInput by remember { mutableStateOf("") }
    var resolvedLocation by remember { mutableStateOf<GeocodeResult?>(null) }
    var locationSearchError by remember { mutableStateOf<String?>(null) }
    var newName by remember { mutableStateOf("") }
    var radiusMeters by remember { mutableStateOf(300) }
    var editingLocationId by remember { mutableStateOf<Long?>(null) }
    var editName by remember { mutableStateOf("") }
    var editRadiusMeters by remember { mutableStateOf(300) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("場所を編集") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                savedLocations.forEach { location ->
                    if (editingLocationId == location.id) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = editName,
                                onValueChange = { editName = it },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf(100, 300, 500, 1000).forEach { meters ->
                                    FilterChip(
                                        selected = editRadiusMeters == meters,
                                        onClick = { editRadiusMeters = meters },
                                        label = { Text(radiusLabel(meters)) }
                                    )
                                }
                            }
                            TextButton(onClick = {
                                onUpdateSavedLocation(location, editName, editRadiusMeters)
                                editingLocationId = null
                            }) {
                                Text("保存")
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        editingLocationId = location.id
                                        editName = location.name
                                        editRadiusMeters = location.radiusMeters
                                    }
                            ) {
                                Text(location.name)
                                Text(
                                    text = "%.5f, %.5f ・ %s".format(
                                        location.latitude,
                                        location.longitude,
                                        radiusLabel(location.radiusMeters)
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = { onDeleteSavedLocation(location) }) {
                                Text("削除")
                            }
                        }
                    }
                }

                Text(text = "新しい場所を追加", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(
                        selected = locationTab == LocationInputMode.ADDRESS,
                        onClick = {
                            locationTab = LocationInputMode.ADDRESS
                            resolvedLocation = null
                            locationSearchError = null
                        },
                        label = { Text("住所で指定") }
                    )
                    FilterChip(
                        selected = locationTab == LocationInputMode.CURRENT,
                        onClick = {
                            locationTab = LocationInputMode.CURRENT
                            resolvedLocation = null
                            locationSearchError = null
                        },
                        label = { Text("現在地を使う") }
                    )
                }
                LocationPicker(
                    mode = locationTab,
                    addressInput = addressInput,
                    onAddressInputChange = { addressInput = it },
                    onResolved = {
                        resolvedLocation = it
                        newName = it.name
                        locationSearchError = null
                    },
                    onError = {
                        resolvedLocation = null
                        locationSearchError = it
                    }
                )
                resolvedLocation?.let { location ->
                    Text(
                        text = "✓ %.5f, %.5f".format(location.latitude, location.longitude),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                locationSearchError?.let { error ->
                    Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                if (resolvedLocation != null) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("名称(例: 自宅・職場)") },
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(100, 300, 500, 1000).forEach { meters ->
                            FilterChip(
                                selected = radiusMeters == meters,
                                onClick = { radiusMeters = meters },
                                label = { Text(radiusLabel(meters)) }
                            )
                        }
                    }
                    TextButton(onClick = {
                        val location = resolvedLocation ?: return@TextButton
                        onAddSavedLocation(newName, location.latitude, location.longitude, radiusMeters)
                        resolvedLocation = null
                        addressInput = ""
                        newName = ""
                    }) {
                        Text("この場所を登録")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("閉じる")
            }
        }
    )
}

/**
 * バイブレーションパターン1件分の入力欄(名称・オン時間・オフ時間・継続時間)。追加フォームと
 * 既存パターンの編集フォームで共通に使う。
 */
@Composable
private fun VibrationPatternFields(
    name: String,
    onNameChange: (String) -> Unit,
    onMs: String,
    onOnMsChange: (String) -> Unit,
    offMs: String,
    onOffMsChange: (String) -> Unit,
    durationMs: String,
    onDurationMsChange: (String) -> Unit
) {
    OutlinedTextField(
        value = name,
        onValueChange = onNameChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text("パターン名") },
        singleLine = true
    )
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(
            Triple("オン(ms)", onMs, onOnMsChange),
            Triple("オフ(ms)", offMs, onOffMsChange),
            Triple("継続(ms)", durationMs, onDurationMsChange)
        ).forEach { (label, value, onChange) ->
            OutlinedTextField(
                value = value,
                onValueChange = { onChange(it.filter { c -> c.isDigit() }.take(6)) },
                modifier = Modifier.weight(1f),
                label = { Text(label) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
        }
    }
}

/** 入力文字列が妥当なパターンなら(オン, オフ, 継続)のms値を返す。 */
private fun parseVibrationPatternInput(onMs: String, offMs: String, durationMs: String): Triple<Long, Long, Long>? {
    val on = onMs.toLongOrNull() ?: return null
    val off = offMs.toLongOrNull() ?: return null
    val duration = durationMs.toLongOrNull() ?: return null
    return if (VibrationPatternPlayer.isValid(on, off, duration)) Triple(on, off, duration) else null
}

private val VIBRATION_PATTERN_INPUT_HINT =
    "オン${VibrationPatternPlayer.MIN_ON_MS}ms以上、オフは0(連続振動)か${VibrationPatternPlayer.MIN_OFF_MS}ms以上、" +
        "継続は1〜${VibrationPatternPlayer.MAX_DURATION_MS}msで入力してください"

@Composable
fun ManageVibrationPatternsDialog(
    patterns: List<VibrationPattern>,
    onAdd: (String, Long, Long, Long) -> Unit,
    onUpdate: (VibrationPattern, String, Long, Long, Long) -> Unit,
    onDelete: (VibrationPattern) -> Unit,
    onPreview: (Long, Long, Long) -> Unit,
    onDismiss: () -> Unit
) {
    var newName by remember { mutableStateOf("") }
    var newOnMs by remember { mutableStateOf("1000") }
    var newOffMs by remember { mutableStateOf("500") }
    var newDurationMs by remember { mutableStateOf("5000") }
    var editingPatternId by remember { mutableStateOf<Long?>(null) }
    var editName by remember { mutableStateOf("") }
    var editOnMs by remember { mutableStateOf("") }
    var editOffMs by remember { mutableStateOf("") }
    var editDurationMs by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("バイブレーションパターンを編集") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "オン時間振動・オフ時間停止を、継続時間の間繰り返します(単位はms)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                patterns.forEach { pattern ->
                    if (editingPatternId == pattern.id) {
                        val parsed = parseVibrationPatternInput(editOnMs, editOffMs, editDurationMs)
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            VibrationPatternFields(
                                name = editName,
                                onNameChange = { editName = it },
                                onMs = editOnMs,
                                onOnMsChange = { editOnMs = it },
                                offMs = editOffMs,
                                onOffMsChange = { editOffMs = it },
                                durationMs = editDurationMs,
                                onDurationMsChange = { editDurationMs = it }
                            )
                            if (parsed == null) {
                                Text(
                                    text = VIBRATION_PATTERN_INPUT_HINT,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            Row {
                                TextButton(
                                    enabled = parsed != null,
                                    onClick = { parsed?.let { (on, off, duration) -> onPreview(on, off, duration) } }
                                ) {
                                    Text("試す")
                                }
                                TextButton(
                                    enabled = parsed != null && editName.isNotBlank(),
                                    onClick = {
                                        val (on, off, duration) = parsed ?: return@TextButton
                                        onUpdate(pattern, editName, on, off, duration)
                                        editingPatternId = null
                                    }
                                ) {
                                    Text("保存")
                                }
                                TextButton(onClick = { editingPatternId = null }) {
                                    Text("キャンセル")
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        editingPatternId = pattern.id
                                        editName = pattern.name
                                        editOnMs = pattern.onMs.toString()
                                        editOffMs = pattern.offMs.toString()
                                        editDurationMs = pattern.durationMs.toString()
                                    }
                            ) {
                                Text(pattern.name)
                                Text(
                                    text = vibrationPatternSummary(pattern),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = { onPreview(pattern.onMs, pattern.offMs, pattern.durationMs) }) {
                                Text("試す")
                            }
                            TextButton(onClick = { onDelete(pattern) }) {
                                Text("削除")
                            }
                        }
                    }
                }

                Text(text = "新しいパターンを追加", style = MaterialTheme.typography.titleSmall)
                val newParsed = parseVibrationPatternInput(newOnMs, newOffMs, newDurationMs)
                VibrationPatternFields(
                    name = newName,
                    onNameChange = { newName = it },
                    onMs = newOnMs,
                    onOnMsChange = { newOnMs = it },
                    offMs = newOffMs,
                    onOffMsChange = { newOffMs = it },
                    durationMs = newDurationMs,
                    onDurationMsChange = { newDurationMs = it }
                )
                if (newParsed == null) {
                    Text(
                        text = VIBRATION_PATTERN_INPUT_HINT,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Row {
                    TextButton(
                        enabled = newParsed != null,
                        onClick = { newParsed?.let { (on, off, duration) -> onPreview(on, off, duration) } }
                    ) {
                        Text("試す")
                    }
                    TextButton(
                        enabled = newParsed != null && newName.isNotBlank(),
                        onClick = {
                            val (on, off, duration) = newParsed ?: return@TextButton
                            onAdd(newName, on, off, duration)
                            newName = ""
                        }
                    ) {
                        Text("このパターンを登録")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("閉じる")
            }
        }
    )
}

/** タスク編集ダイアログの各項目の見出し。 */
@Composable
private fun EditTaskSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditTaskDialog(
    task: Task,
    allTasks: List<Task>,
    lists: List<TaskList> = emptyList(),
    savedLocations: List<SavedLocation> = emptyList(),
    vibrationPatterns: List<VibrationPattern> = emptyList(),
    allAttachments: List<TaskAttachment> = emptyList(),
    onConfirm: (task: Task, edits: TaskEdits) -> Unit,
    onAddSubtask: (Task, String) -> Unit,
    onToggleDone: (Task) -> Unit,
    onAddAttachment: (Task, Uri) -> Unit = { _, _ -> },
    onLaunchCamera: (Task) -> Unit = {},
    onDeleteAttachment: (TaskAttachment) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val attachments = allAttachments.filter { it.taskId == task.attachmentGroupId() }
    val attachmentPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> uris.forEach { onAddAttachment(task, it) } }
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris -> uris.forEach { onAddAttachment(task, it) } }
    var showAttachmentSourceDialog by remember { mutableStateOf(false) }
    var title by remember(task.id) { mutableStateOf(task.title) }
    var listId by remember(task.id) { mutableStateOf(task.listId) }
    val tags = LocalTaskTags.current
    var selectedTagIds by remember(task.id) { mutableStateOf(TaskTags.parse(task.tagIds).toSet()) }
    var url by remember(task.id) { mutableStateOf(task.url ?: "") }
    var memo by remember(task.id) { mutableStateOf(task.memo ?: "") }
    // 項目ごとに一意なキーを振る(新規追加分はnextChecklistKeyから採番)。
    var checklistItems by remember(task.id) {
        mutableStateOf(Checklist.parse(task.checklist).mapIndexed { i, item -> EditingChecklistItem(i, item) })
    }
    var nextChecklistKey by remember(task.id) { mutableIntStateOf(checklistItems.size) }
    var checklistInput by remember(task.id) { mutableStateOf("") }
    val checklistTemplateSupport = LocalChecklistTemplates.current
    var showChecklistTemplatePicker by remember { mutableStateOf(false) }
    var showSaveChecklistTemplate by remember { mutableStateOf(false) }
    var dueAt by remember(task.id) { mutableStateOf(task.dueAt) }
    var repeatRule by remember(task.id) { mutableStateOf(task.repeatRule) }
    var selectedDays by remember(task.id) {
        mutableStateOf(RepeatRule.parseDaysOfWeek(task.repeatDaysOfWeek))
    }
    var repeatIntervalInput by remember(task.id) {
        mutableStateOf(task.repeatIntervalDays?.toString() ?: "")
    }
    // 不定期: 開いた時点の期限の日付。期限切れでも未完了の今回分が黙って消えないよう、過去でもこの日付は残す。
    val originalDueDate = remember(task.id) {
        task.dueAt?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }
    }
    // 不定期の日付。過去の日付は保存時に削除する仕様のため、開いた時点で既に過ぎた分は表示しない
    // (今の期限の日付を除く)。
    var customDates by remember(task.id) {
        val today = LocalDate.now()
        mutableStateOf(
            RepeatRule.parseDates(task.repeatDates).filter { it >= today || it == originalDueDate }.toSet()
        )
    }
    var skipHolidays by remember(task.id) { mutableStateOf(task.skipHolidays) }
    // 繰り返しシリーズの添付ファイルの保持件数(「すべて保持」/「最新N件」)。
    var keepLatestAttachments by remember(task.id) { mutableStateOf(task.attachmentKeepCount != null) }
    var attachmentKeepCountInput by remember(task.id) {
        mutableStateOf((task.attachmentKeepCount ?: AttachmentRetention.MIN_KEEP_COUNT).toString())
    }
    var pauseStart by remember(task.id) { mutableStateOf(RepeatRule.parseDate(task.pauseStartDate)) }
    var pauseEnd by remember(task.id) { mutableStateOf(RepeatRule.parseDate(task.pauseEndDate)) }
    var showPausePicker by remember { mutableStateOf(false) }
    var autoSnoozeMinutes by remember(task.id) { mutableStateOf(task.autoSnoozeMinutes) }
    var notifyOnlyMode by remember(task.id) { mutableStateOf(task.notifyOnlyMode) }
    var persistentNotification by remember(task.id) { mutableStateOf(task.persistentNotification) }
    var vibrationPatternId by remember(task.id) { mutableStateOf(task.vibrationPatternId) }
    var vibrationEnabled by remember(task.id) { mutableStateOf(task.vibrationPatternId != null) }
    // 選択中のIDが登録済みパターンに無い(削除済み等)場合は未選択として扱う。
    val vibrationPatternSelected = vibrationPatterns.any { it.id == vibrationPatternId }
    // 設定画面で変更した時刻をダイアログを開くたびに反映するため、ここで直接読み込む。
    val dueTimePresets = remember { DueTimePresetSettings.getAll(context) }
    // 「当日朝/昼/夕/夜」チップの有効/無効を時刻の経過に追従させるため、現在時刻を定期的に更新する。
    var dueSlotNowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            dueSlotNowMillis = System.currentTimeMillis()
        }
    }
    var showDatePicker by remember { mutableStateOf(false) }
    var pendingDateMillis by remember { mutableStateOf<Long?>(null) }
    var subtaskInput by remember(task.id) { mutableStateOf("") }
    var nestedTask by remember { mutableStateOf<Task?>(null) }
    val subtasks = allTasks.filter { it.parentTaskId == task.id }

    var locationTab by remember(task.id) {
        val matchesSavedLocation = task.latitude != null && task.longitude != null &&
            savedLocations.any { it.latitude == task.latitude && it.longitude == task.longitude }
        mutableStateOf(if (matchesSavedLocation) LocationSourceTab.SAVED else LocationSourceTab.ADDRESS)
    }
    var addressInput by remember(task.id) { mutableStateOf(task.locationName ?: "") }
    var resolvedLocation by remember(task.id) {
        mutableStateOf(
            if (task.latitude != null && task.longitude != null) {
                GeocodeResult(task.locationName ?: "", task.latitude, task.longitude)
            } else {
                null
            }
        )
    }
    var locationSearchError by remember(task.id) { mutableStateOf<String?>(null) }
    var radiusMeters by remember(task.id) { mutableStateOf(task.radiusMeters ?: 300) }
    var notifyOnArrival by remember(task.id) { mutableStateOf(task.notifyOnArrival) }
    var notifyOnDeparture by remember(task.id) { mutableStateOf(task.notifyOnDeparture) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("タスクを編集") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                EditTaskSectionTitle("タイトル")
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                EditTaskSectionTitle("リスト")
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    item {
                        FilterChip(
                            selected = listId == null,
                            onClick = { listId = null },
                            label = { Text("なし") }
                        )
                    }
                    items(lists, key = { it.id }) { list ->
                        FilterChip(
                            selected = listId == list.id,
                            onClick = { listId = list.id },
                            label = { Text(list.name) }
                        )
                    }
                }
                EditTaskSectionTitle("タグ")
                if (tags.isEmpty()) {
                    Text(
                        text = "設定画面の「タグを編集」から追加できます",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    // 複数選択可。タップで付与/解除を切り替える。
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(tags, key = { it.id }) { tag ->
                            val selected = tag.id in selectedTagIds
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    selectedTagIds = if (selected) selectedTagIds - tag.id else selectedTagIds + tag.id
                                },
                                label = { Text(tag.name) }
                            )
                        }
                    }
                }
                EditTaskSectionTitle("期限")
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = dueAt?.let { formatDueAt(it) } ?: "期限なし",
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { showDatePicker = true }) {
                        Text("設定")
                    }
                    if (dueAt != null) {
                        TextButton(onClick = { dueAt = null }) {
                            Text("クリア")
                        }
                    }
                }
                // 当日・明日・相対時間の3グループをそれぞれ別の行に並べる(各行は幅が足りなければ横スクロール)。
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // 当日朝/昼/夕/夜: 時刻を過ぎた時間帯は過去日時にならないよう無効化する。
                    items(DueTimeSlot.entries) { slot ->
                        val minuteOfDay = dueTimePresets[slot] ?: slot.defaultMinuteOfDay
                        AssistChip(
                            onClick = {
                                val now = System.currentTimeMillis()
                                val candidate = todayAtMinuteOfDay(now, minuteOfDay)
                                if (candidate > now) dueAt = candidate
                            },
                            enabled = todayAtMinuteOfDay(dueSlotNowMillis, minuteOfDay) > dueSlotNowMillis,
                            label = { Text("当日${slot.label} ${formatMinuteOfDay(minuteOfDay)}") }
                        )
                    }
                }
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // 明日の朝/昼/夕/夜: 翌日の日付なので常に未来日時になり、無効化はしない。
                    items(DueTimeSlot.entries) { slot ->
                        val minuteOfDay = dueTimePresets[slot] ?: slot.defaultMinuteOfDay
                        AssistChip(
                            onClick = { dueAt = tomorrowAtMinuteOfDay(System.currentTimeMillis(), minuteOfDay) },
                            label = { Text("明日の${slot.label} ${formatMinuteOfDay(minuteOfDay)}") }
                        )
                    }
                }
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(DUE_QUICK_OPTIONS) { (label, computeDueAt) ->
                        AssistChip(
                            onClick = { dueAt = computeDueAt(System.currentTimeMillis()) },
                            label = { Text(label) }
                        )
                    }
                }

                EditTaskSectionTitle("繰り返し")
                // 選択肢が画面幅に収まらないため横スクロールにする。
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(REPEAT_RULE_OPTIONS) { (value, label) ->
                        FilterChip(
                            selected = repeatRule == value,
                            onClick = { repeatRule = value },
                            label = { Text(label) }
                        )
                    }
                }
                if (repeatRule == RepeatRule.AFTER_COMPLETION) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("完了から")
                        OutlinedTextField(
                            value = repeatIntervalInput,
                            onValueChange = { repeatIntervalInput = it.filter { c -> c.isDigit() } },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .width(96.dp)
                                .padding(horizontal = 8.dp)
                        )
                        Text("日後")
                    }
                    if (parseRepeatIntervalDays(repeatIntervalInput) == null) {
                        Text(
                            text = "${RepeatRule.INTERVAL_DAYS_RANGE.first}〜${RepeatRule.INTERVAL_DAYS_RANGE.last}" +
                                "の日数を入力してください",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (dueAt == null) {
                        Text(
                            text = "期限が未設定の場合、完了しても次回分は作成されません",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (repeatRule == RepeatRule.CUSTOM_DATES) {
                    CustomDatesPicker(
                        selected = customDates,
                        today = LocalDate.now(),
                        onSelectedChange = { customDates = it },
                        keptPastDate = originalDueDate
                    )
                    if (customDates.isEmpty()) {
                        Text(
                            text = "日付を1つ以上選択してください",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (dueAt == null) {
                        Text(
                            text = "不定期では期限の時刻を使うため、期限を設定してください",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        Text(
                            text = "期限の日付は選択した最も早い日に合わせて保存され、時刻は期限の時刻を使います",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (repeatRule == RepeatRule.WEEKLY_DAYS) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        WEEKDAY_LABELS.forEach { (value, label) ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Checkbox(
                                    checked = value in selectedDays,
                                    onCheckedChange = { checked ->
                                        selectedDays = if (checked) {
                                            selectedDays + value
                                        } else {
                                            selectedDays - value
                                        }
                                    }
                                )
                                Text(text = label, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    if (selectedDays.isEmpty()) {
                        Text(
                            text = "曜日を1つ以上選択してください",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                if (RepeatRule.supportsSkip(repeatRule)) {
                    // 祝日・一時停止期間にあたる回は飛ばす(不定期は日付を明示指定しているため対象外)。
                    FilterChip(
                        selected = skipHolidays,
                        onClick = { skipHolidays = !skipHolidays },
                        label = { Text("祝日をスキップ") }
                    )
                    if (skipHolidays && LocalHolidays.current.isEmpty()) {
                        Text(
                            text = "祝日データが未取得のため、取得できるまでは祝日もスキップされません" +
                                "(設定画面の「祝日データ」から取得できます)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val start = pauseStart
                        val end = pauseEnd
                        Text(
                            text = if (start != null && end != null) {
                                "一時停止: ${formatShortDateWithDay(start)}〜${formatShortDateWithDay(end)}"
                            } else {
                                "一時停止: なし"
                            },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { showPausePicker = true }) {
                            Text("期間を選択")
                        }
                        if (start != null || end != null) {
                            TextButton(onClick = {
                                pauseStart = null
                                pauseEnd = null
                            }) {
                                Text("解除")
                            }
                        }
                    }
                    val pauseStartValue = pauseStart
                    val pauseEndValue = pauseEnd
                    if (pauseStartValue != null && pauseEndValue != null &&
                        !RepeatRule.isValidPause(pauseStartValue, pauseEndValue)
                    ) {
                        Text(
                            text = "一時停止期間は${RepeatRule.MAX_PAUSE_DAYS}日以内で指定してください",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (skipHolidays || pauseStart != null) {
                        Text(
                            text = "対象の日にあたる回は作成・通知せず、次の回へ進めます。" +
                                "今の期限が対象の日の場合も保存時に次の回へ進めます",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                EditTaskSectionTitle("通知のみタスク")
                FilterChip(
                    selected = notifyOnlyMode,
                    onClick = {
                        notifyOnlyMode = !notifyOnlyMode
                        if (notifyOnlyMode) autoSnoozeMinutes = null
                    },
                    label = { Text("通知のみタスクとして有効にする") }
                )

                if (!notifyOnlyMode) {
                    EditTaskSectionTitle("通知方法")
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(
                            selected = !persistentNotification,
                            onClick = { persistentNotification = false },
                            label = { Text("通常") }
                        )
                        FilterChip(
                            selected = persistentNotification,
                            onClick = { persistentNotification = true },
                            label = { Text("常駐") }
                        )
                    }
                    if (persistentNotification) {
                        Text(
                            text = "期限が来てからタスクを完了するまで通知を表示し続けます(位置情報の通知は対象外)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    EditTaskSectionTitle("オートスヌーズ")
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        item {
                            FilterChip(
                                selected = autoSnoozeMinutes == null,
                                onClick = { autoSnoozeMinutes = null },
                                label = { Text("なし") }
                            )
                        }
                        items(ReminderScheduler.SNOOZE_OPTIONS) { option ->
                            FilterChip(
                                selected = autoSnoozeMinutes == option.minutes,
                                onClick = { autoSnoozeMinutes = option.minutes },
                                label = { Text(option.label) }
                            )
                        }
                    }
                }

                EditTaskSectionTitle("バイブレーションパターン")
                FilterChip(
                    selected = vibrationEnabled,
                    onClick = { vibrationEnabled = !vibrationEnabled },
                    label = { Text("バイブレーションパターンを有効にする") }
                )
                if (vibrationEnabled) {
                    if (vibrationPatterns.isEmpty()) {
                        Text(
                            text = "パターンが登録されていません。設定画面の「バイブレーション」から登録してください",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(vibrationPatterns, key = { it.id }) { pattern ->
                                FilterChip(
                                    selected = vibrationPatternId == pattern.id,
                                    onClick = { vibrationPatternId = pattern.id },
                                    label = { Text(pattern.name) }
                                )
                            }
                        }
                        if (!vibrationPatternSelected) {
                            Text(
                                text = "使用するパターンを選択してください",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                EditTaskSectionTitle("位置")
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    item {
                        FilterChip(
                            selected = locationTab == LocationSourceTab.ADDRESS,
                            onClick = {
                                locationTab = LocationSourceTab.ADDRESS
                                resolvedLocation = null
                                locationSearchError = null
                            },
                            label = { Text("住所で指定") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = locationTab == LocationSourceTab.CURRENT,
                            onClick = {
                                locationTab = LocationSourceTab.CURRENT
                                resolvedLocation = null
                                locationSearchError = null
                            },
                            label = { Text("現在地を使う") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = locationTab == LocationSourceTab.SAVED,
                            onClick = {
                                locationTab = LocationSourceTab.SAVED
                                resolvedLocation = null
                                locationSearchError = null
                            },
                            label = { Text("登録済みから選択") }
                        )
                    }
                }

                when (locationTab) {
                    LocationSourceTab.ADDRESS -> LocationPicker(
                        mode = LocationInputMode.ADDRESS,
                        addressInput = addressInput,
                        onAddressInputChange = { addressInput = it },
                        onResolved = {
                            resolvedLocation = it
                            locationSearchError = null
                        },
                        onError = {
                            resolvedLocation = null
                            locationSearchError = it
                        }
                    )
                    LocationSourceTab.CURRENT -> LocationPicker(
                        mode = LocationInputMode.CURRENT,
                        addressInput = addressInput,
                        onAddressInputChange = { addressInput = it },
                        onResolved = {
                            resolvedLocation = it
                            locationSearchError = null
                        },
                        onError = {
                            locationSearchError = it
                        }
                    )
                    LocationSourceTab.SAVED -> {
                        if (savedLocations.isEmpty()) {
                            Text(
                                text = "登録済みの場所がありません。「場所を編集」から追加できます。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                items(savedLocations, key = { it.id }) { location ->
                                    FilterChip(
                                        selected = resolvedLocation?.name == location.name &&
                                            resolvedLocation?.latitude == location.latitude &&
                                            resolvedLocation?.longitude == location.longitude,
                                        onClick = {
                                            resolvedLocation = GeocodeResult(
                                                location.name,
                                                location.latitude,
                                                location.longitude
                                            )
                                            radiusMeters = location.radiusMeters
                                            locationSearchError = null
                                        },
                                        label = { Text(location.name) }
                                    )
                                }
                            }
                        }
                    }
                }

                resolvedLocation?.let { location ->
                    Text(
                        text = "✓ ${location.name.ifBlank { "選択した場所" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                locationSearchError?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (resolvedLocation != null) {
                    Text(text = "半径", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(100, 300, 500, 1000).forEach { meters ->
                            FilterChip(
                                selected = radiusMeters == meters,
                                onClick = { radiusMeters = meters },
                                label = { Text(radiusLabel(meters)) }
                            )
                        }
                    }

                    Text(text = "通知タイミング", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(
                            selected = notifyOnArrival,
                            onClick = { notifyOnArrival = !notifyOnArrival },
                            label = { Text("到着時") }
                        )
                        FilterChip(
                            selected = notifyOnDeparture,
                            onClick = { notifyOnDeparture = !notifyOnDeparture },
                            label = { Text("離脱時") }
                        )
                    }
                    if (!notifyOnArrival && !notifyOnDeparture) {
                        Text(
                            text = "通知タイミングを1つ以上選択してください",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    TextButton(onClick = {
                        resolvedLocation = null
                        addressInput = ""
                        notifyOnArrival = false
                        notifyOnDeparture = false
                        locationSearchError = null
                    }) {
                        Text("位置をクリア")
                    }
                }

                EditTaskSectionTitle("URL")
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                EditTaskSectionTitle("メモ")
                OutlinedTextField(
                    value = memo,
                    onValueChange = { memo = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3
                )

                EditTaskSectionTitle("チェックリスト")
                checklistItems.forEachIndexed { index, editing ->
                    key(editing.key) {
                        val item = editing.item
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // 編集画面ではチェック状態は変更できない(詳細画面でトグルする)ため、状態の表示のみ。
                            Text(text = if (item.checked) "☑" else "☐")
                            OutlinedTextField(
                                value = item.text,
                                onValueChange = { text ->
                                    checklistItems = checklistItems.toMutableList().apply {
                                        // 項目は1行のみ(改行は空白にする)。
                                        set(index, editing.copy(item = item.copy(text = Checklist.toSingleLine(text))))
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 4.dp),
                                singleLine = true
                            )
                            IconButton(
                                onClick = {
                                    checklistItems = checklistItems.toMutableList().apply {
                                        add(index - 1, removeAt(index))
                                    }
                                },
                                enabled = index > 0,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Text("↑")
                            }
                            IconButton(
                                onClick = {
                                    checklistItems = checklistItems.toMutableList().apply {
                                        add(index + 1, removeAt(index))
                                    }
                                },
                                enabled = index < checklistItems.lastIndex,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Text("↓")
                            }
                            IconButton(
                                onClick = {
                                    checklistItems = checklistItems.toMutableList().apply { removeAt(index) }
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Text("✕")
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // 複数行で入力すると各行が1項目として追加される。
                    OutlinedTextField(
                        value = checklistInput,
                        onValueChange = { checklistInput = it },
                        modifier = Modifier.weight(1f),
                        label = { Text("項目を追加(改行で複数)") }
                    )
                    TextButton(onClick = {
                        val added = Checklist.itemsFromInput(checklistInput)
                        checklistItems = checklistItems +
                            added.mapIndexed { i, item -> EditingChecklistItem(nextChecklistKey + i, item) }
                        nextChecklistKey += added.size
                        checklistInput = ""
                    }) {
                        Text("追加")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TextButton(onClick = { showChecklistTemplatePicker = true }) {
                        Text("テンプレートから追加")
                    }
                    // 未確定の入力欄の内容も含めて保存する(「保存」時と同じく項目として扱う)。
                    TextButton(
                        onClick = { showSaveChecklistTemplate = true },
                        // 文言を空にした項目は保存されないため、保存できる項目が1つも無ければ押せないようにする。
                        enabled = Checklist.formatTemplate(
                            checklistItems.map { it.item } + Checklist.itemsFromInput(checklistInput)
                        ) != null
                    ) {
                        Text("テンプレートとして保存")
                    }
                }

                EditTaskSectionTitle("添付ファイル")
                attachments.forEach { attachment ->
                    AttachmentRow(
                        attachment = attachment,
                        onOpen = {
                            try {
                                context.startActivity(AttachmentStorage.openIntent(context, attachment))
                            } catch (e: ActivityNotFoundException) {
                                Toast.makeText(context, "開けるアプリが見つかりません", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onDelete = { onDeleteAttachment(attachment) }
                    )
                }
                // 保持件数の変更が未保存のまま追加すると、保存済みの(表示と異なる)件数で古い添付が削除されてしまうため、
                // 変更を保存するまで追加できないようにする。
                val displayedKeepCount = if (repeatRule != null && keepLatestAttachments) {
                    AttachmentRetention.parseKeepCount(attachmentKeepCountInput)
                } else {
                    null
                }
                val keepCountUnsaved = displayedKeepCount != task.attachmentKeepCount
                TextButton(
                    onClick = { showAttachmentSourceDialog = true },
                    enabled = !keepCountUnsaved
                ) {
                    Text("ファイルを追加")
                }
                if (keepCountUnsaved) {
                    Text(
                        text = "保持の設定を変更したため、保存してから追加してください",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (repeatRule != null) {
                    // 繰り返しシリーズ全体で共有する添付ファイルの保持件数。新しい添付を追加したときに、
                    // 件数を超えた古い分を自動で削除する(完了しただけでは削除しない)。
                    Text(
                        text = "繰り返しでの保持",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !keepLatestAttachments,
                            onClick = { keepLatestAttachments = false },
                            label = { Text("すべて保持") }
                        )
                        FilterChip(
                            selected = keepLatestAttachments,
                            onClick = { keepLatestAttachments = true },
                            label = { Text("最新のみ保持") }
                        )
                    }
                    if (keepLatestAttachments) {
                        OutlinedTextField(
                            value = attachmentKeepCountInput,
                            onValueChange = { attachmentKeepCountInput = it.filter { c -> c.isDigit() }.take(2) },
                            label = { Text("保持する件数") },
                            suffix = { Text("件") },
                            singleLine = true,
                            isError = AttachmentRetention.parseKeepCount(attachmentKeepCountInput) == null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(160.dp)
                        )
                        Text(
                            text = if (AttachmentRetention.parseKeepCount(attachmentKeepCountInput) == null) {
                                "${AttachmentRetention.MIN_KEEP_COUNT}〜${AttachmentRetention.MAX_KEEP_COUNT}件で指定してください"
                            } else {
                                "ファイルを追加したとき、この件数を超えた古い添付ファイルを自動で削除します" +
                                    "(繰り返しの全回で共通)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (AttachmentRetention.parseKeepCount(attachmentKeepCountInput) == null) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }

                EditTaskSectionTitle("サブタスク")
                subtasks.forEach { subtask ->
                    SubtaskTreeRow(
                        task = subtask,
                        allTasks = allTasks,
                        depth = 0,
                        onToggleDone = onToggleDone,
                        onOpenTask = { nestedTask = it }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    OutlinedTextField(
                        value = subtaskInput,
                        onValueChange = { subtaskInput = it },
                        modifier = Modifier.weight(1f),
                        label = { Text("サブタスクを追加") },
                        singleLine = true
                    )
                    TextButton(onClick = {
                        onAddSubtask(task, subtaskInput)
                        subtaskInput = ""
                    }) {
                        Text("追加")
                    }
                }
            }
        },
        confirmButton = {
            val pauseStartValue = pauseStart
            val pauseEndValue = pauseEnd
            val pauseValid = !RepeatRule.supportsSkip(repeatRule) || pauseStartValue == null || pauseEndValue == null ||
                RepeatRule.isValidPause(pauseStartValue, pauseEndValue)
            val repeatValid = pauseValid && when (repeatRule) {
                RepeatRule.WEEKLY_DAYS -> selectedDays.isNotEmpty()
                RepeatRule.AFTER_COMPLETION -> parseRepeatIntervalDays(repeatIntervalInput) != null
                RepeatRule.CUSTOM_DATES -> dueAt != null && customDates.isNotEmpty()
                else -> true
            }
            val locationValid = resolvedLocation == null || notifyOnArrival || notifyOnDeparture
            val vibrationValid = !vibrationEnabled || vibrationPatternSelected
            val keepCountValid = repeatRule == null || !keepLatestAttachments ||
                AttachmentRetention.parseKeepCount(attachmentKeepCountInput) != null
            val canSave = repeatValid && locationValid && vibrationValid && keepCountValid
            TextButton(
                enabled = canSave,
                onClick = {
                    val daysOfWeek = if (repeatRule == RepeatRule.WEEKLY_DAYS) {
                        RepeatRule.formatDaysOfWeek(selectedDays)
                    } else {
                        null
                    }
                    // 不定期は過去の日付を除き、期限を最も早い日付+期限の時刻に合わせる。保存ボタンを押すまでに
                    // 日付が変わって有効な日付が無くなった場合は保存しない。
                    val customAligned = if (repeatRule == RepeatRule.CUSTOM_DATES) {
                        val currentDueAt = dueAt ?: return@TextButton
                        val today = LocalDate.now()
                        // 今の期限の日付は過去でも残す(それより前の過去日は削除)。
                        // ダイアログを開いたまま日付が変わった場合に、編集前の期限の日付以外の過去日が残らないよう先に絞り込む。
                        val keptDates = customDates.filter { it >= today || it == originalDueDate }
                        val keepFrom = originalDueDate?.takeIf { it < today && it in keptDates } ?: today
                        RepeatRule.alignCustomDates(currentDueAt, keptDates, keepFrom)
                            ?: return@TextButton
                    } else {
                        null
                    }
                    val location = resolvedLocation
                    onConfirm(
                        task,
                        TaskEdits(
                            title = title,
                            listId = listId,
                            tagIds = TaskTags.format(selectedTagIds),
                            dueAt = customAligned?.first ?: dueAt,
                            repeatRule = repeatRule,
                            repeatDaysOfWeek = daysOfWeek,
                            repeatIntervalDays = if (repeatRule == RepeatRule.AFTER_COMPLETION) {
                                parseRepeatIntervalDays(repeatIntervalInput)
                            } else {
                                null
                            },
                            repeatDates = customAligned?.let { RepeatRule.formatDates(it.second) },
                            skipHolidays = skipHolidays && RepeatRule.supportsSkip(repeatRule),
                            pauseStartDate = pauseStart?.takeIf { RepeatRule.supportsSkip(repeatRule) }?.toString(),
                            pauseEndDate = pauseEnd?.takeIf { RepeatRule.supportsSkip(repeatRule) }?.toString(),
                            locationName = location?.name,
                            latitude = location?.latitude,
                            longitude = location?.longitude,
                            radiusMeters = if (location != null) radiusMeters else null,
                            notifyOnArrival = location != null && notifyOnArrival,
                            notifyOnDeparture = location != null && notifyOnDeparture,
                            url = normalizeUrl(url),
                            memo = memo.trim().ifBlank { null },
                            // 「追加」を押さずに保存した入力欄の内容も項目として取り込む。
                            checklist = Checklist.format(
                                checklistItems.map { it.item } + Checklist.itemsFromInput(checklistInput)
                            ),
                            autoSnoozeMinutes = if (notifyOnlyMode) null else autoSnoozeMinutes,
                            notifyOnlyMode = notifyOnlyMode,
                            persistentNotification = persistentNotification && !notifyOnlyMode,
                            vibrationPatternId = if (vibrationEnabled) vibrationPatternId else null,
                            attachmentKeepCount = if (repeatRule != null && keepLatestAttachments) {
                                AttachmentRetention.parseKeepCount(attachmentKeepCountInput)
                            } else {
                                null
                            }
                        )
                    )
                }
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("キャンセル")
            }
        }
    )

    if (showDatePicker) {
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = dueAt ?: todayAsDatePickerMillis()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    dateState.selectedDateMillis?.let { pendingDateMillis = it }
                    showDatePicker = false
                }) {
                    Text("次へ")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("キャンセル")
                }
            }
        ) {
            DatePicker(state = dateState)
        }
    }

    if (showPausePicker) {
        // DatePicker系の日付はUTCの0時(epoch millis)で表現されるため、LocalDateとはUTCで相互変換する。
        val rangeState = rememberDateRangePickerState(
            initialSelectedStartDateMillis = pauseStart?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
            initialSelectedEndDateMillis = pauseEnd?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
            yearRange = 2000..2100
        )
        DatePickerDialog(
            onDismissRequest = { showPausePicker = false },
            confirmButton = {
                TextButton(
                    enabled = rangeState.selectedStartDateMillis != null,
                    onClick = {
                        val startMillis = rangeState.selectedStartDateMillis ?: return@TextButton
                        // 終了日を選ばなかった場合は開始日の1日だけを一時停止にする。
                        val endMillis = rangeState.selectedEndDateMillis ?: startMillis
                        pauseStart = Instant.ofEpochMilli(startMillis).atZone(ZoneOffset.UTC).toLocalDate()
                        pauseEnd = Instant.ofEpochMilli(endMillis).atZone(ZoneOffset.UTC).toLocalDate()
                        showPausePicker = false
                    }
                ) {
                    Text("設定")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPausePicker = false }) {
                    Text("キャンセル")
                }
            }
        ) {
            DateRangePicker(
                state = rangeState,
                title = { Text("一時停止する期間", modifier = Modifier.padding(start = 24.dp, top = 16.dp)) },
                modifier = Modifier.weight(1f)
            )
        }
    }

    pendingDateMillis?.let { dateMillis ->
        val defaultTime = dueAt?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalTime() }
            ?: LocalTime.now()
        val timeState = rememberTimePickerState(
            initialHour = defaultTime.hour,
            initialMinute = defaultTime.minute,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { pendingDateMillis = null },
            title = { Text("時刻を選択") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = {
                    dueAt = combineDateAndTime(dateMillis, timeState.hour, timeState.minute)
                    pendingDateMillis = null
                }) {
                    Text("設定")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDateMillis = null }) {
                    Text("キャンセル")
                }
            }
        )
    }

    nestedTask?.let { nested ->
        EditTaskDialog(
            task = nested,
            allTasks = allTasks,
            lists = lists,
            savedLocations = savedLocations,
            vibrationPatterns = vibrationPatterns,
            allAttachments = allAttachments,
            onConfirm = { t, edits ->
                onConfirm(t, edits)
                nestedTask = null
            },
            onAddSubtask = onAddSubtask,
            onToggleDone = onToggleDone,
            onAddAttachment = onAddAttachment,
            onLaunchCamera = onLaunchCamera,
            onDeleteAttachment = onDeleteAttachment,
            onDismiss = { nestedTask = null }
        )
    }

    if (showChecklistTemplatePicker) {
        ChecklistTemplatePickerDialog(
            templates = checklistTemplateSupport.templates,
            onSelect = { template ->
                // テンプレートの項目を未チェックで末尾に追加する(既存項目と重複していてもそのまま追加)。
                val added = Checklist.parse(template.items).map { it.copy(checked = false) }
                checklistItems = checklistItems +
                    added.mapIndexed { i, item -> EditingChecklistItem(nextChecklistKey + i, item) }
                nextChecklistKey += added.size
                showChecklistTemplatePicker = false
            },
            onDismiss = { showChecklistTemplatePicker = false }
        )
    }

    if (showSaveChecklistTemplate) {
        SaveChecklistTemplateDialog(
            existingNames = checklistTemplateSupport.templates.map { it.name }.toSet(),
            onSave = { name, overwrite, onResult ->
                checklistTemplateSupport.onSave(
                    name,
                    checklistItems.map { it.item } + Checklist.itemsFromInput(checklistInput),
                    overwrite,
                    onResult
                )
            },
            onSaved = { name ->
                showSaveChecklistTemplate = false
                Toast.makeText(context, "テンプレート「$name」を保存しました", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showSaveChecklistTemplate = false }
        )
    }

    if (showAttachmentSourceDialog) {
        AlertDialog(
            onDismissRequest = { showAttachmentSourceDialog = false },
            title = { Text("添付ファイルの選択方法") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        showAttachmentSourceDialog = false
                        attachmentPicker.launch(arrayOf("*/*"))
                    }) {
                        Text("全ファイルから選択")
                    }
                    TextButton(onClick = {
                        showAttachmentSourceDialog = false
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) {
                        Text("写真から選択")
                    }
                    TextButton(onClick = {
                        showAttachmentSourceDialog = false
                        onLaunchCamera(task)
                    }) {
                        Text("カメラを起動")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAttachmentSourceDialog = false }) {
                    Text("キャンセル")
                }
            }
        )
    }
}

/**
 * 添付ファイルの「カメラを起動」で、カメラアプリでの撮影→確認ダイアログ→添付までを扱う。
 * 編集ダイアログ等は撮影中にActivityが再生成される(回転・メモリ不足によるプロセス終了)と閉じてしまうため、
 * 撮影結果を確実に受け取れるよう、常に表示される画面のルートで撮影用のランチャーと状態(対象タスクのidと
 * 一時ファイルのパス。`rememberSaveable`で保存)を持つ。[content]には撮影を開始する関数を渡す。
 */
@Composable
private fun CameraAttachmentHost(
    retryRequest: CapturedPhotoRetry?,
    onRetryConsumed: () -> Unit,
    onAddCapturedPhoto: (taskId: Long, photo: File) -> Unit,
    content: @Composable (onLaunchCamera: (Task) -> Unit) -> Unit
) {
    val context = LocalContext.current
    // カメラアプリに撮影させている一時ファイルと、その撮影の対象タスク。
    var pendingTaskId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }
    // 撮影済みで、添付するか撮り直すかの確認待ちの一時ファイルと、その対象タスク。
    var capturedTaskId by rememberSaveable { mutableStateOf<Long?>(null) }
    var capturedPath by rememberSaveable { mutableStateOf<String?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val path = pendingPath ?: return@rememberLauncherForActivityResult
        val taskId = pendingTaskId
        pendingPath = null
        pendingTaskId = null
        val photo = File(path)
        if (success && taskId != null && photo.length() > 0) {
            capturedTaskId = taskId
            capturedPath = path
        } else {
            // 撮影をキャンセルした場合(空のまま返るカメラアプリもある)は一時ファイルを残さない。
            photo.delete()
        }
    }
    val launchCamera: (Long) -> Unit = { taskId ->
        var photo: File? = null
        try {
            val created = AttachmentStorage.createCameraFile(context)
            photo = created
            pendingTaskId = taskId
            pendingPath = created.absolutePath
            cameraLauncher.launch(AttachmentStorage.cameraUri(context, created))
        } catch (e: ActivityNotFoundException) {
            pendingTaskId = null
            pendingPath = null
            photo?.delete()
            Toast.makeText(context, "カメラアプリが見つかりません", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            // 一時ファイルを作れない(空き容量不足等)場合もアプリを落とさない。
            pendingTaskId = null
            pendingPath = null
            photo?.delete()
            Toast.makeText(context, "カメラを起動できませんでした", Toast.LENGTH_SHORT).show()
        }
    }

    // 添付に失敗した写真(一時ファイルは残っている)は、確認ダイアログを出し直して再試行できるようにする。
    LaunchedEffect(retryRequest) {
        val retry = retryRequest ?: return@LaunchedEffect
        if (File(retry.path).exists()) {
            capturedTaskId = retry.taskId
            capturedPath = retry.path
        }
        onRetryConsumed()
    }

    content { task -> launchCamera(task.id) }

    val path = capturedPath
    val taskId = capturedTaskId
    if (path != null && taskId != null) {
        val photo = File(path)
        val clear = {
            capturedPath = null
            capturedTaskId = null
        }
        CapturedPhotoConfirmDialog(
            photo = photo,
            onAdd = {
                clear()
                onAddCapturedPhoto(taskId, photo)
            },
            onRetake = {
                clear()
                photo.delete()
                launchCamera(taskId)
            },
            onCancel = {
                clear()
                photo.delete()
            }
        )
    }
}

/**
 * カメラで撮影した写真[photo]をプレビュー表示し、添付するか撮り直すかを確認するダイアログ。
 * 誤操作で写真を捨てないよう、ダイアログの外側のタップでは閉じない(戻る操作は「キャンセル」と同じ)。
 */
@Composable
private fun CapturedPhotoConfirmDialog(
    photo: File,
    onAdd: () -> Unit,
    onRetake: () -> Unit,
    onCancel: () -> Unit
) {
    // first: デコードが終わったか、second: デコード結果(失敗時はnull)。
    val preview by produceState<Pair<Boolean, Bitmap?>>(initialValue = false to null, photo.absolutePath) {
        value = true to withContext(Dispatchers.IO) { ImageCompressor.decodeOrientedPreview(photo, maxSize = 1080) }
    }
    AlertDialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text("撮影した写真") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val (decoded, current) = preview
                if (current != null) {
                    Image(
                        bitmap = current.asImageBitmap(),
                        contentDescription = "撮影した写真",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 400.dp)
                    )
                } else if (decoded) {
                    Text("写真のプレビューを表示できません", color = MaterialTheme.colorScheme.error)
                } else {
                    Text("読み込み中…")
                }
                Text("この写真を添付しますか?")
            }
        },
        confirmButton = {
            TextButton(onClick = onAdd) {
                Text("追加")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onCancel) {
                    Text("キャンセル")
                }
                TextButton(onClick = onRetake) {
                    Text("撮り直す")
                }
            }
        }
    )
}

private fun formatFileSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> "%.1fMB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> "%.1fKB".format(bytes / 1024.0)
    else -> "${bytes}B"
}

/** 画像添付のサムネイル用に、大きすぎないサイズへダウンサンプリングしてデコードする。 */
private fun decodeThumbnail(file: File, maxSize: Int = 200): Bitmap? {
    if (!file.exists()) return null
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxSize || bounds.outHeight / sampleSize > maxSize) {
            sampleSize *= 2
        }
        BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sampleSize })
    } catch (e: Exception) {
        null
    }
}

@Composable
private fun AttachmentThumbnail(attachment: TaskAttachment) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, attachment.storedFileName) {
        value = withContext(Dispatchers.IO) {
            decodeThumbnail(AttachmentStorage.file(context, attachment.storedFileName))
        }
    }
    val current = bitmap
    if (current != null) {
        Image(
            bitmap = current.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier.size(40.dp)
        )
    } else {
        Text(text = "📎")
    }
}

/**
 * [attachment]が画像またはPDFであれば、確認画面にインラインでプレビュー表示する。
 * プレビュー(PDFは各ページ)をタップすると[onOpenViewer]にページ番号(画像は0)を渡し、
 * 拡大できる全画面ビューア([AttachmentViewerDialog])を開かせる。
 * それ以外の形式はプレビュー非対応のため何も表示しない([AttachmentRow]のタップで
 * 外部アプリを開く導線のみとなる)。プレビューの背景は常に白で固定する(ダークテーマ上で
 * 透過部分のあるPDF・画像をプレビューすると、透過部分に暗い背景色が透けて文字等が
 * 読めなくなることがあるため)。
 */
@Composable
private fun AttachmentPreview(attachment: TaskAttachment, onOpenViewer: (page: Int) -> Unit) {
    val context = LocalContext.current
    when {
        attachment.mimeType?.startsWith("image/") == true -> {
            val bitmap by produceState<Bitmap?>(initialValue = null, attachment.storedFileName) {
                value = withContext(Dispatchers.IO) {
                    decodeThumbnail(AttachmentStorage.file(context, attachment.storedFileName), maxSize = 1080)
                }
            }
            bitmap?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = attachment.fileName,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenViewer(0) }
                        .background(Color.White)
                )
            }
        }
        attachment.mimeType == "application/pdf" -> {
            // first: 読み込みが終わったか、second: 各ページ(大きすぎてプレビューしない場合はnull)
            val loaded by produceState<Pair<Boolean, List<Bitmap>?>>(
                initialValue = false to null,
                attachment.storedFileName
            ) {
                value = true to withContext(Dispatchers.IO) {
                    renderPdfPages(AttachmentStorage.file(context, attachment.storedFileName))
                }
            }
            val (finished, pages) = loaded
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (finished && pages == null) {
                    // ページ数・解像度が大きく一覧ではプレビューしないPDFも、ビューアなら1ページずつ表示できる。
                    TextButton(onClick = { onOpenViewer(0) }) {
                        Text("拡大表示で開く")
                    }
                }
                pages?.forEachIndexed { index, page ->
                    Image(
                        bitmap = page.asImageBitmap(),
                        contentDescription = attachment.fileName,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenViewer(index) }
                            .background(Color.White)
                    )
                }
            }
        }
    }
}

/** 全ページ分のプレビュー用ビットマップの合計サイズがこれを超える場合はプレビューを諦める(OutOfMemoryError対策)。 */
private const val MAX_PDF_PREVIEW_BYTES = 64L * 1024 * 1024

/**
 * PDFの各ページを画面幅相当の解像度でBitmap化する。1ページずつ開いて閉じるためページ単位では安全だが、
 * 全ページ分のビットマップを同時に保持するため、合計サイズが[MAX_PDF_PREVIEW_BYTES]を超えるページ数・
 * 解像度のPDFではメモリ超過を避けるためプレビューせずnullを返す(呼び出し元は`AttachmentRow`のタップに
 * よる外部アプリでの表示にフォールバックする)。
 */
private fun renderPdfPages(file: File, targetWidthPx: Int = 1080): List<Bitmap>? {
    if (!file.exists()) return emptyList()
    return try {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                var estimatedBytes = 0L
                for (index in 0 until renderer.pageCount) {
                    renderer.openPage(index).use { page ->
                        val scale = targetWidthPx.toFloat() / page.width
                        val height = (page.height * scale).toInt()
                        estimatedBytes += targetWidthPx.toLong() * height * 4
                    }
                }
                if (estimatedBytes > MAX_PDF_PREVIEW_BYTES) return@use null
                (0 until renderer.pageCount).map { index ->
                    renderer.openPage(index).use { page ->
                        val scale = targetWidthPx.toFloat() / page.width
                        val bitmap = Bitmap.createBitmap(
                            targetWidthPx,
                            (page.height * scale).toInt(),
                            Bitmap.Config.ARGB_8888
                        )
                        val matrix = Matrix().apply { setScale(scale, scale) }
                        page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap
                    }
                }
            }
        }
    } catch (e: Exception) {
        emptyList()
    }
}

@Composable
private fun AttachmentRow(
    attachment: TaskAttachment,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    showDelete: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (attachment.mimeType?.startsWith("image/") == true) {
            AttachmentThumbnail(attachment)
        } else {
            Text(text = "📎")
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = attachment.fileName, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = formatFileSize(attachment.sizeBytes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (showDelete) {
            TextButton(onClick = onDelete) {
                Text("削除")
            }
        }
    }
}

@Composable
fun DeleteTaskDialog(
    task: Task,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("タスクを削除") },
        text = { Text("「${task.title}」を削除しますか?") },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("削除")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("キャンセル")
            }
        }
    )
}

@Preview(showBackground = true)
@Composable
fun TaskScreenPreview() {
    OboetotteTheme {
        val previewTasks = listOf(
            Task(id = 1, title = "牛乳を買う", dueAt = System.currentTimeMillis() + 86_400_000),
            Task(id = 2, title = "掃除機をかける", isDone = true)
        )
        TaskScreen(
            tasks = previewTasks,
            allTasks = previewTasks,
            lists = listOf(TaskList(id = 1, name = "買い物")),
            selectedListId = null,
            onSelectList = {},
            showCompleted = true,
            onSetShowCompleted = {},
            activeDisplayFilters = emptySet(),
            onToggleDisplayFilter = {},
            onAddTask = { _, _ -> },
            onToggleDone = {},
            onUpdateTask = { _, _ -> },
            onDeleteTask = {},
            onAddSubtask = { _, _ -> }
        )
    }
}
