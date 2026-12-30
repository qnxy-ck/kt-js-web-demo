/*
 * ProfileComponents.kt —— 资料卡共享小部件
 *
 * 包含预设头像列表 ProfileAvatarPresets 与只读信息行 ProfileInfoRow。
 */
package org.example.demo.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
