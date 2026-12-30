package org.example.demo.backend.user

import io.ktor.http.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import org.example.demo.api.user.*
import org.example.demo.backend.auth.authenticatedUserId

/**
 * 用户相关 HTTP 路由
 *
 * - `GET /api/users`：获取全部用户（好友列表）
 * - `GET /api/users/me`：获取当前登录用户资料
 * - `PUT /api/users/me`：修改当前登录用户昵称与头像
 *
 * 所有接口均要求请求头携带有效 Bearer token，否则返回 401。
 */
fun Route.userRoutes(userService: UserService) {
    route("/api/users") {
        /**
         * 获取所有用户（好友列表）
         * GET /api/users
         */
        get {
            call.authenticatedUserId()
                ?: return@get call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "未登录或登录已过期"))
            call.respond(userService.listUsers())
        }

        /**
         * 获取当前登录用户个人资料
         * GET /api/users/me （Header: Authorization: Bearer <token>）
         */
        get("/me") {
            val userId = call.authenticatedUserId()
                ?: return@get call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "未登录或登录已过期"))
            val profile = userService.getProfile(userId)
                ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "用户不存在"))
            call.respond(profile)
        }

        /**
         * 更新当前登录用户个人资料（昵称、头像）
         * PUT /api/users/me （Header: Authorization: Bearer <token>）
         */
        put("/me") {
            val userId = call.authenticatedUserId()
                ?: return@put call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "未登录或登录已过期"))
            val request = call.receive<UpdateProfileRequest>()
            val result = userService.updateProfile(userId, request.displayName, request.avatar)
            if (result.isSuccess) {
                call.respond(HttpStatusCode.OK, result.getOrThrow())
            } else {
                call.respond(
                    HttpStatusCode.BadRequest,
                    mapOf("error" to result.exceptionOrNull()?.message)
                )
            }
        }
    }
}
