package org.example.demo.data

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format
import kotlinx.datetime.format.char
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant
import org.example.demo.api.chat.ChatType
import org.example.demo.api.user.UserDto

/**
 * UI 层使用的领域模型（与后端 DTO 解耦，便于界面显示）
 */

/**
 * 取字符串的首个完整字符（正确处理 emoji 代理对）
 */
fun firstGlyph(text: String): String {
    if (text.isEmpty()) return ""
    val first = text[0]
    return if (first.isHighSurrogate() && text.length >= 2) text.substring(0, 2) else text.substring(0, 1)
}

/** UTC 时间零点占位值 */
private val EpochInstant: Instant = Instant.fromEpochMilliseconds(0L)

/**
 * 用户
 * @param id 用户唯一ID
 * @param name 显示名称（昵称，默认取用户名）
 * @param avatar 头像字符（emoji 或首字母）
 * @param username 登录用户名（唯一，不可修改）
 * @param createdAt 注册时间（UTC 时间点）
 */
data class User(
    val id: String,
    val name: String,
    val avatar: String = firstGlyph(name).uppercase(),
    val username: String = name,
    val createdAt: Instant = EpochInstant
)

/** 将服务端用户 DTO 转换为界面用户模型 */
fun UserDto.toUser(): User {
    val resolvedName = displayName.ifBlank { username }
    return User(
        id = id,
        name = resolvedName,
        avatar = avatar.ifBlank { firstGlyph(resolvedName).uppercase() },
        username = username,
        createdAt = createdAt
    )
}

/** 本地时区日期时间展示格式：yyyy-MM-dd HH:mm（不展示秒与毫秒） */
private val DisplayDateTimeFormat = LocalDateTime.Format {
    year()
    char('-')
    monthNumber()
    char('-')
    day()
    char(' ')
    hour()
    char(':')
    minute()
}

/**
 * 将 UTC 时间点格式化为设备当前本地时区的可读日期时间字符串（yyyy-MM-dd HH:mm）
 * Web 使用浏览器时区，桌面端使用操作系统默认时区
 */
fun formatDateTime(instant: Instant): String {
    val local = instant.toLocalDateTime(TimeZone.currentSystemDefault())
    return local.format(DisplayDateTimeFormat)
}

/**
 * 将唯一 ID 转为紧凑的展示形式：
 * 新的短 ID（10 位）原样展示；历史 UUID 去除连字符后截取前 10 位大写字母数字，
 * 避免在资料卡/群信息中显示过长的 36 位 UUID。
 */
fun displayUniqueId(raw: String): String {
    val normalized = raw.filter { it.isLetterOrDigit() }.uppercase()
    return if (normalized.length <= 10) normalized else normalized.take(10)
}

/**
 * 消息
 * @param id 消息唯一ID
 * @param senderId 发送者用户ID（用于判断是否为自己发送）
 * @param from 发送者显示名称
 * @param content 消息文本内容
 * @param timestamp 发送时间（UTC 时间点）
 */
data class Message(
    val id: String,
    val from: String,
    val content: String,
    val timestamp: Instant,
    val senderId: String = "",
    /** 是否为本地乐观插入、仍在等待服务端确认的待发送消息 */
    val isPending: Boolean = false
)

/**
 * 聊天会话
 * @param id 聊天唯一ID
 * @param type 聊天类型（私聊/群聊）
 * @param name 聊天显示名称
 * @param participants 参与者登录用户名列表
 * @param participantAvatars 参与者登录用户名 -> 头像字符映射（用于聊天列表/标题栏展示好友设置的头像）
 * @param messages 已加载的消息列表（仅当前选中聊天会加载完整消息）
 * @param lastMessage 最后一条消息（用于左侧列表预览）
 * @param unreadCount 未读消息数量（服务端根据已读状态计算）
 * @param createdAt 会话创建时间（UTC 时间点）
 * @param ownerId 群主用户 ID（仅群聊有值）
 * @param avatar 群头像（emoji 或短字符；空字符串表示使用群名称首字符）
 */
data class Chat(
    val id: String,
    val type: ChatType,
    val name: String,
    val participants: List<String>,
    val participantAvatars: Map<String, String> = emptyMap(),
    val createdAt: Instant = EpochInstant,
    val ownerId: String? = null,
    val avatar: String = "",
    val messages: List<Message> = emptyList(),
    val lastMessage: Message? = null,
    val unreadCount: Int = 0
)
