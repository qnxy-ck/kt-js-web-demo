package org.example.demo.api.auth

import org.example.demo.api.user.UserDto

import kotlinx.serialization.Serializable

/**
 * 认证相关的共享 DTO（客户端与服务端共用）
 */

/**
 * 登录/注册请求体
 *
 * 对应接口：`POST /api/auth/login` 与 `POST /api/auth/register`
 *
 * @property username 登录用户名
 * @property password 明文密码（仅在传输层使用，服务端会加盐哈希后存储）
 */
@Serializable
data class LoginRequest(
    val username: String,
    val password: String
)

/**
 * 登录/注册响应体
 *
 * @property token HMAC 签名令牌，客户端后续请求放在 `Authorization: Bearer <token>` 头中，
 *                Web 客户端还会持久化到 localStorage 以支持刷新后恢复登录
 * @property user 当前登录用户信息（含昵称与头像）
 */
@Serializable
data class LoginResponse(
    val token: String,
    val user: UserDto
)
