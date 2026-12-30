/*
 * 聊天数据访问对象
 * 提供聊天相关的数据操作
 */
package org.example.demo.backend.chat

import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.example.demo.backend.common.IdGenerator
import org.example.demo.backend.database.ChatMembers
import org.example.demo.backend.database.ChatGroupAvatars
import org.example.demo.backend.database.ChatOwners
import org.example.demo.backend.database.ChatReadStates
import org.example.demo.backend.database.Messages
import org.example.demo.api.chat.ChatType
import org.example.demo.backend.database.Chats
import org.example.demo.backend.database.UserProfiles
import org.example.demo.backend.database.Users
import org.example.demo.backend.user.User
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.r2dbc.deleteWhere
import org.jetbrains.exposed.v1.r2dbc.insert
import org.jetbrains.exposed.v1.r2dbc.selectAll
import org.jetbrains.exposed.v1.r2dbc.transactions.suspendTransaction
import org.jetbrains.exposed.v1.r2dbc.update
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * 聊天数据仓库
 * 提供聊天相关的数据操作
 */
class ChatRepository {

    /**
     * 查找聊天
     * @param id 聊天ID
     * @return 聊天实体，未找到返回 null
     */
    suspend fun findById(id: String): Chat? = suspendTransaction {
        Chats.selectAll().where { Chats.id eq id }
            .map { toChat(it) }
            .firstOrNull()
    }

    /**
     * 获取用户的所有聊天
     * @param userId 用户ID
     * @return 聊天实体列表
     */
    suspend fun findByUserId(userId: String): List<Chat> = suspendTransaction {
        Chats.innerJoin(ChatMembers).selectAll().where { ChatMembers.userId eq userId }
            .map { toChat(it) }
            .toList()
    }

    /**
     * 创建聊天
     * @param type 聊天类型
     * @param name 聊天名称（群聊名称）
     * @param participantIds 参与用户ID列表
     * @return 创建后的聊天实体
     */
    suspend fun create(
        type: ChatType,
        name: String?,
        participantIds: List<String>,
        ownerId: String? = null
    ): Chat = suspendTransaction {
        val id = IdGenerator.newId('C')
        val now = Clock.System.now()

        Chats.insert {
            it[Chats.id] = id
            it[Chats.type] = type
            it[Chats.name] = name
            it[Chats.createdAt] = now
        }

        // 写入所有会话成员（创建群聊时创建者也会包含在 participantIds 中）
        participantIds.forEach { userId ->
            ChatMembers.insert {
                it[ChatMembers.chatId] = id
                it[ChatMembers.userId] = userId
            }
        }
        // 群聊记录群主（创建者）
        if (ownerId != null) {
            ChatOwners.insert {
                it[ChatOwners.chatId] = id
                it[ChatOwners.ownerId] = ownerId
            }
        }

        Chat(id, type, name, emptyList(), now)
    }

    /**
     * 更新群聊名称
     */
    suspend fun updateName(chatId: String, name: String): Boolean = suspendTransaction {
        Chats.update({ Chats.id eq chatId }) {
            it[Chats.name] = name
        } > 0
    }

    /**
     * 解散群聊：删除该会话相关的全部数据（消息、已读状态、成员、群主、会话本身）
     *
     * 操作在单个事务中完成，避免留下孤儿数据；调用方需先完成群主权限校验。
     */
    suspend fun deleteGroup(chatId: String): Unit = suspendTransaction {
        Messages.deleteWhere { Messages.chatId eq chatId }
        ChatReadStates.deleteWhere { ChatReadStates.chatId eq chatId }
        ChatMembers.deleteWhere { ChatMembers.chatId eq chatId }
        ChatOwners.deleteWhere { ChatOwners.chatId eq chatId }
        ChatGroupAvatars.deleteWhere { ChatGroupAvatars.chatId eq chatId }
        Chats.deleteWhere { Chats.id eq chatId }
    }

    /**
     * 查询群聊的群主用户ID
     * @return 群主ID；私聊或历史群聊未记录时返回 null
     */
    suspend fun findOwnerId(chatId: String): String? = suspendTransaction {
        ChatOwners.selectAll()
            .where { ChatOwners.chatId eq chatId }
            .map { it[ChatOwners.ownerId] }
            .firstOrNull()
    }

    /**
     * 查询群聊头像（未自定义时返回 null）
     */
    suspend fun findGroupAvatar(chatId: String): String? = suspendTransaction {
        ChatGroupAvatars.selectAll()
            .where { ChatGroupAvatars.chatId eq chatId }
            .map { it[ChatGroupAvatars.avatar] }
            .firstOrNull()
    }

    /**
     * 更新（不存在则插入）群聊头像
     */
    suspend fun updateGroupAvatar(chatId: String, avatar: String): Unit = suspendTransaction {
        val existing = ChatGroupAvatars.selectAll()
            .where { ChatGroupAvatars.chatId eq chatId }
            .map { it }
            .firstOrNull()
        if (existing == null) {
            ChatGroupAvatars.insert {
                it[ChatGroupAvatars.chatId] = chatId
                it[ChatGroupAvatars.avatar] = avatar
            }
        } else {
            ChatGroupAvatars.update({ ChatGroupAvatars.chatId eq chatId }) {
                it[ChatGroupAvatars.avatar] = avatar
            }
        }
    }

    /**
     * 向群聊批量添加成员（调用方负责过滤已存在成员）
     */
    suspend fun addMembers(chatId: String, userIds: List<String>): Unit = suspendTransaction {
        userIds.forEach { userId ->
            ChatMembers.insert {
                it[ChatMembers.chatId] = chatId
                it[ChatMembers.userId] = userId
            }
        }
    }

    /**
     * 从群聊移除指定成员
     */
    suspend fun removeMember(chatId: String, userId: String): Boolean = suspendTransaction {
        ChatMembers.deleteWhere { (ChatMembers.chatId eq chatId) and (ChatMembers.userId eq userId) } > 0
    }

    /**
     * 获取聊天成员列表
     * @param chatId 聊天ID
     * @return 用户实体列表
     */
    suspend fun findChatMembers(chatId: String): List<User> = suspendTransaction {
        // 先一次性读取全部用户资料并按 userId 建立映射，避免逐条查询产生 N+1
        val profiles = UserProfiles.selectAll()
            .map { it }
            .toList()
            .associateBy { it[UserProfiles.userId] }
        // 通过 chat_members 与 users 内连接取出会话全部成员，并合并昵称/头像资料
        ChatMembers.innerJoin(Users).selectAll().where { ChatMembers.chatId eq chatId }
            .map { row -> toUser(row, profiles[row[Users.id]]) }
            .toList()
    }

    /**
     * 查询用户在指定会话中的最后已读时间
     * @return UTC Instant；从未标记已读时返回 null
     */
    suspend fun findLastReadAt(chatId: String, userId: String): Instant? = suspendTransaction {
        ChatReadStates.selectAll()
            .where { ChatReadStates.chatId eq chatId }
            .map { it }
            .firstOrNull { it[ChatReadStates.userId] == userId }
            ?.get(ChatReadStates.lastReadAt)
    }

    /**
     * 更新（不存在则插入）用户在指定会话中的最后已读时间
     */
    suspend fun markRead(chatId: String, userId: String, readAt: Instant): Unit = suspendTransaction {
        val existing = ChatReadStates.selectAll()
            .where { ChatReadStates.chatId eq chatId }
            .map { it }
            .firstOrNull { it[ChatReadStates.userId] == userId }
        if (existing == null) {
            ChatReadStates.insert {
                it[ChatReadStates.chatId] = chatId
                it[ChatReadStates.userId] = userId
                it[ChatReadStates.lastReadAt] = readAt
            }
        } else {
            ChatReadStates.update({ (ChatReadStates.chatId eq chatId) and (ChatReadStates.userId eq userId) }) {
                it[ChatReadStates.lastReadAt] = readAt
            }
        }
    }

    /**
     * 将数据库行转换为聊天实体
     */
    private fun toChat(row: ResultRow): Chat {
        return Chat(
            id = row[Chats.id],
            type = row[Chats.type],
            name = row[Chats.name],
            participants = emptyList(),
            createdAt = row[Chats.createdAt]
        )
    }

    /**
     * 将数据库行转换为用户实体
     */
    private fun toUser(row: ResultRow, profile: ResultRow?): User {
        val username = row[Users.username]
        val displayName = profile?.get(UserProfiles.displayName)
            ?.takeIf { it.isNotBlank() } ?: username
        val avatar = profile?.get(UserProfiles.avatar)
            ?.takeIf { it.isNotBlank() } ?: ""
        return User(
            id = row[Users.id],
            username = username,
            password = "",
            createdAt = row[Users.createdAt],
            displayName = displayName,
            avatar = avatar
        )
    }
}

/**
 * 聊天实体
 * @param id 聊天唯一标识
 * @param type 聊天类型
 * @param name 聊天名称（群聊名称）
 * @param participants 参与用户列表
 * @param createdAt 创建时间（UTC Instant）
 */
data class Chat(
    val id: String,
    val type: ChatType,
    val name: String?,
    val participants: List<User>,
    val createdAt: Instant
)
