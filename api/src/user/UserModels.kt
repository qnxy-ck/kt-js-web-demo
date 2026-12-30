package org.example.demo.api.user

import kotlin.time.Instant
import kotlinx.serialization.Serializable

/**
 * 用户相关的共享 DTO（客户端与服务端共用）
 *
 * 放在 api 模块可保证协议定义唯一，不引入 UI 或数据库依赖。
 */

/**
 * 用户信息
 *
 * @property id 用户唯一 ID（UUID）
 * @property username 登录用户名（唯一，不可修改）
 * @property createdAt 注册时间（UTC 时间点，序列化为 ISO-8601 字符串）
 * @property displayName 昵称（显示名称），为空时客户端回退到 [username]
 * @property avatar 头像（emoji 或短字符），为空时客户端回退到昵称首字符
 */
@Serializable
data class UserDto(
    val id: String,
    val username: String,
    val createdAt: Instant,
    /** 昵称（显示名称），为空时客户端回退到 username */
    val displayName: String = "",
    /** 头像（emoji 或字符），为空时客户端回退到昵称首字符 */
    val avatar: String = ""
)

/**
 * 更新个人资料请求体
 *
 * 对应接口：`PUT /api/users/me`
 *
 * @property displayName 新昵称（去除空白后 1~20 个字符）
 * @property avatar 头像（emoji 或短字符；空字符串表示使用昵称首字符作为默认头像）
 */
@Serializable
data class UpdateProfileRequest(
    val displayName: String,
    val avatar: String = ""
)
