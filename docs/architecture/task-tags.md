# タグ(人・担当ごとの分類)

Issue #163。「誰に関するタスクか」等を表す分類で、1つのタスクに複数付与できる。

- **データ**: `data/TaskTag.kt`の`TaskTag`エンティティ(テーブル`task_tags`、`id`/`name`)+`TaskTagDao`。タスク側は`Task.tagIds`にタグIDを**カンマ区切り・昇順**の文字列で保持する(中間テーブルは使わない。`repeatDaysOfWeek`等と同じ考え方で、繰り返しタスクの次回分生成〈`TaskCompletion.complete`の`task.copy`〉でそのまま引き継がれる)。相互変換・表示用の接頭辞は`TaskTags.parse`/`format`/`prefix`と`Task.titleWithTags(tags)`(例: `[太郎][花子] 買い物`。並びはタグ一覧〈id昇順〉の順、存在しないIDは無視)。DBバージョン29の`MIGRATION_28_29`でテーブルと列を追加。
- **絞り込み**: `TaskViewModel.selectedTagId`(`null`=すべて、`UNASSIGNED_TAG_ID`〈-1〉=タグなし、それ以外=タグID。単一選択)。判定は`Task.matchesTagFilter`(`TaskViewModel.kt`のトップレベル関数)で、メイン画面の一覧(`tasks`。トップレベルのタスクのみに適用)・カレンダー表示(`TaskCalendar`の`selectedTagId`)・ウィジェットで共通。ドロワーの「タグ」セクションで選択し(選択中のタグが削除・インポートで無くなった場合は`TaskViewModel`の`init`で「すべて」に戻す)、ヘッダーに選択中のタグ名(絞り込んでいなければ「すべて」)を表示する。タグで絞り込み中に一覧上部から追加したタスクにはそのタグを付ける。
- **タイトル先頭の表示**: メイン画面の一覧(`TaskTreeRow`)・カレンダー(セル・日付ごとの一覧)・ウィジェット・期限日時/位置情報の通知本文(`ReminderReceiver`/`GeofenceConfirmWorker`がDBからタグ一覧を読む)で`titleWithTags`を使う。通知履歴・操作ログ等のタスク名は従来どおりタイトルのみ。Compose側ではタグ一覧を`LocalTaskTags`(`MainActivity.kt`、`setContent`で`TaskViewModel.tags`を提供する`compositionLocalOf`)から参照し、引数のバケツリレーを避けている。
- **付与・管理**: 編集画面(`EditTaskDialog`)の「タグ」で`FilterChip`を複数選択。保存時、`TaskViewModel.updateTask`は編集中に削除されたタグのIDを除外する(`addTask`/`updateTask`のタグの存在確認→書き込みと`deleteTag`は`tagMutex`で直列化)。詳細画面には`タグ: 太郎、花子`を表示。設定画面の「タグを編集」(`ManageTagsDialog`。共通部品の`ManageNamedItemsDialog`を使用)で追加・名前変更・削除。削除時は`deleteTag`が各タスクの`tagIds`から該当IDを取り除いてからタグを削除する(`TaskDao.setTagIds`でタグ列だけを更新)。
- **ウィジェット**: `TaskWidget.TAG_FILTER_KEY`(`ALL`/`UNASSIGNED`/タグID)をインスタンスごとに保存し、`TaskWidgetConfigureActivity`の「表示するタグ」で選択。選んだタグが存在しなくなった場合は「すべて」として扱う。`widgetItemId`のハッシュにはタグ名付きタイトルを含める(タグ付け替え・タグ名変更の反映漏れ防止)。タグ名変更・削除時も`refreshTaskWidget`を呼ぶ。
- **バックアップ**: `backup.json`に`tags`配列とタスクの`tagIds`を追加(`FORMAT_VERSION`は据え置き)。タグの色分けがあった頃のバックアップに含まれる`tags`の各要素の`color`は読まずに無視する(Issue #184)。キーの無い旧形式はタグなしとして取り込み、バックアップに含まれないタグIDは除外する。インポートは他のデータと同じく全件置き換え。
- **操作ログ**: タグの追加・名前変更・削除を記録。タスク編集時のタグの変更は`describeTaskChanges`が`タグ: 太郎 → 太郎、花子`の形式で記録する。
