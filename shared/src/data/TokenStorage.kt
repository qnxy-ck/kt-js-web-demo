package org.example.demo.data

/**
 * 登录令牌本地持久化（平台无关接口）
 *
 * - Web 端（WasmJS）：使用浏览器 localStorage
 * - 桌面端（JVM）：使用 JDK Preferences
 *
 * 用于在刷新网页 / 重启应用后恢复登录状态；具体实现分别位于
 * `src@wasmJs/TokenStorage.wasmJs.kt` 与 `src@jvm/TokenStorage.jvm.kt`。
 */

/**
 * 读取本地已保存的登录令牌
 * @return 保存的 token；不存在、为空或读取失败时返回 null
 */
expect fun loadSavedToken(): String?

/**
 * 保存或清除本地登录令牌
 * @param token 新的 token；传入 null 或空白字符串表示清除本地保存的 token
 */
expect fun saveToken(token: String?)
