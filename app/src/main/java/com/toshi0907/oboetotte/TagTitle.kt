package com.toshi0907.oboetotte

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.toshi0907.oboetotte.data.TagColors
import com.toshi0907.oboetotte.data.Task
import com.toshi0907.oboetotte.data.TaskTag
import com.toshi0907.oboetotte.data.TaskTags
import com.toshi0907.oboetotte.data.titleWithTags

/**
 * [titleWithTags]と同じ文字列の、先頭のタグ名(括弧を含む)にタグの色を付けたもの(Issue #180)。
 * 色の無いタグ・タイトルは色を指定せず、表示側の文字色に従う。完了済みのタスクは全体を灰色で
 * 表示するため色を付けない。
 */
fun Task.coloredTitleWithTags(tags: List<TaskTag>, darkTheme: Boolean): AnnotatedString {
    if (isDone) return AnnotatedString(titleWithTags(tags))
    return buildAnnotatedString {
        val attached = TaskTags.attachedTags(tagIds, tags)
        attached.forEach { tag ->
            val color = TagColors.resolve(tag.color, darkTheme)
            if (color == null) {
                append(TaskTags.label(tag))
            } else {
                withStyle(SpanStyle(color = Color(color))) { append(TaskTags.label(tag)) }
            }
        }
        if (attached.isNotEmpty()) append(" ")
        append(title)
    }
}

/** [LocalTaskTags]と端末のテーマを使う[coloredTitleWithTags]。 */
@Composable
fun taskTitleText(task: Task): AnnotatedString =
    task.coloredTitleWithTags(LocalTaskTags.current, isSystemInDarkTheme())
