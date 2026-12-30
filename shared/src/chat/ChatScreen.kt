/*
 * ChatScreen.kt —— 聊天主界面根组件
 *
 * 职责：
 * - 维护侧边栏页签/宽度、当前资料卡与弹窗等纯 UI 状态，并驱动 ChatState 完成业务操作；
 * - 桌面端双栏布局 / 移动端单页切换；
 * - 各 UI 子组件已按职责拆分在同目录文件：
 *   ChatColors.kt、ChatSidebar.kt、ChatArea.kt、ProfileComponents.kt、
 *   ProfileDialog.kt、ContactProfileDialog.kt、GroupInfoDialog.kt、
 *   AddGroupMembersDialog.kt、JoinGroupDialog.kt、CreateGroupDialog.kt。
 */
@file:Suppress("DestructuringDeclaration")
package org.example.demo.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContentPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.example.demo.data.ApiClient
import org.example.demo.data.ChatType
import org.example.demo.data.currentDeviceName
import org.example.demo.data.User
import org.example.demo.theme.WeChatGreen

/**
 * 聊天主界面（仿微信桌面端双栏布局）
 *
 * 布局说明：
 * - 桌面端（宽度 >= 720dp）：左侧聊天/联系人列表 + 右侧聊天区
 * - 移动端（宽度 < 720dp）：单页切换，默认显示列表，选中聊天后全屏显示聊天区并带返回按钮
 *
 * 状态归属：
 * - 业务状态全部交由 [ChatState] 管理（内部持有 API 调用与协程）；
 * - 本函数仅保留少量纯 UI 状态：当前侧边栏页签 `sidebarTab`、桌面端侧边栏宽度 `sidebarWidth`；
 * - 弹窗显隐、错误提示等均由 `chatState` 驱动，在函数末尾统一挂载 [CreateGroupDialog] / [ProfileDialog]。
 *
 * 主题适配：
 * 外层使用 `ChatBg` 作为底色，并叠加 `safeContentPadding()`（适配刘海/状态栏）与
 * `imePadding()`（软键盘弹出时把输入区顶起，移动端输入消息不被遮挡）。
 *
 * @param user 当前登录用户
 * @param api 全局共享的 API 客户端
 * @param onSessionInvalidated 登录态失效（token 过期/401）时的回调，用于让外层跳回登录页
 * @param onLogout 退出登录回调
 * @param onProfileUpdated 个人信息（昵称/头像）保存成功后的回调，用于同步外层用户状态
 */
@Composable
fun ChatScreen(
    user: User,
    api: ApiClient,
    onSessionInvalidated: () -> Unit = {},
    onLogout: () -> Unit,
    onProfileUpdated: (User) -> Unit = {}
) {
    val currentUsername = user.name
    val currentUserId = user.id
    // 与 ChatScreen 生命周期绑定的协程作用域，供 ChatState 发起异步请求/收集 Flow 使用
    val scope = rememberCoroutineScope()
    // 当前设备名称（如桌面端/浏览器名），只读取一次并显示在「在线 · xxx」副标题中
    val deviceName = remember { currentDeviceName() }
    // ChatState 以用户 id 为 key：切换登录账号时重建全部聊天状态，避免串号/残留旧数据
    val chatState = remember(user.id) {
        ChatState(user, scope, api, onSessionInvalidated, onProfileUpdated)
    }
    // 群聊消息发送者头像映射：用户 id -> 头像字符（包含自己与全部好友，资料更新后自动同步）
    val senderAvatars = buildMap {
        put(user.id, user.avatar)
        chatState.friends.forEach { put(it.id, it.avatar) }
    }
    // 消息列表滚动状态，由 ChatArea 的 LazyColumn 使用；下方 LaunchedEffect 会在新消息到达时自动滚到底部
    val listState = rememberLazyListState()
    // 侧边栏当前页签（聊天 / 联系人），纯本地 UI 状态
    var sidebarTab by remember { mutableStateOf(SidebarTab.CHATS) }
    // 联系人页签中点击好友后打开的资料卡（保存好友 id，从 friends 中实时解析最新资料）
    var selectedContactId by remember { mutableStateOf<String?>(null) }
    // 联系人页签中点击群组后打开的群组资料卡（保存群聊 id，从 chats 中实时解析最新资料）
    var selectedGroupId by remember { mutableStateOf<String?>(null) }
    // 群主点击「邀请成员」时打开的添加成员弹窗对应的群聊 id
    var addMembersGroupId by remember { mutableStateOf<String?>(null) }
    // 是否展示「加入群组」搜索弹窗（通过群组唯一 ID 搜索并加入）
    var showJoinGroupDialog by remember { mutableStateOf(false) }
    // 桌面端侧边栏宽度（dp），可通过分隔条在 220dp~420dp 之间拖拽调整
    var sidebarWidth by remember { mutableStateOf(300.dp) }
    // 用于在 pointerInput 的手势回调（非 Composable 上下文）中把像素位移换算为 dp
    val density = LocalDensity.current

    // 自动滚动到底部：当切换会话（selectedChat.id 变化）或消息数增加（新消息/历史加载完成）时，
    // 将 LazyColumn 平滑滚动到最后一条消息，保证用户始终看到最新内容。
    LaunchedEffect(chatState.selectedChat?.id, chatState.selectedChat?.messages?.size) {
        val messages = chatState.selectedChat?.messages
        if (!messages.isNullOrEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    // BoxWithConstraints 提供可用最大宽度，用于判断当前是桌面端还是移动端
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ChatBg)
            .safeContentPadding()
            .imePadding()
    ) {
        // 响应式断点：可用宽度小于 720dp 视为移动端（单页切换），否则为桌面端（双栏）
        val isMobile = maxWidth < 720.dp
        Row(modifier = Modifier.fillMaxSize()) {
            // 左侧边栏：个人信息 + 聊天/联系人列表（移动端仅选中聊天前显示）
            // 桌面端宽度由 sidebarWidth 控制；移动端占满全屏，选中聊天后整体隐藏、让位给右侧聊天区
            if (!isMobile || chatState.selectedChat == null) {
                Column(
                    modifier = (if (isMobile) Modifier.fillMaxSize() else Modifier.width(sidebarWidth).fillMaxSize())
                        .background(SidebarBg)
                ) {
            // 顶部个人信息：点击头像打开个人信息弹窗（修改昵称/头像），右侧为退出登录按钮
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 头像区域：裁剪为 8dp 圆角并绑定点击手势，触发 ChatState 打开个人信息弹窗
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { chatState.openProfileDialog() }
                ) {
                    Avatar(
                        text = user.avatar,
                        size = 44.dp,
                        background = WeChatGreen
                    )
                }
                Spacer(Modifier.width(12.dp))
                // weight(1f) 占据剩余宽度，过长昵称/设备名以省略号截断，避免把「退出」按钮挤出屏幕
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentUsername,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    // 在线状态副标题：固定文案「在线」+ 当前设备名
                    Text(
                        text = "在线 · $deviceName",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                // 退出登录：仅把点击事件透传给外层回调，token 清理等由外层处理
                TextButton(onClick = onLogout) {
                    Text("退出", color = TextSecondary)
                }
            }

            HorizontalDivider(color = DividerColor)

            // 全局加载/创建中进度条：加载聊天列表或正在创建群聊时，在侧边栏顶部显示 2dp 细进度条
            if (chatState.loading || chatState.creatingChat) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = WeChatGreen,
                    trackColor = Color.Transparent
                )
            }

            // 创建群聊 / 加入群组按钮：创建群聊打开建群弹窗，加入群组打开按唯一 ID 搜索弹窗
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { chatState.showCreateGroupDialog() },
                    colors = ButtonDefaults.buttonColors(containerColor = WeChatGreen),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).height(40.dp)
                ) {
                    Text("+ 发起群聊", color = Color.White, maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        chatState.resetGroupSearch()
                        showJoinGroupDialog = true
                    },
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, WeChatGreen),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = WeChatGreen),
                    modifier = Modifier.weight(1f).height(40.dp)
                ) {
                    Text("加入群组", color = WeChatGreen, maxLines = 1)
                }
            }

            // 聊天 / 联系人 切换：两个等宽标签，选中态由本地 sidebarTab 状态决定
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                SidebarTabItem(
                    title = "聊天",
                    selected = sidebarTab == SidebarTab.CHATS,
                    modifier = Modifier.weight(1f),
                    onClick = { sidebarTab = SidebarTab.CHATS }
                )
                SidebarTabItem(
                    title = "联系人",
                    selected = sidebarTab == SidebarTab.CONTACTS,
                    modifier = Modifier.weight(1f),
                    onClick = { sidebarTab = SidebarTab.CONTACTS }
                )
            }

            // 错误提示条：由 ChatState.errorMessage 驱动，出现/消失时带淡入+纵向展开/收起动画
            AnimatedVisibility(
                visible = chatState.errorMessage != null,
                enter = fadeIn(tween(200)) + expandVertically(tween(200)),
                exit = fadeOut(tween(150)) + shrinkVertically(tween(150))
            ) {
                Text(
                    text = chatState.errorMessage.orEmpty(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            // 列表（切换 Tab 时交叉淡入淡出）
            // weight(1f) 让列表占满侧边栏剩余高度，自身内部滚动，不挤压顶部个人信息/按钮/标签区。
            // Crossfade 以 sidebarTab 为目标状态，220ms 内交叉淡入淡出两个 Tab 的列表内容。
            Crossfade(
                targetState = sidebarTab,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                animationSpec = tween(220),
                label = "sidebar-tab-crossfade"
            ) { tab ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize()
                ) {
                    // 根据当前页签渲染不同分组的数据源
                                    when (tab) {
                    // 「聊天」页签：展示全部会话（群聊 + 私聊），key 使用稳定的 chat.id
                    SidebarTab.CHATS -> {
                        // 空列表占位：仍在加载时显示圆形进度指示器，加载完成则显示「暂无聊天」
                        if (chatState.chats.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (chatState.loading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(28.dp),
                                            strokeWidth = 3.dp,
                                            color = WeChatGreen
                                        )
                                    } else {
                                        Text("暂无聊天", color = TextSecondary)
                                    }
                                }
                            }
                        }
                        // 点击会话项调用 toggleChat：若已是当前会话则收起，否则切换并加载消息
                        items(chatState.chats, key = { it.id }) { chat ->
                            ChatItem(
                                chat = chat,
                                isSelected = chatState.selectedChat?.id == chat.id,
                                currentUserUsername = user.username,
                                onClick = { chatState.toggleChat(chat) }
                            )
                        }
                    }
                    // 「联系人」页签：上半部分为群组（来自 chats 中 type == GROUP 的会话），下半部分为好友列表
                    SidebarTab.CONTACTS -> {
                        // 群组直接从已有聊天列表中过滤得到，复用 ChatItem 展示；item key 加 "group_" 前缀避免与好友 key 冲突
                        val groups = chatState.chats.filter { it.type == ChatType.GROUP }
                        if (groups.isNotEmpty()) {
                            item(key = "header_groups") {
                                SectionHeader("群组")
                            }
                            items(groups, key = { "group_${it.id}" }) { chat ->
                                ChatItem(
                                    chat = chat,
                                    isSelected = chatState.selectedChat?.id == chat.id,
                                    currentUserUsername = user.username,
                                    // 联系人页签点击群组先展示群组详细信息，由资料卡中的按钮进入群聊
                                    onClick = { selectedGroupId = chat.id }
                                )
                            }
                        }
                        // 好友列表：点击 FriendItem 打开联系人资料卡，再由资料卡中的按钮打开/创建私聊
                        if (chatState.friends.isNotEmpty()) {
                            item(key = "header_contacts") {
                                SectionHeader("联系人")
                            }
                            items(chatState.friends, key = { it.id }) { friend ->
                                // 选中态判断：当前会话必须是私聊，且参与者包含该好友的用户名
                                val selectedFriendChat = chatState.selectedChat?.let {
                                    it.type == ChatType.PRIVATE && it.participants.contains(friend.username)
                                } == true
                                FriendItem(
                                    friend = friend,
                                    selected = selectedFriendChat,
                                    // 点击联系人先查看资料卡，由资料卡中的「发送消息」按钮再打开/创建私聊
                                    onClick = { selectedContactId = friend.id }
                                )
                            }
                        }
                        // 联系人与群组均为空时的占位：加载中显示进度圈，否则显示空态文案
                        if (groups.isEmpty() && chatState.friends.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (chatState.loading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(28.dp),
                                            strokeWidth = 3.dp,
                                            color = WeChatGreen
                                        )
                                    } else {
                                        Text("暂无联系人或群组", color = TextSecondary)
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }

            }
            }

            // 桌面端可拖拽调整侧边栏宽度（220dp ~ 420dp）
            // 4dp 宽的竖直分隔条作为拖拽热区：监听水平拖拽手势，把像素位移换算成 dp 后累加到
            // sidebarWidth，并用 coerceIn 限制在 [220dp, 420dp] 内，防止侧边栏被拖没或过宽。
            if (!isMobile) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .fillMaxSize()
                        .background(ResizeHandleColor)
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures { change, dragAmount ->
                                // 消费手势事件，避免被外层滚动/其他手势拦截
                                change.consume()
                                val deltaDp = with(density) { dragAmount.toDp() }
                                sidebarWidth = (sidebarWidth + deltaDp).coerceIn(220.dp, 420.dp)
                            }
                        }
                )
            }

            // 右侧聊天区域（移动端选中聊天后全屏显示）
            // 桌面端用 weight(1f) 占满分隔条右侧的全部剩余宽度；移动端仅在选中会话时渲染并铺满全屏
            if (!isMobile || chatState.selectedChat != null) {
                Box(
                    modifier = (if (isMobile) Modifier.fillMaxSize() else Modifier.weight(1f).fillMaxSize())
                        .background(ChatBg)
                ) {
                    // 切换会话时的过渡动画：contentKey 取会话 id，保证同一会话内新消息到达不会触发整页切换动画；
                    // 具体效果为新会话淡入 + 从右侧轻微滑入（1/16 宽度偏移），旧会话淡出。
                    AnimatedContent(
                        targetState = chatState.selectedChat,
                        contentKey = { it?.id },
                        transitionSpec = {
                            (fadeIn(tween(250)) + slideInHorizontally(tween(250)) { it / 16 }) togetherWith
                                fadeOut(tween(150))
                        },
                        modifier = Modifier.fillMaxSize(),
                        label = "chat-area-transition"
                    ) { selectedChat ->
                        if (selectedChat != null) {
                            // 已选中会话：渲染聊天区，所有输入/发送/返回事件统一转发给 ChatState；
                            // 仅移动端传入 onBack（桌面端传 null 以隐藏返回按钮）。
                            val selectedChatAvatarText = if (selectedChat.type == ChatType.PRIVATE) {
                                selectedChat.participants.firstOrNull { it != user.username }
                                    ?.let { selectedChat.participantAvatars[it] }
                                    ?: selectedChat.name
                            } else {
                                // 群聊优先显示群主设置的群头像，未设置时回退群名首字形
                                selectedChat.avatar.ifBlank { selectedChat.name }
                            }
                            ChatArea(
                                chat = selectedChat,
                                currentUserId = currentUserId,
                                currentUsername = currentUsername,
                                senderAvatars = senderAvatars,
                                chatAvatarText = selectedChatAvatarText,
                                input = chatState.input,
                                onInputChange = { chatState.updateInput(it) },
                                onSend = { chatState.sendMessage() },
                                listState = listState,
                                loadingMessages = chatState.loadingMessages,
                                onBack = if (isMobile) ({ chatState.closeChat() }) else null,
                                // 群聊中点击顶部群头像可打开群组信息（查看/群主修改）
                                onGroupAvatarClick = if (selectedChat.type == ChatType.GROUP) {
                                    { selectedGroupId = selectedChat.id }
                                } else {
                                    null
                                }
                            )
                        } else {
                            // 未选中任何会话（仅桌面端可见）：居中显示聊天气泡占位图标与引导文案
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        modifier = Modifier
                                            .size(72.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(EmptyIconBg),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("💬", fontSize = 32.sp)
                                    }
                                    Spacer(Modifier.height(16.dp))
                                    Text(
                                        text = "选择一个聊天开始聊天",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    }
            }
        }
    }
    }

    // 发起群聊弹窗：按 ChatState 开关条件挂载；创建请求进行中禁止关闭弹窗，
    // 并在提交前再次校验群名称非空（与弹窗内按钮校验形成双重保护）。
    if (chatState.showCreateGroupDialog) {
        CreateGroupDialog(
            friends = chatState.friends,
            creating = chatState.creatingChat,
            onDismiss = { if (!chatState.creatingChat) chatState.dismissCreateGroupDialog() },
            onCreateGroup = { groupName, selectedMembers ->
                if (groupName.isNotBlank()) {
                    chatState.createGroup(groupName, selectedMembers)
                }
            }
        )
    }

    // 个人信息弹窗：展示当前登录用户，保存时把昵称与头像（空串表示默认首字符头像）提交给 ChatState
    if (chatState.showProfileDialog) {
        ProfileDialog(
            user = user,
            deviceName = deviceName,
            saving = chatState.profileSaving,
            error = chatState.profileError,
            onDismiss = { chatState.closeProfileDialog() },
            onSave = { displayName, avatar -> chatState.updateProfile(displayName, avatar) }
        )
    }

    // 联系人资料卡：点击联系人后展示其详细信息，可选择关闭或发送消息
    val selectedContact = selectedContactId?.let { id -> chatState.friends.find { it.id == id } }
    if (selectedContact != null) {
        ContactProfileDialog(
            friend = selectedContact,
            onDismiss = { selectedContactId = null },
            onSendMessage = {
                selectedContactId = null
                chatState.openPrivateChat(selectedContact)
            }
        )
    }

    // 群组资料卡：展示群名称、群主、群人数、唯一 ID、创建时间与成员列表；
    // 群主会额外看到「邀请成员」和成员「移除」操作入口
    val selectedGroup = selectedGroupId?.let { id -> chatState.chats.find { it.id == id } }
    if (selectedGroup != null) {
        GroupInfoDialog(
            chat = selectedGroup,
            currentUser = user,
            friends = chatState.friends,
            loading = chatState.groupActionLoading,
            error = chatState.groupActionError,
            onDismiss = {
                selectedGroupId = null
                chatState.clearGroupActionError()
            },
            onEnter = {
                selectedGroupId = null
                chatState.openChat(selectedGroup)
            },
            onAddMembersClick = {
                chatState.clearGroupActionError()
                addMembersGroupId = selectedGroup.id
            },
            onRemoveMember = { memberId ->
                chatState.removeGroupMember(selectedGroup.id, memberId)
            },
            onUpdateGroupName = { newName, newAvatar ->
                chatState.updateGroupInfo(selectedGroup.id, newName, newAvatar)
            },
            onDissolveGroup = {
                chatState.dissolveGroup(selectedGroup.id)
            }
        )
    }

    // 群主邀请成员弹窗：列出尚未在群内的好友供多选添加
    val addMembersGroup = addMembersGroupId?.let { id -> chatState.chats.find { it.id == id } }
    if (addMembersGroup != null) {
        AddGroupMembersDialog(
            group = addMembersGroup,
            friends = chatState.friends,
            adding = chatState.groupActionLoading,
            error = chatState.groupActionError,
            onDismiss = {
                if (!chatState.groupActionLoading) {
                    addMembersGroupId = null
                    chatState.clearGroupActionError()
                }
            },
            onAdd = { userIds ->
                chatState.addGroupMembers(addMembersGroup.id, userIds)
                addMembersGroupId = null
            }
        )
    }

    // 加入群组弹窗：通过群组唯一 ID 搜索群组并加入
    if (showJoinGroupDialog) {
        JoinGroupDialog(
            chatState = chatState,
            onDismiss = {
                if (!chatState.groupJoining) {
                    showJoinGroupDialog = false
                    chatState.resetGroupSearch()
                }
            },
            onEntered = { chat ->
                showJoinGroupDialog = false
                chatState.resetGroupSearch()
                chatState.openChat(chat)
            }
        )
    }
}
