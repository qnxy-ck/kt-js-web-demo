/*
 * 用户数据访问对象
 * 提供用户相关的数据操作
 */
package org.example.demo.backend.user

import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.example.demo.api.user.UserDto
import org.example.demo.backend.common.IdGenerator
import org.example.demo.backend.database.UserProfiles
import org.example.demo.backend.database.Users
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.r2dbc.insert
import org.jetbrains.exposed.v1.r2dbc.selectAll
import org.jetbrains.exposed.v1.r2dbc.transactions.suspendTransaction
import org.jetbrains.exposed.v1.r2dbc.update
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * 用户数据仓库
 * 提供用户相关的数据操作
 */
class UserRepository {

    /**
     * 查找用户
     * @param userId 用户ID
     * @return 用户实体，未找到返回 null
     */
    suspend fun findById(userId: String): User? = suspendTransaction {
        val profile = UserProfiles.selectAll()
            .where { UserProfiles.userId eq userId }
            .map { it }
            .firstOrNull()
        Users.selectAll().where { Users.id eq userId }
            .map { toUser(it, profile) }
            .firstOrNull()
    }

    /**
     * 查找用户
     * @param username 用户名
     * @return 用户实体，未找到返回 null
     */
    suspend fun findByUsername(username: String): User? = suspendTransaction {
        val row = Users.selectAll().where { Users.username eq username }
            .map { it }
            .firstOrNull() ?: return@suspendTransaction null
        val profile = UserProfiles.selectAll()
            .where { UserProfiles.userId eq row[Users.id] }
            .map { it }
            .firstOrNull()
        toUser(row, profile)
    }

    /**
     * 创建用户
     * @param username 用户名
     * @param password 密码
     * @return 创建的用户实体
     */
    suspend fun create(username: String, password: String): User = suspendTransaction {
        val id = IdGenerator.newId('U')
        val now = Clock.System.now()

        Users.insert {
            it[Users.id] = id
            it[Users.username] = username
            it[Users.password] = password
            it[Users.createdAt] = now
        }

        User(id, username, password, now)
    }

    /**
     * 更新用户密码
     */
    suspend fun updatePassword(userId: String, newPasswordHash: String): Boolean = suspendTransaction {
        Users.update({ Users.id eq userId }) {
            it[password] = newPasswordHash
        } > 0
    }

    /**
     * 更新用户资料（昵称、头像），不存在则插入
     */
    suspend fun updateProfile(userId: String, displayName: String, avatar: String): Boolean = suspendTransaction {
        val existing = UserProfiles.selectAll()
            .where { UserProfiles.userId eq userId }
            .map { it }
            .firstOrNull()
        if (existing == null) {
            UserProfiles.insert {
                it[UserProfiles.userId] = userId
                it[UserProfiles.displayName] = displayName
                it[UserProfiles.avatar] = avatar
            }
        } else {
            UserProfiles.update({ UserProfiles.userId eq userId }) {
                it[UserProfiles.displayName] = displayName
                it[UserProfiles.avatar] = avatar
            }
        }
        true
    }

    /**
     * 查询所有用户
     */
    suspend fun findAll(): List<User> = suspendTransaction {
        val profiles = UserProfiles.selectAll()
            .map { it }
            .toList()
            .associateBy { it[UserProfiles.userId] }
        Users.selectAll()
            .map { row -> toUser(row, profiles[row[Users.id]]) }
            .toList()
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
            password = row[Users.password],
            createdAt = row[Users.createdAt],
            displayName = displayName,
            avatar = avatar
        )
    }
}

/**
 * 用户实体
 * @param id 用户唯一标识
 * @param username 登录用户名
 * @param password 密码哈希
 * @param createdAt 创建时间（UTC Instant）
 * @param displayName 昵称（默认为用户名）
 * @param avatar 头像字符（空字符串表示使用昵称首字符）
 */
data class User(
    val id: String,
    val username: String,
    val password: String,
    val createdAt: Instant,
    val displayName: String = username,
    val avatar: String = ""
)

/** 取字符串的首个完整字符（正确处理 emoji 代理对） */
fun String.firstGlyph(): String {
    if (isEmpty()) return ""
    val first = this[0]
    return if (first.isHighSurrogate() && length >= 2) substring(0, 2) else substring(0, 1)
}

/**
 * 将后端 User 实体转换为 API DTO
 * 昵称/头像为空时使用默认值（用户名、昵称首字符）
 */
fun User.toDto(): UserDto {
    val resolvedName = displayName.ifBlank { username }
    val resolvedAvatar = avatar.ifBlank { resolvedName.firstGlyph().uppercase() }
    return UserDto(
        id = id,
        username = username,
        createdAt = createdAt,
        displayName = resolvedName,
        avatar = resolvedAvatar
    )
}
