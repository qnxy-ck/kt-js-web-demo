/*
 * ProfileComponents.kt —— 资料卡共享小部件
 *
 * 包含预设头像列表 ProfileAvatarPresets、只读信息行 ProfileInfoRow（支持复制唯一 ID）
 * 与个人信息/群资料共用的头像选择网格 AvatarPickerGrid。
 */
package org.example.demo.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.launch
import org.example.demo.data.plainTextClipEntry
import org.example.demo.theme.WeChatGreen

// 个人信息弹窗中可选的预设头像（emoji 列表）；实际渲染时会在最前面动态拼上一个「默认首字符」选项
internal val ProfileAvatarPresets = listOf(
    "😀", "😎", "🐱", "🐶", "🐼", "🦊",
    "🐰", "🐨", "🐯", "🐸", "🌸", "⭐"
)

/**
 * 资料卡中的只读信息行：左侧固定宽度标签，右侧值自动换行
 */
@Composable
internal fun ProfileInfoRow(
    label: String,
    value: String,
    copyable: Boolean = false
) {
    // 剪贴板管理器：用于复制唯一 ID（跨 Web/Desktop 由 Compose 平台实现）
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500.milliseconds)
            copied = false
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            modifier = Modifier.width(72.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            modifier = Modifier.weight(1f)
        )
        if (copyable) {
            Text(
                text = if (copied) "已复制" else "复制",
                style = MaterialTheme.typography.labelSmall,
                color = if (copied) TextSecondary else WeChatGreen,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .clickable {
                        scope.launch { clipboard.setClipEntry(plainTextClipEntry(value)) }
                        copied = true
                    }
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }
    }
}

/**
 * 头像选择网格：第一项为动态默认首字符头像，其余为预设 emoji，每行 6 个。
 *
 * @param presets 预设头像列表
 * @param selectedAvatar 当前选中的头像值（空串表示默认首字符头像）
 * @param defaultGlyph 默认首字符头像显示的字符
 * @param enabled 是否允许点击
 * @param onSelect 选中回调（默认项传空串，预设项传对应 emoji）
 */
@Composable
internal fun AvatarPickerGrid(
    presets: List<String>,
    selectedAvatar: String,
    defaultGlyph: String,
    enabled: Boolean,
    onSelect: (String) -> Unit
) {
    val tiles = listOf("__default__") + presets
    tiles.chunked(6).forEach { rowItems ->
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            rowItems.forEach { item ->
                val isDefault = item == "__default__"
                val glyph = if (isDefault) defaultGlyph else item
                val selected = if (isDefault) selectedAvatar.isBlank() else selectedAvatar == item
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            if (selected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .border(
                            BorderStroke(
                                if (selected) 2.dp else 1.dp,
                                if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            CircleShape
                        )
                        .clickable(enabled = enabled) {
                            onSelect(if (isDefault) "" else glyph)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = glyph, fontSize = 20.sp, color = TextPrimary)
                }
            }
        }
    }
}
