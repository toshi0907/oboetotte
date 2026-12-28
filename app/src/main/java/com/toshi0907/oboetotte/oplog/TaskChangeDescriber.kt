package com.toshi0907.oboetotte.oplog

import com.toshi0907.oboetotte.Checklist
import com.toshi0907.oboetotte.attachment.AttachmentRetention
import com.toshi0907.oboetotte.data.Task
import com.toshi0907.oboetotte.data.TaskTags
import com.toshi0907.oboetotte.formatDueAt
import com.toshi0907.oboetotte.locationLabel
import com.toshi0907.oboetotte.notification.ReminderScheduler
import com.toshi0907.oboetotte.repeatRuleLabel

private const val NONE_LABEL = "なし"
private const val MAX_TEXT_LENGTH = 30

/**
 * タスク編集の操作ログ用に、[before]から[after]への変更内容を「項目: 変更前 → 変更後」の形式で
 * 列挙する。[listNames]/[patternNames]はリスト・バイブレーションパターンのIDから名前を引くための
 * もの(見つからない場合はIDを表示する)。[tagNames]も同様にタグのIDから名前を引くためのもの。変更が無い場合は空のリストを返す。
 */
fun describeTaskChanges(
    before: Task,
    after: Task,
    listNames: Map<Long, String>,
    patternNames: Map<Long, String>,
    tagNames: Map<Long, String> = emptyMap()
): List<String> {
    val changes = mutableListOf<String>()
    fun add(label: String, old: String?, new: String?) {
        if (old != new) changes.add("$label: ${old ?: NONE_LABEL} → ${new ?: NONE_LABEL}")
    }
    // 長い文字列は切り詰めて表示するため、切り詰め後の表示が同じでも元の値が違えば変更として記録する。
    fun addText(label: String, old: String?, new: String?) {
        if (old == new) return
        val oldText = old?.ellipsize()
        val newText = new?.ellipsize()
        if (oldText == newText) {
            // 先頭が同じで切り詰めた部分だけが違う場合、表示上は同じになってしまうため変更があった旨を明示する。
            changes.add("$label: 変更あり(${newText ?: NONE_LABEL})")
        } else {
            changes.add("$label: ${oldText ?: NONE_LABEL} → ${newText ?: NONE_LABEL}")
        }
    }
    // 同名のリスト・パターンが複数ありうるため、名前ではなくIDで変更の有無を判定する
    // (名前が同じ場合はIDを併記して区別する)。
    fun addRef(label: String, oldId: Long?, newId: Long?, names: Map<Long, String>) {
        if (oldId == newId) return
        val oldName = oldId?.let { names[it] ?: "ID $it" }
        val newName = newId?.let { names[it] ?: "ID $it" }
        if (oldName == newName) {
            changes.add("$label: $oldName(ID $oldId) → $newName(ID $newId)")
        } else {
            changes.add("$label: ${oldName ?: NONE_LABEL} → ${newName ?: NONE_LABEL}")
        }
    }
    addText("タイトル", before.title, after.title)
    addRef("リスト", before.listId, after.listId, listNames)
    addTags(before.tagIds, after.tagIds, tagNames, changes)
    add("期限", before.dueAt?.let(::formatDueAt), after.dueAt?.let(::formatDueAt))
    add("繰り返し", repeatRuleLabel(before), repeatRuleLabel(after))
    add(
        "添付ファイルの保持",
        AttachmentRetention.label(before.attachmentKeepCount),
        AttachmentRetention.label(after.attachmentKeepCount)
    )
    val beforeLocation = locationLabel(before)
    val afterLocation = locationLabel(after)
    if (beforeLocation == afterLocation &&
        (before.latitude != after.latitude || before.longitude != after.longitude)
    ) {
        // 場所名・半径・タイミングが同じまま座標だけ変わった場合も変更として記録する。
        changes.add("場所: ${afterLocation ?: NONE_LABEL}(座標を変更)")
    } else {
        add("場所", beforeLocation, afterLocation)
    }
    addText("URL", before.url, after.url)
    addText("メモ", before.memo, after.memo)
    // 編集画面ではチェック状態は変更しないため、項目のテキスト・順序のみを比較する。
    addText("チェックリスト", checklistText(before), checklistText(after))
    add("オートスヌーズ", autoSnoozeText(before), autoSnoozeText(after))
    add("通知のみ", onOffText(before.notifyOnlyMode), onOffText(after.notifyOnlyMode))
    add("通知方法", notificationStyleText(before), notificationStyleText(after))
    addRef("バイブレーション", before.vibrationPatternId, after.vibrationPatternId, patternNames)
    return changes
}

/** タグの変更(IDの集合で比較)を「タグ: 太郎 → 太郎、花子」の形式で[changes]に追加する。 */
private fun addTags(oldValue: String?, newValue: String?, names: Map<Long, String>, changes: MutableList<String>) {
    val oldIds = TaskTags.parse(oldValue)
    val newIds = TaskTags.parse(newValue)
    if (oldIds == newIds) return
    fun label(ids: List<Long>): String =
        if (ids.isEmpty()) NONE_LABEL else ids.joinToString("、") { names[it] ?: "ID $it" }
    changes.add("タグ: ${label(oldIds)} → ${label(newIds)}")
}

private fun autoSnoozeText(task: Task): String? {
    val minutes = task.autoSnoozeMinutes ?: return null
    return ReminderScheduler.SNOOZE_OPTIONS.find { it.minutes == minutes }?.label ?: "${minutes}分後"
}

private fun checklistText(task: Task): String? =
    Checklist.parse(task.checklist).takeIf { it.isNotEmpty() }?.joinToString("、") { it.text }

private fun notificationStyleText(task: Task): String = if (task.persistentNotification) "常駐" else "通常"

private fun onOffText(value: Boolean): String = if (value) "オン" else "オフ"

/** 長いメモ・URLでログが読みづらくならないよう、改行を空白にし[MAX_TEXT_LENGTH]文字で切り詰める。 */
private fun String.ellipsize(): String {
    val singleLine = replace(Regex("\\s+"), " ").trim()
    return if (singleLine.length > MAX_TEXT_LENGTH) singleLine.take(MAX_TEXT_LENGTH) + "…" else singleLine
}
