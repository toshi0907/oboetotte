package com.toshi0907.oboetotte

import androidx.compose.ui.graphics.Color
import com.toshi0907.oboetotte.data.TagColorPreset
import com.toshi0907.oboetotte.data.Task
import com.toshi0907.oboetotte.data.TaskTag
import com.toshi0907.oboetotte.data.titleWithTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TagTitleTest {
    private val tags = listOf(
        TaskTag(id = 1, name = "太郎", color = "RED"),
        TaskTag(id = 2, name = "花子"),
        TaskTag(id = 3, name = "次郎", color = "#0000FF")
    )

    @Test
    fun colorsOnlyTagNamesWithColor() {
        val task = Task(title = "買い物", tagIds = "1,2,3")
        val text = task.coloredTitleWithTags(tags, darkTheme = false)
        assertEquals(task.titleWithTags(tags), text.text)
        assertEquals(
            listOf("[太郎]" to Color(TagColorPreset.RED.lightArgb), "[次郎]" to Color(0xFF0000FF)),
            text.spanStyles.map { text.text.substring(it.start, it.end) to it.item.color }
        )
    }

    @Test
    fun doneOrUntaggedTaskHasNoColor() {
        val done = Task(title = "買い物", tagIds = "1", isDone = true).coloredTitleWithTags(tags, darkTheme = false)
        assertEquals("[太郎] 買い物", done.text)
        assertTrue(done.spanStyles.isEmpty())
        val untagged = Task(title = "買い物").coloredTitleWithTags(tags, darkTheme = false)
        assertEquals("買い物", untagged.text)
        assertTrue(untagged.spanStyles.isEmpty())
    }
}
