# タスクのチェックリスト

**データ**: `Task.checklist`(TEXT、DBバージョン27で追加。`MIGRATION_26_27`)に、1行1項目・行頭の`[x] `(チェック済み)/`[ ] `(未チェック)で状態を表す文字列として保存し、項目が無ければNULL。別テーブルにはせず、繰り返しタスクの次回分生成(`Task.copy`)やバックアップ(`backup.json`の`checklist`キー、旧形式に無ければNULL)にそのまま乗る形にしている。文字列と`List<ChecklistItem>`の相互変換は`Checklist`(`Checklist.kt`、`parse`/`format`/`itemsFromInput`/`resetChecks`)に集約し、項目テキストは改行を空白にまとめ前後の空白を除いた1行に正規化する(空の項目は保存しない)。形式外の行は未チェック項目として読む。ユニットテストは`ChecklistTest`。

**編集画面(`EditTaskDialog`)**: メモ欄の直後に「チェックリスト」セクション。既存項目は1行ずつ`☑`/`☐`(状態表示のみ、編集画面ではトグル不可)+単一行の`OutlinedTextField`(文言編集)+`↑`/`↓`(並べ替え)+`✕`(削除)。下部の複数行入力欄に入力して「追加」を押すと`Checklist.itemsFromInput`で各行が未チェック項目として末尾に追加される(空行は無視)。他の項目と同じくダイアログ内の状態を変えるだけで、「保存」時に`TaskEdits.checklist`として`TaskViewModel.updateTask`へ渡す。「追加」を押さずに保存した場合も入力欄の内容を項目として取り込む。操作ログの「タスク編集」には項目テキストの変化(チェック状態は比較しない)を「チェックリスト」として記録する。編集中の各行は`EditingChecklistItem`の一意な`key`で`key()`に包み、並べ替え・削除で入力欄の状態(IME入力中の文字等)が別の項目へ移らないようにしている。

**詳細画面(`TaskDetailDialog`)**: メモの直後に「チェックリスト(完了数/全体数)」と各項目を`Checkbox`付きで表示し、行(またはチェックボックス)のタップで`TaskViewModel.toggleChecklistItem(task, index, expectedText)`を呼ぶ。この処理は`Mutex`で直列化した上でDBの最新値を読み直し、`index`の項目のテキストが`expectedText`と異なれば(表示後に編集で位置がずれた場合)同じテキストの項目が1つだけあればそれを反転し(複数あれば判別できないため何もしない)、`TaskDao.setChecklist`で`checklist`カラムだけを更新する(古いスナップショットで完了状態等を巻き戻さないため)。操作ログに「チェックリスト項目をチェック」/「チェックリスト項目のチェックを外す」を記録する。

**一覧**: `TaskTreeRow`(メイン画面)・`SubtaskTreeRow`(詳細・編集画面のサブタスク)に、共通の`ChecklistProgressText`でチェックリストがあれば「☑ 完了数/全体数」を表示する。

**繰り返しタスク**: `TaskCompletion.complete`で次回分を生成する際、DBから読み直した最新の`checklist`を`Checklist.resetChecks`で項目を引き継ぎつつチェックをすべて外す。

**テンプレート(Issue #158)**: `data/ChecklistTemplate`(テーブル`checklist_templates`、`id`/`name`/`items`。DBバージョン31の`MIGRATION_30_31`で追加)+`ChecklistTemplateDao`。`items`は`Task.checklist`と同じ形式の文字列で、`Checklist.formatTemplate`によりチェック状態を落とし(すべて未チェック)、空の項目を除いて保存する。名前は`Checklist.normalizeText`で正規化し、名前の昇順で並べる。
- **編集画面**: チェックリストの追加欄の下に「テンプレートから追加」「テンプレートとして保存」。「テンプレートから追加」(`ChecklistTemplatePickerDialog`)はタップしたテンプレートの項目を未チェックで**末尾に追加**する(既存項目と重複していてもそのまま追加。ダイアログ内の状態を変えるだけで、DBへの反映はタスクの「保存」時)。「テンプレートとして保存」(`SaveChecklistTemplateDialog`。保存できる項目が無ければ押せない)は編集中の項目(未確定の追加欄の内容も含む)を名前を付けて保存し、同名のテンプレートがあれば上書きを確認する。保存は`TaskViewModel.saveChecklistTemplate`(`checklistTemplateMutex`で直列化し、名前の確認と書き込みはバックアップのインポートと交錯しないよう`withTransaction`内で行う。上書き確認中に対象が削除されていれば作り直さず`NOT_FOUND`)で、タスク本体の保存とは独立して即座に行う。`overwrite=false`で同名がDBにあれば書き込まずに`ChecklistTemplateSaveResult.NAME_EXISTS`を返し、UIの一覧が古くても確認なしに上書きしないようにしている(結果はコールバックでUIへ返す)。テンプレート一覧と保存処理は、`EditTaskDialog`が複数の画面から開かれるため`LocalChecklistTemplates`(`ChecklistTemplateSupport`。`MainActivity`の`setContent`で提供)で渡す。
- **設定画面**: 「チェックリストのテンプレート」→「テンプレートを編集」(`ManageChecklistTemplatesDialog`)で一覧表示。名前のタップで編集、「新規作成」で追加(いずれも`EditChecklistTemplateDialog`で名前+1行1項目の複数行入力)、「削除」で確認の上削除(既存タスクのチェックリストには影響しない)。設定画面では他のテンプレートと同名にはできない(`TaskViewModel.upsertChecklistTemplate`でも再確認し、同名なら`NAME_EXISTS`でダイアログを閉じずにToast表示、編集対象が削除済みなら`NOT_FOUND`)。
- **バックアップ・操作ログ**: `backup.json`の`checklistTemplates`配列(`id`/`name`/`items`)。キーがあれば全件置き換え、キーの無い旧形式では端末上の既存テンプレートを残す(操作ログと同じ扱い)。名前・項目が空になるもの、名前が重複するものは取り込まない。テンプレートは他から参照されないため、IDは引き継がず採番し直す(不正な巨大IDで以降の自動採番ができなくなるのを防ぐ)。テンプレートの追加・上書き・変更・削除を操作ログに記録する。
