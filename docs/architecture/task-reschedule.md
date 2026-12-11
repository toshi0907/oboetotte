# 期限切れタスクのリスケ

`TaskDetailDialog`(タスクの詳細画面)では、表示中のタスクが期限切れ(`Task.isOverdue`。未完了かつ`dueAt`が現在時刻より過去)の場合のみ、期限表示の直下に「1日後」「1週間後」「1ヶ月後」の`OutlinedButton`を並べます。判定の基準時刻はダイアログ内の`produceState`で1分おきに更新するため、開いたまま期限を過ぎた場合も表示されます。

- 選択肢は`RescheduleOption`(`TaskReschedule.kt`)。**元の期限の日付**に加算し(現在日時ではない)、時刻は元の期限のまま(`rescheduledDueAt`)。1ヶ月後で該当日が無い月は`java.time`の`plusMonths`により月末に丸めます(1/31→2/28)。元の期限が古い場合、リスケ後も期限切れのままになり得ます(その場合ボタンも表示されたまま)。
- 押下時は確認なしで`TaskViewModel.rescheduleTask`が即座に更新し、詳細画面は開いたままです。DBから最新値を読み直し、完了済み・期限なし・ボタン押下時の表示と期限が食い違う(連打・別画面での変更等)場合は何もしません(`rescheduleMutex`で直列化し、連打による二重加算を防止)。書き込みは`TaskDao.reschedule`(未完了かつ期限が読み込み時のままの場合のみ`dueAt`/`repeatDates`だけを更新する条件付き`UPDATE`)で行い、読み込み後に完了・編集されていた場合は何もしません。更新できた場合のみ`ReminderScheduler.schedule`で通知を再登録し、表示済みの期限日時通知を消去し(位置情報の通知は残す)、操作ログ「リスケ(1日後)」等を記録、ウィジェットを再描画します。
- 繰り返しタスクは期限のみ変更し、次回分の計算は新しい期限が起点になります。不定期(`CUSTOM_DATES`)は期限の日付が`repeatDates`に含まれるため、元の期限の日付を新しい期限の日付に置き換えます(`rescheduledRepeatDates`。既に含まれていれば統合)。
- ユニットテストは`TaskRescheduleTest`。
