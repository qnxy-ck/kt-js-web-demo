/*
 * ChatScreen.kt —— 聊天主界面根组件
 *
 * 文件职责：
 * 1. 维护聊天页面的纯 UI 状态（侧边栏页签与宽度、当前资料卡/弹窗对应的实体 ID）；
 * 2. 通过 ChatState 驱动全部业务操作（加载好友/聊天、切换会话、发送消息、群管理等）；
 * 3. 组合桌面端双栏布局 / 移动端单页切换：
 *    - 左侧边栏由 ChatSidebarPanel 渲染；
 *    - 右侧聊天区由 ChatContentPane 渲染；
 *    - 所有弹窗由 ChatScreenDialogs 统一挂载；
 * 4. 拆分后根组件只保留页面级状态与布局骨架，避免深层嵌套，便于阅读和维护。
 *
 * 架构约定：
 * - 本文件只负责 UI 展示与事件转发，不做任何网络请求；
 * - 颜色全部来自 ChatColors.kt 的 @Composable getter，随系统深浅色主题实时切换。
 */
@file:Suppress("DestructuringDeclaration")
package org.example.demo.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeContentPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.example.demo.api.chat.ChatType
import org.example.demo.data.ApiClient
import org.example.demo.data.Chat
import org.example.demo.data.User
import org.example.demo.data.currentDeviceName

/**
 * 聊天主界面（双栏布局）
 *
 * 布局说明：
 * - 桌面端（宽度 >= 720dp）：左侧 ChatSidebarPanel + 可拖拽分隔条 + 右侧 ChatContentPane；
 * - 移动端（宽度 < 720dp）：单页切换，默认显示侧边栏列表，选中聊天后全屏显示聊天区并带返回按钮。
 *
 * 状态归属：
 * - 业务状态全部交由 [ChatState] 管理（内部持有 API 调用与协程）；
 * - 本函数只保留少量纯 UI 状态：当前侧边栏页签 sidebarTab、桌面端侧边栏宽度 sidebarWidth、
 *   以及资料卡/弹窗打开状态对应的实体 ID；
 * - 弹窗显隐、错误提示等均由 chatState 驱动，在函数末尾由 [ChatScreenDialogs] 统一挂载。
 *
 * 主题适配：
 * 外层使用 ChatBg 作为底色，并叠加 safeContentPadding()（适配刘海/状态栏）与
 * imePadding()（软键盘弹出时把输入区顶起，移动端输入消息不被遮挡）。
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
    // 当前用户展示名称与稳定用户 ID（用于判断消息是否为自己发送、计算私聊头像等）
    val currentUsername = user.name
    val currentUserId = user.id
    // 与 ChatScreen 生命周期绑定的协程作用域，供 ChatState 发起异步请求/收集 Flow 使用
    val scope = rememberCoroutineScope()
    // 当前设备名称（如桌面端/浏览器名），只读取一次并显示在“在线 · xxx”副标题中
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

    // 纯 UI 状态：
    // 侧边栏当前页签（聊天 / 联系人）
    var sidebarTab by remember { mutableStateOf(SidebarTab.CHATS) }
    // 联系人页签中点击好友后打开的资料卡（保存好友 id，从 friends 中实时解析最新资料）
    var selectedContactId by remember { mutableStateOf<String?>(null) }
    // 联系人页签中点击群组后打开的群组资料卡（保存群聊 id，从 chats 中实时解析最新资料）
    var selectedGroupId by remember { mutableStateOf<String?>(null) }
    // 群主点击“邀请成员”时打开的添加成员弹窗对应的群聊 id
    var addMembersGroupId by remember { mutableStateOf<String?>(null) }
    // 是否展示“加入群组”搜索弹窗（通过群组唯一 ID 搜索并加入）
    var showJoinGroupDialog by remember { mutableStateOf(false) }
    // 桌面端侧边栏宽度（dp），可通过分隔条在 220dp~420dp 之间拖拽调整
    var sidebarWidth by remember { mutableStateOf(300.dp) }
    // 用于在 pointerInput 的手势回调（非 Composable 上下文）中把像素位移换算为 dp
    val density = LocalDensity.current

    // 自动滚动到底部：当切换会话（selectedChat.id 变化）或消息数增加（新消息/历史加载完成）时，
    // 将 LazyColumn 平滑滚动到最后一条消息，保证用户始终看到最新内容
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
                ChatSidebarPanel(
                    user = user,
                    deviceName = deviceName,
                    chatState = chatState,
                    sidebarTab = sidebarTab,
                    onTabSelected = { sidebarTab = it },
                    onProfileClick = { chatState.openProfileDialog() },
                    onLogout = onLogout,
                    onCreateGroupClick = { chatState.showCreateGroupDialog() },
                    onJoinGroupClick = {
                        chatState.resetGroupSearch()
                        showJoinGroupDialog = true
                    },
                    onChatClick = { chatState.toggleChat(it) },
                    onGroupClick = { selectedGroupId = it.id },
                    onContactClick = { selectedContactId = it.id },
                    modifier = if (isMobile) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier.width(sidebarWidth).fillMaxSize()
                    }
                )
            }

            // 桌面端可拖拽调整侧边栏宽度（220dp ~ 420dp）
            // 4dp 宽的竖直分隔条作为拖拽热区，像素位移换算成 dp 后累加到 sidebarWidth 并限制范围
            if (!isMobile) {
                SidebarResizeHandle(
                    onDrag = { dragAmount ->
                        val deltaDp = with(density) { dragAmount.toDp() }
                        sidebarWidth = (sidebarWidth + deltaDp).coerceIn(220.dp, 420.dp)
                    }
                )
            }

            // 右侧聊天区域（移动端选中聊天后全屏显示）
            // 桌面端用 weight(1f) 占满分隔条右侧剩余宽度；移动端仅在选中会话时渲染并铺满全屏
            if (!isMobile || chatState.selectedChat != null) {
                ChatContentPane(
                    user = user,
                    chatState = chatState,
                    currentUserId = currentUserId,
                    currentUsername = currentUsername,
                    senderAvatars = senderAvatars,
                    listState = listState,
                    isMobile = isMobile,
                    onGroupAvatarClick = { selectedGroupId = it.id },
                    modifier = if (isMobile) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier.weight(1f).fillMaxSize()
                    }
                )
            }
        }
    }

    // 统一挂载所有弹窗：建群、个人信息、联系人资料卡、群组资料卡、邀请成员、加入群组
    ChatScreenDialogs(
        user = user,
        deviceName = deviceName,
        chatState = chatState,
        selectedContactId = selectedContactId,
        selectedGroupId = selectedGroupId,
        addMembersGroupId = addMembersGroupId,
        showJoinGroupDialog = showJoinGroupDialog,
        onSelectedContactIdChange = { selectedContactId = it },
        onSelectedGroupIdChange = { selectedGroupId = it },
        onAddMembersGroupIdChange = { addMembersGroupId = it },
        onShowJoinGroupDialogChange = { showJoinGroupDialog = it }
    )
}

/**
 * 桌面端侧边栏拖拽分隔条：4dp 竖直热区，把水平拖拽像素位移通过回调交给外层换算为 dp。
 */
@Composable
private fun SidebarResizeHandle(onDrag: (Float) -> Unit) {
    Box(
        modifier = Modifier
            .width(4.dp)
            .fillMaxSize()
            .background(ResizeHandleColor)
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount)
                }
            }
    )
}

/**
 * 右侧聊天内容区：根据当前选中会话渲染 ChatArea，未选择时显示占位文案。
 *
 * 切换会话时通过 AnimatedContent 播放新会话淡入 + 右侧轻微滑入、旧会话淡出动画；
 * contentKey 取会话 id，保证同一会话内新消息到达不会触发整页切换动画。
 */
@Composable
private fun ChatContentPane(
    user: User,
    chatState: ChatState,
    currentUserId: String,
    currentUsername: String,
    senderAvatars: Map<String, String>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    isMobile: Boolean,
    onGroupAvatarClick: (Chat) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.background(ChatBg)) {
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
                ChatArea(
                    chat = selectedChat,
                    currentUserId = currentUserId,
                    currentUsername = currentUsername,
                    senderAvatars = senderAvatars,
                    chatAvatarText = selectedChatAvatarText(selectedChat, user.username),
                    input = chatState.input,
                    onInputChange = { chatState.updateInput(it) },
                    onSend = { chatState.sendMessage() },
                    listState = listState,
                    loadingMessages = chatState.loadingMessages,
                    onBack = if (isMobile) ({ chatState.closeChat() }) else null,
                    onGroupAvatarClick = if (selectedChat.type == ChatType.GROUP) {
                        { onGroupAvatarClick(selectedChat) }
                    } else {
                        null
                    }
                )
            } else {
                EmptyChatPlaceholder()
            }
        }
    }
}

/**
 * 计算聊天区顶部/列表使用的头像字符：
 * 私聊优先使用对方设置的个性头像，缺失时回退聊天名称；群聊优先群主设置的群头像，缺失时回退群名称。
 */
private fun selectedChatAvatarText(chat: Chat, currentUsername: String): String {
    return if (chat.type == ChatType.PRIVATE) {
        chat.participants.firstOrNull { it != currentUsername }
            ?.let { chat.participantAvatars[it] }
            ?: chat.name
    } else {
        chat.avatar.ifBlank { chat.name }
    }
}

/** 未选中任何会话（仅桌面端可见）时的占位画面：居中聊天气泡图标 + 引导文案 */
@Composable
private fun EmptyChatPlaceholder() {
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

/**
 * 所有弹窗的统一挂载入口：
 * - 发起群聊弹窗（创建中禁止关闭，提交前再次校验群名称非空）；
 * - 个人信息弹窗（保存昵称/头像，空串表示默认首字符头像）；
 * - 联系人资料卡（可关闭或直接发送消息）；
 * - 群组资料卡（查看群资料，群主可邀请/移除成员、修改群资料、解散群聊）；
 * - 邀请成员弹窗（仅群主可用，关闭时清理错误提示）；
 * - 加入群组弹窗（按群组唯一 ID 搜索并加入/进入群聊）。
 */
@Composable
private fun ChatScreenDialogs(
    user: User,
    deviceName: String,
    chatState: ChatState,
    selectedContactId: String?,
    selectedGroupId: String?,
    addMembersGroupId: String?,
    showJoinGroupDialog: Boolean,
    onSelectedContactIdChange: (String?) -> Unit,
    onSelectedGroupIdChange: (String?) -> Unit,
    onAddMembersGroupIdChange: (String?) -> Unit,
    onShowJoinGroupDialogChange: (Boolean) -> Unit
) {
    // 发起群聊弹窗：按 ChatState 开关条件挂载；创建请求进行中禁止关闭弹窗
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

    // 个人信息弹窗：展示当前登录用户，保存时把昵称与头像提交给 ChatState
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
            onDismiss = { onSelectedContactIdChange(null) },
            onSendMessage = {
                onSelectedContactIdChange(null)
                chatState.openPrivateChat(selectedContact)
            }
        )
    }

    // 群组资料卡：展示群名称、群主、群人数、唯一 ID、创建时间与成员列表；
    // 群主会额外看到“邀请成员”和成员“移除”操作入口
    val selectedGroup = selectedGroupId?.let { id -> chatState.chats.find { it.id == id } }
    if (selectedGroup != null) {
        GroupInfoDialog(
            chat = selectedGroup,
            currentUser = user,
            friends = chatState.friends,
            loading = chatState.groupActionLoading,
            error = chatState.groupActionError,
            onDismiss = {
                onSelectedGroupIdChange(null)
                chatState.clearGroupActionError()
            },
            onEnter = {
                onSelectedGroupIdChange(null)
                chatState.openChat(selectedGroup)
            },
            onAddMembersClick = {
                chatState.clearGroupActionError()
                onAddMembersGroupIdChange(selectedGroup.id)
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
                    onAddMembersGroupIdChange(null)
                    chatState.clearGroupActionError()
                }
            },
            onAdd = { userIds ->
                chatState.addGroupMembers(addMembersGroup.id, userIds)
                onAddMembersGroupIdChange(null)
            }
        )
    }

    // 加入群组弹窗：通过群组唯一 ID 搜索群组并加入
    if (showJoinGroupDialog) {
        JoinGroupDialog(
            chatState = chatState,
            onDismiss = {
                if (!chatState.groupJoining) {
                    onShowJoinGroupDialogChange(false)
                    chatState.resetGroupSearch()
                }
            },
            onEntered = { chat ->
                onShowJoinGroupDialogChange(false)
                chatState.resetGroupSearch()
                chatState.openChat(chat)
            }
        )
    }
}
