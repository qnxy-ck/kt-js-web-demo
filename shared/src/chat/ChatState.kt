package org.example.demo.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.example.demo.api.chat.ChatDto
import org.example.demo.api.chat.GroupPreviewDto
import org.example.demo.api.message.MessageDto
import org.example.demo.api.websocket.ChatsChangedEvent
import org.example.demo.api.websocket.ChatRemovedEvent
import org.example.demo.api.websocket.MessageCreatedEvent
import org.example.demo.api.websocket.SessionInvalidatedEvent
import org.example.demo.api.user.UserDto
import org.example.demo.api.websocket.UsersChangedEvent
import org.example.demo.api.websocket.WsEvent
import org.example.demo.data.ApiClient
import org.example.demo.data.ApiException
import org.example.demo.data.Chat
import org.example.demo.data.ChatType
import org.example.demo.data.Message
import org.example.demo.data.User
import org.example.demo.data.firstGlyph
import org.example.demo.data.toUser
import org.example.demo.data.toUserMessage

/**
 * 聊天状态管理类
 *
 * 数据来源：
 * - REST 接口用于初始化、主动操作（加载好友/聊天/消息、发送消息、创建群聊/私聊、修改个人资料）
 * - WebSocket 长连接用于服务端事件推送（新消息、聊天列表变更、好友/资料变更、被踢下线）
 *
 * 会话失效处理：
 * - WebSocket 收到 [SessionInvalidatedEvent] 时立即通知上层退出登录
 * - 任意 REST 请求返回 HTTP 401，或断线重连后探测资料接口返回 401 时，
 *   同样触发退出登录并清除本地 token，避免断网期间被其他设备顶下线后仍停留在聊天页
 */
class ChatState(
    /** 当前已登录用户 */
    val currentUser: User,
    /** 与界面生命周期绑定的协程作用域（退出登录后自动取消） */
    private val scope: CoroutineScope,
    /** 统一的 HTTP / WebSocket 客户端 */
    private val api: ApiClient,
    /** 账号在其他设备登录导致当前设备被踢下线时的回调 */
    private val onSessionInvalidated: () -> Unit = {},
    /** 当前用户资料（昵称/头像）更新后的回调 */
    private val onCurrentUserUpdated: (User) -> Unit = {}
) {
    /** 好友列表（所有用户中排除自己） */
    var friends by mutableStateOf<List<User>>(emptyList())
        private set

    /** 当前用户的聊天列表 */
    var chats by mutableStateOf<List<Chat>>(emptyList())
        private set

    /** 当前选中的聊天（包含其消息列表） */
    var selectedChat by mutableStateOf<Chat?>(null)
        private set

    /** 输入框内容 */
    var input by mutableStateOf("")
        private set

    /** 是否展示创建群聊弹窗 */
    var showCreateGroupDialog by mutableStateOf(false)
        private set

    /** 是否正在加载 */
    var loading by mutableStateOf(false)
        private set

    /** 是否正在加载当前聊天的消息 */
    var loadingMessages by mutableStateOf(false)
        private set

    /** 是否正在发送消息 */
    var sendingMessage by mutableStateOf(false)
        private set

    /** 是否正在创建群聊/私聊 */
    var creatingChat by mutableStateOf(false)
        private set

    /** 错误提示信息（为空表示无错误） */
    var errorMessage by mutableStateOf<String?>(null)
        private set

    /** 是否展示个人信息弹窗 */
    var showProfileDialog by mutableStateOf(false)
        private set

    /** 是否正在保存个人资料 */
    var profileSaving by mutableStateOf(false)
        private set

    /** 个人信息弹窗中的错误提示 */
    var profileError by mutableStateOf<String?>(null)
        private set

    /** 群成员管理操作（邀请成员/移除成员）是否进行中 */
    var groupActionLoading by mutableStateOf(false)
        private set

    /** 群成员管理操作错误提示 */
    var groupActionError by mutableStateOf<String?>(null)
        private set

    /** 是否正在搜索群组 */
    var groupSearchLoading by mutableStateOf(false)
        private set

    /** 群组搜索结果（null 表示尚未搜索或未找到） */
    var groupSearchResult by mutableStateOf<GroupPreviewDto?>(null)
        private set

    /** 群组搜索/加入相关错误提示 */
    var groupSearchError by mutableStateOf<String?>(null)
        private set

    /** 是否正在加入群组 */
    var groupJoining by mutableStateOf(false)
        private set

    /** WebSocket 事件循环任务，用于在销毁/重建时取消旧连接 */
    private var eventJob: Job? = null

    /** 本地待发送消息占位 id 的自增序号 */
    private var pendingSeed = 0

    /** 正在等待发送响应的消息数量（用于维护 sendingMessage 状态） */
    private var activeSendCount = 0

    /**
     * 会话是否已失效（被其他设备顶下线 / token 过期或被服务端重启作废）
     * 失效后不再重连 WebSocket，也不重复触发退出回调
     */
    private var sessionEnded by mutableStateOf(false)

    init {
        // 初始化：拉取基础数据并建立实时事件连接
        refreshData()
        startEventLoop()
    }

    /**
     * 异步刷新好友列表和聊天列表（界面可主动调用）
     */
    fun refreshData() {
        scope.launch { loadAll() }
    }

    /**
     * 全量加载：好友列表 + 聊天列表；若当前已有选中聊天且消息为空则补拉消息
     */
    private suspend fun loadAll() {
        loading = true
        errorMessage = null
        try {
            // 好友列表与聊天列表互不依赖，并行加载以缩短首屏等待时间（减少与登录粒子动画重叠）
            coroutineScope {
                launch { refreshUsers() }
                launch { refreshChats() }
            }
            val current = selectedChat
            if (current != null && current.messages.isEmpty()) {
                loadMessages(current.id)
            }
        } catch (e: Throwable) {
            handleRequestError(e, "加载数据失败")
        } finally {
            loading = false
        }
    }

    /**
     * 从后端拉取用户列表并转换为好友列表（排除当前用户）
     */
    private suspend fun refreshUsers() {
        val users = api.getUsers()
        friends = users
            .filter { it.id != currentUser.id }
            .map { it.toUser() }
    }

    /**
     * 从后端重新拉取聊天列表
     *
     * 注意：拉取结果中的消息列表为空，因此会保留当前选中聊天已加载的消息，
     * 避免收到聊天变更事件后当前聊天记录被清空。
     */
    private suspend fun refreshChats() {
        val chatDtos = api.getChats()
        val current = selectedChat
        val fresh = chatDtos.map { it.toChat() }
        chats = fresh.map { chat ->
            val old = chats.find { it.id == chat.id }
            // 服务端返回的 unreadCount 已按已读状态计算：当前选中会话视为 0，其余以服务端为准
            if (chat.id == current?.id) {
                chat.copy(messages = current.messages, unreadCount = 0)
            } else {
                chat.copy(messages = old?.messages ?: emptyList(), unreadCount = chat.unreadCount)
            }
        }
        if (current != null) {
            selectedChat = chats.find { it.id == current.id }
        }
    }

    /**
     * 启动 WebSocket 事件循环
     *
     * 连接断开或连接失败后先校验一次登录态（调用 /api/users/me）：
     * - 返回 401：说明 token 已在其他设备登录后失效，立即清除会话并退出登录
     * - 网络不可用：保持登录态并等待 2 秒后自动重连
     * 协程取消（退出登录 / 销毁界面）时退出循环。
     */
    private fun startEventLoop() {
        eventJob?.cancel()
        eventJob = scope.launch {
            while (isActive && !sessionEnded) {
                try {
                    api.connectEvents { event -> handleEvent(event) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // 连接断开/失败后等待重连
                }
                if (!isActive || sessionEnded) break

                // 断线后校验一次登录态：
                // - 网络恢复后若令牌已在其他设备登录时失效，接口会返回 401，立即清除本地令牌并退出
                // - 仍是网络不可用时校验失败（非 401），保持登录态并继续重连
                try {
                    api.getProfile()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (e is ApiException && e.statusCode == 401) {
                        invalidateSession()
                        break
                    }
                }
                if (isActive && !sessionEnded) delay(2_000)
            }
        }
    }

    /**
     * 向后端同步会话已读状态（静默执行，不阻塞界面，不展示错误提示）
     * 若接口返回 401 说明登录态失效，按统一流程退出登录
     */
    private fun markRead(chatId: String) {
        scope.launch {
            try {
                api.markChatRead(chatId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (e is ApiException && e.statusCode == 401) {
                    invalidateSession()
                }
            }
        }
    }

    /** 标记会话已失效并通知上层退出登录（只触发一次） */
    private fun invalidateSession() {
        if (sessionEnded) return
        sessionEnded = true
        onSessionInvalidated()
    }

    /**
     * 统一处理请求异常：401 视为登录态失效（清除本地 token 并退出），其余展示错误提示
     */
    private fun handleRequestError(
        e: Throwable,
        fallback: String,
        onAuthError: ((String) -> Unit)? = null
    ) {
        if (e is CancellationException) throw e
        if (e is ApiException && e.statusCode == 401) {
            invalidateSession()
            return
        }
        val message = e.toUserMessage(fallback)
        if (onAuthError != null) onAuthError(message) else errorMessage = message
    }

    /**
     * 处理服务端推送的 WebSocket 事件
     *
     * - [MessageCreatedEvent]：当前聊天则追加消息（按消息 ID 去重），否则对应会话未读数 +1 并置顶
     * - [ChatsChangedEvent]：直接合并服务端推送的完整会话数据
     * - [UsersChangedEvent]：更新好友列表；若是自己的资料则通知上层刷新界面，否则同步私聊显示名称
     * - [SessionInvalidatedEvent]：标记会话失效并通知上层退出登录（清除本地 token）
     */
    private suspend fun handleEvent(event: WsEvent) {
        when (event) {
            is MessageCreatedEvent -> applyIncomingMessage(event.message)
            is ChatsChangedEvent -> applyChatEvent(event.chat)
            is UsersChangedEvent -> applyUserEvent(event.user)
            is ChatRemovedEvent -> applyChatRemoved(event.chatId)
            is SessionInvalidatedEvent -> invalidateSession()
        }
    }

    /**
     * 收到新消息推送：直接更新对应聊天的最后消息与消息列表，不请求接口
     */
    private fun applyIncomingMessage(messageDto: MessageDto) {
        val message = messageDto.toMessage()
        val target = chats.find { it.id == messageDto.chatId } ?: return
        val selected = selectedChat
        val isSelected = selected != null && selected.id == messageDto.chatId
        val mergedMessages = if (isSelected) {
            val current = selected!!.messages
            val pendingIndex = current.indexOfFirst {
                it.isPending && it.senderId == message.senderId && it.content == message.content
            }
            when {
                // 服务端推送可能先于发送接口响应到达：用真实消息替换本地待发送占位，避免重复显示
                pendingIndex >= 0 -> current.mapIndexed { index, item ->
                    if (index == pendingIndex) message else item
                }
                current.any { it.id == message.id } -> current
                else -> current + message
            }
        } else {
            target.messages
        }
        val updated = target.copy(
            lastMessage = message,
            messages = mergedMessages,
            unreadCount = if (isSelected) 0 else target.unreadCount + 1
        )
        // 有新消息的聊天置顶（微信行为）
        chats = listOf(updated) + chats.filter { it.id != updated.id }
        if (isSelected) {
            selectedChat = updated
            // 当前正在查看该会话：立即向服务端标记已读，保证刷新后不会出现未读角标
            markRead(messageDto.chatId)
        }
    }

    /**
     * 收到聊天变更推送：直接合并聊天数据，不请求接口
     */
    private fun applyChatEvent(chatDto: ChatDto) {
        val existing = chats.find { it.id == chatDto.id }
        val fresh = chatDto.toChat()
        val merged = fresh.copy(
            messages = existing?.messages ?: emptyList(),
            lastMessage = fresh.lastMessage ?: existing?.lastMessage,
            unreadCount = existing?.unreadCount ?: fresh.unreadCount
        )
        chats = if (existing != null) {
            chats.map { if (it.id == merged.id) merged else it }
        } else {
            listOf(merged) + chats
        }
        val selected = selectedChat
        if (selected != null && selected.id == merged.id) {
            selectedChat = merged.copy(messages = selected.messages.ifEmpty { merged.messages })
        }
    }

    /**
     * 收到用户变更推送：直接更新好友列表/当前用户资料，不请求接口
     * 其他用户昵称变化时同步更新对应私聊会话的显示名称。
     */
    private fun applyUserEvent(userDto: UserDto) {
        val resolvedName = userDto.displayName.ifBlank { userDto.username }
        if (userDto.id == currentUser.id) {
            // 自己修改资料后同步更新界面显示
            onCurrentUserUpdated(userDto.toUser())
            return
        }
        val friend = userDto.toUser()
        friends = if (friends.any { it.id == friend.id }) {
            friends.map { if (it.id == friend.id) friend else it }
        } else {
            friends + friend
        }
        // 同步私聊会话显示名称与好友头像（资料变化时）
        val resolvedAvatar = friend.avatar
        fun renamePrivateChat(chat: Chat): Chat {
            return if (chat.type == ChatType.PRIVATE && chat.participants.contains(userDto.username)) {
                chat.copy(
                    name = resolvedName,
                    participantAvatars = chat.participantAvatars + (userDto.username to resolvedAvatar)
                )
            } else {
                chat
            }
        }
        chats = chats.map(::renamePrivateChat)
        selectedChat = selectedChat?.let(::renamePrivateChat)
    }

    /** 清除群成员管理错误提示 */
    fun clearGroupActionError() {
        groupActionError = null
    }

    /**
     * 群主解散群聊：成功后立即在本地移除会话（同时服务端会推送 chat_removed）
     */
    fun dissolveGroup(chatId: String) {
        if (groupActionLoading) return
        groupActionLoading = true
        groupActionError = null
        scope.launch {
            try {
                api.dissolveGroup(chatId)
                applyChatRemoved(chatId)
            } catch (e: Throwable) {
                handleRequestError(e, "解散群聊失败") { groupActionError = it }
            } finally {
                groupActionLoading = false
            }
        }
    }

    /**
     * 群主修改群组信息（群名称）
     * 成功后用服务端返回的最新会话信息刷新会话列表与当前会话
     */
    fun updateGroupInfo(chatId: String, name: String, avatar: String) {
        if (groupActionLoading) return
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            groupActionError = "群名称不能为空"
            return
        }
        if (trimmed.length > 30) {
            groupActionError = "群名称不能超过 30 个字符"
            return
        }
        if (avatar.trim().length > 16) {
            groupActionError = "群头像格式不正确"
            return
        }
        groupActionLoading = true
        groupActionError = null
        scope.launch {
            try {
                val dto = api.updateGroupInfo(chatId, trimmed, avatar.trim())
                applyGroupUpdate(dto)
            } catch (e: Throwable) {
                handleRequestError(e, "修改群组信息失败") { groupActionError = it }
            } finally {
                groupActionLoading = false
            }
        }
    }

    /** 重置群组搜索弹窗内的搜索状态 */
    fun resetGroupSearch() {
        groupSearchResult = null
        groupSearchError = null
        groupSearchLoading = false
        groupJoining = false
    }

    /**
     * 通过群组唯一 ID 搜索群组
     */
    fun searchGroup(groupId: String) {
        val query = groupId.trim()
        if (groupSearchLoading) return
        if (query.isEmpty()) {
            groupSearchError = "请输入群组唯一 ID"
            groupSearchResult = null
            return
        }
        groupSearchLoading = true
        groupSearchError = null
        groupSearchResult = null
        scope.launch {
            try {
                groupSearchResult = api.searchGroup(query)
            } catch (e: Throwable) {
                handleRequestError(e, "搜索群组失败") { groupSearchError = it }
            } finally {
                groupSearchLoading = false
            }
        }
    }

    /**
     * 加入通过搜索找到的群组，成功后回调加入的会话（用于打开聊天）
     */
    fun joinGroup(groupId: String, onJoined: (Chat) -> Unit = {}) {
        if (groupJoining) return
        groupJoining = true
        groupSearchError = null
        scope.launch {
            try {
                val dto = api.joinGroup(groupId)
                val fresh = dto.toChat()
                applyGroupUpdate(dto)
                val merged = chats.find { it.id == fresh.id } ?: fresh
                onJoined(merged)
            } catch (e: Throwable) {
                handleRequestError(e, "加入群组失败") { groupSearchError = it }
            } finally {
                groupJoining = false
            }
        }
    }

    /**
     * 群主邀请成员：向群聊添加新成员
     * 成功后用服务端返回的最新会话信息刷新会话列表与当前会话
     */
    fun addGroupMembers(chatId: String, userIds: List<String>) {
        if (groupActionLoading || userIds.isEmpty()) return
        groupActionLoading = true
        groupActionError = null
        scope.launch {
            try {
                val dto = api.addChatMembers(chatId, userIds)
                applyGroupUpdate(dto)
            } catch (e: Throwable) {
                handleRequestError(e, "添加成员失败") { groupActionError = it }
            } finally {
                groupActionLoading = false
            }
        }
    }

    /**
     * 群主踢人：将指定成员移出群聊
     * 成功后刷新群会话；被移除成员由 WebSocket 推送的 ChatRemovedEvent 移除会话
     */
    fun removeGroupMember(chatId: String, memberId: String) {
        if (groupActionLoading) return
        groupActionLoading = true
        groupActionError = null
        scope.launch {
            try {
                val dto = api.removeChatMember(chatId, memberId)
                applyGroupUpdate(dto)
            } catch (e: Throwable) {
                handleRequestError(e, "移除成员失败") { groupActionError = it }
            } finally {
                groupActionLoading = false
            }
        }
    }

    /** 合并服务端返回的群聊更新（保留本地已加载的消息与未读数） */
    private fun applyGroupUpdate(dto: ChatDto) {
        val fresh = dto.toChat()
        val existing = chats.find { it.id == fresh.id }
        val merged = fresh.copy(
            messages = existing?.messages ?: emptyList(),
            lastMessage = fresh.lastMessage ?: existing?.lastMessage,
            unreadCount = existing?.unreadCount ?: fresh.unreadCount
        )
        chats = if (existing != null) chats.map { if (it.id == merged.id) merged else it } else chats + merged
        if (selectedChat?.id == merged.id) {
            selectedChat = merged.copy(messages = selectedChat?.messages ?: emptyList())
        }
    }

    /** 收到被移出群聊事件：移除该会话，若正在查看则关闭聊天 */
    private fun applyChatRemoved(chatId: String) {
        chats = chats.filterNot { it.id == chatId }
        if (selectedChat?.id == chatId) {
            selectedChat = null
        }
    }

    /**
     * 打开个人信息弹窗
     */
    fun openProfileDialog() {
        profileError = null
        showProfileDialog = true
    }

    /**
     * 关闭个人信息弹窗
     */
    fun closeProfileDialog() {
        if (!profileSaving) {
            showProfileDialog = false
            profileError = null
        }
    }

    /**
     * 保存个人资料（昵称、头像）
     *
     * 前端先做非空与长度校验；请求成功后通知上层（App）更新当前用户信息并关闭弹窗；
     * 若接口返回 401 则触发会话失效退出登录，其余错误显示在弹窗内。
     */
    fun updateProfile(displayName: String, avatar: String) {
        if (profileSaving) return
        val trimmedName = displayName.trim()
        if (trimmedName.isEmpty()) {
            profileError = "昵称不能为空"
            return
        }
        if (trimmedName.length > 20) {
            profileError = "昵称长度不能超过 20 个字符"
            return
        }
        scope.launch {
            profileSaving = true
            profileError = null
            try {
                val updated = api.updateProfile(trimmedName, avatar.trim())
                onCurrentUserUpdated(updated.toUser())
                showProfileDialog = false
            } catch (e: Throwable) {
                handleRequestError(e, "保存失败") { profileError = it }
            } finally {
                profileSaving = false
            }
        }
    }

    /**
     * 关闭当前聊天（移动端返回列表用）
     */
    fun closeChat() {
        selectedChat = null
    }

    /**
     * 选中聊天并加载该聊天的消息
     */
    fun selectChat(chat: Chat) {
        val cleared = chat.copy(unreadCount = 0)
        selectedChat = cleared
        chats = chats.map { if (it.id == cleared.id) cleared else it }
        // 打开会话即标记已读（本地先清零角标，再异步同步到服务端）
        markRead(chat.id)
        scope.launch {
            loadingMessages = true
            errorMessage = null
            try {
                loadMessages(chat.id)
                // 加载期间可能到达新消息，加载完成后再次同步已读水位线
                markRead(chat.id)
            } catch (e: Throwable) {
                handleRequestError(e, "加载消息失败")
            } finally {
                loadingMessages = false
            }
        }
    }

    /**
     * 打开指定会话（已是当前会话则不重复加载），用于联系人/群组资料卡中的进入聊天按钮
     */
    fun openChat(chat: Chat) {
        if (selectedChat?.id != chat.id) {
            selectChat(chat)
        }
    }

    /**
     * 点击聊天项：选中则打开，再次点击当前聊天则关闭
     */
    fun toggleChat(chat: Chat) {
        if (selectedChat?.id == chat.id) closeChat() else selectChat(chat)
    }

    /**
     * 点击联系人：如果已打开与该联系人的私聊，再次点击则关闭；
     * 否则打开已有私聊，若不存在则创建私聊
     */
    fun togglePrivateChat(friend: User) {
        val existing = chats.find { it.type == ChatType.PRIVATE && it.participants.contains(friend.username) }
        val current = selectedChat
        when {
            existing != null && current?.id == existing.id -> closeChat()
            existing != null -> selectChat(existing)
            else -> startPrivateChat(friend)
        }
    }

    /**
     * 打开与指定联系人的私聊（已存在则直接选中，不存在则创建），不执行再次点击关闭逻辑
     * 用于联系人资料卡中的「发送消息」按钮
     */
    fun openPrivateChat(friend: User) {
        val existing = chats.find { it.type == ChatType.PRIVATE && it.participants.contains(friend.username) }
        if (existing != null) {
            selectChat(existing)
        } else {
            startPrivateChat(friend)
        }
    }

    /**
     * 拉取指定聊天的消息并更新选中聊天及聊天列表中的消息缓存
     */
    private suspend fun loadMessages(chatId: String) {
        val dtos = api.getMessages(chatId)
        val loaded = dtos.map { it.toMessage() }
        val current = selectedChat
        // 重新加载历史时保留仍在发送中的本地占位消息，避免发送响应到达前被历史覆盖
        val pending = if (current != null && current.id == chatId) {
            current.messages.filter { it.isPending }
        } else {
            chats.find { it.id == chatId }?.messages?.filter { it.isPending } ?: emptyList()
        }
        val messages = loaded + pending.filter { pendingMsg -> loaded.none { it.id == pendingMsg.id } }
        val updated = if (current != null && current.id == chatId) {
            current.copy(messages = messages)
        } else {
            chats.find { it.id == chatId }?.copy(messages = messages)
        }
        if (updated != null) {
            selectedChat = updated
            chats = chats.map { if (it.id == updated.id) updated else it }
        }
    }

    /**
     * 更新输入框内容
     */
    fun updateInput(newInput: String) {
        input = newInput
    }

    /**
     * 发送消息到当前聊天
     *
     * 采用乐观更新：立即清空输入框并插入一条带发送中标记的本地占位消息，
     * 这样无需等待网络响应即可继续输入和连续发送多条消息；
     * 接口成功后用服务端返回的真实消息替换占位（若 WebSocket 推送先到也会自动替换），
     * 失败时移除占位消息、恢复输入内容并提示错误。
     */
    fun sendMessage() {
        val text = input.trim()
        val chat = selectedChat ?: return
        if (text.isEmpty()) return
        // 立即清空输入框并保持输入框可用，允许连续输入下一条消息
        input = ""
        errorMessage = null

        pendingSeed += 1
        val pendingId = "pending-$pendingSeed"
        val pendingMessage = Message(
            id = pendingId,
            from = currentUser.name,
            content = text,
            // 占位消息仅用于即时展示，时间戳取当前最后一条消息稍后一点，确认后会被服务端真实时间替换
            timestamp = (chat.messages.lastOrNull()?.timestamp ?: 0L) + 1L,
            senderId = currentUser.id,
            isPending = true
        )

        // 把占位消息插入当前选区与聊天列表缓存
        fun appendPending(target: Chat): Chat {
            if (target.id != chat.id) return target
            return target.copy(
                messages = target.messages + pendingMessage,
                lastMessage = pendingMessage
            )
        }
        selectedChat = selectedChat?.let(::appendPending)
        chats = chats.map(::appendPending)

        activeSendCount += 1
        sendingMessage = true
        scope.launch {
            try {
                val sentDto = api.sendMessage(chat.id, text)
                val sentMessage = sentDto.toMessage()
                // 用真实消息替换本地占位；若期间 WebSocket 已先加入该消息则不重复追加以免闪烁
                fun replacePending(target: Chat): Chat {
                    if (target.id != chat.id) return target
                    // 真实消息可能已经由 WebSocket 推送或历史刷新提前加入，此时只需移除占位避免重复
                    val hasSent = target.messages.any { it.id == sentMessage.id }
                    val hasPending = target.messages.any { it.id == pendingId }
                    val updatedMessages = buildList {
                        target.messages.forEach { item ->
                            when {
                                item.id == pendingId -> if (!hasSent) add(sentMessage)
                                else -> add(item)
                            }
                        }
                        if (!hasSent && !hasPending) add(sentMessage)
                    }
                    return target.copy(
                        messages = updatedMessages,
                        lastMessage = sentMessage
                    )
                }
                selectedChat = selectedChat?.let(::replacePending)
                chats = chats.map(::replacePending)
                // 发送成功后同步已读状态，避免自己的发言或此前消息导致未读角标
                markRead(chat.id)
            } catch (e: Throwable) {
                // 发送失败：移除占位消息，若输入框为空则恢复刚才的内容
                fun removePending(target: Chat): Chat {
                    if (target.id != chat.id) return target
                    return target.copy(messages = target.messages.filterNot { it.id == pendingId })
                }
                selectedChat = selectedChat?.let(::removePending)
                chats = chats.map(::removePending)
                if (input.isBlank()) input = text
                handleRequestError(e, "发送消息失败")
            } finally {
                activeSendCount = (activeSendCount - 1).coerceAtLeast(0)
                sendingMessage = activeSendCount > 0
            }
        }
    }

    /**
     * 创建群聊
     *
     * @param name 群名称
     * @param participantNames 弹窗中选择的好友用户名列表（内部转换为用户 ID 提交）
     */
    fun createGroup(name: String, participantNames: List<String>) {
        if (name.isBlank() || creatingChat) return
        val participantIds = friends
            .filter { it.name in participantNames }
            .map { it.id }
        if (participantIds.isEmpty()) return
        scope.launch {
            creatingChat = true
            errorMessage = null
            try {
                val dto = api.createChat("group", name.trim(), participantIds)
                val chat = dto.toChat()
                chats = listOf(chat) + chats
                selectedChat = chat
                loadMessages(chat.id)
                dismissCreateGroupDialog()
            } catch (e: Throwable) {
                handleRequestError(e, "创建群聊失败")
            } finally {
                creatingChat = false
            }
        }
    }

    /**
     * 与指定好友发起（或打开已有）私聊
     */
    fun startPrivateChat(friend: User) {
        if (creatingChat) return
        scope.launch {
            creatingChat = true
            errorMessage = null
            try {
                val dto = api.createChat("private", null, listOf(friend.id))
                val chat = dto.toChat()
                chats = if (chats.any { it.id == chat.id }) {
                    chats.map { if (it.id == chat.id) chat else it }
                } else {
                    listOf(chat) + chats
                }
                selectedChat = chat
                loadMessages(chat.id)
            } catch (e: Throwable) {
                handleRequestError(e, "打开私聊失败")
            } finally {
                creatingChat = false
            }
        }
    }

    /**
     * 关闭创建群聊弹窗
     */
    fun dismissCreateGroupDialog() {
        showCreateGroupDialog = false
    }

    /**
     * 打开创建群聊弹窗
     */
    fun showCreateGroupDialog() {
        showCreateGroupDialog = true
    }

    /**
     * DTO 转换为界面聊天模型
     * - 群聊名称取群名，私聊名称取对方用户名
     * - 聊天列表请求不包含消息，消息置为空列表
     */
    private fun ChatDto.toChat(): Chat {
        val type = if (this.type.equals("GROUP", ignoreCase = true)) ChatType.GROUP else ChatType.PRIVATE
        val displayName = when (type) {
            ChatType.PRIVATE -> participants.firstOrNull { it.id != currentUser.id }
                ?.let { it.displayName.ifBlank { it.username } }
                ?: name?.takeIf { it.isNotBlank() } ?: "私聊"
            ChatType.GROUP -> name?.takeIf { it.isNotBlank() } ?: "群聊"
        }
        return Chat(
            id = id,
            type = type,
            name = displayName,
            participants = participants.map { it.username },
            // 保存参与者头像映射，供聊天列表/标题栏在私聊时显示对方设置的头像
            participantAvatars = participants.associate { participant ->
                participant.username to participant.avatar.ifBlank {
                    firstGlyph(participant.displayName.ifBlank { participant.username }).uppercase()
                }
            },
            messages = emptyList(),
            createdAt = createdAt,
            ownerId = ownerId,
            avatar = avatar,
            lastMessage = lastMessage?.toMessage(),
            unreadCount = unreadCount
        )
    }

    /**
     * DTO 转换为界面消息模型
     */
    private fun MessageDto.toMessage() = Message(
        id = id,
        from = senderName,
        content = content,
        timestamp = timestamp,
        senderId = senderId
    )
}
