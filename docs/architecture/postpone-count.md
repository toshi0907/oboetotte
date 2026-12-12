# 先送り回数(Issue #159)

タスクの期限を後ろへずらした回数を`Task.postponeCount`(DBバージョン32の`MIGRATION_31_32`で追加、既存タスクは0)に記録し、一覧の行と詳細画面に「↷N」で表示します。

- **数える操作**: 未完了で期限のあるタスクの期限を、より後ろの日時へ変更した場合のみ1増やす(`Task.postponeCountAfterDueChange`、`PostponeCount.kt`)。
  - 編集画面での後ろ倒し(`TaskViewModel.updateTask`)。ユーザーが入力した期限で判定し、祝日・一時停止期間の自動補正(`withSkipApplied`)による移動は数えない。期限の欄がダイアログを開いた時点のままの保存と、不定期(`CUSTOM_DATES`)の日付の追加・削除に伴う期限の付け替えも数えない(不定期は期限の日付が同じまま時刻だけ後ろへずらした場合のみ数える。`isPostponeCountedForEdit`)。読み込み→全列の書き込みは`TaskDueShifter.mutex`(→`tagMutex`の順)で直列化し、通知からの延期等で加算された回数を古い値で上書きしない。
  - 詳細画面のリスケ・ワンタップ延期(「今夜」「明日の朝」)と、通知のスヌーズ画面からの期限の延期(いずれも`TaskDueShifter.shift`)。書き込みは`TaskDao.reschedule`の条件付き`UPDATE`内で`postponeCount = postponeCount + CASE WHEN 新しい期限 > 元の期限 THEN 1 ELSE 0 END`として行う(読み込み→書き込みの間の競合で回数が食い違わない)。
  - 数えない: 通知のスヌーズ(通知時刻のみずらし`dueAt`は変えない)・オートスヌーズ・前倒し・期限の追加/削除・完了済みタスクの変更。
- 回数はIntの上限で止める(`TaskDao.reschedule`のSQLも同様)。
- **繰り返しタスク**: 回ごとに数える。`TaskCompletion.complete`で次回分を生成する際に0へ戻す。
- **表示**: `PostponeCountText`(`MainActivity.kt`)。0回、および期限の無いタスク(後から期限を外した場合。回数自体は保持)は非表示。一覧(`TaskTreeRow`)では期限の行の末尾、詳細画面(`TaskDetailDialog`)では期限表示の右に置く。未完了かつ回数が閾値以上なら`colorScheme.error`・太字で強調する(完了済みは常に通常の補助色)。カレンダー表示・ウィジェット・サブタスクのツリー表示には出さない。
- **閾値**: 設定画面「先送り回数」セクション(「期限のクイック選択」の直後)で変更。`PostponeCountSettings`(SharedPreferences、1〜99回、既定5回)に保存し、`TaskViewModel.postponeHighlightThreshold`→`LocalPostponeHighlightThreshold`(CompositionLocal)で各画面へ渡す。変更は操作ログ「設定変更」に記録。
- **バックアップ**: ローカル/クラウドバックアップのタスクに`postponeCount`を含める。キーの無い旧形式(またはnull)は0、範囲外の値はIntの範囲に丸めて取り込む。閾値の設定はバックアップ対象外(他の設定と同じ)。
- 操作ログの「タスク編集」等の変更内容には回数の変化を含めない(期限の変更として記録される)。
- ユニットテストは`PostponeCountTest`。
