/*
 * GroupInfoDialog.kt —— 群组资料卡弹窗
 *
 * 文件职责：
 * 1. 展示群头像、群名称、群主、群人数、唯一 ID、创建时间与成员列表；
 * 2. 群主可修改群名称/群头像、邀请成员、移除非群主成员；
 * 3. 群主可解散群聊，所有高危操作（移除成员/解散群聊）均需二次确认。
 *
 * 弹窗内部已按职责拆分为 GroupInfoHeader、GroupEditSection、GroupNameRow、
 * GroupReadonlyRows、GroupMembersHeader、GroupMemberList、GroupMemberRow、
 * GroupDissolveButton 等组件，避免单个 Composable 嵌套过深。
 */
@file:Suppress("DestructuringDeclaration")
package org.example.demo.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.window.Dialog
import org.example.demo.data.Chat
import org.example.demo.data.User
import org.example.demo.data.displayUniqueId
import org.example.demo.data.firstGlyph
import org.example.demo.data.formatDateTime
import org.example.demo.theme.WeChatGreen

/**
 * 群组信息弹窗：展示群头像、群名称、群主、群人数、唯一 ID、创建时间和成员列表。
 *
 * 权限与交互：
 * - 群主可见「修改」群名称/群头像、「+ 邀请成员」、成员右侧「移除」以及「解散群聊」入口；
 * - 普通成员仅可查看群资料与成员列表，底部可关闭或进入群聊；
 * - 移除成员 / 解散群聊均先弹出二次确认弹窗，避免误操作；
 * - loading 为 true 时禁用所有群管理操作，避免重复提交。
 *
 * @param chat 群聊会话
 * @param currentUser 当前登录用户（用于标记「我」、判断群主权限并解析自己的昵称头像）
 * @param friends 好友列表（用于把成员用户名映射为昵称/头像/用户 ID）
 * @param loading 群成员管理操作是否进行中
 * @param error 群成员管理操作错误提示
 * @param onDismiss 关闭弹窗回调
 * @param onEnter 进入群聊回调
 * @param onAddMembersClick 群主点击「邀请成员」回调
 * @param onRemoveMember 群主移除成员回调（参数为被移除成员的用户 ID）
 * @param onUpdateGroupName 群主修改群资料回调（新群名称、新群头像）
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
    // 当前登录用户是否为该群群主
    val isOwner = chat.ownerId != null && chat.ownerId == currentUser.id
    // 群主昵称展示：优先当前用户，其次好友列表；历史群聊无群主记录时显示未知
    val ownerName = resolveOwnerName(chat, currentUser, friends)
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
    // 待确认移除的群成员（用户 ID 到昵称）：点击「移除」后先弹确认框，确认后才真正调用接口
    var pendingRemoveMember by remember { mutableStateOf<Pair<String, String>?>(null) }
    // 是否展示解散群聊确认弹窗（仅群主可触发）
    var showDissolveConfirm by remember { mutableStateOf(false) }

    // Dialog 关闭请求（点击遮罩/返回键/Esc）：由外层决定是否允许关闭
    Dialog(onDismissRequest = onDismiss) {
        ChatDialogCard(maxWidth = 420.dp) {
            // 标题与群头像/名称/人数头部
            ChatDialogTitle("群组信息")
            Spacer(Modifier.height(14.dp))
            // 群头像、群名称与成员数量
            GroupInfoHeader(
                avatar = currentGroupAvatar,
                name = chat.name,
                memberCount = chat.participants.size
            )
            Spacer(Modifier.height(10.dp))
            // 群主编辑态显示名称输入框 + 头像网格 + 取消/保存；否则显示只读群名称行
            if (editingName && isOwner) {
                GroupEditSection(
                    nameDraft = nameDraft,
                    avatarDraft = avatarDraft,
                    defaultGlyph = defaultGroupGlyph,
                    loading = loading,
                    onNameChange = { if (it.length <= 30) nameDraft = it },
                    onAvatarSelect = { avatarDraft = it },
                    onCancel = {
                        nameDraft = chat.name
                        avatarDraft = chat.avatar
                        editingName = false
                    },
                    onSave = {
                        onUpdateGroupName(nameDraft, avatarDraft)
                        editingName = false
                    }
                )
            } else {
                GroupNameRow(
                    name = chat.name,
                    isOwner = isOwner,
                    loading = loading,
                    onEdit = {
                        nameDraft = chat.name
                        avatarDraft = chat.avatar
                        editingName = true
                    }
                )
            }
            // 群主、群人数、唯一 ID、创建时间只读信息
            GroupReadonlyRows(chat = chat, ownerName = ownerName)
            Spacer(Modifier.height(8.dp))
            // 群成员标题行（群主可见「+ 邀请成员」入口）
            GroupMembersHeader(
                isOwner = isOwner,
                loading = loading,
                onAddMembersClick = onAddMembersClick
            )
            Spacer(Modifier.height(4.dp))
            // 成员列表限制最大高度并可滚动，群主始终排在成员列表第一位
            GroupMemberList(
                chat = chat,
                currentUser = currentUser,
                friends = friends,
                loading = loading,
                onRemoveClick = { memberId, memberName ->
                    pendingRemoveMember = memberId to memberName
                }
            )
            // 群成员操作错误提示（如非群主越权、网络异常等）
            ChatDialogErrorText(error)
            // 仅群主可见「解散群聊」入口，点击后弹出危险操作确认框
            if (isOwner) {
                Spacer(Modifier.height(8.dp))
                GroupDissolveButton(
                    loading = loading,
                    onClick = { showDissolveConfirm = true }
                )
            }
            Spacer(Modifier.height(12.dp))
            // 底部「关闭 / 进入群聊」按钮
            ChatDialogActions(
                cancelText = "关闭",
                confirmText = "进入群聊",
                onCancel = onDismiss,
                onConfirm = onEnter
            )
        }
    }

    // 移除成员确认弹窗：避免群主误触「移除」直接踢人
    pendingRemoveMember?.let { pending ->
        val memberId = pending.first
        val memberNickname = pending.second
        ChatConfirmDialog(
            title = "移除群成员",
            message = "确定将「$memberNickname」移出群聊吗？",
            confirmText = "移除",
            onConfirm = {
                pendingRemoveMember = null
                onRemoveMember(memberId)
            },
            onDismiss = { pendingRemoveMember = null },
            enabled = !loading
        )
    }

    // 解散群聊确认弹窗：二次确认的高风险操作
    if (showDissolveConfirm) {
        ChatConfirmDialog(
            title = "解散群聊",
            message = "确定解散「${chat.name}」吗？解散后所有成员将被移出，聊天记录无法恢复。",
            confirmText = "解散",
            onConfirm = {
                showDissolveConfirm = false
                onDissolveGroup()
            },
            onDismiss = { showDissolveConfirm = false },
            enabled = !loading
        )
    }
}

/** 在群成员/好友中解析指定用户名的昵称 */
private fun resolveMemberName(username: String, currentUser: User, friends: List<User>): String {
    if (username == currentUser.username) return currentUser.name
    return friends.find { it.username == username }?.name ?: username
}

/** 解析群成员头像，回退到会话携带的头像映射或用户名 */
private fun resolveMemberAvatar(username: String, currentUser: User, friends: List<User>, chat: Chat): String {
    if (username == currentUser.username) return currentUser.avatar
    return friends.find { it.username == username }?.avatar
        ?: chat.participantAvatars[username]
        ?: username
}

/** 解析成员用户名对应的用户 ID */
private fun resolveMemberId(username: String, currentUser: User, friends: List<User>): String? {
    if (username == currentUser.username) return currentUser.id
    return friends.find { it.username == username }?.id
}

/** 解析群主昵称，历史群聊缺少群主记录时显示未知 */
private fun resolveOwnerName(chat: Chat, currentUser: User, friends: List<User>): String {
    val ownerId = chat.ownerId ?: return "未知"
    if (ownerId == currentUser.id) return currentUser.name
    return friends.find { it.id == ownerId }?.name ?: "未知"
}

/**
 * 群头像、群名称与成员数量头部：头像 64dp 蓝色底，右侧上下两行展示群名与成员数。
 */
@Composable
private fun GroupInfoHeader(avatar: String, name: String, memberCount: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(text = avatar, size = 64.dp, background = Color(0xFF5B8FF9))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$memberCount 位成员",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
    }
}

/**
 * 群主编辑群名称和群头像表单：
 * - 群名称最多 30 个字符；
 * - 头像网格第 0 项为默认群名首字符，其余为预设 emoji；
 * - 取消恢复原名称/头像并退出编辑态；保存直接回调 onUpdateGroupName 并退出编辑态。
 */
@Composable
private fun GroupEditSection(
    nameDraft: String,
    avatarDraft: String,
    defaultGlyph: String,
    loading: Boolean,
    onNameChange: (String) -> Unit,
    onAvatarSelect: (String) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit
) {
    OutlinedTextField(
        value = nameDraft,
        onValueChange = onNameChange,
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
    AvatarPickerGrid(
        presets = ProfileAvatarPresets,
        selectedAvatar = avatarDraft,
        defaultGlyph = defaultGlyph,
        enabled = !loading,
        onSelect = onAvatarSelect
    )
    Spacer(Modifier.height(6.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
    ) {
        TextButton(onClick = onCancel, enabled = !loading) {
            Text("取消", color = TextSecondary)
        }
        TextButton(onClick = onSave, enabled = !loading && nameDraft.isNotBlank()) {
            Text("保存", color = WeChatGreen)
        }
    }
}

/**
 * 只读群名称行：左侧固定宽度标签、右侧群名称；群主在末尾看到「修改」文字入口。
 */
@Composable
private fun GroupNameRow(name: String, isOwner: Boolean, loading: Boolean, onEdit: () -> Unit) {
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
            text = name,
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
                    .clickable(enabled = !loading, onClick = onEdit)
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }
    }
}

/**
 * 群主、群人数、唯一 ID（可复制）与创建时间（UTC Instant 按本地时区展示）只读信息行。
 */
@Composable
private fun GroupReadonlyRows(chat: Chat, ownerName: String) {
    ProfileInfoRow(label = "群主", value = ownerName)
    ProfileInfoRow(label = "群人数", value = "${chat.participants.size} 人")
    ProfileInfoRow(label = "唯一 ID", value = displayUniqueId(chat.id), copyable = true)
    if (chat.createdAt.toEpochMilliseconds() > 0L) {
        ProfileInfoRow(label = "创建时间", value = formatDateTime(chat.createdAt))
    }
}

/**
 * 群成员标题行与群主邀请入口：加载中显示「处理中...」并禁用点击。
 */
@Composable
private fun GroupMembersHeader(isOwner: Boolean, loading: Boolean, onAddMembersClick: () -> Unit) {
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
        if (isOwner) {
            Text(
                text = if (loading) "处理中..." else "+ 邀请成员",
                style = MaterialTheme.typography.bodyMedium,
                color = if (loading) TextSecondary else WeChatGreen,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(enabled = !loading, onClick = onAddMembersClick)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
    }
}

/**
 * 群成员列表：群主排第一，支持群主移除非群主成员。
 * 列表限制最大高度 220dp 并可滚动，成员较多时不会撑出弹窗。
 *
 * @param onRemoveClick 点击「移除」时回调（成员用户 ID、成员昵称），由外层弹出二次确认
 */
@Composable
private fun GroupMemberList(
    chat: Chat,
    currentUser: User,
    friends: List<User>,
    loading: Boolean,
    onRemoveClick: (String, String) -> Unit
) {
    val ownerId = chat.ownerId
    val sortedParticipants = chat.participants.sortedBy { username ->
        if (ownerId != null && resolveMemberId(username, currentUser, friends) == ownerId) 0 else 1
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 220.dp)
            .verticalScroll(rememberScrollState())
    ) {
        sortedParticipants.forEach { username ->
            val memberId = resolveMemberId(username, currentUser, friends)
            val isOwnerMember = ownerId != null && memberId == ownerId
            val isSelfMember = username == currentUser.username
            val badges = buildList {
                if (isOwnerMember) add("群主")
                if (isSelfMember) add("我")
            }
            val displayName = resolveMemberName(username, currentUser, friends)
            GroupMemberRow(
                name = displayName,
                avatar = resolveMemberAvatar(username, currentUser, friends, chat),
                badge = badges.joinToString(" · "),
                badgeColor = if (isOwnerMember) WeChatGreen else TextSecondary,
                canRemove = ownerId != null && ownerId == currentUser.id && !isOwnerMember && memberId != null,
                loading = loading,
                onRemove = {
                    if (memberId != null) onRemoveClick(memberId, displayName)
                }
            )
        }
    }
}

/**
 * 单个群成员行：头像 + 昵称 + 身份标记（群主 / 我）+ 群主可见的「移除」入口。
 */
@Composable
private fun GroupMemberRow(
    name: String,
    avatar: String,
    badge: String,
    badgeColor: Color,
    canRemove: Boolean,
    loading: Boolean,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(text = avatar, size = 32.dp, background = WeChatGreen)
        Spacer(Modifier.width(8.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (badge.isNotEmpty()) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall,
                color = badgeColor,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
        if (canRemove) {
            Text(
                text = "移除",
                style = MaterialTheme.typography.labelSmall,
                color = if (loading) TextSecondary else MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(enabled = !loading, onClick = onRemove)
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }
    }
}

/**
 * 群主解散群聊入口：错误色描边按钮，点击后由外层弹二次确认弹窗。
 */
@Composable
private fun GroupDissolveButton(loading: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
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
