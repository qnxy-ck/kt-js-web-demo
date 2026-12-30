/*
 * JoinGroupDialog.kt —— 按群组唯一 ID 搜索并加入群组弹窗
 */
package org.example.demo.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.example.demo.api.chat.GroupPreviewDto
import org.example.demo.data.Chat
import org.example.demo.data.displayUniqueId
import org.example.demo.theme.WeChatGreen

/**
 * 加入群组弹窗：通过群组唯一 ID 搜索群组，展示群组预览并支持直接加入/进入
 *
 * @param chatState 聊天状态（提供搜索与加入方法/状态）
 * @param onDismiss 关闭弹窗回调
 * @param onEntered 加入成功或点击进入群聊后回调（参数为会话对象）
 */
@Composable
internal fun JoinGroupDialog(
    chatState: ChatState,
    onDismiss: () -> Unit,
    onEntered: (Chat) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val result = chatState.groupSearchResult
    val searchError = chatState.groupSearchError

    Dialog(onDismissRequest = { if (!chatState.groupJoining) onDismiss() }) {
        ChatDialogCard(maxWidth = 400.dp) {
            ChatDialogTitle("加入群组")
            Spacer(Modifier.height(4.dp))
            Text(
                text = "输入群组唯一 ID 搜索并加入群聊",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            GroupSearchBar(
                query = query,
                onQueryChange = { if (it.length <= 36) query = it },
                searching = chatState.groupSearchLoading,
                joining = chatState.groupJoining,
                onSearch = { chatState.searchGroup(query) }
            )
            ChatDialogErrorText(searchError)
            if (result != null) {
                Spacer(Modifier.height(12.dp))
                val isMember = chatState.chats.any { it.id == result.id }
                GroupPreviewCard(result)
                Spacer(Modifier.height(12.dp))
                JoinGroupButton(
                    isMember = isMember,
                    joining = chatState.groupJoining,
                    onClick = {
                        if (isMember) {
                            chatState.chats.find { it.id == result.id }?.let(onEntered)
                        } else {
                            chatState.joinGroup(result.id) { chat -> onEntered(chat) }
                        }
                    }
                )
            }
            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = onDismiss,
                enabled = !chatState.groupJoining
            ) {
                Text("关闭", color = TextSecondary)
            }
        }
    }
}

/** 群组 ID 输入框与搜索按钮 */
@Composable
private fun GroupSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    searching: Boolean,
    joining: Boolean,
    onSearch: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            label = { Text("群组唯一 ID") },
            singleLine = true,
            enabled = !searching && !joining,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.weight(1f),
            keyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() })
        )
        Spacer(Modifier.width(8.dp))
        Button(
            onClick = onSearch,
            enabled = !searching && query.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = WeChatGreen),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.height(52.dp)
        ) {
            if (searching) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = Color.White
                )
            } else {
                Text("搜索", color = Color.White)
            }
        }
    }
}

/** 搜索到的群组预览卡片 */
@Composable
private fun GroupPreviewCard(result: GroupPreviewDto) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = CancelButtonBg
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(
                    text = result.avatar.ifBlank { result.name },
                    size = 48.dp,
                    background = Color(0xFF5B8FF9)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = result.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${result.memberCount} 位成员 · 群主：${result.ownerName.ifBlank { "未知" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            ProfileInfoRow(label = "唯一 ID", value = displayUniqueId(result.id), copyable = true)
        }
    }
}

/** 加入/进入群聊主按钮 */
@Composable
private fun JoinGroupButton(
    isMember: Boolean,
    joining: Boolean,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = !joining,
        colors = ButtonDefaults.buttonColors(containerColor = WeChatGreen),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().height(44.dp)
    ) {
        if (joining) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = Color.White
            )
            Spacer(Modifier.width(8.dp))
            Text("加入中...", color = Color.White)
        } else {
            Text(if (isMember) "进入群聊" else "加入群组", color = Color.White)
        }
    }
}
