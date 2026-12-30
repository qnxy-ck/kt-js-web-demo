package org.example.demo.backend.routes

import io.ktor.server.application.*
import io.ktor.server.routing.*
import org.example.demo.backend.auth.AuthService
import org.example.demo.backend.auth.authRoutes
import org.example.demo.backend.chat.ChatService
import org.example.demo.backend.chat.chatRoutes
import org.example.demo.backend.user.UserService
import org.example.demo.backend.user.userRoutes
import org.example.demo.backend.websocket.webSocketRoutes

/**
 * Ktor 路由总装配
 *
 * 按功能域拆分到各自模块：
 * - auth：登录、注册（`/api/auth`）
 * - user：用户列表与个人资料（`/api/users`）
 * - chat/message：会话与消息（`/api/chats`）
 * - websocket：实时事件通道（`/ws`）
 */
fun Application.configureRouting() {
    // 服务层实例在路由配置期间创建一次，供所有请求复用（内部持有的 Repository 无状态）
    val authService = AuthService()
    val userService = UserService()
    val chatService = ChatService()

    routing {
        authRoutes(authService)
        userRoutes(userService)
        chatRoutes(chatService)
        webSocketRoutes()
    }
}
