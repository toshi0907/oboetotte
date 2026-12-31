package com.toshi0907.oboetotte.calendarsync

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.toshi0907.oboetotte.formatDueAt
import kotlinx.coroutines.launch

/**
 * 設定画面の「カレンダー同期」セクション。有効化は、初回のみの確認 → 権限の許可 → 書き込み先の選択の順に進み、
 * 書き込み先を選んだ時点で[onEnable]を呼ぶ(途中でやめた場合は無効のまま)。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarSyncSection(
    state: CalendarSyncState,
    loadCalendars: suspend () -> List<WritableCalendar>?,
    onConsent: () -> Unit,
    onEnable: (WritableCalendar) -> Unit,
    onDisable: () -> Unit,
    onRetry: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showConsent by remember { mutableStateOf(false) }
    var showDisableConfirm by remember { mutableStateOf(false) }
    var calendars by remember { mutableStateOf<List<WritableCalendar>?>(null) }
    // 権限の許可後に、書き込み先の選択へ進むか(falseなら同期の再実行のみ)。
    var pickAfterPermission by rememberSaveable { mutableStateOf(true) }

    fun openPicker() {
        scope.launch {
            val loaded = loadCalendars()
            when {
                loaded == null -> Toast.makeText(context, "カレンダーを読み込めませんでした", Toast.LENGTH_SHORT).show()
                loaded.isEmpty() ->
                    Toast.makeText(context, "書き込めるカレンダーがありません", Toast.LENGTH_SHORT).show()
                else -> calendars = loaded
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        when {
            !CalendarSync.hasPermission(context) -> Toast.makeText(
                context, "端末の設定でカレンダーの権限を許可してください", Toast.LENGTH_LONG
            ).show()
            pickAfterPermission -> openPicker()
            else -> onRetry()
        }
    }

    fun withPermission(pick: Boolean) {
        pickAfterPermission = pick
        when {
            !CalendarSync.hasPermission(context) -> permissionLauncher.launch(CalendarSync.PERMISSIONS)
            pick -> openPicker()
            else -> onRetry()
        }
    }

    Text(
        text = "カレンダー同期",
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(top = 8.dp)
    )
    FilterChip(
        selected = state.enabled,
        onClick = {
            when {
                state.enabled -> showDisableConfirm = true
                state.consentShown -> withPermission(pick = true)
                else -> showConsent = true
            }
        },
        label = { Text("期限のあるタスクをカレンダーに書き込む") }
    )
    if (state.enabled) {
        Text(
            text = "書き込み先: ${state.calendarLabel.orEmpty()}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "最終同期: ${state.lastSyncedAt?.let { formatDueAt(it) } ?: "まだ同期していません"}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    if (!state.enabled && state.cleanupPending && state.lastResult == null) {
        Text(
            text = "作成した予定を削除しています…(完了するまでアプリを削除しないでください)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    if (!state.enabled && !state.cleanupPending && state.lastResult == CalendarSyncResult.SUCCESS) {
        Text(
            text = "作成した予定をすべて削除しました",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    if (state.enabled || state.cleanupPending) {
        val error = when (state.lastResult) {
            CalendarSyncResult.UNCONFIRMED_EVENTS ->
                "このアプリのものと確認できない予定があります。カレンダーアプリで削除してから再試行してください"
            CalendarSyncResult.PERMISSION_DENIED -> "カレンダーの権限がありません"
            CalendarSyncResult.CALENDAR_UNAVAILABLE -> "書き込み先のカレンダーが見つからないか、書き込めません"
            CalendarSyncResult.FAILED -> "カレンダーの読み書きに失敗しました"
            CalendarSyncResult.SUCCESS, null -> null
        }
        if (error != null) {
            Text(
                text = if (state.enabled) "同期できません: $error" else "作成済みの予定を削除できません: $error",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
            if (state.lastResult != CalendarSyncResult.CALENDAR_UNAVAILABLE) {
                TextButton(onClick = { withPermission(pick = false) }) {
                    Text(
                        if (state.lastResult == CalendarSyncResult.PERMISSION_DENIED) "権限を許可" else "再試行"
                    )
                }
            }
        }
    }
    if (state.enabled) {
        TextButton(onClick = { withPermission(pick = true) }) {
            Text("書き込み先を変更")
        }
    }

    if (showConsent) {
        AlertDialog(
            onDismissRequest = { showConsent = false },
            title = { Text("カレンダー同期") },
            text = {
                Text(
                    "期限のあるタスクの名前・タグ名・期限を、選んだカレンダーに予定として書き込みます。" +
                        "Googleカレンダー等の場合はクラウドに送信され、カレンダーを共有している相手にも見えます。\n\n" +
                        "アプリを削除する前や機種変更の前には、この同期をオフにして、予定の削除が完了したことを確認してください" +
                        "(オンのままだと、作成した予定がカレンダーに残ります)。"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showConsent = false
                    onConsent()
                    withPermission(pick = true)
                }) {
                    Text("続ける")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConsent = false }) {
                    Text("キャンセル")
                }
            }
        )
    }

    if (showDisableConfirm) {
        AlertDialog(
            onDismissRequest = { showDisableConfirm = false },
            title = { Text("カレンダー同期をオフにしますか?") },
            text = { Text("このアプリがカレンダーに作成した予定をすべて削除します。タスクは削除されません。") },
            confirmButton = {
                TextButton(onClick = {
                    showDisableConfirm = false
                    onDisable()
                }) {
                    Text("オフにする")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisableConfirm = false }) {
                    Text("キャンセル")
                }
            }
        )
    }

    calendars?.let { choices ->
        AlertDialog(
            onDismissRequest = { calendars = null },
            title = { Text("書き込み先のカレンダー") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    choices.forEach { calendar ->
                        val selected = calendar.id == state.calendarId
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = selected,
                                    role = Role.RadioButton,
                                    onClick = {
                                        calendars = null
                                        onEnable(calendar)
                                    }
                                )
                                .padding(vertical = 8.dp)
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Text(text = calendar.label, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { calendars = null }) {
                    Text("キャンセル")
                }
            }
        )
    }
}
