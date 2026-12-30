/*
 * GroupInfoDialog.kt —— 群组资料卡弹窗
 *
 * 展示群头像/名称/群主/人数/唯一 ID/成员列表，并提供群主管理操作入口。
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import org.example.demo.data.Chat
import org.example.demo.data.displayUniqueId
import org.example.demo.data.firstGlyph
import org.example.demo.data.formatDateTime
import org.example.demo.data.User
import org.example.demo.theme.WeChatGreen

/**
 * 群组信息弹窗：展示群头像、群名称、群主、群人数、唯一 ID、创建时间和成员列表
 *
 * 群主可见「邀请成员」按钮以及非群主成员右侧的「移除」按钮；普通成员仅可查看。
 *
 * @param chat 群聊会话
 * @param currentUser 当前登录用户（用于标记成员列表中的「我」、判断群主权限并解析自己的昵称头像）
 * @param friends 好友列表（用于把成员用户名映射为昵称/头像/用户ID）
 * @param loading 群成员管理操作（邀请成员/移除成员）是否进行中
 * @param error 群成员管理操作错误提示
 * @param onDismiss 关闭弹窗回调
 * @param onEnter 进入群聊回调
 * @param onAddMembersClick 群主点击「邀请成员」回调
 * @param onRemoveMember 群主点击移除成员回调（参数为被移除成员的用户ID）
 * @param onUpdateGroupName 群主修改群资料回调（参数依次为新群名称、新群头像，空串表示默认首字符头像）
 * @param onDissolveGroup 群主解散群聊回调
 */
@Composable
internal fun GroupInfoDialog(
    chat: Chat,
    currentUser: User,
    friends: List<User>,
    loading: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onEnter: () -> Unit,
    onAddMembersClick: () -> Unit,
    onRemoveMember: (String) -> Unit,
    onUpdateGroupName: (String, String) -> Unit,
    onDissolveGroup: () -> Unit
) {
    // 根据用户名解析群成员显示昵称：优先当前用户，其次好友列表，找不到时回退用户名
    fun memberName(username: String): String {
        if (username == currentUser.username) return currentUser.name
        return friends.find { it.username == username }?.name ?: username
    }
    // 根据用户名解析群成员头像：优先当前用户，其次好友资料，最后使用会话携带的头像映射
    fun memberAvatar(username: String): String {
        if (username == currentUser.username) return currentUser.avatar
        return friends.find { it.username == username }?.avatar
            ?: chat.participantAvatars[username]
            ?: username
    }
    // 根据用户名解析成员用户ID（用于与群主ID比较以及踢人请求）
    fun memberId(username: String): String? {
        if (username == currentUser.username) return currentUser.id
        return friends.find { it.username == username }?.id
    }
    // 当前登录用户是否为该群群主
    val isOwner = chat.ownerId != null && chat.ownerId == currentUser.id
    // 群主昵称展示：优先当前用户，其次好友列表；历史群聊无群主记录时显示未知
    val ownerName = chat.ownerId?.let { ownerId ->
        if (ownerId == currentUser.id) currentUser.name else friends.find { it.id == ownerId }?.name
    } ?: "未知"
    // 群主编辑群资料（群名称 + 群头像）的草稿状态
    var editingName by remember { mutableStateOf(false) }
    var nameDraft by remember(chat.name) { mutableStateOf(chat.name) }
    var avatarDraft by remember(chat.avatar) { mutableStateOf(chat.avatar) }
    // 默认群头像字形：取当前群名称首字形（昵称清空时回退原群名）
    val defaultGroupGlyph = firstGlyph(nameDraft.trim().ifBlank { chat.name }).uppercase()
    // 顶部预览头像：编辑时随草稿实时变化，非编辑时使用已保存头像
    val currentGroupAvatar = if (editingName) {
        avatarDraft.ifBlank { defaultGroupGlyph }
    } else {
        chat.avatar.ifBlank { chat.name }
    }
    // 待确认移除的群成员（用户ID 到 昵称）：点击「移除」后先弹确认框，确认后才真正调用接口
    var pendingRemoveMember by remember { mutableStateOf<Pair<String, String>?>(null) }
    // 是否展示解散群聊确认弹窗（仅群主可触发）
    var showDissolveConfirm by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .padding(12.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = DialogBg
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "群组信息",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Avatar(text = currentGroupAvatar, size = 64.dp, background = Color(0xFF5B8FF9))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = chat.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${chat.participants.size} 位成员",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (editingName && isOwner) {
                    // 群主编辑模式：修改群名称与群头像后统一保存
                    OutlinedTextField(
                        value = nameDraft,
                        onValueChange = { if (it.length <= 30) nameDraft = it },
                        label = { Text("群名称") },
                        singleLine = true,
                        enabled = !loading,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "选择群头像",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    // 头像候选网格：第 0 项为默认群名首字符，其后为预设 emoji
                    val tiles = listOf("__default__") + ProfileAvatarPresets
                    tiles.chunked(6).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { item ->
                                val isDefault = item == "__default__"
                                val glyph = if (isDefault) defaultGroupGlyph else item
                                val selected = if (isDefault) avatarDraft.isBlank() else avatarDraft == item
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
                                        .clickable(enabled = !loading) {
                                            avatarDraft = if (isDefault) "" else glyph
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(text = glyph, fontSize = 20.sp, color = TextPrimary)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = {
                                nameDraft = chat.name
                                avatarDraft = chat.avatar
                                editingName = false
                            },
                            enabled = !loading
                        ) {
                            Text("取消", color = TextSecondary)
                        }
                        TextButton(
                            onClick = {
                                onUpdateGroupName(nameDraft, avatarDraft)
                                editingName = false
                            },
                            enabled = !loading && nameDraft.isNotBlank()
                        ) {
                            Text("保存", color = WeChatGreen)
                        }
                    }
                } else {
                    // 只读群名称行；仅群主显示「修改」入口
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "群名称",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            modifier = Modifier.width(72.dp)
                        )
                        Text(
                            text = chat.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        if (isOwner) {
                            Text(
                                text = "修改",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (loading) TextSecondary else WeChatGreen,
                                modifier = Modifier
                                    .padding(start = 8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable(enabled = !loading) {
                                        nameDraft = chat.name
                                        avatarDraft = chat.avatar
                                        editingName = true
                                    }
                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                ProfileInfoRow(label = "群主", value = ownerName)
                ProfileInfoRow(label = "群人数", value = "${chat.participants.size} 人")
                ProfileInfoRow(label = "唯一 ID", value = displayUniqueId(chat.id), copyable = true)
                if (chat.createdAt > 0L) {
                    ProfileInfoRow(label = "创建时间", value = formatDateTime(chat.createdAt))
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "群成员",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    // 仅群主可见「邀请成员」入口
                    if (isOwner) {
                        Text(
                            text = if (loading) "处理中..." else "+ 邀请成员",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (loading) TextSecondary else WeChatGreen,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(enabled = !loading) { onAddMembersClick() }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                // 成员列表限制最大高度并可滚动，成员较多时不会撑出弹窗
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    // 群主始终排在成员列表第一位（服务端已排序，这里再做一次客户端兜底排序）
                    val orderedParticipants = chat.participants.sortedBy { username ->
                        if (chat.ownerId != null && memberId(username) == chat.ownerId) 0 else 1
                    }
                    orderedParticipants.forEach { username ->
                        val currentMemberId = memberId(username)
                        val isOwnerMember = chat.ownerId != null && currentMemberId == chat.ownerId
                        val isSelfMember = username == currentUser.username
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Avatar(text = memberAvatar(username), size = 32.dp, background = WeChatGreen)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = memberName(username),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            // 身份标记：群主 / 我
                            val badges = buildList {
                                if (isOwnerMember) add("群主")
                                if (isSelfMember) add("我")
                            }
                            if (badges.isNotEmpty()) {
                                Text(
                                    text = badges.joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isOwnerMember) WeChatGreen else TextSecondary,
                                    modifier = Modifier.padding(start = 6.dp)
                                )
                            }
                            // 群主可移除除自己以外的成员
                            if (isOwner && !isOwnerMember && currentMemberId != null) {
                                Text(
                                    text = "移除",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (loading) TextSecondary else MaterialTheme.colorScheme.error,
                                    modifier = Modifier
                                        .padding(start = 8.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .clickable(enabled = !loading) {
                                            pendingRemoveMember = currentMemberId to memberName(username)
                                        }
                                        .padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
                // 群成员操作错误提示（如非群主越权、网络异常等）
                if (error != null) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                }
                // 仅群主可见「解散群聊」入口，点击后弹出危险操作确认框
                if (isOwner) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { showDissolveConfirm = true },
                        enabled = !loading,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier.fillMaxWidth().height(40.dp)
                    ) {
                        Text("解散群聊")
                    }
                }
                Spacer(Modifier.height(12.dp))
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
                        onClick = onEnter,
                        colors = ButtonDefaults.buttonColors(containerColor = WeChatGreen),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) {
                        Text("进入群聊", color = Color.White)
                    }
                }
            }
        }
    }

    // 移除成员确认弹窗：避免群主误触「移除」直接踢人
    pendingRemoveMember?.let { pending ->
        val memberId = pending.first
        val memberNickname = pending.second
        AlertDialog(
            onDismissRequest = { if (!loading) pendingRemoveMember = null },
            title = { Text("移除群成员") },
            text = { Text("确定将「$memberNickname」移出群聊吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRemoveMember = null
                        onRemoveMember(memberId)
                    },
                    enabled = !loading
                ) {
                    Text("移除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRemoveMember = null },
                    enabled = !loading
                ) {
                    Text("取消")
                }
            }
        )
    }

    // 解散群聊确认弹窗：二次确认的高风险操作
    if (showDissolveConfirm) {
        AlertDialog(
            onDismissRequest = { if (!loading) showDissolveConfirm = false },
            title = { Text("解散群聊") },
            text = { Text("确定解散「${chat.name}」吗？解散后所有成员将被移出，聊天记录无法恢复。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDissolveConfirm = false
                        onDissolveGroup()
                    },
                    enabled = !loading
                ) {
                    Text("解散", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDissolveConfirm = false },
                    enabled = !loading
                ) {
                    Text("取消")
                }
            }
        )
    }
}
