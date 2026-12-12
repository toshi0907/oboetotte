package com.toshi0907.oboetotte.attachment

import com.toshi0907.oboetotte.data.TaskAttachment

/**
 * 繰り返しタスクの添付ファイルの保持件数(Issue #160、[com.toshi0907.oboetotte.data.Task.attachmentKeepCount])に
 * 関する純粋関数。保持件数はシリーズごとに「すべて保持(null)」または「最新N件(1〜99)」を選べ、新しい添付を
 * 追加した時点で件数を超えた分を古い順に削除する(完了しただけでは削除しない)。
 */
object AttachmentRetention {
    const val MIN_KEEP_COUNT = 1
    const val MAX_KEEP_COUNT = 99
    val KEEP_COUNT_RANGE = MIN_KEEP_COUNT..MAX_KEEP_COUNT

    /** 繰り返しなしのタスクや範囲外の値は「すべて保持」(null)へ正規化する。 */
    fun normalizeKeepCount(keepCount: Int?, repeatRule: String?): Int? =
        keepCount?.takeIf { repeatRule != null && it in KEEP_COUNT_RANGE }

    /** 入力欄の文字列を保持件数として解釈する。範囲外・数値でない場合はnull。 */
    fun parseKeepCount(input: String): Int? = input.trim().toIntOrNull()?.takeIf { it in KEEP_COUNT_RANGE }

    /**
     * [attachments](同じシリーズの添付ファイル)のうち、最新[keepCount]件を残して削除すべきものを古い順に返す。
     * 新旧はid(追加順の採番)で判定する(追加日時[TaskAttachment.createdAt]は端末の時計の巻き戻しや別端末の
     * バックアップの復元で前後しうるため、追加したばかりの添付を古いと誤判定しないよう使わない)。
     */
    fun attachmentsToPrune(attachments: List<TaskAttachment>, keepCount: Int): List<TaskAttachment> {
        if (keepCount < 0 || attachments.size <= keepCount) return emptyList()
        val sorted = attachments.sortedBy { it.id }
        return sorted.take(sorted.size - keepCount)
    }

    /** 一覧・操作ログ向けの表示。 */
    fun label(keepCount: Int?): String = if (keepCount == null) "すべて保持" else "最新${keepCount}件"
}
