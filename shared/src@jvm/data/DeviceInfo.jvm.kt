package org.example.demo.data

/**
 * 桌面端设备标识：桌面端 · 操作系统
 */
actual fun currentDeviceName(): String {
    // 读取 JVM 系统属性 os.name 并归一化为常见操作系统名称
    val osRaw = System.getProperty("os.name").orEmpty()
    val osName = when {
        osRaw.contains("Mac", ignoreCase = true) -> "macOS"
        osRaw.contains("Win", ignoreCase = true) -> "Windows"
        osRaw.contains("Linux", ignoreCase = true) -> "Linux"
        osRaw.isNotBlank() -> osRaw
        else -> "未知系统"
    }
    return "桌面端 · $osName"
}
