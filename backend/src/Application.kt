/*
 * Ktor 后端应用入口
 * 主要功能：
 * 1. 配置 Ktor 服务器
 * 2. 初始化数据库
 * 3. 配置路由
 */
package org.example.demo.backend

import io.ktor.server.application.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.server.request.path
import io.ktor.server.websocket.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.time.Duration.Companion.milliseconds
import kotlin.random.Random
import org.example.demo.backend.database.DatabaseFactory
import org.example.demo.backend.routes.*

/**
 * 后端进程入口
 *
 * 通过 Ktor 的 [EngineMain] 读取 resources/application.yaml 中的端口、模块等配置，
 * 默认监听 0.0.0.0:8081（便于局域网内其他设备访问）。
 */
fun main(args: Array<String>) {
    EngineMain.main(args)
}

/**
 * Ktor 应用模块：安装插件、初始化数据库并注册全部路由
 *
 * 由 application.yaml 中的 `application.modules` 配置触发执行。
 */
fun Application.module() {
    // 安装 ContentNegotiation 插件
    install(ContentNegotiation) {
        json()
    }
    
    // 安装 CORS 插件：允许 Web 端（开发时不同端口/局域网 IP）跨域调用后端接口
    install(CORS) {
        // 演示项目放开任意来源，生产环境应限制具体域名
        anyHost()
        // 放行预检请求及个人资料修改等接口所需的 HTTP 方法
        allowMethod(io.ktor.http.HttpMethod.Options)
        allowMethod(io.ktor.http.HttpMethod.Put)
        allowMethod(io.ktor.http.HttpMethod.Patch)
        allowMethod(io.ktor.http.HttpMethod.Delete)
        // 放行 JSON 请求体和 Bearer 鉴权头
        allowHeader(io.ktor.http.HttpHeaders.ContentType)
        allowHeader(io.ktor.http.HttpHeaders.Authorization)
    }
    
    // 模拟真实网络延迟：所有 /api/* 接口随机等待 200~800ms（可用环境变量调整）
    // 目的是让客户端所有加载动画都能被真实看到，而不是瞬间返回
    install(createApplicationPlugin("SimulatedLatency") {
        onCall { call ->
            if (call.request.path().startsWith("/api/")) {
                // 通过环境变量 API_DELAY_MIN_MS / API_DELAY_MAX_MS 可调延迟区间
                val minDelay = System.getenv("API_DELAY_MIN_MS")?.toLongOrNull() ?: 200L
                val maxDelay = System.getenv("API_DELAY_MAX_MS")?.toLongOrNull() ?: 800L
                if (maxDelay >= minDelay) {
                    delay(Random.nextLong(minDelay, maxDelay + 1).milliseconds)
                }
            }
        }
    })

    // 安装 WebSocket 插件：/ws 端点用于实时消息、用户变更与踢下线推送
    install(WebSockets)

    // 初始化数据库：建立 R2DBC 连接池（连接 MySQL/MariaDB）
    DatabaseFactory.init()
    // 启动时自动创建缺失的数据表（Users / UserProfiles / Chats / ChatMembers / Messages）
    runBlocking { DatabaseFactory.createTables() }

    // 配置路由：认证、用户/个人资料、聊天、消息与 WebSocket 端点
    configureRouting()
}