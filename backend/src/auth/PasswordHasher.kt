package org.example.demo.backend.auth

import java.security.MessageDigest
import java.util.UUID

/**
 * 密码哈希工具（SHA-256 + 随机盐）
 *
 * 存储格式固定为：`sha256:<salt>:<hex>`。
 * 使用随机盐避免相同密码产生相同哈希；同时兼容早期版本直接存储明文密码的历史数据。
 */
object PasswordHasher {
    /** 哈希格式前缀，用于区分已哈希密码与历史明文密码 */
    private const val PREFIX = "sha256:"

    /**
     * 对明文密码进行加盐 SHA-256 哈希
     * @param password 明文密码
     * @return `sha256:<uuid-salt>:<hex>` 格式的哈希字符串
     */
    fun hash(password: String): String {
        // 每次哈希生成独立 UUID 作为盐
        val salt = UUID.randomUUID().toString()
        return "$PREFIX$salt:${digest(salt, password)}"
    }

    /**
     * 校验明文密码是否与存储值匹配
     *
     * 如果存储值不是哈希格式（历史明文），则直接做明文比较；
     * 哈希格式按相同盐值重新计算摘要并使用常量时间比较，避免时序攻击。
     *
     * @param stored 数据库中保存的密码（明文或哈希）
     * @param password 用户输入的明文密码
     * @return true 表示密码正确
     */
    fun verify(stored: String, password: String): Boolean {
        if (!isHashed(stored)) {
            // 兼容历史明文数据（登录成功后 AuthService 会自动升级为哈希存储）
            return stored == password
        }
        // 解析 sha256:<salt>:<hash> 结构
        val rest = stored.removePrefix(PREFIX)
        val salt = rest.substringBefore(':')
        val hash = rest.substringAfter(':', "")
        if (salt.isEmpty() || hash.isEmpty()) return false
        // 使用相同盐值重新计算摘要，常量时间比较防止时序攻击
        val expected = digest(salt, password)
        return MessageDigest.isEqual(hash.toByteArray(), expected.toByteArray())
    }

    /**
     * 判断存储的密码字符串是否已经是加盐哈希格式
     */
    fun isHashed(stored: String): Boolean = stored.startsWith(PREFIX)

    /**
     * 计算 `salt + password` 的 SHA-256 十六进制摘要
     * @param salt 随机盐
     * @param password 明文密码
     */
    private fun digest(salt: String, password: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest((salt + password).toByteArray(Charsets.UTF_8))
        // 每个字节格式化为两位小写十六进制并拼接
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
