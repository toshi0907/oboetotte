# 常駐通知

**常駐通知**: `Task.persistentNotification`(タスクごとに個別設定、既定`false`=通常。DBバージョン34の`MIGRATION_33_34`で追加)を有効にすると、期限日時通知を期限の到来からタスクの完了まで表示し続けます。`EditTaskDialog`の「通知方法」(通常/常駐)で設定し、`TaskDetailDialog`に表示します。繰り返しタスクの次回分にも引き継がれます。位置情報通知は対象外です(常駐させるには「通知済み」の状態を別途保存する必要があるため)。

- **表示条件**: `PersistentReminder.shouldShow`(常駐設定・未完了・`dueAt`が現在以前)だけで判定し、表示状態は保存しません。通知のみタスク(`notifyOnlyMode`)は表示と同時に完了するため併用せず、`TaskViewModel.updateTask`が`false`へ正規化します。
- **通知の組み立て**: `ReminderNotifier`(通常の期限日時通知と共通)。常駐の場合は`setOngoing(true)`・`setAutoCancel(false)`にします。常駐用のサービスは使いません。
- **スワイプで消された場合**: Android 14以降は`setOngoing`の通知もロック解除中はスワイプで消せるため、`deleteIntent`で`PersistentReminderDismissReceiver`を起動し、`PersistentReminder.restore`で無音(`setSilent`、パターン振動も無し)で再表示します。アプリ側の`cancel`では`deleteIntent`は送られません。
- **スヌーズ**: 手動スヌーズを選んでも通知は消さず、指定時刻に音ありで通知し直します(Toastで受け付けを知らせる)。オートスヌーズも併用でき、表示したまま指定間隔で鳴らし直します。
- **消去**: 完了(`TaskCompletion`)・削除(`TaskDeletion`)に加え、編集で期限を未来へ変更・期限なし・「通常」へ変更した場合(`syncAfterEdit`)、リスケ・延期で期限が未来になった場合(`TaskDueShifter`)に消します。リスケ後も期限が過去のままなら表示し続けます。
- **添付ファイルの追加・削除**: `syncAfterAttachmentChange`で無音で表示し直し、「添付を開く」ボタンの有無を反映します(`docs/architecture/task-attachments.md`参照)。
- **復元**: `syncAll`が、表示すべきなのに表示されていない常駐通知を無音で表示し、対応するタスクが無くなった常駐通知を消します。端末の再起動後・アプリ更新後(`BootReceiver`)、アプリを前面に出したとき(`MainActivity.onResume`)、バックアップのインポート後に呼びます。失敗してもログに残すのみで、呼び出し元の処理は続行します。アプリを強制停止した場合は、次にアプリを開くまで復元されません。
- **完了等との競合**: タスクの読み込みから表示・消去までは`PersistentReminder`内の`Mutex`で直列化します(アラーム発火時の音ありの表示`showFromAlarm`も共有)。完了処理はこの`Mutex`を取らないため、表示した直後にDBを読み直し、完了・削除済み等であれば消します(`cancelIfStale`)。あわせて`TaskCompletion`は完了状態への更新後にも通知を消すため、並行して再表示されても残りません。
- ユニットテストは`PersistentReminderTest`。
