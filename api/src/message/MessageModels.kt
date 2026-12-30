package org.example.demo.api.message

import kotlin.time.Instant
import kotlinx.serialization.Serializable

/**
 * 消息相关的共享 DTO（客户端与服务端共用）
 */

/**
 * 消息信息
 *
 * @property id 消息唯一 ID
 * @property chatId 所属聊天 ID
 * @property senderId 发送者用户 ID（客户端据此判断是否为自己发送）
 * @property senderName 发送者显示名称（服务端按当前昵称填充）
 * @property content 消息文本内容
 * @property timestamp 发送时间（UTC 时间点，序列化为 ISO-8601 字符串）
 */
@Serializable
data class MessageDto(
    val id: String,
    val chatId: String,
    val senderId: String,
    val senderName: String,
    val content: String,
    val timestamp: Instant
)

/**
 * 发送消息请求体
 *
 * 对应接口：`POST /api/chats/{chatId}/messages`
 *
 * @property content 消息内容（不能为空白）
 */
@Serializable
data class SendMessageRequest(
    val content: String
)
