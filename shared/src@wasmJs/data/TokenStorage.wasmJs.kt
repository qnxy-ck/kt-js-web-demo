package org.example.demo.data

import kotlinx.browser.window

/**
 * Web 端（WasmJS）登录令牌持久化实现
 *
 * 使用浏览器 localStorage 保存 token，刷新页面或重新打开标签页后仍可恢复登录态。
 * 所有访问都包在 runCatching 中，避免浏览器禁用存储或隐私模式导致应用崩溃。
 */

/** localStorage 中保存 token 的键名 */
private const val TOKEN_KEY = "kt_js_web_demo_auth_token"

/**
 * 从 localStorage 读取登录令牌
 * @return 保存的 token，不存在、为空或读取异常时返回 null
 */
actual fun loadSavedToken(): String? {
    return runCatching {
        window.localStorage.getItem(TOKEN_KEY)
    }.getOrNull()?.takeIf { it.isNotBlank() }
}

/**
 * 将登录令牌写入或移出 localStorage
 * @param token 新的 token；传入 null 或空白字符串表示清除已保存的令牌
 */
actual fun saveToken(token: String?) {
    try {
        if (token.isNullOrBlank()) {
            // 退出登录 / 会话失效时清除浏览器本地 token
            window.localStorage.removeItem(TOKEN_KEY)
        } else {
            // 登录或注册成功后保存 token，刷新网页时自动恢复会话
            window.localStorage.setItem(TOKEN_KEY, token)
        }
    } catch (_: Exception) {
        // 浏览器禁用存储或隐私模式导致访问失败时忽略，避免影响登录/退出流程
    }
}
