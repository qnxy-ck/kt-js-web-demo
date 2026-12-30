/*
 * AddGroupMembersDialog.kt —— 群主邀请成员弹窗
 */
@file:Suppress("DestructuringDeclaration")
package org.example.demo.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import org.example.demo.data.Chat
import org.example.demo.data.User
import org.example.demo.theme.WeChatGreen

/**
 * 邀请成员弹窗：列出尚未加入该群聊的好友，支持多选后提交给群主添加
 *
 * @param group 目标群聊
 * @param friends 当前用户好友列表（自动过滤已在群内的成员）
 * @param adding 是否正在提交添加请求
 * @param error 添加失败错误提示
 * @param onDismiss 关闭弹窗回调
 * @param onAdd 确认添加回调（参数为选中的好友用户ID列表）
 */
@Composable
internal fun AddGroupMembersDialog(
    group: Chat,
    friends: List<User>,
    adding: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onAdd: (List<String>) -> Unit
) {
    // 过滤掉已经在群内的好友，仅保留可邀请的联系人
    val available = friends.filter { it.username !in group.participants }
    // 选中的待添加用户ID集合
    var selectedIds by remember { mutableStateOf(setOf<String>()) }

    Dialog(onDismissRequest = { if (!adding) onDismiss() }) {
        Surface(
            modifier = Modifier
                .padding(12.dp)
                .widthIn(max = 400.dp)
                .fillMaxWidth()
                .heightIn(max = 540.dp),
            shape = RoundedCornerShape(12.dp),
            color = DialogBg
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "邀请成员",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "群聊：${group.name}（已选 ${selectedIds.size} 人）",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                if (available.isEmpty()) {
                    Text(
                        text = "暂无可添加的好友",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp)
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        available.forEach { friend ->
                            val selected = friend.id in selectedIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !adding) {
                                        selectedIds = if (selected) selectedIds - friend.id else selectedIds + friend.id
                                    }
                                    .padding(vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // 自绘圆形勾选框，与创建群聊弹窗风格一致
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
                    }
                }
                if (error != null) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onDismiss,
                        enabled = !adding,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CancelButtonBg,
                            contentColor = TextPrimary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) {
                        Text("取消")
                    }
                    Button(
                        onClick = { onAdd(selectedIds.toList()) },
                        enabled = !adding && selectedIds.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = WeChatGreen),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) {
                        Text(if (adding) "添加中..." else "确认邀请", color = Color.White)
                    }
                }
            }
        }
    }
}
