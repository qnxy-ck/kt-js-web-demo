package org.example.demo.backend.auth

import io.ktor.http.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import org.example.demo.api.auth.*

/**
 * 认证相关 HTTP 路由
 *
 * - `POST /api/auth/login`：登录并签发 token
 * - `POST /api/auth/register`：注册并自动登录（返回 token 与用户信息）
 */
fun Route.authRoutes(authService: AuthService) {
    route("/api/auth") {
        /**
         * 用户登录
         * POST /api/auth/login
         */
        post("/login") {
            // 登录：去除用户名首尾空白，密码原样传给业务层校验
            val request = call.receive<LoginRequest>()
            val result = authService.login(request.username.trim(), request.password)

            if (result.isSuccess) {
                call.respond(HttpStatusCode.OK, result.getOrThrow())
            } else {
                call.respond(
                    HttpStatusCode.Unauthorized,
                    mapOf("error" to result.exceptionOrNull()?.message)
                )
            }
        }

        /**
         * 用户注册
         * POST /api/auth/register
         */
        post("/register") {
            // 注册：先做基本非空校验，再交由 AuthService 做长度与唯一性校验
            val request = call.receive<LoginRequest>()
            if (request.username.isBlank() || request.password.isBlank()) {
                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "用户名或密码不能为空"))
                return@post
            }
            val result = authService.register(request.username.trim(), request.password)

            if (result.isSuccess) {
                call.respond(HttpStatusCode.Created, result.getOrThrow())
            } else {
                call.respond(
                    HttpStatusCode.BadRequest,
                    mapOf("error" to result.exceptionOrNull()?.message)
                )
            }
        }
    }
}
