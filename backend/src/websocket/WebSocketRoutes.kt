package org.example.demo.backend.websocket

import io.ktor.server.request.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import org.example.demo.backend.auth.TokenService

/**
 * WebSocket 实时推送路由
 *
 * 端点：`/ws?token=<token>`
 * WebSocket 无法自定义请求头，因此 token 放在查询参数中；
 * 握手前校验签名与单设备活跃会话，通过后注册到 [WebSocketHub]。
 */
fun Route.webSocketRoutes() {
    webSocket("/ws") {
        val token = call.request.queryParameters["token"]
        val userId = token?.let { TokenService.verify(it) }
        if (userId == null) {
            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Invalid token"))
            return@webSocket
        }
        WebSocketHub.register(userId, this)
        try {
            // 仅接收客户端控制帧，保持连接直到客户端关闭或网络断开
            for (frame in incoming) {
                if (frame is Frame.Close) break
            }
        } finally {
            // 连接结束时清理在线会话映射
            WebSocketHub.unregister(userId, this)
        }
    }
}
