/*
 * ChatDialogComponents.kt —— 聊天弹窗通用组件
 *
 * 统一弹窗卡片、标题、错误提示、底部按钮、勾选框与可选联系人行，
 * 避免各业务弹窗重复编写相同结构并降低组合嵌套层级。
 */
package org.example.demo.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.example.demo.data.User
import org.example.demo.theme.WeChatGreen

/**
 * 通用弹窗卡片容器：统一内边距、圆角、背景与最大宽度。
 *
 * @param maxWidth 卡片最大宽度
 * @param modifier 附加尺寸修饰符（如高度限制）
 * @param contentPadding 内容区内边距
 * @param horizontalAlignment 内容区水平对齐
 */
@Composable
internal fun ChatDialogCard(
    maxWidth: Dp = 420.dp,
    modifier: Modifier = Modifier,
    columnModifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(22.dp),
    horizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier
            .padding(12.dp)
            .widthIn(max = maxWidth)
            .fillMaxWidth()
            .then(modifier),
        shape = RoundedCornerShape(12.dp),
        color = DialogBg
    ) {
        Column(
            modifier = columnModifier.padding(contentPadding),
            horizontalAlignment = horizontalAlignment,
            content = content
        )
    }
}

/** 弹窗标题：左对齐、标题级别字重 */
@Composable
internal fun ChatDialogTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
        color = TextPrimary,
        modifier = Modifier.fillMaxWidth()
    )
}

/** 弹窗内错误提示 */
@Composable
internal fun ChatDialogErrorText(error: String?) {
    if (error != null) {
        Text(
            text = error,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        )
    }
}

/**
 * 通用底部操作按钮行：取消按钮 + 主操作按钮等宽排列。
 *
 * @param loading 主按钮是否处于加载态（显示进度圈并禁用）
 * @param loadingText 加载时进度圈右侧文案；为 null 时只显示进度圈
 */
@Composable
internal fun ChatDialogActions(
    confirmText: String,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    cancelText: String = "取消",
    cancelEnabled: Boolean = true,
    confirmEnabled: Boolean = true,
    loading: Boolean = false,
    loadingText: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Button(
            onClick = onCancel,
            enabled = cancelEnabled,
            colors = ButtonDefaults.buttonColors(
                containerColor = CancelButtonBg,
                contentColor = TextPrimary
            ),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.weight(1f).height(42.dp)
        ) {
            Text(cancelText)
        }
        Button(
            onClick = onConfirm,
            enabled = confirmEnabled,
            colors = ButtonDefaults.buttonColors(containerColor = WeChatGreen),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.weight(1f).height(42.dp)
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = Color.White
                )
                if (loadingText != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(loadingText, color = Color.White)
                }
            } else {
                Text(confirmText, color = Color.White)
            }
        }
    }
}

/** 圆形勾选框：选中时绿色填充并显示白色对勾 */
@Composable
internal fun ChatSelectionCheckbox(selected: Boolean) {
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(if (selected) WeChatGreen else Color.Transparent)
            .border(
                BorderStroke(1.dp, if (selected) WeChatGreen else DividerColor),
                CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Text("✓", color = Color.White, fontSize = 12.sp)
        }
    }
}

/** 可选联系人行：勾选框 + 头像 + 昵称，整行可点击切换选中 */
@Composable
internal fun ChatFriendSelectionRow(
    friend: User,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    verticalPadding: Dp = 8.dp
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = verticalPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ChatSelectionCheckbox(selected)
        Spacer(Modifier.width(10.dp))
        Avatar(text = friend.avatar, size = 36.dp, background = WeChatGreen)
        Spacer(Modifier.width(10.dp))
        Text(
            text = friend.name,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

/** 通用危险操作确认弹窗（移除成员、解散群聊等） */
@Composable
internal fun ChatConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    enabled: Boolean = true
) {
    AlertDialog(
        onDismissRequest = { if (enabled) onDismiss() },
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = enabled
            ) {
                Text(confirmText, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = enabled
            ) {
                Text("取消")
            }
        }
    )
}
