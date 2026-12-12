package com.toshi0907.oboetotte.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 「誰に関するタスクか」を表すタグ(Issue #163)。リストとは独立しており、1つのタスクに複数付与できる。
 * タスク側は[Task.tagIds]にタグIDをカンマ区切りで保持する(詳細はdocs/architecture/task-tags.md)。
 */
@Entity(tableName = "task_tags")
data class TaskTag(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String
)

/** [Task.tagIds](カンマ区切りのタグID)との相互変換。 */
object TaskTags {
    /** カンマ区切りのタグIDを、重複なし・昇順のリストにする。解釈できない値は捨てる。 */
    fun parse(value: String?): List<Long> {
        if (value.isNullOrBlank()) return emptyList()
        return value.split(",").mapNotNull { it.trim().toLongOrNull() }.filter { it > 0 }.distinct().sorted()
    }

    /** [parse]の逆変換。空ならnull。 */
    fun format(ids: Collection<Long>): String? =
        ids.filter { it > 0 }.distinct().sorted().joinToString(",").ifEmpty { null }

    /**
     * 表示用のタグ名の接頭辞(例: `[太郎][花子] `)。[tags]に存在しない(削除済み等の)IDは無視し、
     * 付与されたタグが無ければ空文字列。並び順はタグの一覧([tags])の順。
     */
    fun prefix(tagIds: String?, tags: List<TaskTag>): String {
        val ids = parse(tagIds).toSet()
        if (ids.isEmpty()) return ""
        val names = tags.filter { it.id in ids }.map { it.name }
        return if (names.isEmpty()) "" else names.joinToString("") { "[$it]" } + " "
    }
}

/** タイトルの先頭にタグ名を付けた表示用の文字列(例: `[太郎] 買い物`)。 */
fun Task.titleWithTags(tags: List<TaskTag>): String = TaskTags.prefix(tagIds, tags) + title
