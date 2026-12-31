package com.toshi0907.oboetotte

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.toshi0907.oboetotte.data.TagColorPreset
import com.toshi0907.oboetotte.data.TagColors
import com.toshi0907.oboetotte.data.TaskTag
import com.toshi0907.oboetotte.data.TaskTags
import kotlin.math.roundToInt

/** 「タグを編集」の各行に出す、現在の色を示す丸。タップで[TagColorDialog]を開く。色なしは枠だけを描く。 */
@Composable
fun TagColorButton(tag: TaskTag, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "「${tag.name}」の色: ${TagColors.label(tag.color)}" },
        contentAlignment = Alignment.Center
    ) {
        ColorCircle(TagColors.resolve(tag.color, isSystemInDarkTheme()))
    }
}

@Composable
private fun ColorCircle(argb: Int?, selected: Boolean = false) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(argb?.let { Color(it) } ?: Color.Transparent)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                shape = CircleShape
            )
    )
}

/**
 * タグの色([TaskTag.color])を「色なし」・パレット([TagColorPreset])・自由指定(RGBのスライダー、または
 * 16進数の入力)から選ぶダイアログ(Issue #180)。
 */
@Composable
fun TagColorDialog(tag: TaskTag, onSave: (String?) -> Unit, onDismiss: () -> Unit) {
    val darkTheme = isSystemInDarkTheme()
    val initial = remember(tag.id) { TagColors.normalize(tag.color) }
    var isCustom by remember(tag.id) { mutableStateOf(initial?.startsWith("#") == true) }
    var preset by remember(tag.id) { mutableStateOf(initial?.takeUnless { it.startsWith("#") }) }
    // 自由指定の入力欄(`#`を除いた16進数6桁)。スライダーもこの値から位置を決める。
    var hex by remember(tag.id) {
        mutableStateOf(
            TagColors.custom(TagColors.resolve(initial, darkTheme) ?: TagColorPreset.BLUE.lightArgb).drop(1)
        )
    }
    val customColor = TagColors.normalize("#$hex")
    val selectedColor = if (isCustom) customColor else preset

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("タグの色") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${TaskTags.label(tag)} の表示例",
                    color = TagColors.resolve(selectedColor, darkTheme)?.let { Color(it) }
                        ?: MaterialTheme.colorScheme.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !isCustom && preset == null,
                        onClick = {
                            isCustom = false
                            preset = null
                        },
                        label = { Text("色なし") }
                    )
                    FilterChip(
                        selected = isCustom,
                        onClick = {
                            // パレットの色を選んでいた場合は、その色を起点に調整できるようにする。
                            if (!isCustom) {
                                TagColors.resolve(preset, darkTheme)?.let { hex = TagColors.custom(it).drop(1) }
                            }
                            isCustom = true
                        },
                        label = { Text("自由に指定") }
                    )
                }
                TagColorPreset.entries.chunked(PRESETS_PER_ROW).forEach { rowPresets ->
                    Row {
                        rowPresets.forEach { option ->
                            val selected = !isCustom && preset == option.name
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .selectable(selected = selected, role = Role.RadioButton) {
                                        isCustom = false
                                        preset = option.name
                                    }
                                    .semantics { contentDescription = option.label },
                                contentAlignment = Alignment.Center
                            ) {
                                ColorCircle(TagColors.resolve(option.name, darkTheme), selected)
                            }
                        }
                    }
                }
                if (isCustom) {
                    OutlinedTextField(
                        value = hex,
                        onValueChange = { input ->
                            hex = input.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }.take(6)
                        },
                        label = { Text("カラーコード(16進数6桁)") },
                        prefix = { Text("#") },
                        isError = customColor == null,
                        // 日本語入力のかな入力のままだと英数字を入力できないため、半角英数のキーボードにする。
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    // 入力途中(6桁未満)は末尾を0で補った値をスライダーの位置とする。
                    val rgb = hex.padEnd(6, '0').toInt(16)
                    listOf("赤" to 16, "緑" to 8, "青" to 0).forEach { (label, shift) ->
                        val component = (rgb shr shift) and 0xFF
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(text = label, modifier = Modifier.width(24.dp))
                            Slider(
                                value = component.toFloat(),
                                onValueChange = { value ->
                                    val updated = (rgb and (0xFF shl shift).inv()) or
                                        (value.roundToInt().coerceIn(0, 255) shl shift)
                                    hex = TagColors.custom(updated).drop(1)
                                },
                                valueRange = 0f..255f,
                                modifier = Modifier
                                    .weight(1f)
                                    .semantics { contentDescription = "${label}の強さ" }
                            )
                        }
                    }
                    Text(
                        text = "自由に指定した色は、ライト/ダークテーマで切り替わりません",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(selectedColor)
                    onDismiss()
                },
                enabled = !isCustom || customColor != null
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("キャンセル")
            }
        }
    )
}

private const val PRESETS_PER_ROW = 5
