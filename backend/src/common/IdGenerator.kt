package org.example.demo.backend.common

import java.security.SecureRandom

/**
 * 短唯一 ID 生成器
 *
 * 用 10 位短 ID 替代过长的 36 位 UUID（例如 U7K3M9XQ2A），
 * 既保证唯一性与不可预测性，又便于在个人资料/群组详情中展示。
 * 字符集采用 Base32（去掉易混淆的 I、L、O、U）。
 */
object IdGenerator {
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ" // 32 个字符
    private val random = SecureRandom()

    /**
     * 生成带前缀的短唯一 ID
     * @param prefix 实体类型前缀：用户 U、会话 C、消息 M
     */
    fun newId(prefix: Char): String {
        val builder = StringBuilder(10)
        builder.append(prefix)
        repeat(9) {
            builder.append(ALPHABET[random.nextInt(ALPHABET.length)])
        }
        return builder.toString()
    }
}
