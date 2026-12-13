# 期限なしタスクの絞り込み・週次見直し通知

期限(`Task.dueAt`)の無いメモ的なタスク(買いたい物・検討中のことなど)が一覧の末尾に埋もれないよう、まとめて扱うための機能です(Issue #161)。

**「期限なし」フィルタ**: `TaskDisplayFilter.NO_DUE`(表示名「期限なし」)。`TaskDisplayFilter.matches`で`!task.isDone && task.dueAt == null`と判定します。ドロワーの「フィルタ」セクションに既存フィルタと並んで表示され、他のフィルタとOR判定で組み合わせられます(詳細は`docs/architecture/task-list-screen.md`)。ホーム画面ウィジェットの設定画面(`TaskWidgetConfigureActivity`)は選択肢を個別に並べているため、このフィルタは出しません(対象外)。

**週次の見直し通知**: `app/src/main/java/com/toshi0907/oboetotte/review/`に置いています。

- `NoDueReviewSettings`: SharedPreferences(`no_due_review_settings`)に有効/無効(既定`false`)・曜日(`DayOfWeek.value`、既定日曜)・時刻(既定20:00)を保存します。有効化時は保存済みの曜日・時刻をそのまま使うため、一度も変更していなければ日曜20:00になります。
- `NoDueReviewScheduler`: 指定した曜日・時刻に届けるため、期限日時リマインダーと同じく`AlarmManager`の1回きりのアラーム(`setExactAndAllowWhileIdle`。「アラームとリマインダー」権限が無ければ`setAndAllowWhileIdle`で不正確でも届く方を優先)を予約し、発火のたびに翌週分を予約し直します。次回時刻は`nextTriggerAt`(同じ曜日でも時刻を過ぎていれば翌週。夏時間の補正を翌週に持ち越さないよう、候補は毎回「日付+設定時刻」から組み立てる)で求め、予約した時刻を`NoDueReviewSettings`の`next_trigger_at`に保存します。入口は3つです。
  - `reschedule`: 現在時刻から次回時刻を計算し直す。設定変更時(`TaskViewModel.setNoDueReviewEnabled`/`setNoDueReviewDayOfWeek`/`setNoDueReviewTime`)と、端末の時刻・タイムゾーン変更時(`BootReceiver`が`TIMEZONE_CHANGED`/`TIME_SET`を受信)に呼ぶ。
  - `claimOccurrence`: `NoDueReviewReceiver`が発火直後(通知処理の前)に呼ぶ。保存済みの次回時刻がまだ来ていなければ(`isHandled`)先行する発火が確保済みの回の重複とみなし、保存済みの時刻で予約し直すだけで`false`を返す(通知しない)。設定が無効なら確保せずキャンセルのみ行い`false`を返す(確保していない発火が、後から再度有効化された際に通知を出さないように)。未処理の回であれば、同じ回を二重に予約しないよう現在時刻+1分を基準に翌週分を求めて保存(回の確保)・予約し`true`を返す。保存(`commit()`)に失敗した場合は確保できていないため`false`を返し、メモリ上の次回時刻を元の値に戻して、次回のアプリ起動時の`ensureScheduled`の即時配信で今回の回をやり直せるようにする。この判定と確保は1つの排他区間で行う(下記)。
  - `ensureScheduled`: アプリ起動時(`MainActivity`、強制停止等でアラームが消えた場合の保険)・端末再起動時(`BootReceiver`。他の再登録の失敗に巻き込まれないよう先に単独で実行)に呼ぶ。次回時刻を計算し直さず保存済みの時刻で予約し直す(起動のたびに計算し直すと、発火直前や、発火時刻を過ぎたが不正確なアラームの配信が遅れている間に起動した場合に今週分を翌週分で上書きして取りこぼすため)。保存済みの時刻を過ぎていれば24時間以内なら直ちに配信し、それより古ければ次回分を計算し直す。
  - いずれも設定が無効ならキャンセル(保存済みの時刻も削除)として働きます。
  - 公開メソッドはすべて同じロック(`synchronized`)で直列化しています。受信処理(`Dispatchers.IO`)・起動時(メインスレッド)・設定変更など複数スレッドから呼ばれるため、判定と確保の間に起動時の`ensureScheduled`が古い時刻を読んで即時配信を予約したり、発火が重なったりしても、同じ回を通知するのは1回だけです。確保時(受信処理、`Dispatchers.IO`上)の次回時刻は、直後のプロセス終了でも失われないよう`commit()`で同期的に書き込みます(起動時・設定変更時はメインスレッドのため`apply()`)。重複と判定した場合のアラームの立て直しや、確保後のアラーム予約が失敗しても、通知する/しないの判定は変えません。判定自体(保存済み時刻の読み出し)が失敗した場合は、重複の可能性を否定できないため通知しません。
- `NoDueReviewReceiver`(`exported=false`): 発火時に`TaskDao.countPendingTopLevelWithoutDueDate()`(期限なし・未完了・トップレベルのタスク数。フィルタがトップレベルにのみ適用されるのに合わせ、サブタスクは数えない)を数え、1件以上なら専用チャンネル`no_due_review`(重要度DEFAULT)・専用タグ`no_due_review`で「期限なしのタスクがN件あります」と通知し、通知履歴(`NotificationLog`、条件「週次の見直し」)に記録します。0件、または件数の取得中に無効化された場合は通知しません。DBアクセス等の例外はログに残して握りつぶし(バックグラウンドでプロセスを落とさない)、通知処理の前に`claimOccurrence`で今回の回を確保し(翌週分の予約を兼ねる)、確保できた場合のみ通知します(重複の発火は通知せず、保存済みの時刻でアラームを予約し直すだけ)。

**通知タップ時**: `MainActivity.noDueReviewIntent`(専用action`ACTION_NO_DUE_REVIEW`、`NEW_TASK|CLEAR_TOP|SINGLE_TOP`)で起動し、`consumeNoDueReviewIntent`が`pendingNoDueReview`を立てます(履歴からの起動では処理しない、Intentのactionは消費時に外す)。`setContent`内で`TaskViewModel.showOnlyNoDueTasks()`(リスト・タグの絞り込みを「すべて」に戻し、表示フィルタを`NO_DUE`のみにする。通知の件数と一覧の表示件数を一致させるため)を呼んでタスク一覧画面へ戻し(先に届いていたタスク詳細を開く要求は破棄)、`ShowTaskListRequest`を`TaskScreen`へ渡してカレンダー表示・表示中のダイアログ・ドロワーを閉じます。

**設定画面**: 「完了タスク」と「操作ログ」の間の「期限なしタスクの見直し」セクション(`docs/architecture/settings-screen.md`参照)。
