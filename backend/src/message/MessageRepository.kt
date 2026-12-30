/*
 * 消息数据访问对象
 * 提供消息相关的数据操作
 */
package org.example.demo.backend.message

import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.example.demo.backend.common.IdGenerator
import org.example.demo.backend.database.Messages
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.r2dbc.insert
import org.jetbrains.exposed.v1.r2dbc.selectAll
import org.jetbrains.exposed.v1.r2dbc.transactions.suspendTransaction
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * 消息数据仓库
 * 提供消息相关的数据操作
 */
class MessageRepository {

    /**
     * 获取聊天消息列表
     * @param chatId 聊天ID
     * @param limit 返回条数限制
     * @return 消息实体列表
     */
    suspend fun findByChatId(chatId: String, limit: Int = 50): List<Message> = suspendTransaction {
        // 先按时间倒序取最近 limit 条（用于会话预览取最新 1 条），再反转为正序返回给聊天窗口
        Messages
            .selectAll()
            .where { Messages.chatId eq chatId }
            .orderBy(Messages.timestamp to SortOrder.DESC)
            .limit(limit)
            .map { toMessage(it) }
            .toList()
            .reversed()
    }

    /**
     * 统计指定用户在某会话中的未读消息数量
     * 未读定义：发送者不是该用户，且消息时间大于该用户最后已读时间
     *
     * @param chatId 会话ID
     * @param userId 当前用户ID
     * @param lastReadAt 最后已读时间（UTC Instant，从未已读时传 EPOCH_INSTANT）
     */
    suspend fun countUnread(chatId: String, userId: String, lastReadAt: Instant): Int = suspendTransaction {
        Messages.selectAll()
            .where { Messages.chatId eq chatId }
            .map { row ->
                val senderId = row[Messages.senderId]
                val timestamp = row[Messages.timestamp]
                if (senderId != userId && timestamp > lastReadAt) 1 else 0
            }
            .toList()
            .sum()
    }

    /**
     * 发送消息
     * @param chatId 聊天ID
     * @param senderId 发送者ID
     * @param content 消息内容
     * @return 创建的消息实体
     */
    suspend fun create(chatId: String, senderId: String, content: String): Message = suspendTransaction {
        val id = IdGenerator.newId('M')
        val timestamp = Clock.System.now()

        Messages.insert {
            it[Messages.id] = id
            it[Messages.chatId] = chatId
            it[Messages.senderId] = senderId
            it[Messages.content] = content
            it[Messages.timestamp] = timestamp
        }

        Message(id, chatId, senderId, content, timestamp)
    }

    /**
     * 将数据库行转换为消息实体
     */
    private fun toMessage(row: ResultRow): Message {
        return Message(
            id = row[Messages.id],
            chatId = row[Messages.chatId],
            senderId = row[Messages.senderId],
            content = row[Messages.content],
            timestamp = row[Messages.timestamp]
        )
    }
}

/**
 * 消息实体
 * @param id 消息唯一标识
 * @param chatId 所属聊天ID
 * @param senderId 发送者ID
 * @param content 消息内容
 * @param timestamp 发送时间（UTC Instant）
 */
data class Message(
    val id: String,
    val chatId: String,
    val senderId: String,
    val content: String,
    val timestamp: Instant
)
