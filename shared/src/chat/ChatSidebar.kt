/*
 * ChatSidebar.kt —— 聊天侧边栏与通用头像组件
 *
 * 包含 SidebarTab、Avatar、SidebarTabItem、ChatItem、FriendItem、SectionHeader、TypeTag。
 */
@file:Suppress("DestructuringDeclaration")
package org.example.demo.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.example.demo.data.Chat
import org.example.demo.api.chat.ChatType
import org.example.demo.data.firstGlyph
import org.example.demo.data.User
import org.example.demo.theme.WeChatGreen

/**
 * 侧边栏当前激活的页签：
 * - [CHATS]：聊天列表（所有会话，按 `ChatState.chats` 顺序）
 * - [CONTACTS]：联系人视图（先列出群组，再列出好友）
 */
internal enum class SidebarTab { CHATS, CONTACTS }

/**
 * 通用头像组件（圆角方形 + 首字母文字）
 *
 * 说明：不加载网络图片，而是用 [firstGlyph] 取文本的首个字形（emoji 或首字符）并大写化，
 * 居中绘制在纯色圆角方块上；字号按头像边长动态缩放，因此同一组件可用于 36/44/72dp 等
 * 不同尺寸（列表项、标题栏、弹窗预览）。
 *
 * @param text 用于取首字母的文本（用户名 / 群名 / 头像 emoji）
 * @param size 头像边长
 * @param background 背景色
 */
@Composable
internal fun Avatar(
    text: String,
    size: androidx.compose.ui.unit.Dp,
    background: Color = WeChatGreen,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(background),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = firstGlyph(text).uppercase(),
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            // 字号取边长的 40%，让首字符在头像内视觉居中且随尺寸等比缩放
            fontSize = (size.value * 0.4f).sp
        )
    }
}

/**
 * 侧边栏「聊天 / 联系人」切换标签
 *
 * 选中态通过文字颜色（微信绿）、字重（SemiBold）以及底部 24x2dp 的指示条三者共同表达；
 * 未选中时指示条使用透明色，仍占据同样高度，避免切换时布局抖动。
 *
 * @param title 标签文字
 * @param selected 是否选中（选中显示绿色文字和下划线）
 * @param modifier 外部修饰符（调用方通过 weight(1f) 使两个标签等宽）
 * @param onClick 点击回调
 */
@Composable
internal fun SidebarTabItem(
    title: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = title,
            color = if (selected) WeChatGreen else TextSecondary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
        Spacer(Modifier.height(4.dp))
        // 底部下划线指示条：选中为微信绿，未选中透明（占位保持高度一致）
        Box(
            modifier = Modifier
                .width(24.dp)
                .height(2.dp)
                .background(if (selected) WeChatGreen else Color.Transparent)
        )
    }
}

/**
 * 左侧聊天列表项：头像 + 名称 + 最后一条消息预览
 *
 * 组成：
 * - 左侧 44dp 头像（群聊使用蓝色底、私聊使用微信绿底），头像左上角叠加未读数量徽标；
 * - 右侧两行文本：第一行为会话名称 + 群组/联系人类型标签，第二行为最后一条消息预览；
 * - 整行背景随选中态在 180ms 内做颜色过渡动画。
 *
 * @param chat 聊天会话
 * @param isSelected 是否为当前选中聊天
 * @param onClick 点击切换聊天
 */
@Composable
internal fun ChatItem(
    chat: Chat,
    isSelected: Boolean,
    currentUserUsername: String,
    onClick: () -> Unit
) {
    // 消息预览取值优先级：最后一条消息(lastMessage) -> 已加载消息列表末尾 -> 占位文案「暂无消息」，
    // 空白内容视为无有效预览，继续回退到下一来源。
    val preview = chat.lastMessage?.content?.takeIf { it.isNotBlank() }
        ?: chat.messages.lastOrNull()?.content?.takeIf { it.isNotBlank() }
        ?: "暂无消息"
    // 头像内容：私聊优先使用对方设置的个性头像；群聊优先使用群主设置的群头像，未设置时回退到群名首字形
    val avatarText = if (chat.type == ChatType.PRIVATE) {
        chat.participants.firstOrNull { it != currentUserUsername }
            ?.let { chat.participantAvatars[it] }
            ?: chat.name
    } else {
        chat.avatar.ifBlank { chat.name }
    }
    val avatarColor = if (chat.type == ChatType.GROUP) Color(0xFF5B8FF9) else WeChatGreen
    // 选中背景色使用 animateColorAsState 平滑过渡，避免点击时背景突兀切换
    val itemBg by animateColorAsState(
        targetValue = if (isSelected) SidebarSelected else Color.Transparent,
        animationSpec = tween(180),
        label = "chat-item-bg"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(itemBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 头像容器与 Avatar 同为 44dp：作为徽标的定位参照，使徽标能相对头像左上角偏移
        Box(modifier = Modifier.size(44.dp)) {
            Avatar(text = avatarText, size = 44.dp, background = avatarColor)
            // 未读提示：头像左上角的小徽标，显示具体未读数量
            // 实现要点：
            // - align(TopStart) 贴齐头像容器左上角，再用负 offset(-4dp, -4dp) 让徽标略微“溢出”头像边缘；
            // - defaultMinSize 保证个位数时也至少是 16dp 的圆角胶囊/圆形（RoundedCornerShape(8dp)）；
            // - 两位数及以上时由 padding 撑开宽度，仍保持胶囊外形；
            // - 超过 99 统一显示 "99+"，避免徽标过宽遮挡名称；lineHeight 收紧到 11sp 让文字在胶囊内垂直居中。
            if (chat.unreadCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = (-4).dp, y = (-4).dp)
                        .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFFFA5151))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (chat.unreadCount > 99) "99+" else chat.unreadCount.toString(),
                        color = Color.White,
                        fontSize = 10.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        // 右侧文本列：weight(1f) 占满剩余宽度，便于文本按可用宽度做省略
        Column(modifier = Modifier.weight(1f)) {
            // 第一行：名称 + 类型标签。名称使用 weight(1f, fill = false)：
            // 名称短时标签紧跟其后，名称过长时名称先被压缩并省略，保证标签始终可见。
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = chat.name,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(6.dp))
                TypeTag(
                    text = if (chat.type == ChatType.GROUP) "群组" else "联系人",
                    isGroup = chat.type == ChatType.GROUP
                )
            }
            Spacer(Modifier.height(3.dp))
            // 第二行：最后一条消息预览，单行省略
            Text(
                text = preview,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * 联系人列表项，点击后发起或打开与对方的私聊
 *
 * 与 [ChatItem] 类似但结构更简单：头像 + 昵称 + 「联系人」标签，不展示消息预览和未读数。
 * 选中态高亮逻辑与聊天列表保持一致（当前会话正是与该好友的私聊时为选中）。
 *
 * @param friend 好友用户信息
 * @param selected 当前选中的私聊是否正是该好友
 * @param onClick 点击回调（由上层打开联系人资料卡）
 */
@Composable
internal fun FriendItem(
    friend: User,
    selected: Boolean,
    onClick: () -> Unit
) {
    // 选中态背景色平滑过渡（与 ChatItem 相同的 180ms 动画）
    val itemBg by animateColorAsState(
        targetValue = if (selected) SidebarSelected else Color.Transparent,
        animationSpec = tween(180),
        label = "friend-item-bg"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(itemBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(text = friend.avatar, size = 44.dp, background = WeChatGreen)
        Spacer(Modifier.width(12.dp))
        // weight(1f) 占满剩余宽度；昵称 weight(1f, fill = false) 保证标签紧跟在昵称之后且昵称过长时先省略
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = friend.name,
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(Modifier.width(6.dp))
            TypeTag(text = "联系人", isGroup = false)
        }
    }
}

/**
 * 列表分组标题（群组 / 联系人）
 *
 * 仅作为 LazyColumn 中的普通文本项，使用次要文字色与小号字重，横向缩进略大于列表项以形成视觉分组。
 *
 * @param title 分组标题文字
 */
@Composable
internal fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        color = TextSecondary,
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

/**
 * 群组 / 联系人 类型标签
 *
 * 根据 [isGroup] 在「群组蓝」与「联系人绿」两套配色（背景 + 文字色）之间切换，
 * 颜色常量本身已适配深浅色主题。
 *
 * @param text 标签文字（「群组」或「联系人」）
 * @param isGroup 是否为群组类型
 */
@Composable
internal fun TypeTag(text: String, isGroup: Boolean) {
    // 依据类型选择对应的前景/背景色，两套色值都来自主题适配常量
    val bg = if (isGroup) GroupTagBg else ContactTagBg
    val fg = if (isGroup) GroupTagFg else ContactTagFg
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .padding(horizontal = 5.dp, vertical = 1.dp)
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium
        )
    }
}


/**
 * 侧边栏完整面板：个人信息头部、发起/加入群聊按钮、聊天/联系人页签和列表。
 *
 * 将原来嵌套在 ChatScreen 中的大段侧边栏结构拆出，ChatScreen 只保留页面级状态与双栏布局。
 */
@Composable
internal fun ChatSidebarPanel(
    user: User,
    deviceName: String,
    chatState: ChatState,
    sidebarTab: SidebarTab,
    onTabSelected: (SidebarTab) -> Unit,
    onProfileClick: () -> Unit,
    onLogout: () -> Unit,
    onCreateGroupClick: () -> Unit,
    onJoinGroupClick: () -> Unit,
    onChatClick: (Chat) -> Unit,
    onGroupClick: (Chat) -> Unit,
    onContactClick: (User) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.background(SidebarBg)) {
        SidebarProfileHeader(
            user = user,
            deviceName = deviceName,
            onProfileClick = onProfileClick,
            onLogout = onLogout
        )
        HorizontalDivider(color = DividerColor)
        if (chatState.loading || chatState.creatingChat) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = WeChatGreen,
                trackColor = Color.Transparent
            )
        }
        SidebarActionButtons(
            onCreateGroupClick = onCreateGroupClick,
            onJoinGroupClick = onJoinGroupClick
        )
        SidebarTabs(sidebarTab = sidebarTab, onTabSelected = onTabSelected)
        SidebarErrorBanner(message = chatState.errorMessage)
        SidebarListPane(
            user = user,
            chatState = chatState,
            sidebarTab = sidebarTab,
            onChatClick = onChatClick,
            onGroupClick = onGroupClick,
            onContactClick = onContactClick,
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
    }
}

/** 顶部个人信息行：头像、昵称、在线设备和退出按钮 */
@Composable
private fun SidebarProfileHeader(
    user: User,
    deviceName: String,
    onProfileClick: () -> Unit,
    onLogout: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onProfileClick)
        ) {
            Avatar(text = user.avatar, size = 44.dp, background = WeChatGreen)
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = user.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "在线 · $deviceName",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        TextButton(onClick = onLogout) {
            Text("退出", color = TextSecondary)
        }
    }
}

/** 发起群聊 / 加入群组按钮行 */
@Composable
private fun SidebarActionButtons(
    onCreateGroupClick: () -> Unit,
    onJoinGroupClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = onCreateGroupClick,
            colors = ButtonDefaults.buttonColors(containerColor = WeChatGreen),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.weight(1f).height(40.dp)
        ) {
            Text("+ 发起群聊", color = Color.White, maxLines = 1)
        }
        OutlinedButton(
            onClick = onJoinGroupClick,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, WeChatGreen),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = WeChatGreen),
            modifier = Modifier.weight(1f).height(40.dp)
        ) {
            Text("加入群组", color = WeChatGreen, maxLines = 1)
        }
    }
}

/** 聊天 / 联系人页签切换行 */
@Composable
private fun SidebarTabs(
    sidebarTab: SidebarTab,
    onTabSelected: (SidebarTab) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
    ) {
        SidebarTabItem(
            title = "聊天",
            selected = sidebarTab == SidebarTab.CHATS,
            modifier = Modifier.weight(1f),
            onClick = { onTabSelected(SidebarTab.CHATS) }
        )
        SidebarTabItem(
            title = "联系人",
            selected = sidebarTab == SidebarTab.CONTACTS,
            modifier = Modifier.weight(1f),
            onClick = { onTabSelected(SidebarTab.CONTACTS) }
        )
    }
}

/** 侧边栏错误提示条 */
@Composable
private fun SidebarErrorBanner(message: String?) {
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(tween(200)) + expandVertically(tween(200)),
        exit = fadeOut(tween(150)) + shrinkVertically(tween(150))
    ) {
        Text(
            text = message.orEmpty(),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
    }
}

/** 聊天/联系人列表内容：按页签交叉淡入淡出 */
@Composable
private fun SidebarListPane(
    user: User,
    chatState: ChatState,
    sidebarTab: SidebarTab,
    onChatClick: (Chat) -> Unit,
    onGroupClick: (Chat) -> Unit,
    onContactClick: (User) -> Unit,
    modifier: Modifier = Modifier
) {
    Crossfade(
        targetState = sidebarTab,
        modifier = modifier,
        animationSpec = tween(220),
        label = "sidebar-tab-crossfade"
    ) { tab ->
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            when (tab) {
                SidebarTab.CHATS -> {
                    if (chatState.chats.isEmpty()) {
                        item { SidebarEmptyState(loading = chatState.loading, text = "暂无聊天") }
                    }
                    items(chatState.chats, key = { it.id }) { chat ->
                        ChatItem(
                            chat = chat,
                            isSelected = chatState.selectedChat?.id == chat.id,
                            currentUserUsername = user.username,
                            onClick = { onChatClick(chat) }
                        )
                    }
                }
                SidebarTab.CONTACTS -> {
                    val groups = chatState.chats.filter { it.type == ChatType.GROUP }
                    if (groups.isNotEmpty()) {
                        item(key = "header_groups") { SectionHeader("群组") }
                        items(groups, key = { "group_${it.id}" }) { chat ->
                            ChatItem(
                                chat = chat,
                                isSelected = chatState.selectedChat?.id == chat.id,
                                currentUserUsername = user.username,
                                onClick = { onGroupClick(chat) }
                            )
                        }
                    }
                    if (chatState.friends.isNotEmpty()) {
                        item(key = "header_contacts") { SectionHeader("联系人") }
                        items(chatState.friends, key = { it.id }) { friend ->
                            val selectedFriendChat = chatState.selectedChat?.let {
                                it.type == ChatType.PRIVATE && it.participants.contains(friend.username)
                            } == true
                            FriendItem(
                                friend = friend,
                                selected = selectedFriendChat,
                                onClick = { onContactClick(friend) }
                            )
                        }
                    }
                    if (groups.isEmpty() && chatState.friends.isEmpty()) {
                        item { SidebarEmptyState(loading = chatState.loading, text = "暂无联系人或群组") }
                    }
                }
            }
        }
    }
}

/** 列表空态或加载态占位 */
@Composable
private fun SidebarEmptyState(loading: Boolean, text: String) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(28.dp),
                strokeWidth = 3.dp,
                color = WeChatGreen
            )
        } else {
            Text(text, color = TextSecondary)
        }
    }
}
