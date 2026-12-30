package org.example.demo.backend.auth

import java.util.concurrent.ConcurrentHashMap

/**
 * 单设备登录会话管理
 *
 * 记录每个用户当前有效的令牌，实现同一账号只能在一台设备登录：
 * - 新登录调用 [activate] 覆盖旧令牌并返回旧令牌，便于踢掉旧设备
 * - 旧设备的后续 REST 请求经 [TokenService.verify] 校验时因会话不匹配返回 401
 * - 旧设备的 WebSocket 连接由 [WebSocketHub.kickUser] 通知并关闭
 *
 * 注意：当前实现保存在内存中，后端进程重启后所有会话会失效，需要重新登录。
 */
object SessionManager {
    /** userId -> 当前有效 token，使用并发 Map 支持多协程同时读写 */
    private val activeTokens = ConcurrentHashMap<String, String>()

    /**
     * 激活新令牌，返回之前存在的旧令牌（没有则返回 null）
     * @param userId 用户 ID
     * @param token 新签发的 token
     */
    fun activate(userId: String, token: String): String? {
        return activeTokens.put(userId, token)
    }

    /**
     * 校验令牌是否为该用户当前有效令牌
     * @param userId 用户 ID
     * @param token 待校验的 token
     */
    fun isValid(userId: String, token: String): Boolean {
        return activeTokens[userId] == token
    }

    /**
     * 清除指定用户的会话（如需要强制下线）
     * @param userId 用户 ID
     */
    fun clear(userId: String) {
        activeTokens.remove(userId)
    }
}
