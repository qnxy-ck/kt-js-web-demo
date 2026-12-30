package org.example.demo.api.websocket

import org.example.demo.api.chat.ChatDto
import org.example.demo.api.message.MessageDto
import org.example.demo.api.user.UserDto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * WebSocket 实时推送事件定义（客户端与服务端共用）
 *
 * 使用密封接口 [WsEvent] 便于客户端穷尽 `when` 分支；
 * JSON 序列化时使用 `type` 作为事件类型判别字段，取值来自各子类的 [SerialName]。
 */
@Serializable
sealed interface WsEvent

/**
 * 新消息推送事件
 *
 * 服务端发送消息后推送给会话全部成员。
 *
 * @property message 完整消息数据
 * @property chatId 所属聊天 ID（冗余方便客户端路由与未读数更新）
 */
@Serializable
@SerialName("message_created")
data class MessageCreatedEvent(
    val message: MessageDto,
    val chatId: String
) : WsEvent

/**
 * 聊天列表变更事件
 *
 * 创建群聊/私聊时推送完整聊天数据，客户端无需再请求接口。
 *
 * @property chat 新增或变更的完整聊天信息
 */
@Serializable
@SerialName("chats_changed")
data class ChatsChangedEvent(
    val chat: ChatDto
) : WsEvent

/**
 * 会话移除事件
 *
 * 群主将某成员移出群聊时推送给被移除的成员，客户端应移除该会话并关闭当前聊天。
 *
 * @property chatId 被移除的会话 ID
 */
@Serializable
@SerialName("chat_removed")
data class ChatRemovedEvent(
    val chatId: String
) : WsEvent

/**
 * 用户/好友资料变更事件
 *
 * 新用户注册或用户修改昵称/头像时广播完整用户信息，客户端据此更新好友列表或当前用户信息。
 *
 * @property user 新增或变更的完整用户信息
 */
@Serializable
@SerialName("users_changed")
data class UsersChangedEvent(
    val user: UserDto
) : WsEvent

/**
 * 当前会话失效事件
 *
 * 同一账号在其他设备登录时推送给旧设备，旧设备应立即清除本地 token 并退出登录。
 *
 * @property reason 可选的下线原因说明
 */
@Serializable
@SerialName("session_invalidated")
data class SessionInvalidatedEvent(
    val reason: String? = null
) : WsEvent
