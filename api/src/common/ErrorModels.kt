package org.example.demo.api.common

import kotlinx.serialization.Serializable

/**
 * 错误响应相关的共享 DTO（客户端与服务端共用）
 */

/**
 * 服务端统一错误响应体
 *
 * 非 2xx 响应时服务端返回形如 `{"error": "错误描述"}` 的 JSON，
 * 客户端解析后转换为 ApiException 展示给用户。
 *
 * @property error 错误描述（客户端可直接展示给用户）
 */
@Serializable
data class ApiError(
    val error: String? = null
)
