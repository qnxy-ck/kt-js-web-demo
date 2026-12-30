package org.example.demo.data

import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.CancellationException

/**
 * 统一的异常转用户提示
 *
 * JVM（OkHttp）与 WasmJS（fetch）底层抛出的网络异常类型和文案不同，
 * 这里统一映射为可直接展示给用户的中文提示，避免界面出现晦涩的英文堆栈信息。
 *
 * @param fallback 未匹配到具体异常类型时使用的默认提示文案
 * @return 适合直接显示在界面上的错误提示
 */
fun Throwable.toUserMessage(fallback: String = "请求失败"): String {
    // 协程取消不是业务错误，直接返回原信息供上层判断
    if (this is CancellationException) return message ?: fallback
    // 业务层 ApiException：优先使用服务端返回的错误描述
    if (this is ApiException) return message?.takeIf { it.isNotBlank() } ?: fallback
    // Ktor 请求超时异常：提示用户检查后端服务或稍后重试
    if (this is HttpRequestTimeoutException) return "请求超时，请确认后端服务正常运行或稍后重试"

    // 不同平台底层异常文案不同，按关键字识别常见网络不可用情况
    val text = message.orEmpty()
    val lower = text.lowercase()
    val networkKeywords = listOf(
        "fetch",
        "connect",
        "refused",
        "unreachable",
        "unknown host",
        "resolve",
        "network",
        "offline",
        "socket",
        "err_connection",
        "no route",
        "failed to connect"
    )
    return when {
        // 超时文案归一化为统一中文提示
        lower.contains("timeout") || lower.contains("timed out") ->
            "请求超时，请确认后端服务正常运行或稍后重试"
        // 命中网络连接类关键字：提示后端服务可能未启动
        networkKeywords.any { lower.contains(it) } ->
            "无法连接服务器，请确认后端服务已启动"
        // 其他有文案的异常直接展示，无文案则使用默认提示
        text.isNotBlank() -> text
        else -> fallback
    }
}
