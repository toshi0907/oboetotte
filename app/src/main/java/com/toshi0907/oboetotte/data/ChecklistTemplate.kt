package com.toshi0907.oboetotte.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * チェックリストのテンプレート(Issue #158)。よく使う持ち物リスト等を保存しておき、タスクの編集画面から
 * 呼び出してチェックリストに追加する。[items]は[com.toshi0907.oboetotte.Checklist]と同じ形式の文字列
 * (1行1項目。テンプレートとして保存する際はすべて未チェックにする)。
 * 詳細はdocs/architecture/task-checklist.md。
 */
@Entity(tableName = "checklist_templates")
data class ChecklistTemplate(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val items: String
)
