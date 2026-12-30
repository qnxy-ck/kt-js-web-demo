package org.example.demo.data

/**
 * 桌面端（JVM）默认后端地址
 * 桌面应用直接运行在本机，默认连接本机 8081 端口的后端服务
 */
actual fun defaultApiBaseUrl(): String = "http://localhost:8081"
