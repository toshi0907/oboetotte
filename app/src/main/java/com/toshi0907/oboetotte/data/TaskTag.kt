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
    val name: String,
    // 色(Issue #180)。形式は[TagColors]を参照。nullは色なし。
    val color: String? = null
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
        val attached = attachedTags(tagIds, tags)
        return if (attached.isEmpty()) "" else attached.joinToString("") { label(it) } + " "
    }

    /** [tagIds]で付与されているタグ。並び順・存在しないIDの扱いは[prefix]と同じ。 */
    fun attachedTags(tagIds: String?, tags: List<TaskTag>): List<TaskTag> {
        val ids = parse(tagIds).toSet()
        return if (ids.isEmpty()) emptyList() else tags.filter { it.id in ids }
    }

    /** タイトル先頭に付ける、タグ1つ分の表示(例: `[太郎]`)。 */
    fun label(tag: TaskTag): String = "[${tag.name}]"
}

/** タイトルの先頭にタグ名を付けた表示用の文字列(例: `[太郎] 買い物`)。 */
fun Task.titleWithTags(tags: List<TaskTag>): String = TaskTags.prefix(tagIds, tags) + title
