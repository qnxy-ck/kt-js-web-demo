package org.example.demo.data

import kotlinx.browser.window

/**
 * Web 端设备标识：根据浏览器 User-Agent 判断移动端/Web 端及操作系统
 */
actual fun currentDeviceName(): String {
    // 通过浏览器 User-Agent 粗略识别操作系统和移动端/桌面 Web 端
    val ua = window.navigator.userAgent
    val osName = when {
        ua.contains("iPhone", ignoreCase = true) || ua.contains("iPad", ignoreCase = true) -> "iOS"
        ua.contains("Android", ignoreCase = true) -> "Android"
        ua.contains("Mac", ignoreCase = true) -> "macOS"
        ua.contains("Windows", ignoreCase = true) -> "Windows"
        ua.contains("Linux", ignoreCase = true) -> "Linux"
        else -> "浏览器"
    }
    val isMobile = ua.contains("Mobile", ignoreCase = true) ||
        ua.contains("Android", ignoreCase = true) ||
        ua.contains("iPhone", ignoreCase = true)
    return (if (isMobile) "移动端" else "Web 端") + " · " + osName
}
