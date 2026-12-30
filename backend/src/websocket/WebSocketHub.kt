package org.example.demo.backend.websocket

import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.close
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import org.example.demo.api.websocket.SessionInvalidatedEvent
import org.example.demo.api.websocket.WsEvent
import java.util.concurrent.ConcurrentHashMap

/**
 * 在线 WebSocket 连接管理：按用户 ID 保存会话，支持定向推送、踢下线与全局广播
 *
 * 服务端通过该中心向客户端实时推送：
 * - 新消息（MessageCreatedEvent）
 * - 聊天列表变更（ChatsChangedEvent）
 * - 用户/个人资料变更（UsersChangedEvent）
 * - 会话失效强制下线（SessionInvalidatedEvent）
 */
object WebSocketHub {
    /** 序列化 WebSocket 事件使用的 JSON 配置（输出默认字段） */
    private val json = Json { encodeDefaults = true }

    /** userId -> 该用户当前在线的所有 WebSocket 会话集合（并发安全） */
    private val sessions = ConcurrentHashMap<String, MutableSet<WebSocketSession>>()

    /**
     * 注册用户连接
     * @param userId 已通过 token 校验的用户 ID
     * @param session 当前 WebSocket 会话
     */
    fun register(userId: String, session: WebSocketSession) {
        sessions.computeIfAbsent(userId) { ConcurrentHashMap.newKeySet() }.add(session)
    }

    /**
     * 移除已断开的连接；该用户没有其他连接时同时清理其集合条目
     */
    fun unregister(userId: String, session: WebSocketSession) {
        sessions[userId]?.let { set ->
            set.remove(session)
            if (set.isEmpty()) sessions.remove(userId)
        }
    }

    /**
     * 向指定用户集合推送事件（同一用户多连接会全部收到）
     * @param userIds 目标用户 ID 列表
     * @param event 要推送的事件对象
     */
    suspend fun sendToUsers(userIds: Collection<String>, event: WsEvent) {
        val text = json.encodeToString(event)
        // 展开所有目标用户当前在线的会话
        val targets = userIds.distinct().flatMap { sessions[it]?.toList().orEmpty() }
        targets.forEach { session ->
            try {
                session.send(Frame.Text(text))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 忽略已断开连接的发送失败，避免影响其他用户推送
            }
        }
    }

    /**
     * 强制下线指定用户的所有连接（单设备登录时踢掉旧设备）
     *
     * 先从在线表移除，再向连接发送 [SessionInvalidatedEvent] 并主动关闭连接。
     * @param userId 被踢下线的用户 ID
     */
    suspend fun kickUser(userId: String) {
        val targets = sessions.remove(userId)?.toList().orEmpty()
        val event: WsEvent = SessionInvalidatedEvent()
        val text = json.encodeToString(event)
        targets.forEach { session ->
            try {
                session.send(Frame.Text(text))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 连接已断开时忽略
            }
            try {
                session.close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Logged in on another device"))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 关闭失败时忽略
            }
        }
    }

    /**
     * 向所有在线用户广播事件（如新用户注册、用户资料更新）
     */
    suspend fun broadcast(event: WsEvent) {
        val text = json.encodeToString(event)
        val targets = sessions.values.flatMap { it.toList() }
        targets.forEach { session ->
            try {
                session.send(Frame.Text(text))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 忽略已断开连接
            }
        }
    }
}
