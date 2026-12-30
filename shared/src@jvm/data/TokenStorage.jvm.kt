package org.example.demo.data

import java.util.prefs.Preferences

/**
 * 桌面端（JVM）登录令牌持久化实现
 *
 * 使用 JDK 自带的 [Preferences] 将 token 写入当前用户的应用偏好节点，
 * 这样桌面端重启后也可以自动恢复登录状态；不依赖任何第三方存储库。
 */

/** Preferences 中保存 token 的键名 */
private const val TOKEN_KEY = "auth_token"

/**
 * 当前应用的 Preferences 节点（懒加载，避免类初始化阶段访问文件系统）
 * 节点路径对应当前用户，不同操作系统会映射到各自的标准偏好存储位置
 */
private val prefs: Preferences by lazy {
    Preferences.userRoot().node("org/example/demo/kt_js_web_demo")
}

/**
 * 读取本地保存的登录令牌
 * @return 保存的 token，不存在、为空或读取异常时返回 null
 */
actual fun loadSavedToken(): String? {
    return runCatching {
        prefs.get(TOKEN_KEY, null)
    }.getOrNull()?.takeIf { it.isNotBlank() }
}

/**
 * 保存或清除本地登录令牌
 * @param token 新的 token；传入 null 或空白字符串表示清除已保存的令牌
 */
actual fun saveToken(token: String?) {
    try {
        if (token.isNullOrBlank()) {
            // 退出登录 / 会话失效时删除持久化 token
            prefs.remove(TOKEN_KEY)
        } else {
            // 登录或注册成功后持久化 token，供下次启动恢复会话
            prefs.put(TOKEN_KEY, token)
        }
    } catch (_: Exception) {
        // 本地偏好存储不可用或写入失败时忽略，避免影响登录/退出流程
    }
}
