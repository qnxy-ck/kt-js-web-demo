package org.example.demo.data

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

/**
 * 用户
 * @param id 用户唯一ID
 * @param name 显示名称（昵称，默认取用户名）
 * @param avatar 头像字符（emoji 或首字母）
 * @param username 登录用户名（唯一，不可修改）
 * @param createdAt 注册时间戳（毫秒）
 */
data class User(
    val id: String,
    val name: String,
    val avatar: String = firstGlyph(name).uppercase(),
    val username: String = name,
    val createdAt: Long = 0L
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

/**
 * 将毫秒时间戳格式化为可读的 UTC 日期时间字符串（yyyy-MM-dd HH:mm）
 * 使用纯 Kotlin 日期换算，避免额外平台依赖，Web/Desktop 表现一致
 */
fun formatDateTime(epochMillis: Long): String {
    val totalSeconds = epochMillis / 1000
    val days = totalSeconds / 86_400
    val secondsOfDay = (totalSeconds % 86_400).toInt()
    // Howard Hinnant 的 civil_from_days 算法：将自 1970-01-01 起的天数换算为年月日
    val z = days + 719_468
    val era = (if (z >= 0) z else z - 146_096) / 146_097
    val doe = z - era * 146_097
    val yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365
    val y = yoe + era * 400
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val day = doy - (153 * mp + 2) / 5 + 1
    val month = mp + if (mp < 10) 3 else -9
    val year = y + if (month <= 2) 1 else 0
    val hour = secondsOfDay / 3600
    val minute = (secondsOfDay % 3600) / 60
    fun twoDigits(value: Int) = value.toString().padStart(2, '0')
    return "$year-${twoDigits(month.toInt())}-${twoDigits(day.toInt())} " +
        "${twoDigits(hour)}:${twoDigits(minute)}"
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
 * @param timestamp 发送时间戳（毫秒）
 */
data class Message(
    val id: String,
    val from: String,
    val content: String,
    val timestamp: Long,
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
 * @param createdAt 会话创建时间戳（毫秒）
 * @param ownerId 群主用户 ID（仅群聊有值）
 * @param avatar 群头像（emoji 或短字符；空字符串表示使用群名称首字符）
 */
data class Chat(
    val id: String,
    val type: ChatType,
    val name: String,
    val participants: List<String>,
    val participantAvatars: Map<String, String> = emptyMap(),
    val createdAt: Long = 0L,
    val ownerId: String? = null,
    val avatar: String = "",
    val messages: List<Message> = emptyList(),
    val lastMessage: Message? = null,
    val unreadCount: Int = 0
)

/**
 * 聊天类型
 * - [PRIVATE] 私聊
 * - [GROUP] 群聊
 */
enum class ChatType {
    PRIVATE,
    GROUP
}
