/*
 * ContactProfileDialog.kt —— 联系人资料卡弹窗
 */
package org.example.demo.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.example.demo.data.displayUniqueId
import org.example.demo.data.formatDateTime
import org.example.demo.data.User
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
        Surface(
            modifier = Modifier
                .padding(12.dp)
                .widthIn(max = 380.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = DialogBg
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "联系人信息",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(14.dp))
                Avatar(text = friend.avatar, size = 72.dp, background = WeChatGreen)
                Spacer(Modifier.height(10.dp))
                Text(
                    text = friend.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Spacer(Modifier.height(12.dp))
                ProfileInfoRow(label = "账号", value = friend.username)
                ProfileInfoRow(label = "唯一 ID", value = displayUniqueId(friend.id), copyable = true)
                if (friend.createdAt > 0L) {
                    ProfileInfoRow(label = "注册时间", value = formatDateTime(friend.createdAt))
                }
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CancelButtonBg,
                            contentColor = TextPrimary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) {
                        Text("关闭")
                    }
                    Button(
                        onClick = onSendMessage,
                        colors = ButtonDefaults.buttonColors(containerColor = WeChatGreen),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) {
                        Text("发送消息", color = Color.White)
                    }
                }
            }
        }
    }
}
