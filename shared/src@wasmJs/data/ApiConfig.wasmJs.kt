package org.example.demo.data

import kotlinx.browser.window

/**
 * Web 端（WasmJS）默认后端地址
 *
 * - 生产/反向代理部署（页面通过 80/443 默认端口访问）：使用当前页面同源地址，
 *   `/api` 与 `/ws` 由 Nginx 反向代理到后端容器，无需额外暴露 8081 端口；
 * - 本地开发（页面通过 8080 等非默认端口访问）：使用当前页面主机名 + 8081 端口，
 *   这样通过内网 IP/域名访问页面时，浏览器会自动请求同一主机上的后端服务。
 */
@Suppress("HttpUrlsUsage")
actual fun defaultApiBaseUrl(): String {
    // 取当前页面主机名（例如局域网 IP 192.168.x.x），为空时回退 localhost
    val host = window.location.hostname.takeIf { it.isNotBlank() } ?: "localhost"
    val port = window.location.port
    // 页面本身运行在 80/443 默认端口（或协议默认端口）时走同源反向代理
    if (port.isEmpty() || port == "80" || port == "443") {
        val protocol = window.location.protocol.takeIf { it == "https:" } ?: "http:"
        return "$protocol//$host"
    }
    // 本地开发端口（如 8080）：后端固定监听 8081 端口
    return "http://$host:8081"
}
