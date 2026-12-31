package com.toshi0907.oboetotte.data

/**
 * サブタスク機能があった頃のデータ([parentById]。タスクID→親タスクのID、親が無ければ`null`)から、親が既に
 * 削除されているサブタスクと、その配下(孫以下も含む)のIDを求める。
 *
 * 以前は親タスクを手動で削除してもサブタスクの行が残り、一覧から見えなくなるだけだった。サブタスク機能の削除
 * (Issue #186)で親子関係を外すと、これらが通常のタスクとして再び現れてしまうため、DBの更新時
 * (`MIGRATION_38_39`)と過去のバックアップの取り込み時に取り除く。親が残っているサブタスクは対象外。
 */
internal fun orphanSubtaskIds(parentById: Map<Long, Long?>): Set<Long> {
    val childrenByParent = parentById.entries.groupBy({ it.value }, { it.key })
    val queue = ArrayDeque(parentById.filter { (_, parent) -> parent != null && parent !in parentById }.keys)
    val orphans = mutableSetOf<Long>()
    while (queue.isNotEmpty()) {
        val id = queue.removeFirst()
        if (orphans.add(id)) queue.addAll(childrenByParent[id].orEmpty())
    }
    return orphans
}
