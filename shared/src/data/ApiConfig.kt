package org.example.demo.data

/**
 * 根据运行平台返回默认后端地址
 * - 桌面端：http://localhost:8081
 * - Web 端：使用当前页面主机名 + 8081，便于内网其他机器访问
 */
expect fun defaultApiBaseUrl(): String
