@file:Suppress("DestructuringDeclaration")
package org.example.demo.backend.chat

import kotlin.time.Clock
import kotlin.time.Instant
import org.example.demo.api.chat.*
import org.example.demo.api.message.*
import org.example.demo.api.websocket.*
import org.example.demo.backend.message.MessageRepository
import org.example.demo.backend.user.User
import org.example.demo.backend.user.UserRepository
import org.example.demo.backend.user.toDto
import org.example.demo.backend.websocket.WebSocketHub

/** UTC 1970-01-01T00:00:00Z，用于从未记录已读时间等场景的默认值 */
private val EPOCH_INSTANT: Instant = Instant.fromEpochSeconds(0)

/**
 * 聊天服务
 *
 * 负责会话（私聊/群聊）与消息相关业务逻辑：
 * - 查询用户会话列表（含参与者资料与最后一条消息摘要）
 * - 创建群聊/私聊并通过 WebSocket 推送会话变更事件
 * - 读取与发送消息，并通过 WebSocket 推送给会话全部成员
 * - 展示名称统一使用用户昵称（displayName）
 */
class ChatService {
    /** 会话与成员数据仓库 */
    private val chatRepository = ChatRepository()
    /** 消息数据仓库 */
    private val messageRepository = MessageRepository()
    /** 用户仓库（用于读取发送者昵称等展示信息） */
    private val userRepository = UserRepository()

    /**
     * 获取用户的所有聊天
     * @param userId 用户ID
     * @return 聊天信息列表
     */
    suspend fun getUserChats(userId: String): List<ChatDto> {
        return chatRepository.findByUserId(userId).map { chat ->
            // 读取会话成员以计算私聊显示名称、获取参与者 DTO
            val rawMembers = chatRepository.findChatMembers(chat.id)
            // 群主ID（私聊为 null）；群成员列表按「群主在第一位」排序展示
            val ownerId = if (chat.type == ChatType.GROUP) chatRepository.findOwnerId(chat.id) else null
            val members = if (ownerId != null) {
                rawMembers.sortedBy { if (it.id == ownerId) 0 else 1 }
            } else {
                rawMembers
            }
            val displayName = chatDisplayName(chat, members, userId)
            // 取最新一条消息作为会话列表预览
            val lastMessageEntity = messageRepository.findByChatId(chat.id, 1).lastOrNull()
            val lastMessage = lastMessageEntity?.let { message ->
                val senderName = members.firstOrNull { it.id == message.senderId }?.displayName ?: "未知用户"
                MessageDto(
                    id = message.id,
                    chatId = message.chatId,
                    senderId = message.senderId,
                    senderName = senderName,
                    content = message.content,
                    timestamp = message.timestamp
                )
            }

            // 计算当前用户在该会话中的未读数：无已读记录按 0 处理，排除自己发送的消息
            val lastReadAt = chatRepository.findLastReadAt(chat.id, userId) ?: EPOCH_INSTANT
            val unreadCount = messageRepository.countUnread(chat.id, userId, lastReadAt)

            ChatDto(
                id = chat.id,
                type = chat.type,
                name = displayName,
                participants = members.map { it.toDto() },
                createdAt = chat.createdAt,
                lastMessage = lastMessage,
                unreadCount = unreadCount,
                // 仅群聊返回群主ID（创建者），私聊为 null
                ownerId = ownerId,
                // 群聊自定义头像，未设置时为空字符串（客户端回退到群名称首字符）
                avatar = if (chat.type == ChatType.GROUP) chatRepository.findGroupAvatar(chat.id) ?: "" else ""
            )
        }
    }

    /**
     * 创建群聊
     * @param name 群聊名称
     * @param creatorId 创建者用户ID
     * @param participantIds 参与用户ID列表
     * @return 聊天信息
     */
    suspend fun createGroup(name: String, creatorId: String, participantIds: List<String>): ChatDto {
        // 创建者自动加入成员列表并去重
        val allParticipantIds = (listOf(creatorId) + participantIds).distinct()

        val chat = chatRepository.create(ChatType.GROUP, name, allParticipantIds, ownerId = creatorId)
        // 群主（创建者）始终排在成员列表第一位
        val participants = chatRepository.findChatMembers(chat.id)
            .sortedBy { if (it.id == creatorId) 0 else 1 }

        // 组装完整会话 DTO（含参与者昵称/头像与群主ID：创建者默认为群主）
        val dto = ChatDto(
            id = chat.id,
            type = ChatType.GROUP,
            name = name,
            participants = participants.map { it.toDto() },
            createdAt = chat.createdAt,
            ownerId = creatorId
        )
        // 向所有成员推送会话变更事件，客户端直接合并会话列表
        WebSocketHub.sendToUsers(allParticipantIds, ChatsChangedEvent(chat = dto))
        return dto
    }

    /**
     * 创建或获取私聊
     * @param userId1 用户1ID
     * @param userId2 用户2ID
     * @return 聊天信息
     */
    suspend fun createPrivateChat(userId1: String, userId2: String): ChatDto {
        // 查找已有的私聊（需检查成员列表，ChatRepository 返回的 participants 为空）
        // 遍历用户已有会话，若已存在包含对方的私聊则直接复用（幂等）
        val existingChats = chatRepository.findByUserId(userId1)
        for (chat in existingChats) {
            if (chat.type != ChatType.PRIVATE) continue
            val members = chatRepository.findChatMembers(chat.id)
            if (members.any { it.id == userId2 }) {
                val otherName = members.firstOrNull { it.id != userId1 }?.displayName ?: "私聊"
                return ChatDto(
                    id = chat.id,
                    type = ChatType.PRIVATE,
                    name = otherName,
                    participants = members.map { it.toDto() },
                    createdAt = chat.createdAt
                )
            }
        }

        // 不存在已有私聊时创建新私聊（私聊 name 由成员昵称推导）
        val chat = chatRepository.create(ChatType.PRIVATE, null, listOf(userId1, userId2))
        val participants = chatRepository.findChatMembers(chat.id)
        val otherName = participants.firstOrNull { it.id != userId1 }?.displayName ?: "私聊"

        val dto = ChatDto(
            id = chat.id,
            type = ChatType.PRIVATE,
            name = otherName,
            participants = participants.map { it.toDto() },
            createdAt = chat.createdAt
        )
        WebSocketHub.sendToUsers(listOf(userId1, userId2), ChatsChangedEvent(chat = dto))
        return dto
    }

    /**
     * 获取聊天消息列表
     * @param chatId 聊天ID
     * @param limit 返回条数限制
     * @return 消息列表
     */
    suspend fun getChatMessages(chatId: String, limit: Int): List<MessageDto> {
        // 查询消息列表及全部成员，按发送者 ID 映射最新昵称
        val messages = messageRepository.findByChatId(chatId, limit)
        val chatMembers = chatRepository.findChatMembers(chatId)
        val membersMap = chatMembers.associateBy { it.id }

        return messages.map { message ->
            // 消息展示名使用发送者当前昵称，而不是历史快照
            val sender = membersMap[message.senderId]
            MessageDto(
                id = message.id,
                chatId = message.chatId,
                senderId = message.senderId,
                senderName = sender?.displayName ?: "未知用户",
                content = message.content,
                timestamp = message.timestamp
            )
        }
    }

    /**
     * 发送消息
     * @param chatId 聊天ID
     * @param senderId 发送者用户ID
     * @param content 消息内容
     * @return 发送的消息信息
     */
    suspend fun sendMessage(chatId: String, senderId: String, content: String): MessageDto {
        // 先持久化消息，再读取发送者昵称组装 DTO
        val message = messageRepository.create(chatId, senderId, content)
        val senderName = userRepository.findById(senderId)?.displayName ?: senderId

        val dto = MessageDto(
            id = message.id,
            chatId = message.chatId,
            senderId = message.senderId,
            senderName = senderName,
            content = message.content,
            timestamp = message.timestamp
        )
        // 推送给会话全部成员（成员表异常为空时兜底只发给发送者）
        val memberIds = chatRepository.findChatMembers(chatId).map { it.id }.ifEmpty { listOf(senderId) }
        WebSocketHub.sendToUsers(memberIds, MessageCreatedEvent(message = dto, chatId = chatId))
        return dto
    }

    /**
     * 群主解散群聊：删除群聊及全部相关数据，并通知所有成员移除会话
     *
     * @param chatId 群聊ID
     * @param requesterId 操作者用户ID（必须是群主）
     * @return 成功时返回 Unit；失败时返回错误原因
     */
    suspend fun dissolveGroup(chatId: String, requesterId: String): Result<Unit> {
        return try {
            val chat = chatRepository.findById(chatId)
                ?: return Result.failure(Exception("群聊不存在"))
            if (chat.type != ChatType.GROUP) return Result.failure(Exception("仅群聊支持解散"))
            val ownerId = chatRepository.findOwnerId(chatId)
            if (ownerId != requesterId) return Result.failure(Exception("只有群主可以解散群聊"))

            // 先记录全部成员，解散后逐一推送会话移除事件
            val memberIds = chatRepository.findChatMembers(chatId).map { it.id }
            chatRepository.deleteGroup(chatId)
            WebSocketHub.sendToUsers(memberIds, ChatRemovedEvent(chatId = chatId))
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 群主修改群组信息（支持修改群名称与群头像）
     *
     * @param chatId 群聊ID
     * @param requesterId 操作者用户ID（必须是群主）
     * @param nameInput 新群名称（去除首尾空白后 1~30 个字符；null 表示不修改）
     * @param avatarInput 新群头像（emoji 或短字符；null 表示不修改，空字符串表示默认首字符头像）
     * @return 成功时返回更新后的会话 DTO；失败时返回错误原因
     */
    suspend fun updateGroupInfo(
        chatId: String,
        requesterId: String,
        nameInput: String?,
        avatarInput: String? = null
    ): Result<ChatDto> {
        return try {
            val chat = chatRepository.findById(chatId)
                ?: return Result.failure(Exception("群聊不存在"))
            if (chat.type != ChatType.GROUP) return Result.failure(Exception("仅群聊支持修改群信息"))
            val ownerId = chatRepository.findOwnerId(chatId)
            if (ownerId != requesterId) return Result.failure(Exception("只有群主可以修改群组信息"))

            // 校验并更新群名称（可选修改）
            if (nameInput != null) {
                val name = nameInput.trim()
                if (name.isEmpty()) return Result.failure(Exception("群名称不能为空"))
                if (name.length > 30) return Result.failure(Exception("群名称不能超过 30 个字符"))
                chatRepository.updateName(chatId, name)
            }
            // 校验并更新群头像（可选修改；空字符串表示使用默认首字符头像）
            if (avatarInput != null) {
                val avatar = avatarInput.trim()
                if (avatar.length > 16) return Result.failure(Exception("群头像格式不正确"))
                chatRepository.updateGroupAvatar(chatId, avatar)
            }
            val dto = getUserChats(requesterId).firstOrNull { it.id == chatId }
                ?: return Result.failure(Exception("群聊不存在"))
            // 广播给全部群成员，客户端即时刷新群名称/群头像
            val memberIds = chatRepository.findChatMembers(chatId).map { it.id }
            WebSocketHub.sendToUsers(memberIds, ChatsChangedEvent(chat = dto))
            Result.success(dto)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 通过群组唯一 ID 搜索群组（非群成员也可查看基本信息用于加入）
     *
     * @param groupIdInput 用户输入的群组唯一 ID（去除空白）
     */
    suspend fun searchGroup(groupIdInput: String): Result<GroupPreviewDto> {
        return try {
            val raw = groupIdInput.trim()
            if (raw.isEmpty()) return Result.failure(Exception("请输入群组唯一 ID"))
            // 兼容大小写输入：先精确查找，找不到再尝试大写形式
            val chat = chatRepository.findById(raw) ?: chatRepository.findById(raw.uppercase())
                ?: return Result.failure(Exception("未找到该群组"))
            if (chat.type != ChatType.GROUP) return Result.failure(Exception("该唯一 ID 不是群组"))
            val ownerId = chatRepository.findOwnerId(chat.id)
            val members = chatRepository.findChatMembers(chat.id)
            val ownerName = members.firstOrNull { it.id == ownerId }?.displayName ?: ""
            Result.success(
                GroupPreviewDto(
                    id = chat.id,
                    name = chat.name?.takeIf { it.isNotBlank() } ?: "群聊",
                    avatar = chatRepository.findGroupAvatar(chat.id) ?: "",
                    ownerId = ownerId,
                    ownerName = ownerName,
                    memberCount = members.size
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 通过群组唯一 ID 直接加入群聊（已在群内则直接返回群会话）
     *
     * @param groupIdInput 群组唯一 ID
     * @param userId 当前用户ID
     * @return 成功时返回加入者视角的会话 DTO
     */
    suspend fun joinGroup(groupIdInput: String, userId: String): Result<ChatDto> {
        return try {
            val raw = groupIdInput.trim()
            if (raw.isEmpty()) return Result.failure(Exception("请输入群组唯一 ID"))
            val chat = chatRepository.findById(raw) ?: chatRepository.findById(raw.uppercase())
                ?: return Result.failure(Exception("未找到该群组"))
            if (chat.type != ChatType.GROUP) return Result.failure(Exception("该唯一 ID 不是群组"))

            val existingMembers = chatRepository.findChatMembers(chat.id)
            if (existingMembers.none { it.id == userId }) {
                chatRepository.addMembers(chat.id, listOf(userId))
            }
            val dto = getUserChats(userId).firstOrNull { it.id == chat.id }
                ?: return Result.failure(Exception("加入群聊失败"))
            // 广播给群内所有（含新加入的）成员刷新群成员列表
            val memberIds = chatRepository.findChatMembers(chat.id).map { it.id }
            WebSocketHub.sendToUsers(memberIds, ChatsChangedEvent(chat = dto))
            Result.success(dto)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 群主邀请成员：向群聊添加新成员（仅群主有权限）
     *
     * @param chatId 群聊ID
     * @param requesterId 操作者用户ID（必须是群主）
     * @param userIds 待添加的用户ID列表
     * @return 成功时返回更新后的会话 DTO；失败时返回错误原因
     */
    suspend fun addGroupMembers(chatId: String, requesterId: String, userIds: List<String>): Result<ChatDto> {
        return try {
            val chat = chatRepository.findById(chatId)
                ?: return Result.failure(Exception("群聊不存在"))
            if (chat.type != ChatType.GROUP) return Result.failure(Exception("仅群聊支持添加成员"))
            val ownerId = chatRepository.findOwnerId(chatId)
            if (ownerId != requesterId) return Result.failure(Exception("只有群主可以添加成员"))

            val existingMembers = chatRepository.findChatMembers(chatId)
            val existingIds = existingMembers.map { it.id }.toSet()
            // 过滤掉已在群内的用户与不存在的用户ID，避免重复插入/外键失败
            val toAdd = userIds.distinct().filter { it !in existingIds && userRepository.findById(it) != null }
            if (toAdd.isEmpty()) return Result.failure(Exception("请选择要添加的新成员"))

            chatRepository.addMembers(chatId, toAdd)
            // 更新后的群成员列表从会话列表查询结果中复用（含未读数、最后消息等）
            val dto = getUserChats(requesterId).firstOrNull { it.id == chatId }
                ?: return Result.failure(Exception("群聊不存在"))
            // 推送给全部新老成员，客户端即时刷新群成员列表
            val allMemberIds = (existingIds + toAdd).toList()
            WebSocketHub.sendToUsers(allMemberIds, ChatsChangedEvent(chat = dto))
            Result.success(dto)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 群主踢人：将指定成员移出群聊（仅群主有权限，不能移除群主自己）
     *
     * @param chatId 群聊ID
     * @param requesterId 操作者用户ID（必须是群主）
     * @param targetUserId 被移除的成员用户ID
     * @return 成功时返回更新后的会话 DTO；失败时返回错误原因
     */
    suspend fun removeGroupMember(chatId: String, requesterId: String, targetUserId: String): Result<ChatDto> {
        return try {
            val chat = chatRepository.findById(chatId)
                ?: return Result.failure(Exception("群聊不存在"))
            if (chat.type != ChatType.GROUP) return Result.failure(Exception("仅群聊支持移除成员"))
            val ownerId = chatRepository.findOwnerId(chatId)
            if (ownerId != requesterId) return Result.failure(Exception("只有群主可以移除成员"))
            if (targetUserId == ownerId) return Result.failure(Exception("不能移除群主"))

            val existingMembers = chatRepository.findChatMembers(chatId)
            if (existingMembers.none { it.id == targetUserId }) return Result.failure(Exception("该用户不在群聊中"))

            chatRepository.removeMember(chatId, targetUserId)
            // 通知被移除成员移除本地会话并退出该群聊
            WebSocketHub.sendToUsers(listOf(targetUserId), ChatRemovedEvent(chatId = chatId))
            // 向剩余成员推送更新后的群成员列表
            val remainingIds = existingMembers.map { it.id }.filter { it != targetUserId }
            val dto = getUserChats(requesterId).firstOrNull { it.id == chatId }
                ?: return Result.failure(Exception("群聊不存在"))
            WebSocketHub.sendToUsers(remainingIds, ChatsChangedEvent(chat = dto))
            Result.success(dto)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 标记指定用户在某会话中已读（更新最后已读时间为当前时间）
     *
     * @return false 表示用户不属于该会话
     */
    suspend fun markChatRead(chatId: String, userId: String): Boolean {
        val members = chatRepository.findChatMembers(chatId)
        if (members.none { it.id == userId }) return false
        // 以服务端当前时间作为已读水位线：此前到达的消息均视为已读，之后的新消息重新计为未读
        chatRepository.markRead(chatId, userId, Clock.System.now())
        return true
    }

    /**
     * 计算会话在列表中的显示名称
     * - 群聊：使用群名称（缺省为“群聊”）
     * - 私聊：使用对方昵称（缺省为“私聊”）
     */
    private fun chatDisplayName(chat: Chat, members: List<User>, userId: String): String {
        return when (chat.type) {
            ChatType.GROUP -> chat.name ?: "群聊"
            ChatType.PRIVATE -> members.firstOrNull { it.id != userId }?.displayName ?: "私聊"
        }
    }

}
