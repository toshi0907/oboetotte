# 期限なしタスクの絞り込み・週次見直し通知

期限(`Task.dueAt`)の無いメモ的なタスク(買いたい物・検討中のことなど)が一覧の末尾に埋もれないよう、まとめて扱うための機能です(Issue #161)。

**「期限なし」フィルタ**: `TaskDisplayFilter.NO_DUE`(表示名「期限なし」)。`TaskDisplayFilter.matches`で`!task.isDone && task.dueAt == null`と判定します。ドロワーの「フィルタ」セクションに既存フィルタと並んで表示され、他のフィルタとOR判定で組み合わせられます(詳細は`docs/architecture/task-list-screen.md`)。ホーム画面ウィジェットの設定画面(`TaskWidgetConfigureActivity`)は選択肢を個別に並べているため、このフィルタは出しません(対象外)。

**週次の見直し通知**: `app/src/main/java/com/toshi0907/oboetotte/review/`に置いています。

- `NoDueReviewSettings`: SharedPreferences(`no_due_review_settings`)に有効/無効(既定`false`)・曜日(`DayOfWeek.value`、既定日曜)・時刻(既定20:00)を保存します。有効化時は保存済みの曜日・時刻をそのまま使うため、一度も変更していなければ日曜20:00になります。
- `NoDueReviewScheduler`: 指定した曜日・時刻に届けるため、期限日時リマインダーと同じく`AlarmManager`の1回きりのアラーム(`setExactAndAllowWhileIdle`。「アラームとリマインダー」権限が無ければ`setAndAllowWhileIdle`で不正確でも届く方を優先)を予約し、発火のたびに翌週分を予約し直します。`schedule`は設定が無効ならキャンセルとして働きます。次回時刻は`nextTriggerAt`(同じ曜日でも時刻を過ぎていれば翌週)で求め、早めに発火した場合に同じ週へ二重に予約しないよう現在時刻+1分を基準に探します。呼び出し元は設定変更時(`TaskViewModel.setNoDueReviewEnabled`/`setNoDueReviewDayOfWeek`/`setNoDueReviewTime`)・アプリ起動時(`MainActivity`、強制停止等でアラームが消えた場合の保険)・端末再起動時(`BootReceiver`)です。
- `NoDueReviewReceiver`(`exported=false`): 発火時に`TaskDao.countPendingTopLevelWithoutDueDate()`(期限なし・未完了・トップレベルのタスク数。フィルタがトップレベルにのみ適用されるのに合わせ、サブタスクは数えない)を数え、1件以上なら専用チャンネル`no_due_review`(重要度DEFAULT)・専用タグ`no_due_review`で「期限なしのタスクがN件あります」と通知し、通知履歴(`NotificationLog`、条件「週次の見直し」)に記録します。0件なら通知しません。件数にかかわらず最後に翌週分を予約します。

**通知タップ時**: `MainActivity.noDueReviewIntent`(専用action`ACTION_NO_DUE_REVIEW`、`NEW_TASK|CLEAR_TOP|SINGLE_TOP`)で起動し、`consumeNoDueReviewIntent`が`pendingNoDueReview`を立てます(履歴からの起動では処理しない、Intentのactionは消費時に外す)。`setContent`内で`TaskViewModel.showOnlyNoDueTasks()`(リスト・タグの絞り込みを「すべて」に戻し、表示フィルタを`NO_DUE`のみにする。通知の件数と一覧の表示件数を一致させるため)を呼んでタスク一覧画面へ戻し、`ShowTaskListRequest`を`TaskScreen`へ渡してカレンダー表示・表示中のダイアログ・ドロワーを閉じます。

**設定画面**: 「完了タスク」と「操作ログ」の間の「期限なしタスクの見直し」セクション(`docs/architecture/settings-screen.md`参照)。
