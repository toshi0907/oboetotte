# 匿名化バックアップ

**匿名化バックアップ(Issue #168)**: 利用実績の解析用に、ユーザーの詳細情報(個人情報)を伏せたバックアップを通常バックアップとは別ファイルとして作成する機能です。実体は`backup/AnonymizedBackup.kt`。

**形式**: プレーンJSON(ZIPではない。添付ファイルの実体を含めないため)。通常バックアップの`backup.json`(`docs/architecture/local-backup.md`)と同じ構造で、トップレベルに`"anonymized": true`(`AnonymizedBackup.KEY_ANONYMIZED`)を持ちます。ID同士の関連(タスク⇔リスト/タグ/親タスク/シリーズ/バイブレーションパターン、添付⇔タスク、操作ログ⇔タスクグループ)と、作成・期限・完了などの日時は丸めずにそのまま残します。伏せ方は次のとおりです。

- 自由テキストは文字数のみ(`{"len":12}`。`anonymizedLength`でコードポイント数を数える): タスクの`title`/`url`/`memo`、リスト・タグ・チェックリストのテンプレート・バイブレーションパターンの`name`、操作ログの`detail`、通知履歴の`taskTitle`/`triggerCondition`。
- タグの色(`tags`の`color`): 設定値(パレットの名前または`#RRGGBB`)のため、そのまま残す。
- チェックリスト(タスクの`checklist`・テンプレートの`items`): `Checklist.parse`した項目ごとの`[{"checked":true,"len":5},...]`の配列。
- 位置情報: タスクの`locationName`/`latitude`/`longitude`、保存済みの場所の`name`/`latitude`/`longitude`はキーごと削除し、`radiusMeters`・`notifyOnArrival`/`notifyOnDeparture`などの設定値のみ残す。タスクには位置情報リマインダーの利用有無として`hasLocation`を追加する。
- 添付ファイル: 実体と`fileName`/`storedFileName`を含めず、`id`/`taskId`/`mimeType`/`sizeBytes`/`createdAt`のみ。
- 操作ログ(`operationLogs`): `source`(経路)・`action`(種別)・`timestamp`・`taskGroupId`は残す。
- 通知履歴(`notificationLogs`。通常バックアップには無い): 発火条件の文字列には位置情報の場所の名称が含まれうるため文字列は文字数のみにし、代わりに`NotificationConditionInfo.from`で取り出した`type`(期限到達/スヌーズ経由の再通知/オートスヌーズ経由の再通知/位置情報到着/位置情報離脱/週次の見直し/不明)・`notifyOnly`(通知のみモードの期限・スヌーズ通知か)・`radiusMeters`(位置情報の通知の半径)を残す。通知履歴にはタスクIDが無いため、タスクとは紐づかない。発火条件の文言(`ReminderReceiver`/`GeofenceConfirmWorker`/`NoDueReviewReceiver`)を変える際は`NotificationConditionInfo`の判定も合わせて直すこと。
- カテゴリ値・日付: インポートしたバックアップ経由で任意の文字列が入りうるため、タスクの`repeatRule`と操作ログの`source`は既知の値以外を`UNKNOWN`に置き換え、`repeatDaysOfWeek`/`repeatDates`/`pauseStartDate`/`pauseEndDate`は解釈できる値だけを正規化した形式で残す。操作ログの`action`はアプリが固定の文言で記録するためそのまま残す。
- タスクの`tagIds`は、書き出し時にタグ一覧に無い(タスクとタグの読み込みの合間に削除された)IDを取り除く(匿名化バックアップはインポートしないため、通常バックアップのようにインポート時に除去する機会が無い)。
- 位置情報の更新履歴(デバッグ用)は含めない。

**作成方法**: (1) 設定画面の「匿名化バックアップ」セクションの「匿名化バックアップを作成」ボタンから、`MainActivity`の`exportAnonymizedBackupLauncher`(`ActivityResultContracts.CreateDocument("application/json")`、既定のファイル名`oboetotte_anonymized_*.json`)で保存先を毎回選んで作成する。(2) 「クラウド自動バックアップ時にも作成」の`FilterChip`(`CloudBackupSettings.isAnonymizedEnabled`、既定OFF。クラウド自動バックアップの保存先フォルダが未設定の間はONにできない)をONにすると、`CloudBackupRunner.runAnonymizedIfEnabled`(定期実行の`CloudBackupWorker`・「今すぐバックアップ」の両方から呼ぶ)が同じフォルダへ`oboetotte_cloud_anonymized_*.json`を作成する(`docs/architecture/cloud-backup.md`と同じ一時ファイル→古いファイルの削除→作成・コピー・再試行の手順)。保持件数は通常バックアップと同じ設定値を使い、プレフィックスごとに別々に数える(通常バックアップの`oboetotte_cloud_backup_`とは前方一致しないプレフィックス)。

**結果の記録**: 定期作成の結果は通常バックアップとは別に`CloudBackupSettings.recordAnonymizedResult`(`anonymized_last_*`キー)へ記録し、設定画面の「匿名化バックアップ」セクションに「最終作成(自動)」と失敗理由を表示する(`TaskViewModel`の`cloudBackupPrefsListener`で同期)。匿名化側の結果は`CloudBackupRunner.run`(通常バックアップ)の戻り値とは別のため、通常バックアップの成否・`CloudBackupWorker`の再試行判断には関係しない。`CloudBackupWorker`は匿名化バックアップを最初の試行(`runAttemptCount == 0`)でのみ、通常バックアップより先に作成する(通常バックアップの失敗による再試行のたびに作成して保持件数の枠を同じ日のファイルで使い切らないため、また匿名化側の処理中にワーカーが停止・再実行されても成功済みの通常バックアップを重複作成しないため)。「今すぐバックアップ」は通常バックアップの結果をToastで知らせた後に匿名化バックアップを作成する(完了までボタンは「バックアップ中…」のまま)。操作ログには手動作成を「匿名化バックアップの作成」、定期作成を「匿名化バックアップ」として記録する。

**インポート**: 復元の対象外。`BackupManager.import`はJSONのパース直後(既存データに触れる前)に`anonymized`キーを見て`AnonymizedBackupImportException`を投げ、`MainActivity`が「匿名化バックアップは復元できません」とToast表示する。
