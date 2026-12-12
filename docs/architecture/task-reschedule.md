# 期限のリスケ・ワンタップ延期

`TaskDetailDialog`(タスクの詳細画面)では、表示中のタスクが未完了かつリスケ対象(`Task.canReschedule`。期限あり・不定期以外)であれば、**期限切れかどうかに関わらず**期限表示の直下に2行のボタンを並べます(Issue #157で常時表示化。以前は期限切れ時のみ)。

- 1行目: ワンタップ延期「今夜」「明日の朝」(`PostponeOption`、`TaskReschedule.kt`)。**タップ時点の現在日時**を基準に、設定画面「期限のクイック選択」の時刻(`DueTimePresetSettings`、`docs/architecture/due-picker-db-migration.md`)へ期限を移します。「今夜」=当日の「夜」の時刻、「明日の朝」=翌日の「朝」の時刻。`PostponeOption.targetAt`は延期先が現在以前になる場合(「今夜」で夜の時刻を過ぎた後)、または現在の期限以前になる場合(期限が来週のタスクで「明日の朝」等、延期のつもりが前倒しになるため)に`null`を返し、ボタンは無効化されます(ダイアログ内の`produceState`で基準時刻を1分おきに更新)。時刻設定はダイアログを開いた時点で読み込みます。`TaskViewModel.postponeTask`が処理し(延期できなかった場合はToast「期限を延期できませんでした」)、操作ログは「延期(今夜)」等。
- 2行目: リスケ「1日後」「1週間後」「1ヶ月後」(`RescheduleOption`)。以下の説明を参照。

通知の「スヌーズ」ボタンから開く`SnoozePickerActivity`でも、スヌーズ(`SNOOZE_OPTIONS`、通知時刻のみずらし`dueAt`は変えない)の下に「期限を延期」として同じ`PostponeOption`を並べています。こちらは**タスクの`dueAt`自体を変更**します。ダイアログを開いた時点でタスクを読み込み、未完了・リスケ対象の場合のみ表示し、そのスナップショットの期限を突き合わせ対象とします。延期できた場合は新しい期限で通知が再登録され、表示中の期限日時通知は消去されます(オートスヌーズの予約も同じ`PendingIntent`枠なので新しい期限のアラームで上書きされる)。完了済み・期限変更済み・押した時点で夜の時刻を過ぎていた等で延期できなかった場合は通知に触れず、Toast「期限を延期できませんでした」で知らせます。`TaskDueShifter.shift`は`NonCancellable`で実行するため、ダイアログのActivityが処理途中で破棄されても、期限の更新後に通知の再登録が漏れることはありません。操作ログの経路は「通知」。

詳細画面のリスケ・延期と通知からの延期は、共通の`TaskDueShifter.shift`(`TaskDueShifter.kt`)で期限を書き換えます。以下のリスケの説明にある読み直し・条件付き`UPDATE`・通知の再登録・期限日時通知の消去・操作ログ・ウィジェット再描画はすべてこの関数の処理で、直列化の`Mutex`はアプリ内と通知の両経路で共有するためプロセス全体で1つ(`object`内)にしています。

- 選択肢は`RescheduleOption`(`TaskReschedule.kt`)。**元の期限の日付**に加算し(現在日時ではない)、時刻は元の期限のまま(`rescheduledDueAt`)。1ヶ月後で該当日が無い月は`java.time`の`plusMonths`により月末に丸めます(1/31→2/28)。元の期限が古い場合、リスケ後も期限切れのままになり得ます。
- 押下時は確認なしで`TaskViewModel.rescheduleTask`(→`TaskDueShifter.shift`)が即座に更新し、詳細画面は開いたままです。DBから最新値を読み直し、完了済み・期限なし・ボタン押下時の表示と期限が食い違う(連打・別画面での変更等)場合は何もしません(`TaskDueShifter`内の`Mutex`で直列化し、連打による二重加算を防止)。書き込みは`TaskDao.reschedule`(未完了かつ期限・繰り返しルールが読み込み時のままで不定期でない場合のみ`dueAt`だけを更新する条件付き`UPDATE`)で行い、読み込み後に完了・編集されていた場合は何もしません。更新できた場合のみ`ReminderScheduler.schedule`で通知を再登録し、表示済みの期限日時通知を消去し(位置情報の通知は残す)、操作ログ「リスケ(1日後)」等を記録、ウィジェットを再描画します。
- 繰り返しタスクは期限のみ変更し、次回分の計算は新しい期限が起点になります。不定期(`CUSTOM_DATES`)は期限の日付が`repeatDates`に含まれ、期限を後ろへずらすと間の予定日が飛ばされて消えてしまうため、リスケの対象外です(ボタンを表示せず、`Task.rescheduled`・`TaskDao.reschedule`も更新しない)。
- `TaskDao.reschedule`は期限を後ろへずらした場合に先送り回数(`Task.postponeCount`)も同じ`UPDATE`で1増やします(`docs/architecture/postpone-count.md`)。
- ユニットテストは`TaskRescheduleTest`・`PostponeOptionTest`。

繰り返しの祝日スキップ・一時停止期間(`docs/architecture/repeat-tasks.md`)は考慮しません(ユーザーが明示的に選んだずらし幅をそのまま使う)。
