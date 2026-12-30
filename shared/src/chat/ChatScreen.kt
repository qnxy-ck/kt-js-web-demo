/*
 * ChatScreen.kt —— 聊天主界面及全部私有 UI 组件
 *
 * 文件职责：
 * 1. 提供仿微信桌面端的双栏聊天界面 `ChatScreen`（桌面端左右分栏 / 移动端单页切换）。
 * 2. 定义整套随系统深浅色主题自动切换的微信风格配色（见下方「微信风格配色」常量区）。
 * 3. 内部私有组件：
 *    - Avatar：通用圆角头像（首字符或 emoji）
 *    - SidebarTabItem：侧边栏「聊天 / 联系人」标签
 *    - ChatItem / FriendItem / SectionHeader / TypeTag：左侧列表项与分组小部件
 *    - ChatArea：右侧聊天区（标题栏 + 消息列表 + 输入栏）
 *    - MessageBubble：消息气泡（区分自己/对方，群聊显示发送者名）
 *    - ProfileDialog：个人信息弹窗（修改昵称、头像）
 *    - CreateGroupDialog：发起群聊弹窗（群名、搜索、多选成员）
 *
 * 架构约定：
 * - 本文件只负责 UI 展示与交互事件转发，不做任何网络请求；
 *   所有业务状态（聊天列表、消息、加载/发送状态、弹窗开关等）都集中在 `ChatState` 中。
 * - 颜色全部来自本文件的 @Composable getter，以确保切换系统深浅色主题时实时响应。
 */
package org.example.demo.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContentPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import org.example.demo.data.ApiClient
import org.example.demo.data.Chat
import org.example.demo.data.ChatType
import org.example.demo.data.currentDeviceName
import org.example.demo.data.displayUniqueId
import org.example.demo.data.firstGlyph
import org.example.demo.data.formatDateTime
import org.example.demo.data.Message
import org.example.demo.data.User
import org.example.demo.theme.WeChatGreen

// ===== 微信风格配色（自动适配深浅色主题） =====
// 说明：每个颜色都写成 `@Composable get()`，而不是普通顶层 val。
// 这样每次重组时都会重新调用 isSystemInDarkTheme()，系统切换深浅色时界面即时更新，
// 且这些 getter 只能在 @Composable 作用域内读取（本文件内的组件 / size 等均可访问）。
// 命名约定：XxxBg 为背景色，XxxFg 为前景（文字）色，XxxBubble 为消息气泡底色。

// 左侧边栏整体背景（浅色：浅灰 #EDEDED；深色：#1B1B1B）
private val SidebarBg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF1B1B1B) else Color(0xFFEDEDED)
// 侧边栏列表项选中态背景（浅色：#DCDCDC；深色：#2E2E2E）
private val SidebarSelected: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF2E2E2E) else Color(0xFFDCDCDC)
// 右侧聊天区整体背景（浅色：#F5F5F5；深色：#121212）
private val ChatBg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF121212) else Color(0xFFF5F5F5)
// 聊天区顶部标题栏背景（浅色与 ChatBg 一致；深色略亮为 #181818，便于区分层次）
private val HeaderBg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF181818) else Color(0xFFF5F5F5)
// 通用分割线颜色（标题栏下、输入区上、侧边栏内等）
private val DividerColor: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF2E2E2E) else Color(0xFFE3E3E3)
// 自己发送的消息气泡底色（浅色：微信绿 #95EC69；深色：深绿 #2E7D4F）
private val SelfBubble: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF2E7D4F) else Color(0xFF95EC69)
// 对方发送的消息气泡底色（浅色：纯白 #FFFFFF；深色：#242424）
private val OtherBubble: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF242424) else Color(0xFFFFFFFF)
// 主要文字颜色（标题、昵称、消息正文等）
private val TextPrimary: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFFECECEC) else Color(0xFF191919)
// 次要文字颜色（预览文本、时间提示、分组标题、占位符等）
private val TextSecondary: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF9E9E9E) else Color(0xFF8A8A8A)
// 桌面端侧边栏拖拽分隔条颜色
private val ResizeHandleColor: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF3A3A3A) else Color(0xFFD8D8D8)
// 右侧「未选择聊天」占位图标的圆角底块颜色
private val EmptyIconBg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF2A2A2A) else Color(0xFFDADADA)
// 底部消息输入栏背景
private val InputBarBg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF1A1A1A) else Color(0xFFFFFFFF)
// 「发送」按钮禁用态背景（输入为空或正在发送时），使用淡绿色暗示不可点击
private val SendDisabledBg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF2B4A36) else Color(0xFFA8E3BD)
// 弹窗（个人信息 / 发起群聊）的卡片背景
private val DialogBg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF1E1E1E) else Color(0xFFFFFFFF)
// 弹窗中「取消」等次要按钮的背景
private val CancelButtonBg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF2A2A2A) else Color(0xFFF2F2F2)
// 「群组」类型标签背景（浅色为淡蓝，深色为深蓝）
private val GroupTagBg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF1E2A44) else Color(0xFFE6F0FF)
// 「群组」类型标签文字颜色
private val GroupTagFg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF7FA7FF) else Color(0xFF2F6BFF)
// 「联系人」类型标签背景（浅色为淡绿，深色为深绿）
private val ContactTagBg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF1C3328) else Color(0xFFE6F7EE)
// 「联系人」类型标签文字颜色
private val ContactTagFg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF6BD69A) else Color(0xFF1A8F52)

/**
 * 侧边栏当前激活的页签：
 * - [CHATS]：聊天列表（所有会话，按 `ChatState.chats` 顺序）
 * - [CONTACTS]：联系人视图（先列出群组，再列出好友）
 */
private enum class SidebarTab { CHATS, CONTACTS }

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
        if (messages != null && messages.isNotEmpty()) {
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
                        // 好友列表：点击 FriendItem 调用 togglePrivateChat（复用或新建与对方的私聊）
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
                val friend = selectedContact
                selectedContactId = null
                chatState.openPrivateChat(friend)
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
                val chat = selectedGroup
                selectedGroupId = null
                chatState.openChat(chat)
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
private fun Avatar(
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
private fun SidebarTabItem(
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
private fun ChatItem(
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
 * @param onClick 点击回调（由 ChatState.togglePrivateChat 处理复用/新建私聊）
 */
@Composable
private fun FriendItem(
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
private fun SectionHeader(title: String) {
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
private fun TypeTag(text: String, isGroup: Boolean) {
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
 * 右侧聊天区域：顶部标题栏 + 消息列表 + 底部输入区
 *
 * 纵向三段式结构（Column + weight）：
 * 1. 顶部标题栏：返回按钮（仅移动端，onBack != null）、会话头像/名称、群聊成员数；
 * 2. 中部消息列表：weight(1f) 占满剩余空间，加载历史时顶部显示 2dp 进度条，
 *    首次加载且暂无消息时居中显示圆形进度圈；消息以 [MessageBubble] 渲染并带新增/移动动画；
 * 3. 底部输入区：多行输入框 + 发送按钮，固定贴在底部，配合外层 imePadding 避让软键盘。
 *
 * @param chat 当前聊天
 * @param currentUserId 当前用户 id（优先用于判断消息是否为自己发送）
 * @param currentUsername 当前用户名（用于区分自己/对方消息气泡，在消息缺少 senderId 时兜底）
 * @param input 输入框内容
 * @param onInputChange 输入内容变化回调
 * @param onSend 发送消息回调
 * @param listState 消息列表滚动状态（由 ChatScreen 持有，便于自动滚动到底部）
 * @param loadingMessages 是否正在加载该会话的消息
 * @param sendingMessage 是否正在发送消息（发送中禁用输入框与按钮，并显示进度圈）
 * @param onBack 移动端返回按钮回调（桌面端为 null 不显示）
 */
@Composable
private fun ChatArea(
    chat: Chat,
    currentUserId: String,
    currentUsername: String,
    senderAvatars: Map<String, String>,
    chatAvatarText: String,
    input: String,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState,
    loadingMessages: Boolean,
    onBack: (() -> Unit)? = null,
    onGroupAvatarClick: (() -> Unit)? = null
) {
    // 输入框焦点控制器：发送消息后 / 切换会话（点击好友或群组）后主动获取焦点，
    // 保证可以直接连续输入与发送
    val inputFocusRequester = remember { FocusRequester() }

    // 每次切换到新的会话（chat.id 变化）时，等 ChatArea 完成挂载后聚焦输入框；
    // 稍作延迟以避开 AnimatedContent 入场切换阶段，握手机器可能尚未附加 FocusTarget
    LaunchedEffect(chat.id) {
        delay(80)
        runCatching { inputFocusRequester.requestFocus() }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ChatBg)
    ) {
        // 顶部标题栏
        // 有返回按钮（移动端）时左右内边距收窄为 8dp，避免「‹ 返回」文字显得过于内缩；
        // 桌面端无返回按钮，使用 20dp 常规内边距。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(HeaderBg)
                .padding(horizontal = if (onBack != null) 8.dp else 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 移动端返回按钮：触发 closeChat() 清空当前会话，回到列表页
            if (onBack != null) {
                TextButton(onClick = onBack) {
                    Text("‹ 返回", color = TextPrimary)
                }
            }
            // 会话头像：群聊蓝色、私聊微信绿，与左侧 ChatItem 保持一致；
            // 群聊时头像可点击打开群组信息弹窗
            if (onGroupAvatarClick != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onGroupAvatarClick() }
                ) {
                    Avatar(
                        text = chatAvatarText,
                        size = 36.dp,
                        background = Color(0xFF5B8FF9)
                    )
                }
            } else {
                Avatar(
                    text = chatAvatarText,
                    size = 36.dp,
                    background = WeChatGreen
                )
            }
            Spacer(Modifier.width(10.dp))
            // 标题列占满剩余宽度，名称过长省略；群聊在下方额外显示成员数量副标题
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = chat.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (chat.type == ChatType.GROUP) {
                    Text(
                        text = "${chat.participants.size} 位成员",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }
        HorizontalDivider(color = DividerColor)
        // 加载消息时的细进度条：已有消息时仅在标题栏下方显示，不遮挡现有内容
        if (loadingMessages) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = WeChatGreen,
                trackColor = Color.Transparent
            )
        }

        // 消息列表：weight(1f) 占据标题栏与输入区之间的全部空间
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            // 首次加载（加载中且列表为空）显示居中圆形进度圈；其余情况渲染 LazyColumn
            if (loadingMessages && chat.messages.isEmpty()) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).size(32.dp),
                    strokeWidth = 3.dp,
                    color = WeChatGreen
                )
            } else {
                // 消息列表：以 message.id 为 key，新增/变化时配合 animateItem() 做位置与淡入动画；
                // 水平 18dp、垂直 12dp 内边距 + 14dp 行间距让气泡之间留出清晰呼吸感。
                val isGroupChat = chat.type == ChatType.GROUP
                val messages = chat.messages
                // 同一发送者用相同 key 判定连续消息段（缺少 senderId 的历史数据回退用 from）
                fun senderKey(message: Message): String =
                    if (message.senderId.isNotBlank()) message.senderId else message.from

                // 判断是否需要显示「吸顶头像」：
                // 1. 顶部可见消息与上一条消息属于同一发送者（说明当前段的起点已滚出屏幕顶部）
                // 2. 或者首条可见消息本身被向上滚出了一部分（scrollOffset > 0），其行内头像即将被裁切
                val firstVisibleIndex = if (messages.isEmpty()) {
                    0
                } else {
                    listState.firstVisibleItemIndex.coerceIn(0, messages.lastIndex)
                }
                val stickyActive = isGroupChat && messages.isNotEmpty() && (
                    (firstVisibleIndex > 0 &&
                        senderKey(messages[firstVisibleIndex - 1]) == senderKey(messages[firstVisibleIndex])) ||
                        listState.firstVisibleItemScrollOffset > 0
                    )
                val stickyIndex = if (stickyActive) firstVisibleIndex else -1
                val stickyMessage = if (stickyIndex >= 0) messages.getOrNull(stickyIndex) else null

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(messages, key = { _, message -> message.id }) { index, message ->
                        Box(modifier = Modifier.animateItem()) {
                            // 是否为自己发送：优先比较稳定可靠的 senderId；
                            // 历史数据可能缺少 senderId（为空白），此时回退为按发送者名称 from 与当前用户名比较。
                            val isSelf = if (message.senderId.isNotBlank()) {
                                message.senderId == currentUserId
                            } else {
                                message.from == currentUsername
                            }
                            // 是否连续同一发送者消息段的第一条：
                            // 仅段首显示头像；后续同发送者消息留出相同宽度的占位，保证气泡左/右对齐一致。
                            val isRunStart = index == 0 || senderKey(messages[index - 1]) != senderKey(message)
                            // 若顶部吸顶头像正对应本条，则隐藏行内头像，避免出现两个头像
                            val showAvatar = isGroupChat && isRunStart && index != stickyIndex
                            // 群聊中对方消息仅在连续消息段首显示发送者昵称；私聊与自己消息不显示
                            MessageBubble(
                                message = message,
                                isSelf = isSelf,
                                showSenderName = isGroupChat && !isSelf && isRunStart,
                                isGroup = isGroupChat,
                                showAvatar = showAvatar,
                                avatarText = senderAvatars[message.senderId] ?: message.from
                            )
                        }
                    }
                }

                // 群聊连续发言吸顶：将顶部可见消息发送者的头像与名称一起固定在消息视口顶部，
                // 即使该发送者最早的消息已滚出屏幕，也保证其头像和昵称始终可见。
                stickyMessage?.let { topMessage ->
                    val stickyIsSelf = if (topMessage.senderId.isNotBlank()) {
                        topMessage.senderId == currentUserId
                    } else {
                        topMessage.from == currentUsername
                    }
                    Row(
                        modifier = Modifier
                            .align(if (stickyIsSelf) Alignment.TopEnd else Alignment.TopStart)
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Avatar(
                            text = senderAvatars[topMessage.senderId] ?: topMessage.from,
                            size = 36.dp,
                            background = WeChatGreen
                        )
                        // 对方消息的吸顶同时固定发送者名称（自己消息原本就不显示名称）
                        if (!stickyIsSelf) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = topMessage.from,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(ChatBg.copy(alpha = 0.92f))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = DividerColor)

        // 输入区：输入框 weight(1f) 占满左侧，右侧为固定高度 44dp 的发送按钮
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(InputBarBg)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 多行消息输入框：
            // - onPreviewKeyEvent 拦截 Enter / 小键盘 Enter：未按 Shift 时直接发送并消费事件，
            //   按 Shift+Enter 时返回 false，交由输入框默认行为插入换行；
            // - maxLines = 4 限制最多增长到 4 行后内部滚动；
            // - 输入框始终可用（发送中不禁用），发送后主动 requestFocus 保证可以连续输入/发送。
            OutlinedTextField(
                value = input,
                onValueChange = onInputChange,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(inputFocusRequester)
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown &&
                            (event.key == Key.Enter || event.key == Key.NumPadEnter) &&
                            !event.isShiftPressed
                        ) {
                            onSend()
                            // 保持输入框焦点，发送后可直接继续输入下一条
                            inputFocusRequester.requestFocus()
                            true
                        } else {
                            false
                        }
                    },
                placeholder = { Text("输入消息...", color = TextSecondary) },
                maxLines = 4,
                shape = RoundedCornerShape(8.dp),
                keyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    onSend()
                    inputFocusRequester.requestFocus()
                })
            )
            Spacer(Modifier.width(10.dp))
            // 发送按钮：只要有输入内容即可点击（发送中也不禁用，支持连续发送多条消息）；
            // 发送中的进度动画显示在对应待发送消息气泡旁，而不是按钮上。
            Button(
                onClick = {
                    onSend()
                    inputFocusRequester.requestFocus()
                },
                enabled = input.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = WeChatGreen,
                    disabledContainerColor = SendDisabledBg
                ),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.height(44.dp)
            ) {
                Text("发送", color = Color.White)
            }
        }
    }
}

/**
 * 消息气泡组件：自己消息靠右绿色气泡，对方消息靠左白色气泡
 *
 * 布局细节：
 * - 外层 Column 占满宽度，通过 horizontalAlignment 控制整列靠左（对方）或靠右（自己）；
 * - 群聊中对方消息在气泡上方显示发送者昵称（showSenderName = true）；
 * - 气泡最大宽度限制为 360dp，长消息自动换行，避免宽屏下一行横跨整个聊天区；
 * - 对方气泡额外加 1dp 边框与浅色背景区分，自己气泡无边框。
 *
 * @param message 消息数据
 * @param isSelf 是否自己发送
 * @param showSenderName 是否显示发送者名称（群聊中对方消息显示）
 */
@Composable
private fun MessageBubble(
    message: Message,
    isSelf: Boolean,
    showSenderName: Boolean,
    isGroup: Boolean = false,
    showAvatar: Boolean = false,
    avatarText: String = ""
) {
    if (!isGroup) {
        // 私聊：保持原有布局，仅气泡左右对齐，不展示头像
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = if (isSelf) Alignment.End else Alignment.Start
        ) {
            MessageContent(message = message, isSelf = isSelf, showSenderName = showSenderName)
        }
        return
    }

    // 群聊：头像 + 消息内容横向排列；自己消息头像在右侧，对方消息头像在左侧。
    // 同一发送者连续消息中，仅第一条展示头像，其余消息用等宽 Spacer 占位保持气泡对齐。
    val avatarSize = 36.dp
    val avatarGap = 8.dp
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isSelf) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        if (!isSelf) {
            if (showAvatar) {
                Avatar(text = avatarText, size = avatarSize, background = WeChatGreen)
                Spacer(Modifier.width(avatarGap))
            } else {
                Spacer(Modifier.width(avatarSize + avatarGap))
            }
        }
        Column(
            modifier = Modifier.weight(1f, fill = false),
            horizontalAlignment = if (isSelf) Alignment.End else Alignment.Start
        ) {
            MessageContent(message = message, isSelf = isSelf, showSenderName = showSenderName)
        }
        if (isSelf) {
            if (showAvatar) {
                Spacer(Modifier.width(avatarGap))
                Avatar(text = avatarText, size = avatarSize, background = WeChatGreen)
            } else {
                Spacer(Modifier.width(avatarSize + avatarGap))
            }
        }
    }
}

/**
 * 消息气泡内容：可选发送者昵称 + 气泡本体
 */
@Composable
private fun MessageContent(
    message: Message,
    isSelf: Boolean,
    showSenderName: Boolean
) {
    // 群聊对方消息的发送者昵称：小号次要文字，置于气泡上方左侧
    if (showSenderName) {
        Text(
            text = message.from,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            modifier = Modifier.padding(start = 4.dp, bottom = 3.dp)
        )
    }
    // 气泡行：待发送消息在气泡左侧显示小进度圈，确认后随占位消息一起替换为真实消息
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (message.isPending) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = WeChatGreen
            )
            Spacer(Modifier.width(6.dp))
        }
        // 气泡主体：最大宽度 360dp；自己消息用 SelfBubble 底色且无边框，
        // 对方消息用 OtherBubble 底色并加 1dp DividerColor 描边（深色主题下与背景拉开层次）。
        Box(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (isSelf) SelfBubble else OtherBubble)
                .border(
                    width = if (isSelf) 0.dp else 1.dp,
                    color = if (isSelf) Color.Transparent else DividerColor,
                    shape = RoundedCornerShape(8.dp)
                )
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            // 消息正文统一使用 TextPrimary，保证在浅色/深色气泡底色上都有足够对比度
            Text(
                text = message.content,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )
        }
    }
}

// 个人信息弹窗中可选的预设头像（emoji 列表）；实际渲染时会在最前面动态拼上一个「默认首字符」选项
private val ProfileAvatarPresets = listOf(
    "😀", "😎", "🐱", "🐶", "🐼", "🦊",
    "🐰", "🐨", "🐯", "🐸", "🌸", "⭐"
)

/**
 * 资料卡中的只读信息行：左侧固定宽度标签，右侧值自动换行
 */
@Composable
private fun ProfileInfoRow(
    label: String,
    value: String,
    copyable: Boolean = false
) {
    // 剪贴板管理器：用于复制唯一 ID（跨 Web/Desktop 由 Compose 平台实现）
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            modifier = Modifier.width(72.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            modifier = Modifier.weight(1f)
        )
        if (copyable) {
            Text(
                text = if (copied) "已复制" else "复制",
                style = MaterialTheme.typography.labelSmall,
                color = if (copied) TextSecondary else WeChatGreen,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .clickable {
                        clipboard.setText(AnnotatedString(value))
                        copied = true
                    }
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }
    }
}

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
private fun GroupInfoDialog(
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
    pendingRemoveMember?.let { (memberId, memberNickname) ->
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
private fun AddGroupMembersDialog(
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

/**
 * 加入群组弹窗：通过群组唯一 ID 搜索群组，展示群组预览并支持直接加入/进入
 *
 * @param chatState 聊天状态（提供搜索与加入方法/状态）
 * @param onDismiss 关闭弹窗回调
 * @param onEntered 加入成功或点击进入群聊后回调（参数为会话对象）
 */
@Composable
private fun JoinGroupDialog(
    chatState: ChatState,
    onDismiss: () -> Unit,
    onEntered: (Chat) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val result = chatState.groupSearchResult
    val searchError = chatState.groupSearchError

    Dialog(onDismissRequest = { if (!chatState.groupJoining) onDismiss() }) {
        Surface(
            modifier = Modifier
                .padding(12.dp)
                .widthIn(max = 400.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = DialogBg
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "加入群组",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "输入群组唯一 ID 搜索并加入群聊",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { if (it.length <= 36) query = it },
                        label = { Text("群组唯一 ID") },
                        singleLine = true,
                        enabled = !chatState.groupSearchLoading && !chatState.groupJoining,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { chatState.searchGroup(query) })
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { chatState.searchGroup(query) },
                        enabled = !chatState.groupSearchLoading && query.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = WeChatGreen),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.height(52.dp)
                    ) {
                        if (chatState.groupSearchLoading) {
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
                if (searchError != null) {
                    Text(
                        text = searchError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                }
                if (result != null) {
                    Spacer(Modifier.height(12.dp))
                    val isMember = chatState.chats.any { it.id == result.id }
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
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            if (isMember) {
                                chatState.chats.find { it.id == result.id }?.let(onEntered)
                            } else {
                                chatState.joinGroup(result.id) { chat -> onEntered(chat) }
                            }
                        },
                        enabled = !chatState.groupJoining,
                        colors = ButtonDefaults.buttonColors(containerColor = WeChatGreen),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().height(44.dp)
                    ) {
                        if (chatState.groupJoining) {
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
}

/**
 * 联系人信息弹窗：展示好友的昵称、账号、唯一 ID、注册时间，并提供「发送消息」入口
 *
 * @param friend 被点击的联系人
 * @param onDismiss 关闭弹窗回调
 * @param onSendMessage 打开/创建与对方的私聊
 */
@Composable
private fun ContactProfileDialog(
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

/**
 * 个人信息弹窗：查看账号，修改昵称和头像，保存后同步到服务端
 *
 * 交互与数据约定：
 * - 「账号」（user.username）只读展示，不可修改；
 * - 「昵称」输入框带本地 20 字长度限制，空白昵称禁用保存按钮；
 * - 「头像」可选择预设 emoji 或「默认首字符」：内部用空字符串 "" 代表默认头像，
 *   默认头像字形随正在编辑的昵称实时变化（昵称清空时回退到用户名首字形）；
 * - 保存/关闭行为：saving 为 true 时禁止关闭弹窗、禁用所有输入与按钮，保存按钮显示「保存中...」；
 * - 保存结果（成功关闭或失败提示）由外层的 ChatState.profileSaving / profileError 驱动。
 *
 * @param user 当前登录用户（提供账号、初始昵称与初始头像）
 * @param saving 是否正在提交保存
 * @param error 保存失败时的错误信息（为 null 时不显示错误行）
 * @param onDismiss 关闭弹窗回调
 * @param onSave 保存回调，参数依次为（新昵称，新头像；空串表示默认首字符头像）
 */
@Composable
private fun ProfileDialog(
    user: User,
    deviceName: String,
    saving: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    // 兼容旧数据：若服务端存的是「用户名首字符」这一默认头像，则视为未自定义头像（""），
    // 这样编辑昵称时默认头像能继续跟随昵称变化，而不是被固定成旧的首字符。
    val initialDefault = firstGlyph(user.name).uppercase()
    // 弹窗内的草稿状态：只有点击「保存」才会通过 onSave 提交，取消/关闭则丢弃
    var displayName by remember { mutableStateOf(user.name) }
    // 空字符串表示使用默认首字符头像（随昵称自动变化）
    var avatar by remember { mutableStateOf(if (user.avatar == initialDefault) "" else user.avatar) }
    // 默认头像字形：取当前（去首尾空白后的）昵称首字形；昵称为空时回退到用户名，保证始终有字可显示
    val defaultGlyph = firstGlyph(displayName.trim().ifBlank { user.username }).uppercase()
    // 预览头像取实际选择值，空串时使用上面的默认字形
    val currentGlyph = avatar.ifBlank { defaultGlyph }

    // Dialog 关闭请求（点击遮罩/按返回键/Esc）：保存进行中直接忽略，避免请求中途丢失状态
    Dialog(onDismissRequest = { if (!saving) onDismiss() }) {
        // 卡片最大宽度 420dp 且自适应屏幕（fillMaxWidth 配合 padding 12dp 防止窄屏贴边）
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
                // 标题：左对齐铺满
                Text(
                    text = "个人信息",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(14.dp))
                // 大号头像实时预览：会随昵称输入或下方头像选择即时更新
                Avatar(
                    text = currentGlyph,
                    size = 72.dp,
                    background = WeChatGreen
                )
                Spacer(Modifier.height(8.dp))
                // 当前昵称预览（随输入实时变化），与联系人信息弹窗的头部排版保持一致
                Text(
                    text = displayName.trim().ifBlank { user.username },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Spacer(Modifier.height(10.dp))

                // 只读身份信息：账号、唯一 ID、注册时间、当前设备均不可修改（与联系人信息弹窗一致）
                ProfileInfoRow(label = "账号", value = user.username)
                ProfileInfoRow(label = "唯一 ID", value = displayUniqueId(user.id), copyable = true)
                if (user.createdAt > 0L) {
                    ProfileInfoRow(label = "注册时间", value = formatDateTime(user.createdAt))
                }
                ProfileInfoRow(label = "当前设备", value = deviceName)
                Spacer(Modifier.height(8.dp))

                // 昵称输入框：onValueChange 中拦截超过 20 个字符的输入；保存中禁用
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { if (it.length <= 20) displayName = it },
                    label = { Text("昵称") },
                    singleLine = true,
                    enabled = !saving,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(14.dp))

                // 头像选择区标题
                Text(
                    text = "选择头像",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))

                // 头像候选网格：第 0 项为特殊占位 "__default__"（渲染为默认首字符头像），
                // 其后为 12 个预设 emoji；按每行 6 个 chunked 分组渲染。
                val tiles = listOf("__default__") + ProfileAvatarPresets
                tiles.chunked(6).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { item ->
                            val isDefault = item == "__default__"
                            // 默认项显示动态首字符；预设项显示对应 emoji
                            val glyph = if (isDefault) defaultGlyph else item
                            // 选中判定：默认项看 avatar 是否为空串；预设项看是否与当前 avatar 完全相等
                            val selected = if (isDefault) avatar.isBlank() else avatar == item
                            // 圆形头像候选块：选中态使用主题 primary 色系 + 2dp 主色描边，
                            // 未选中态使用 surfaceVariant 底色 + 1dp outlineVariant 细描边；
                            // 点击默认项把 avatar 置空串（表示跟随昵称的默认头像），点击预设项写入该 emoji。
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
                                    .clickable(enabled = !saving) { avatar = if (isDefault) "" else glyph },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = glyph, fontSize = 20.sp, color = TextPrimary)
                            }
                        }
                    }
                }

                // 服务端返回的保存错误：出现/消失时淡入淡出，左对齐显示在按钮上方
                AnimatedVisibility(
                    visible = error != null,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(100))
                ) {
                    Text(
                        text = error.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                }
                Spacer(Modifier.height(16.dp))

                // 底部按钮行：取消 / 保存 等宽（各 weight(1f)），间距 10dp，统一高度 42dp
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onDismiss,
                        enabled = !saving,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CancelButtonBg,
                            contentColor = TextPrimary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) {
                        Text("取消")
                    }
                    // 保存按钮：仅当未在保存中且昵称非空白时可用；
                    // 保存中禁用并显示「进度圈 + 保存中...」反馈，防止重复提交。
                    Button(
                        onClick = { onSave(displayName, avatar) },
                        enabled = !saving && displayName.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = WeChatGreen),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) {
                        if (saving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("保存中...", color = Color.White)
                        } else {
                            Text("保存", color = Color.White)
                        }
                    }
                }
            }
        }
    }
}

/**
 * 创建群聊弹窗：输入群名称、搜索联系人、多选成员
 *
 * 交互说明：
 * - 群名称、搜索词、已选成员集合均为弹窗内部草稿状态（关闭即丢弃）；
 * - 搜索为本地实时过滤：按好友昵称包含关系匹配（忽略大小写）；
 * - 成员列表点击整行即可切换勾选，勾选框为 20dp 圆形（选中填充微信绿 + 白色对勾）；
 * - 创建请求进行中（[creating] = true）：输入框/搜索框/成员选择/取消按钮全部禁用，顶部显示进度条，
 *   创建按钮显示进度圈；仅当群名称非空且至少选中一名成员时「创建」才可点击。
 *
 * @param friends 可选联系人列表
 * @param creating 是否正在提交创建群聊请求
 * @param onDismiss 取消/关闭回调
 * @param onCreateGroup 创建回调（群名称、选中的成员用户名列表）
 */
@Composable
private fun CreateGroupDialog(
    friends: List<User>,
    creating: Boolean,
    onDismiss: () -> Unit,
    onCreateGroup: (String, List<String>) -> Unit
) {
    // 弹窗内草稿状态：群名称、已选成员用户名集合（Set 保证不重复）、搜索关键字
    var groupName by remember { mutableStateOf("") }
    var selectedMembers by remember { mutableStateOf(setOf<String>()) }
    var searchQuery by remember { mutableStateOf("") }

    // 本地实时过滤好友：昵称包含搜索词即命中，忽略大小写；搜索词为空时 contains 恒为 true，显示全部
    val filteredFriends = friends.filter { it.name.contains(searchQuery, ignoreCase = true) }

    // Dialog 外层：此处直接透传 onDismiss；保存中禁止关闭的拦截由上层 ChatScreen 的 onDismiss 包装完成
    Dialog(onDismissRequest = onDismiss) {
        // 入场/出场动画：AnimatedVisibility 固定 visible = true，实际仅借用进入动画
        // 实现弹窗出现时的淡入 + 从 0.92 倍缩放放大效果（200ms）；退出淡出 150ms。
        AnimatedVisibility(
            visible = true,
            enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.92f, animationSpec = tween(200)),
            exit = fadeOut(tween(150))
        ) {
        // 弹窗卡片：宽度最多 440dp 自适应屏幕，固定高度 540dp（同时受 heightIn 约束），
        // 内部 Column 用 fillMaxSize 撑满，便于中间成员列表 weight(1f) 滚动。
        Surface(
            modifier = Modifier
                .padding(12.dp)
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .heightIn(max = 540.dp)
                .height(540.dp),
            shape = RoundedCornerShape(12.dp),
            color = DialogBg
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                // 弹窗标题
                Text(
                    text = "发起群聊",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                // 创建中：标题下方显示 2dp 细进度条，提示请求正在进行
                if (creating) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = WeChatGreen,
                        trackColor = Color.Transparent
                    )
                }
                Spacer(Modifier.height(16.dp))

                // 群名称输入框（单行，创建中禁用）
                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it },
                    label = { Text("群名称") },
                    enabled = !creating,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp)
                )
                Spacer(Modifier.height(8.dp))

                // 联系人搜索框（单行，创建中禁用）：输入即触发上面的 filteredFriends 重新过滤
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("搜索联系人") },
                    enabled = !creating,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp)
                )
                Spacer(Modifier.height(10.dp))

                // 已选成员计数标题：实时展示 selectedMembers 数量
                Text(
                    text = "选择成员（${selectedMembers.size}）",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(Modifier.height(4.dp))

                // 成员列表：weight(1f) 占满中间剩余高度并内部滚动，避免好友较多时把底部按钮顶出弹窗
                LazyColumn(
                    modifier = Modifier.weight(1f)
                ) {
                    items(filteredFriends, key = { it.id }) { user ->
                        // 选中态以用户名为标识（onCreateGroup 提交的也是用户名列表）
                        val selected = selectedMembers.contains(user.name)
                        // 整行可点击切换选中：已选则从集合移除，未选则加入；创建中禁用点击
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !creating) {
                                    selectedMembers = if (selected) {
                                        selectedMembers - user.name
                                    } else {
                                        selectedMembers + user.name
                                    }
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // 自绘圆形勾选框（20dp）：选中时填充微信绿并显示白色「✓」，
                            // 未选中时透明底 + 1dp 分割线色描边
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
                            // 好友头像 + 昵称（昵称 weight(1f) 占满右侧剩余空间）
                            Avatar(text = user.avatar, size = 36.dp, background = WeChatGreen)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = user.name,
                                modifier = Modifier.weight(1f),
                                color = TextPrimary
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // 底部按钮行：取消 / 创建 等宽（各 weight(1f)），间距 10dp，高度 42dp
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // 取消按钮：创建进行中禁用，防止中断请求后状态不一致
                    Button(
                        onClick = onDismiss,
                        enabled = !creating,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CancelButtonBg,
                            contentColor = TextPrimary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) {
                        Text("取消")
                    }
                    // 创建按钮：三重启用条件 —— 未在创建中、群名称非空、至少选中一名成员；
                    // onClick 内再次校验并转为 List 后回调上层发起创建请求；
                    // 创建中按钮内显示 18dp 白色进度圈，替代「创建」文字。
                    Button(
                        onClick = {
                            if (groupName.isNotBlank() && selectedMembers.isNotEmpty()) {
                                onCreateGroup(groupName, selectedMembers.toList())
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = WeChatGreen),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).height(42.dp),
                        enabled = !creating && groupName.isNotBlank() && selectedMembers.isNotEmpty()
                    ) {
                        if (creating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                        } else {
                            Text("创建", color = Color.White)
                        }
                    }
                }
            }
        }
        }
    }
}
