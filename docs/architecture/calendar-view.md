# カレンダー表示

**画面**: `TaskScreen`(`MainActivity.kt`)のドロワー(☰ボタン)の「表示」セクションにある「📅 カレンダー表示」スイッチで、`showCalendar`(`rememberSaveable`)を切り替えます。カレンダー表示中は一覧部分(タスク入力行・`LazyColumn`)の代わりに`TaskCalendar`(`TaskCalendar.kt`)を`Modifier.weight(1f)`で残りの高さいっぱいに表示し、ヘッダー右端に「📅 カレンダー」と表示します。カレンダーには適用しない表示フィルタと「完了済みを表示」は、ドロワー上で無効化(グレーアウト)します。カレンダーの左右スワイプ(月の移動)とドロワーの開閉ジェスチャーが競合しないよう、カレンダー表示中は`ModalNavigationDrawer`の`gesturesEnabled`を「ドロワーが開いているときのみ」にしています(☰ボタンからは開けます)。

**表示対象**: `allTasks`のうち、親タスク(`parentTaskId == null`)・未完了・`dueAt`あり・リストの絞り込み(`Task.matchesListFilter`、`TaskViewModel.kt`。一覧と共通)に合致するものだけです。サブタスク・完了済み(`showCompleted`に関わらず)・表示フィルタ(`TaskDisplayFilter`)は対象外です。

**繰り返しの将来の予定**: `buildCalendarEntries`(`TaskCalendar.kt`)が、繰り返しルールと期限を持つタスクについて、完了時の次回分生成と同じ`RepeatRule.nextDueAt`を現在の期限から順に適用し、今日〜1年後(当日を含む)に入る分を`CalendarEntry(isProjected = true)`として追加します。祝日スキップ・一時停止期間が設定されたタスクは、完了時と同じ`RepeatRule.skipToValid`で対象の回を飛ばします(詳細は`docs/architecture/repeat-tasks.md`)。DBには保存しない表示専用のデータです。期限切れのまま残っている繰り返しタスクの次回以降の分のうち、今日より前のものは表示しません。計算は表示中の月のグリッド範囲(前後月のはみ出し分を含む)に限定し、1タスクあたり`MAX_PROJECTION_STEPS`回で打ち切ります。毎月の繰り返しは前回の期限に1ヶ月足す連鎖計算のため(1/31→2/28→3/28…)、カレンダーも実際の生成と同じくずれた日付で表示されます。完了後に繰り返す(`AFTER_COMPLETION`)タスクは次回の期限が完了日で決まり事前に計算できないため、`SUPPORTED_REPEAT_RULES`に含めず将来の予定を表示しません(現在の未完了分のみ表示)。

**将来の予定の非表示**: カレンダー上部(年月ヘッダーの下)の「定期タスクの予定(↻)を非表示」チップで、将来の予定だけをマス・ボトムシートの両方から隠せます(`buildCalendarEntries`の`includeProjected = false`)。繰り返しタスクの現在の未完了分は隠しません。状態は`CalendarSettings`(`CalendarSettings.kt`、SharedPreferences)に保存し、アプリの再起動後も保持します(既定は表示。バックアップには含めません)。

**マスの表示**: 日曜始まりで5〜6週分を`Row`/`Column`の`weight`で均等に割り付けます。各マス(`CalendarDayCell`)は`BoxWithConstraints`で実際の高さを取得し、1件あたりの高さ(`CELL_ENTRY_FONT_SIZE`=`10.sp`をdp換算+余白。端末の文字サイズ設定も反映)から表示できる件数を計算し、入りきらない場合は最後の1行を「+N」にします。マス内の文字は`CellEntryTextStyle`/`CellDateTextStyle`で`lineHeight`も`fontSize`と同じ値にしています(`fontSize`だけだとテーマ既定の大きな`lineHeight`が残り、文字が上下で切れて潰れて見えるため)。色分けは一覧と同じく`Task.isOverdue`(赤系)・`Task.isDueToday`(緑系)で、将来の予定は枠・背景なしで、`primary`の文字色と「↻」付きで表示します(以前の点線枠は見づらいため廃止)。

**月の移動**: ヘッダーの「‹」「›」「今月」ボタンのほか、カレンダー全体の`pointerInput`+`detectHorizontalDragGestures`で左右スワイプにも対応します(左へスワイプで翌月、右へスワイプで前月。ドラッグ量の合計が`SWIPE_THRESHOLD`=48dp以上でドラッグ終了時に移動)。ドラッグがタッチスロップを超えるとマスの`clickable`はキャンセルされるため、スワイプでボトムシートが開くことはありません。

**日付タップ**: `ModalBottomSheet`でその日のタスクを時刻順に表示します。行をタップすると`TaskScreen`の`viewingTask`に渡され、通常のタスクと同じ`TaskDetailDialog`が開きます(将来の予定の場合は元になっている現在未完了のタスク)。
