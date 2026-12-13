package com.toshi0907.oboetotte.backup

import org.junit.Assert.assertEquals
import org.junit.Test

class AnonymizedBackupTest {
    @Test
    fun anonymizedLength_countsCodePoints() {
        assertEquals(0, anonymizedLength(""))
        assertEquals(3, anonymizedLength("abc"))
        assertEquals(2, anonymizedLength("買物"))
        // サロゲートペアの絵文字も1文字として数える。
        assertEquals(1, anonymizedLength("😀"))
    }

    @Test
    fun conditionInfo_reminderTypes() {
        assertEquals(
            NotificationConditionInfo(NotificationConditionInfo.TYPE_DUE, false, null),
            NotificationConditionInfo.from("期限到達")
        )
        assertEquals(
            NotificationConditionInfo(NotificationConditionInfo.TYPE_SNOOZE, true, null),
            NotificationConditionInfo.from("スヌーズ経由の再通知(通知のみ・自動完了)")
        )
        assertEquals(
            NotificationConditionInfo(NotificationConditionInfo.TYPE_AUTO_SNOOZE, false, null),
            NotificationConditionInfo.from("オートスヌーズ経由の再通知")
        )
    }

    @Test
    fun conditionInfo_locationTypesKeepOnlyRadius() {
        assertEquals(
            NotificationConditionInfo(NotificationConditionInfo.TYPE_LOCATION_ARRIVAL, false, 150),
            NotificationConditionInfo.from("位置情報到着(自宅・半径150m)")
        )
        assertEquals(
            NotificationConditionInfo(NotificationConditionInfo.TYPE_LOCATION_DEPARTURE, false, 100),
            NotificationConditionInfo.from("位置情報離脱(半径100m)")
        )
        // 場所の名称に通知のみの接尾辞に似た文字列が含まれていても誤判定しない。
        assertEquals(
            NotificationConditionInfo(NotificationConditionInfo.TYPE_LOCATION_ARRIVAL, false, 50),
            NotificationConditionInfo.from("位置情報到着((通知のみ・自動完了)・半径50m)")
        )
    }

    @Test
    fun conditionInfo_otherTypes() {
        assertEquals(
            NotificationConditionInfo(NotificationConditionInfo.TYPE_NO_DUE_REVIEW, false, null),
            NotificationConditionInfo.from("週次の見直し")
        )
        assertEquals(
            NotificationConditionInfo(NotificationConditionInfo.TYPE_UNKNOWN, false, null),
            NotificationConditionInfo.from("何か別の通知")
        )
    }
}
