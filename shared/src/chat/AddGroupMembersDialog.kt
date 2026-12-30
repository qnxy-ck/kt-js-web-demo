/*
 * AddGroupMembersDialog.kt —— 群主邀请成员弹窗
 */
@file:Suppress("DestructuringDeclaration")
package org.example.demo.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.example.demo.data.Chat
import org.example.demo.data.User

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
        ChatDialogCard(maxWidth = 400.dp, modifier = Modifier.heightIn(max = 540.dp)) {
            ChatDialogTitle("邀请成员")
            Spacer(Modifier.height(4.dp))
            Text(
                text = "群聊：${group.name}（已选 ${selectedIds.size} 人）",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            AddGroupMembersList(
                available = available,
                selectedIds = selectedIds,
                adding = adding,
                onToggle = { friendId ->
                    selectedIds = if (friendId in selectedIds) {
                        selectedIds - friendId
                    } else {
                        selectedIds + friendId
                    }
                }
            )
            ChatDialogErrorText(error)
            Spacer(Modifier.height(14.dp))
            ChatDialogActions(
                confirmText = if (adding) "添加中..." else "确认邀请",
                onCancel = onDismiss,
                onConfirm = { onAdd(selectedIds.toList()) },
                cancelEnabled = !adding,
                confirmEnabled = !adding && selectedIds.isNotEmpty()
            )
        }
    }
}

/** 可邀请好友列表或空态 */
@Composable
private fun ColumnScope.AddGroupMembersList(
    available: List<User>,
    selectedIds: Set<String>,
    adding: Boolean,
    onToggle: (String) -> Unit
) {
    if (available.isEmpty()) {
        Text(
            text = "暂无可添加的好友",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp)
        )
        return
    }
    Column(
        modifier = Modifier
            .weight(1f, fill = false)
            .fillMaxWidth()
            .heightIn(max = 280.dp)
            .verticalScroll(rememberScrollState())
    ) {
        available.forEach { friend ->
            ChatFriendSelectionRow(
                friend = friend,
                selected = friend.id in selectedIds,
                enabled = !adding,
                onClick = { onToggle(friend.id) },
                verticalPadding = 7.dp
            )
        }
    }
}
