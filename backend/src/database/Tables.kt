/*
 * 数据库表定义
 * 使用 Exposed DSL 定义数据库表结构
 */
// 数据表在应用启动时由 SchemaUtils.create 动态创建，IDE 的 Exposed 插件没有实际数据库可校验表/列，关闭该误报
@file:Suppress("ExposedReference")
package org.example.demo.backend.database

import org.example.demo.api.chat.ChatType
import org.jetbrains.exposed.v1.core.*

/**
 * 用户表
 * @property id 用户唯一标识
 * @property username 用户名，唯一索引
 * @property password 密码哈希
 * @property createdAt 创建时间（UTC Instant，数据库 DATETIME(6)）
 */
object Users : Table("users") {
    val id = varchar("id", 36)
    val username = varchar("username", 50).uniqueIndex()
    val password = varchar("password", 255)
    val createdAt = utcInstant("created_at")
    
    override val primaryKey = PrimaryKey(id)
}

/**
 * 用户资料表（昵称、头像等可编辑资料，与 Users 一对一）
 * @property userId 用户ID（主键 + 外键关联 Users.id）
 * @property displayName 昵称
 * @property avatar 头像（emoji 或字符）
 */
object UserProfiles : Table("user_profiles") {
    val userId = varchar("user_id", 36).references(Users.id)
    val displayName = varchar("display_name", 50)
    val avatar = varchar("avatar", 32)

    override val primaryKey = PrimaryKey(userId)
}

/**
 * 聊天表
 * @property id 聊天唯一标识
 * @property type 聊天类型（private/group）
 * @property name 聊天名称（群聊名称）
 * @property createdAt 创建时间（UTC Instant，数据库 DATETIME(6)）
 */
object Chats : Table("chats") {
    val id = varchar("id", 36)
    val type = enumerationByName<ChatType>("type", 10)
    val name = varchar("name", 100).nullable()
    val createdAt = utcInstant("created_at")
    
    override val primaryKey = PrimaryKey(id)
}

/**
 * 聊天成员表
 * 表示用户与聊天的关系（多对多）
 */
object ChatMembers : Table("chat_members") {
    val chatId = varchar("chat_id", 36) references Chats.id
    val userId = varchar("user_id", 36) references Users.id
    
    override val primaryKey = PrimaryKey(chatId, userId)
}

/**
 * 群主表
 * 记录群聊的创建者（群主），用于群主权限校验（邀请成员/移除成员）；
 * 私聊不写入该表。
 * @property chatId 群聊会话ID
 * @property ownerId 群主用户ID
 */
object ChatOwners : Table("chat_owners") {
    val chatId = varchar("chat_id", 36).references(Chats.id)
    val ownerId = varchar("owner_id", 36).references(Users.id)

    override val primaryKey = PrimaryKey(chatId)
}

/**
 * 群头像表
 * 仅群聊使用，记录群主自定义的群头像（emoji 或字符）；不存在的群聊使用群名称首字符作为默认头像。
 * @property chatId 群聊会话ID
 * @property avatar 群头像内容
 */
object ChatGroupAvatars : Table("chat_group_avatars") {
    val chatId = varchar("chat_id", 36).references(Chats.id)
    val avatar = varchar("avatar", 32)

    override val primaryKey = PrimaryKey(chatId)
}

/**
 * 会话已读状态表
 * 记录每个用户在每个会话中最后一次已读的时间戳（毫秒），
 * 用于计算未读消息数量并在刷新/重新登录后恢复未读角标。
 * @property chatId 会话ID
 * @property userId 用户ID
 * @property lastReadAt 最后已读时间（UTC Instant，数据库 DATETIME(6)）
 */
object ChatReadStates : Table("chat_read_states") {
    val chatId = varchar("chat_id", 36).references(Chats.id)
    val userId = varchar("user_id", 36).references(Users.id)
    val lastReadAt = utcInstant("last_read_at")

    override val primaryKey = PrimaryKey(chatId, userId)
}

/**
 * 消息表
 * @property id 消息唯一标识
 * @property chatId 所属聊天ID
 * @property senderId 发送者ID
 * @property content 消息内容
 * @property timestamp 发送时间（UTC Instant，数据库 DATETIME(6)）
 */
object Messages : Table("messages") {
    val id = varchar("id", 36)
    val chatId = varchar("chat_id", 36) references Chats.id
    val senderId = varchar("sender_id", 36) references Users.id
    val content = text("content")
    val timestamp = utcInstant("timestamp")
    
    override val primaryKey = PrimaryKey(id)
}
