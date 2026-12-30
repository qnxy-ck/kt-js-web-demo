package org.example.demo.backend.chat

import io.ktor.http.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import org.example.demo.api.chat.*
import org.example.demo.api.message.*
import org.example.demo.backend.auth.authenticatedUserId

/**
 * 聊天与消息相关 HTTP 路由
 *
 * - `GET /api/chats`：获取当前用户会话列表
 * - `POST /api/chats`：创建群聊或私聊
 * - `GET /api/chats/{chatId}/messages`：读取聊天历史消息
 * - `POST /api/chats/{chatId}/messages`：发送消息
 *
 * 所有接口均要求请求头携带有效 Bearer token，否则返回 401。
 */
fun Route.chatRoutes(chatService: ChatService) {
    route("/api/chats") {
        /**
         * 获取当前用户的所有聊天
         * GET /api/chats （Header: Authorization: Bearer <token>）
         */
        get {
            val userId = call.authenticatedUserId()
                ?: return@get call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "未登录或登录已过期"))
            call.respond(chatService.getUserChats(userId))
        }

        /**
         * 创建新聊天（群聊或私聊）
         * POST /api/chats （Header: Authorization: Bearer <token>）
         */
        post {
            val userId = call.authenticatedUserId()
                ?: return@post call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "未登录或登录已过期"))
            // 根据类型分发：group 创建群聊，private 创建/复用私聊
            val request = call.receive<CreateChatRequest>()

            when (request.type.lowercase()) {
                "group" -> {
                    if (request.participantIds.isEmpty()) {
                        call.respond(HttpStatusCode.BadRequest, mapOf("error" to "群聊至少需要一个成员"))
                        return@post
                    }
                    val name = request.name?.trim().takeUnless { it.isNullOrBlank() } ?: "新群聊"
                    val chat = chatService.createGroup(name, userId, request.participantIds)
                    call.respond(HttpStatusCode.Created, chat)
                }
                "private" -> {
                    val otherId = request.participantIds.firstOrNull { it != userId }
                        ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "缺少私聊对象"))
                    val chat = chatService.createPrivateChat(userId, otherId)
                    call.respond(HttpStatusCode.Created, chat)
                }
                else -> call.respond(HttpStatusCode.BadRequest, mapOf("error" to "不支持的聊天类型"))
            }
        }

        /**
         * 获取聊天消息列表
         * GET /api/chats/{chatId}/messages （Header: Authorization: Bearer <token>）
         */
        get("/{chatId}/messages") {
            val chatId = call.parameters["chatId"]
                ?: return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "缺少聊天ID"))
            val userId = call.authenticatedUserId()
                ?: return@get call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "未登录或登录已过期"))
            val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: 50
            call.respond(chatService.getChatMessages(chatId, userId, limit))
        }

        /**
         * 群主解散群聊
         * DELETE /api/chats/{chatId} （Header: Authorization: Bearer <token>）
         */
        delete("/{chatId}") {
            val chatId = call.parameters["chatId"]
                ?: return@delete call.respond(HttpStatusCode.BadRequest, mapOf("error" to "缺少聊天ID"))
            val userId = call.authenticatedUserId()
                ?: return@delete call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "未登录或登录已过期"))
            val result = chatService.dissolveGroup(chatId, userId)
            if (result.isSuccess) {
                call.respond(HttpStatusCode.NoContent)
            } else {
                call.respond(HttpStatusCode.Forbidden, mapOf("error" to result.exceptionOrNull()?.message))
            }
        }

        /**
         * 群主修改群组信息（群名称）
         * PUT /api/chats/{chatId} （Header: Authorization: Bearer <token>）
         */
        put("/{chatId}") {
            val chatId = call.parameters["chatId"]
                ?: return@put call.respond(HttpStatusCode.BadRequest, mapOf("error" to "缺少聊天ID"))
            val userId = call.authenticatedUserId()
                ?: return@put call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "未登录或登录已过期"))
            val request = call.receive<UpdateGroupRequest>()
            val result = chatService.updateGroupInfo(chatId, userId, request.name, request.avatar)
            if (result.isSuccess) {
                call.respond(HttpStatusCode.OK, result.getOrThrow())
            } else {
                call.respond(HttpStatusCode.Forbidden, mapOf("error" to result.exceptionOrNull()?.message))
            }
        }

        /**
         * 群主邀请成员：向群聊添加新成员
         * POST /api/chats/{chatId}/members （Header: Authorization: Bearer <token>）
         */
        post("/{chatId}/members") {
            val chatId = call.parameters["chatId"]
                ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "缺少聊天ID"))
            val userId = call.authenticatedUserId()
                ?: return@post call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "未登录或登录已过期"))
            val request = call.receive<AddMembersRequest>()
            val result = chatService.addGroupMembers(chatId, userId, request.userIds)
            if (result.isSuccess) {
                call.respond(HttpStatusCode.OK, result.getOrThrow())
            } else {
                call.respond(HttpStatusCode.Forbidden, mapOf("error" to result.exceptionOrNull()?.message))
            }
        }

        /**
         * 群主踢人：将指定成员移出群聊
         * DELETE /api/chats/{chatId}/members/{memberId} （Header: Authorization: Bearer <token>）
         */
        delete("/{chatId}/members/{memberId}") {
            val chatId = call.parameters["chatId"]
                ?: return@delete call.respond(HttpStatusCode.BadRequest, mapOf("error" to "缺少聊天ID"))
            val memberId = call.parameters["memberId"]
                ?: return@delete call.respond(HttpStatusCode.BadRequest, mapOf("error" to "缺少成员ID"))
            val userId = call.authenticatedUserId()
                ?: return@delete call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "未登录或登录已过期"))
            val result = chatService.removeGroupMember(chatId, userId, memberId)
            if (result.isSuccess) {
                call.respond(HttpStatusCode.OK, result.getOrThrow())
            } else {
                call.respond(HttpStatusCode.Forbidden, mapOf("error" to result.exceptionOrNull()?.message))
            }
        }

        /**
         * 标记会话已读
         * POST /api/chats/{chatId}/read （Header: Authorization: Bearer <token>）
         */
        post("/{chatId}/read") {
            val chatId = call.parameters["chatId"]
                ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "缺少聊天ID"))
            val userId = call.authenticatedUserId()
                ?: return@post call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "未登录或登录已过期"))
            val ok = chatService.markChatRead(chatId, userId)
            if (ok) {
                call.respond(HttpStatusCode.NoContent)
            } else {
                call.respond(HttpStatusCode.Forbidden, mapOf("error" to "无权访问该会话"))
            }
        }

        /**
         * 发送消息
         * POST /api/chats/{chatId}/messages （Header: Authorization: Bearer <token>）
         */
        post("/{chatId}/messages") {
            val chatId = call.parameters["chatId"]
                ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "缺少聊天ID"))
            val userId = call.authenticatedUserId()
                ?: return@post call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "未登录或登录已过期"))
            val request = call.receive<SendMessageRequest>()

            // 禁止发送纯空白消息，入库前去除首尾空白
            if (request.content.isBlank()) {
                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "消息不能为空"))
                return@post
            }

            val message = chatService.sendMessage(chatId, userId, request.content.trim())
            call.respond(HttpStatusCode.Created, message)
        }
    }

    /**
     * 群组搜索与加入路由（按群组唯一 ID）
     * - GET /api/groups/{groupId}：搜索群组并返回群组预览
     * - POST /api/groups/{groupId}/join：直接加入群组
     */
    route("/api/groups") {
        get("/{groupId}") {
            val groupId = call.parameters["groupId"]
                ?: return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "缺少群组ID"))
            call.authenticatedUserId()
                ?: return@get call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "未登录或登录已过期"))
            val result = chatService.searchGroup(groupId)
            if (result.isSuccess) {
                call.respond(HttpStatusCode.OK, result.getOrThrow())
            } else {
                call.respond(HttpStatusCode.NotFound, mapOf("error" to result.exceptionOrNull()?.message))
            }
        }

        post("/{groupId}/join") {
            val groupId = call.parameters["groupId"]
                ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "缺少群组ID"))
            val userId = call.authenticatedUserId()
                ?: return@post call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "未登录或登录已过期"))
            val result = chatService.joinGroup(groupId, userId)
            if (result.isSuccess) {
                call.respond(HttpStatusCode.OK, result.getOrThrow())
            } else {
                call.respond(HttpStatusCode.BadRequest, mapOf("error" to result.exceptionOrNull()?.message))
            }
        }
    }

}
