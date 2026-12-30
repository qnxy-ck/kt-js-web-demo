package org.example.demo.backend.auth

import java.security.MessageDigest
import kotlin.time.Clock
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * 简单的 HMAC-SHA256 签名令牌服务
 *
 * 令牌格式：`base64url(userId:expireAt).signature`
 * - payload 部分携带用户 ID 与过期时间戳（毫秒）
 * - signature 部分使用服务端密钥对 payload 做 HMAC-SHA256 签名，防止客户端伪造
 * - 不依赖额外 JWT 库，实现轻量；过期时间默认 7 天
 * - 除签名与过期校验外，还会校验 [SessionManager] 中的单设备活跃会话
 */
object TokenService {
    /** 签名密钥：优先读取环境变量 APP_SECRET，未配置时使用演示用默认值 */
    private val secret: ByteArray =
        (System.getenv("APP_SECRET") ?: "kt-js-web-demo-secret").toByteArray(Charsets.UTF_8)

    /** 令牌有效期：7 天（毫秒） */
    private const val TTL_MS = 7L * 24 * 60 * 60 * 1000

    /** URL 安全的 Base64 编解码器（无填充），可安全放入查询参数（WebSocket token） */
    private val encoder: Base64.Encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder: Base64.Decoder = Base64.getUrlDecoder()

    /**
     * 为指定用户签发令牌
     * @param userId 用户唯一 ID
     * @return 带签名的令牌字符串
     */
    fun create(userId: String): String {
        val expireAt = Clock.System.now().toEpochMilliseconds() + TTL_MS
        // payload = base64url(userId:expireAt)
        val payload = encoder.encodeToString("$userId:$expireAt".toByteArray(Charsets.UTF_8))
        return "$payload.${sign(payload)}"
    }

    /**
     * 校验令牌并返回用户 ID，无效时返回 null
     *
     * 校验顺序：格式 → 签名 → 解码 → 过期时间 → 单设备活跃会话。
     * @param token 客户端传入的令牌
     * @return 校验通过时返回对应用户 ID，否则返回 null
     */
    fun verify(token: String): String? {
        // 必须由 payload 与 signature 两段组成
        val parts = token.split(".")
        if (parts.size != 2) return null
        val payload = parts[0]
        val signature = parts[1]
        val expected = sign(payload)
        // 常量时间比较签名，避免时序攻击
        if (!MessageDigest.isEqual(signature.toByteArray(), expected.toByteArray())) return null

        // 解码 payload：userId:expireAt
        val decoded = runCatching {
            String(decoder.decode(payload), Charsets.UTF_8)
        }.getOrNull() ?: return null

        val userId = decoded.substringBefore(':', "")
        val expireAt = decoded.substringAfter(':', "").toLongOrNull() ?: return null
        if (userId.isBlank() || expireAt < Clock.System.now().toEpochMilliseconds()) return null
        // 单设备登录校验：令牌必须与当前激活会话一致（其他设备重新登录后旧 token 失效）
        if (!SessionManager.isValid(userId, token)) return null
        return userId
    }

    /**
     * 使用 HMAC-SHA256 对 payload 计算签名
     * @param payload base64url 编码后的载荷字符串
     * @return base64url 编码后的签名字符串
     */
    private fun sign(payload: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret, "HmacSHA256"))
        return encoder.encodeToString(mac.doFinal(payload.toByteArray(Charsets.UTF_8)))
    }
}
