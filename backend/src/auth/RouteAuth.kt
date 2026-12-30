package org.example.demo.backend.auth

import io.ktor.http.HttpHeaders
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.*

/**
 * 从请求头 `Authorization: Bearer <token>` 中解析并校验当前用户 ID
 *
 * 校验内容包括：头部格式、HMAC 签名、过期时间以及单设备活跃会话；
 * 任一环节失败都返回 null，由路由层统一响应 401。
 */
internal fun ApplicationCall.authenticatedUserId(): String? {
    val header = request.headers[HttpHeaders.Authorization] ?: return null
    if (!header.startsWith("Bearer ")) return null
    val token = header.removePrefix("Bearer ").trim()
    return TokenService.verify(token)
}
