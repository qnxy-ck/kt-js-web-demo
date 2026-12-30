package org.example.demo.backend.user

import org.example.demo.api.user.UserDto
import org.example.demo.api.websocket.UsersChangedEvent
import org.example.demo.backend.websocket.WebSocketHub

/**
 * 用户服务
 *
 * 负责好友列表、当前用户个人资料查询与修改等业务逻辑；
 * 资料更新成功后通过 WebSocket 广播 [UsersChangedEvent]，让所有在线客户端同步昵称和头像。
 */
class UserService {
    /** 用户数据仓库（用户表 + 用户资料表） */
    private val userRepository = UserRepository()

    /**
     * 获取所有用户（用于客户端好友列表）
     */
    suspend fun listUsers(): List<UserDto> {
        return userRepository.findAll().map { it.toDto() }
    }

    /**
     * 获取指定用户的个人资料
     * @param userId 用户 ID
     * @return 用户 DTO；用户不存在时返回 null
     */
    suspend fun getProfile(userId: String): UserDto? {
        return userRepository.findById(userId)?.toDto()
    }

    /**
     * 更新指定用户的资料（昵称/头像），成功后广播给所有在线客户端
     *
     * @param userId 用户 ID
     * @param displayNameInput 新昵称（去除首尾空白后 1~20 个字符）
     * @param avatarInput 新头像（emoji 或短字符，空字符串表示使用昵称首字符）
     * @return 成功时包含更新后的用户信息，失败时包含可直接展示的错误原因
     */
    suspend fun updateProfile(userId: String, displayNameInput: String, avatarInput: String): Result<UserDto> {
        return try {
            // 去除首尾空白后校验昵称与头像长度；头像为空字符串表示使用昵称首字符
            val displayName = displayNameInput.trim()
            val avatar = avatarInput.trim()
            if (displayName.isBlank()) {
                return Result.failure(Exception("昵称不能为空"))
            }
            if (displayName.length > 20) {
                return Result.failure(Exception("昵称长度不能超过 20 个字符"))
            }
            if (avatar.length > 16) {
                return Result.failure(Exception("头像格式不正确"))
            }
            val existing = userRepository.findById(userId)
                ?: return Result.failure(Exception("用户不存在"))
            // 写入 user_profiles 表（不存在则插入，存在则更新）
            userRepository.updateProfile(userId, displayName, avatar)
            // 重新读取以获取最新昵称/头像（含默认值回退）并广播给在线客户端
            val updated = userRepository.findById(userId)?.toDto() ?: existing.toDto()
            WebSocketHub.broadcast(UsersChangedEvent(user = updated))
            Result.success(updated)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
