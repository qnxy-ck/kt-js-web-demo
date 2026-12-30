package org.example.demo.backend.auth

import org.example.demo.api.auth.*
import org.example.demo.api.user.*
import org.example.demo.api.websocket.*
import org.example.demo.backend.user.UserRepository
import org.example.demo.backend.user.toDto
import org.example.demo.backend.websocket.WebSocketHub

/**
 * 认证服务
 *
 * 提供用户登录与注册业务逻辑：
 * - 登录成功后签发 HMAC token 并激活单设备会话，旧设备会被踢下线
 * - 注册成功后自动登录并通过 WebSocket 广播新用户事件
 * - 个人资料查询与修改由 user 模块的 UserService 负责
 */
class AuthService {
    /** 用户数据仓库（用户表 + 用户资料表） */
    private val userRepository = UserRepository()

    /**
     * 用户登录
     * @param username 用户名
     * @param password 密码
     * @return Result 包含令牌和用户信息
     */
    suspend fun login(username: String, password: String): Result<LoginResponse> {
        return try {
            // 按登录名查找用户；账号不存在与密码错误都返回明确提示
            val user = userRepository.findByUsername(username)
                ?: return Result.failure(Exception("用户不存在"))

            // 校验密码（兼容历史明文，哈希格式使用加盐 SHA-256 常量时间比较）
            if (!PasswordHasher.verify(user.password, password)) {
                return Result.failure(Exception("密码错误"))
            }

            // 历史明文密码在登录成功后自动升级为哈希存储
            if (!PasswordHasher.isHashed(user.password)) {
                userRepository.updatePassword(user.id, PasswordHasher.hash(password))
            }

            // 签发新 token 并覆盖单设备活跃会话
            val token = TokenService.create(user.id)
            val previousToken = SessionManager.activate(user.id, token)
            if (previousToken != null) {
                // 旧设备登录失效：通知并关闭旧 WebSocket 连接
                WebSocketHub.kickUser(user.id)
            }
            val userDto = user.toDto()

            Result.success(LoginResponse(token, userDto))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 用户注册
     * @param username 用户名
     * @param password 密码
     * @return Result 包含令牌和用户信息
     */
    suspend fun register(username: String, password: String): Result<LoginResponse> {
        return try {
            // 基础参数校验：非空、登录名 3~20 位、密码至少 3 位
            if (username.isBlank() || password.isBlank()) {
                return Result.failure(Exception("用户名或密码不能为空"))
            }
            if (username.length < 3 || username.length > 20) {
                return Result.failure(Exception("用户名长度需为 3~20 个字符"))
            }
            if (password.length < 3) {
                return Result.failure(Exception("密码至少 3 位"))
            }

            // 登录名唯一性检查
            val existingUser = userRepository.findByUsername(username)
            if (existingUser != null) {
                return Result.failure(Exception("用户已存在"))
            }

            // 创建用户（密码加盐哈希），默认昵称为用户名、头像为用户名首字符
            val user = userRepository.create(username, PasswordHasher.hash(password))
            // 注册即自动登录：签发 token 并激活会话
            val token = TokenService.create(user.id)
            SessionManager.activate(user.id, token)
            val userDto = user.toDto()
            // 广播用户变更事件，其他在线客户端的好友列表可立即看到新用户
            WebSocketHub.broadcast(UsersChangedEvent(user = userDto))

            Result.success(LoginResponse(token, userDto))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
