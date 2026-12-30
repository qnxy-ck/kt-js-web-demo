package org.example.demo.api.chat

import org.example.demo.api.message.MessageDto
import org.example.demo.api.user.UserDto

import kotlin.time.Instant
import kotlinx.serialization.Serializable

/**
 * 聊天会话相关的共享 DTO（客户端与服务端共用）
 */

/**
 * 创建聊天请求体
 *
 * 对应接口：`POST /api/chats`
 *
 * @property type 聊天类型枚举：`PRIVATE` 或 `GROUP`
 * @property name 群聊名称（私聊时可为空）
 * @property participantIds 参与用户 ID 列表（群聊为成员列表，私聊为对方用户 ID）
 */
@Serializable
data class CreateChatRequest(
    val type: ChatType,
    val name: String? = null,
    val participantIds: List<String>
)

/**
 * 聊天信息
 *
 * @property id 聊天唯一 ID
 * @property type 聊天类型枚举（`PRIVATE` / `GROUP`）
 * @property name 聊天显示名称（群聊为群名，私聊为对方昵称）
 * @property participants 参与用户列表（含昵称、头像等资料）
 * @property createdAt 创建时间（UTC 时间点，序列化为 ISO-8601 字符串）
 * @property lastMessage 最后一条消息（用于聊天列表预览，可能为空）
 * @property unreadCount 当前用户在该会话中的未读消息数量（服务端根据已读状态计算）
 * @property ownerId 群主用户ID（仅群聊有值，创建者默认为群主）
 * @property avatar 群头像（emoji 或短字符；空字符串表示使用群名称首字符）
 */
@Serializable
data class ChatDto(
    val id: String,
    val type: ChatType,
    val name: String?,
    val participants: List<UserDto>,
    val createdAt: Instant,
    val lastMessage: MessageDto? = null,
    val unreadCount: Int = 0,
    val ownerId: String? = null,
    val avatar: String = ""
)

/**
 * 群聊添加成员请求体
 *
 * 对应接口：`POST /api/chats/{chatId}/members`
 *
 * @property userIds 要加入群聊的用户 ID 列表
 */
@Serializable
data class AddMembersRequest(
    val userIds: List<String>
)

/**
 * 修改群组信息请求体
 *
 * 对应接口：`PUT /api/chats/{chatId}`
 *
 * @property name 新的群名称（1~30 个字符，null 表示不修改）
 * @property avatar 新的群头像（emoji 或短字符，空字符串表示默认首字符头像；null 表示不修改）
 */
@Serializable
data class UpdateGroupRequest(
    val name: String? = null,
    val avatar: String? = null
)

/**
 * 群组搜索结果预览
 *
 * 非群成员可通过群组唯一 ID 搜索并查看群组基本信息，用于加入群聊。
 *
 * @property id 群组唯一 ID
 * @property name 群名称
 * @property avatar 群头像（空字符串表示使用群名称首字形）
 * @property ownerId 群主用户ID
 * @property ownerName 群主昵称
 * @property memberCount 群成员数量
 */
@Serializable
data class GroupPreviewDto(
    val id: String,
    val name: String,
    val avatar: String = "",
    val ownerId: String? = null,
    val ownerName: String = "",
    val memberCount: Int = 0
)

/**
 * 聊天类型枚举：
 * - [PRIVATE]：私聊
 * - [GROUP]：群聊
 *
 * 使用枚举替代字符串，序列化自动使用名称（PRIVATE / GROUP），避免客户端/服务端重复比较字符串。
 */
@Serializable
enum class ChatType {
    PRIVATE,
    GROUP
}
