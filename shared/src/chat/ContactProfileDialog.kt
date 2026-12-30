/*
 * ContactProfileDialog.kt —— 联系人资料卡弹窗
 */
package org.example.demo.chat

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.example.demo.data.User
import org.example.demo.data.displayUniqueId
import org.example.demo.data.formatDateTime
import org.example.demo.theme.WeChatGreen

/**
 * 联系人信息弹窗：展示好友的昵称、账号、唯一 ID、注册时间，并提供「发送消息」入口
 *
 * @param friend 被点击的联系人
 * @param onDismiss 关闭弹窗回调
 * @param onSendMessage 打开/创建与对方的私聊
 */
@Composable
internal fun ContactProfileDialog(
    friend: User,
    onDismiss: () -> Unit,
    onSendMessage: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        ChatDialogCard(maxWidth = 380.dp) {
            ChatDialogTitle("联系人信息")
            Spacer(Modifier.height(14.dp))
            ContactHeader(friend)
            Spacer(Modifier.height(12.dp))
            ContactInfoRows(friend)
            Spacer(Modifier.height(16.dp))
            ChatDialogActions(
                cancelText = "关闭",
                confirmText = "发送消息",
                onCancel = onDismiss,
                onConfirm = onSendMessage
            )
        }
    }
}

/** 联系人头像与昵称预览 */
@Composable
private fun ContactHeader(friend: User) {
    Avatar(text = friend.avatar, size = 72.dp, background = WeChatGreen)
    Spacer(Modifier.height(10.dp))
    Text(
        text = friend.name,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = TextPrimary
    )
}

/** 联系人只读资料行 */
@Composable
private fun ContactInfoRows(friend: User) {
    ProfileInfoRow(label = "账号", value = friend.username)
    ProfileInfoRow(label = "唯一 ID", value = displayUniqueId(friend.id), copyable = true)
    if (friend.createdAt.toEpochMilliseconds() > 0L) {
        ProfileInfoRow(label = "注册时间", value = formatDateTime(friend.createdAt))
    }
}
