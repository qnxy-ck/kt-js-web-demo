package org.example.demo.data

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.serialization.json.Json
import org.example.demo.api.common.ApiError
import org.example.demo.api.chat.AddMembersRequest
import org.example.demo.api.chat.ChatDto
import org.example.demo.api.chat.ChatType
import org.example.demo.api.chat.GroupPreviewDto
import org.example.demo.api.chat.UpdateGroupRequest
import org.example.demo.api.chat.CreateChatRequest
import org.example.demo.api.auth.LoginRequest
import org.example.demo.api.auth.LoginResponse
import org.example.demo.api.message.MessageDto
import org.example.demo.api.message.SendMessageRequest
import org.example.demo.api.user.UpdateProfileRequest
import org.example.demo.api.user.UserDto
import org.example.demo.api.websocket.WsEvent

/**
 * API 调用异常（message 为可直接展示给用户的错误信息）
 * @param statusCode HTTP 状态码（网络层异常时为 null）
 */
class ApiException(message: String, val statusCode: Int? = null) : Exception(message)

/**
 * Ktor HTTP / WebSocket 客户端封装
 *
 * - 默认后端地址由 [defaultApiBaseUrl] 提供（桌面端 localhost，Web 端当前页面主机名）
 * - 统一处理 JSON 序列化、超时、错误响应解析
 * - 登录/注册成功后自动保存 token，后续请求自动添加 Authorization 头
 */
class ApiClient(private val baseUrl: String = defaultApiBaseUrl()) {

    /** JSON 配置：忽略服务端新增字段，兼容宽松格式 */
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /** 底层 Ktor 客户端：统一配置 JSON 序列化、超时时间与 WebSocket 支持 */
    private val client = HttpClient {
        // JSON 内容协商：请求体自动序列化、响应体自动反序列化
        install(ContentNegotiation) {
            json(json)
        }
        // 超时配置：连接 5s，普通请求 10s，WebSocket 会话 10s
        install(HttpTimeout) {
            connectTimeoutMillis = 5_000
            requestTimeoutMillis = 10_000
            socketTimeoutMillis = 10_000
        }
        // 启用 WebSocket 客户端能力（/ws 实时事件通道）
        install(WebSockets)
    }

    /** 当前登录令牌（null 表示未登录），启动时自动从本地存储恢复 */
    var authToken: String? = loadSavedToken()
        private set

    /**
     * 清除登录令牌（退出登录时调用），同时清除本地持久化
     */
    fun clearToken() {
        authToken = null
        saveToken(null)
    }

    /**
     * 检查响应状态：成功则解析 body，失败则解析服务端 [ApiError] 并抛出 [ApiException]
     */
    private suspend inline fun <reified T> HttpResponse.bodyOrThrow(): T {
        // 2xx 响应：直接反序列化为目标 DTO
        if (status.isSuccess()) return body()
        // 非 2xx：尽量读取服务端统一错误体 {"error": "..."}，并把 HTTP 状态码带出供上层识别 401
        val errorMessage = runCatching { body<ApiError>().error }.getOrNull()
        throw ApiException(errorMessage ?: "请求失败（${status.value}）", status.value)
    }

    /**
     * 为请求添加 Authorization: Bearer <token> 头
     */
    private fun HttpRequestBuilder.authHeader() {
        val token = authToken ?: throw ApiException("未登录")
        header(HttpHeaders.Authorization, "Bearer $token")
    }

    /**
     * 用户登录
     * 成功后会保存返回的 token
     */
    suspend fun login(username: String, password: String): LoginResponse =
        client.post("$baseUrl/api/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(LoginRequest(username, password))
        }.bodyOrThrow<LoginResponse>().also {
            authToken = it.token
            saveToken(it.token)
        }

    /**
     * 用户注册
     * 成功后自动登录并保存 token
     */
    suspend fun register(username: String, password: String): LoginResponse =
        client.post("$baseUrl/api/auth/register") {
            contentType(ContentType.Application.Json)
            setBody(LoginRequest(username, password))
        }.bodyOrThrow<LoginResponse>().also {
            authToken = it.token
            saveToken(it.token)
        }

    /**
     * 获取所有用户（用于好友列表）
     */
    suspend fun getUsers(): List<UserDto> =
        client.get("$baseUrl/api/users") {
            authHeader()
        }.bodyOrThrow()

    /**
     * 获取当前登录用户个人资料
     */
    suspend fun getProfile(): UserDto =
        client.get("$baseUrl/api/users/me") {
            authHeader()
        }.bodyOrThrow()

    /**
     * 更新当前登录用户个人资料（昵称、头像）
     */
    suspend fun updateProfile(displayName: String, avatar: String): UserDto =
        client.put("$baseUrl/api/users/me") {
            authHeader()
            contentType(ContentType.Application.Json)
            setBody(UpdateProfileRequest(displayName, avatar))
        }.bodyOrThrow()

    /**
     * 获取当前用户的聊天列表
     */
    suspend fun getChats(): List<ChatDto> =
        client.get("$baseUrl/api/chats") {
            authHeader()
        }.bodyOrThrow()

    /**
     * 创建私聊或群聊
     * @param type 聊天类型枚举
     * @param name 群名称（私聊为 null）
     * @param participantIds 参与者用户ID列表
     */
    suspend fun createChat(
        type: ChatType,
        name: String?,
        participantIds: List<String>
    ): ChatDto =
        client.post("$baseUrl/api/chats") {
            authHeader()
            contentType(ContentType.Application.Json)
            setBody(CreateChatRequest(type, name, participantIds))
        }.bodyOrThrow()

    /**
     * 获取指定聊天的历史消息
     * @param chatId 聊天ID
     * @param limit 返回条数上限
     */
    suspend fun getMessages(chatId: String, limit: Int = 100): List<MessageDto> =
        client.get("$baseUrl/api/chats/$chatId/messages") {
            authHeader()
            parameter("limit", limit)
        }.bodyOrThrow()

    /**
     * 发送消息
     * @param chatId 聊天ID
     * @param content 消息内容
     */
    suspend fun sendMessage(chatId: String, content: String): MessageDto =
        client.post("$baseUrl/api/chats/$chatId/messages") {
            authHeader()
            contentType(ContentType.Application.Json)
            setBody(SendMessageRequest(content))
        }.bodyOrThrow()

    /**
     * 群主解散群聊
     * @param chatId 群聊ID
     */
    suspend fun dissolveGroup(chatId: String) {
        val response = client.delete("$baseUrl/api/chats/$chatId") {
            authHeader()
        }
        if (!response.status.isSuccess()) {
            val errorMessage = runCatching { response.body<ApiError>().error }.getOrNull()
            throw ApiException(errorMessage ?: "请求失败（${response.status.value}）", response.status.value)
        }
    }

    /**
     * 群主修改群组信息（群名称）
     * @param chatId 群聊ID
     * @param name 新群名称
     * @return 更新后的会话信息
     */
    suspend fun updateGroupInfo(chatId: String, name: String, avatar: String): ChatDto =
        client.put("$baseUrl/api/chats/$chatId") {
            authHeader()
            contentType(ContentType.Application.Json)
            setBody(UpdateGroupRequest(name = name, avatar = avatar))
        }.bodyOrThrow()

    /**
     * 通过群组唯一 ID 搜索群组
     * @param groupId 群组唯一 ID
     */
    suspend fun searchGroup(groupId: String): GroupPreviewDto =
        client.get("$baseUrl/api/groups/${groupId.trim()}") {
            authHeader()
        }.bodyOrThrow()

    /**
     * 通过群组唯一 ID 直接加入群聊
     * @param groupId 群组唯一 ID
     * @return 加入后的会话信息
     */
    suspend fun joinGroup(groupId: String): ChatDto =
        client.post("$baseUrl/api/groups/${groupId.trim()}/join") {
            authHeader()
        }.bodyOrThrow()

    /**
     * 群主邀请成员：向群聊添加新成员
     * @param chatId 群聊ID
     * @param userIds 待添加的用户ID列表
     * @return 更新后的会话信息
     */
    suspend fun addChatMembers(chatId: String, userIds: List<String>): ChatDto =
        client.post("$baseUrl/api/chats/$chatId/members") {
            authHeader()
            contentType(ContentType.Application.Json)
            setBody(AddMembersRequest(userIds))
        }.bodyOrThrow()

    /**
     * 群主踢人：将指定成员移出群聊
     * @param chatId 群聊ID
     * @param memberId 被移除成员的用户ID
     * @return 更新后的会话信息
     */
    suspend fun removeChatMember(chatId: String, memberId: String): ChatDto =
        client.delete("$baseUrl/api/chats/$chatId/members/$memberId") {
            authHeader()
        }.bodyOrThrow()

    /**
     * 标记指定会话已读（由服务端记录已读时间戳，用于刷新后恢复未读角标）
     * @param chatId 聊天ID
     */
    suspend fun markChatRead(chatId: String) {
        val response = client.post("$baseUrl/api/chats/$chatId/read") {
            authHeader()
        }
        if (!response.status.isSuccess()) {
            val errorMessage = runCatching { response.body<ApiError>().error }.getOrNull()
            throw ApiException(errorMessage ?: "请求失败（${response.status.value}）", response.status.value)
        }
    }

    /**
     * 建立 WebSocket 长连接并持续接收服务端推送事件
     *
     * 连接地址：ws://<host>/ws?token=<token>（WebSocket 无法自定义请求头，因此 token 放在查询参数）
     * 断线后由调用方（ChatState）负责重连。
     *
     * @param onEvent 收到解析后的 [WsEvent] 回调
     */
    @Suppress("HttpUrlsUsage")
    suspend fun connectEvents(onEvent: suspend (WsEvent) -> Unit) {
        val token = authToken ?: throw ApiException("未登录")
        val wsBase = baseUrl
            .replaceFirst("http://", "ws://")
            .replaceFirst("https://", "wss://")
        client.webSocket(urlString = "$wsBase/ws?token=$token") {
            for (frame in incoming) {
                if (frame is Frame.Text) {
                    val event = runCatching {
                        json.decodeFromString<WsEvent>(frame.readText())
                    }.getOrNull() ?: continue
                    onEvent(event)
                }
            }
        }
    }

    /**
     * 关闭底层客户端，释放连接资源
     */
    fun close() {
        client.close()
    }
}
