/*
 * 文件：App.kt
 * 所属模块：shared（Compose Multiplatform 应用根入口）
 * 主要职责：
 * - 定义应用阶段 AppStage（未登录 Auth / 已登录 Chat），驱动登录区与聊天主页之间的切换；
 * - 管理登录态：启动时用本地令牌拉取资料恢复会话，登录/注册成功后进入聊天页；
 * - 编排「登录成功 / 会话恢复」进入聊天页时的卡片粒子汇聚过渡（复用 AuthScreenSwitcher.kt 的粒子引擎）；
 * - 统一处理登录/注册请求的 loading 防重入与错误文案，并处理退出登录、被顶下线提示。
 */
package org.example.demo

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.launch
import org.example.demo.api.auth.LoginResponse
import org.example.demo.auth.AUTH_CONVERGE_MS
import org.example.demo.auth.AuthScreenSwitcher
import org.example.demo.auth.BurstData
import org.example.demo.auth.CardParticleOverlay
import org.example.demo.auth.prepareBurst
import org.example.demo.chat.ChatScreen
import org.example.demo.data.ApiClient
import org.example.demo.data.User
import org.example.demo.data.toUser
import org.example.demo.data.toUserMessage
import org.example.demo.theme.AppTheme
import org.example.demo.theme.WeChatGreen
import org.jetbrains.compose.reload.DevelopmentEntryPoint
import kotlin.random.Random

/**
 * 应用阶段（用于驱动登录区与聊天主页之间的切换）。
 * 完全由 currentUser 是否为空推导（见 App 内 targetStage），自身不持有可变状态。
 */
private sealed interface AppStage {
    /** 未登录：登录/注册页（内部由 AuthScreenSwitcher 处理粒子切换） */
    data object Auth : AppStage

    /** 已登录：聊天主页，携带当前登录用户信息 User */
    data class Chat(val user: User) : AppStage
}

/**
 * 应用根组件
 *
 * 负责管理登录态：
 * - 启动时若本地保存了有效登录令牌，自动获取个人资料并恢复登录，直接进入聊天主页
 * - 未登录：展示登录/注册切换容器（AuthScreenSwitcher）
 * - 登录/注册成功：粒子从屏幕外飘入汇聚，随后淡入聊天主页
 * - 退出登录 / 被踢下线：清除本地令牌并返回登录区
 *
 * 状态流转说明：
 * - sessionChecked 初始为「本地无 token」；若存在 token 则先展示加载指示器并调用 getProfile() 校验，
 *   成功走 revealChat 粒子汇聚进入聊天页，失败（非协程取消异常）清除 token 回到登录页；
 * - 登录/注册请求统一由 handleAuthRequest 处理：loading 作为防重入守卫，成功后 revealChat，
 *   失败把异常转为用户可读文案写入 authError；
 * - revealChat 先把 currentUser 置为登录用户（聊天页在粒子下方以透明状态挂载），同时开启全屏粒子层，
 *   progress 从 0.5 线性推进到 1 后关闭粒子层；聊天页在汇聚尾段 0.84~1 淡入；
 * - onSessionInvalidated（被顶下线）与 onLogout（主动退出）都会清空 token 与 currentUser 并复位过渡状态，
 *   前者额外设置 kickedMessage 弹出下线提示框，后者清空提示。
 */
@Composable
@Preview
@DevelopmentEntryPoint
fun App() {
    // 统一包裹应用主题（提供 MaterialTheme 与 WeChatGreen 扩展色）
    AppTheme {
        // 与应用生命周期绑定的协程作用域：用于发起认证请求与驱动粒子过渡动画
        val scope = rememberCoroutineScope()
        // 全局唯一的 API 客户端实例，跨重组复用（内部维护 token、HTTP/WebSocket 连接）
        val api = remember { ApiClient() }
        // 当前登录用户；null 表示处于未登录阶段（AppStage.Auth）
        var currentUser by remember { mutableStateOf<User?>(null) }
        // 登录/注册请求进行中标志，用于禁用表单按钮并防止重复提交
        var loading by remember { mutableStateOf(false) }
        // 登录/注册失败时的错误文案，展示在表单中；发起新请求或切换页面时清空
        var authError by remember { mutableStateOf<String?>(null) }
        // 登录区当前展示登录页还是注册页：false=登录页（默认），true=注册页
        var showRegister by remember { mutableStateOf(false) }
        // 被其他设备顶下线时的提示文案；非空则显示 AlertDialog
        var kickedMessage by remember { mutableStateOf<String?>(null) }
        // 本地有令牌时先校验并恢复会话，期间显示加载页避免登录页闪现
        // 无本地 token 时初始即为 true，可直接进入登录页
        var sessionChecked by remember { mutableStateOf(api.authToken == null) }

        // 登录成功进入聊天页的粒子过渡状态
        // chatRevealing 控制是否绘制粒子层与拦截点击；chatProgress 为 0.5~1 的汇聚进度
        var chatRevealing by remember { mutableStateOf(false) }
        // 当前正在播放的聊天页粒子场
        var chatBurst by remember { mutableStateOf<BurstData?>(null) }
        // 登录页空闲时预生成的下一场聊天页粒子，登录成功时可立即取用避免卡顿
        var preparedChatBurst by remember { mutableStateOf<BurstData?>(null) }
        // 聊天页粒子种子计数器，参与 nextChatSeed 混合
        var chatSeedCounter by remember { mutableStateOf(0) }
        // 初始 1f 表示非过渡状态（内容完全不透明）；开始时 snapTo(0.5f)
        val chatProgress = remember { Animatable(1f) }
        // 根布局像素尺寸，用于给聊天页粒子层构造全屏 cardBounds
        var rootSize by remember { mutableStateOf(IntSize.Zero) }

        /** 生成聊天页粒子场的随机种子：64 位随机数与递增计数器乘以黄金比例常数后异或，保证每场不同 */
        fun nextChatSeed(): Int {
            // 计数器先自增，提供随机数之外的第二重熵源
            chatSeedCounter += 1
            // 混合后截断为 32 位交给 prepareBurst 作为伪随机流种子
            return (Random.nextLong() xor (chatSeedCounter.toLong() * 0x9E3779B9L)).toInt()
        }

        // 界面销毁时关闭 HTTP/WebSocket 客户端资源
        DisposableEffect(Unit) {
            onDispose { api.close() }
        }

        /**
         * 以粒子汇聚动画进入聊天页。
         *
         * 流程：取用（或降级现场生成）全屏粒子场 → 进度对齐到 0.5 → 打开粒子过渡层 →
         * 设置 currentUser 让聊天页在粒子下方挂载 → 启动线性动画到 1 后关闭粒子层。
         * 动画通过 scope.launch 在应用级作用域运行，不依赖调用方的协程生命周期。
         *
         * @param user 已通过登录/注册或本地 token 恢复得到的用户
         */
        suspend fun revealChat(user: User) {
            // 优先复用空闲时预生成的全屏粒子场；缺失时现场生成（cols=161、rows=121、rounded=false 表示全屏无圆角）
            val burst = preparedChatBurst ?: prepareBurst(
                seed = nextChatSeed(),
                cols = 161,
                rows = 121,
                rounded = false
            )
            // 用掉缓存后清空，后续空闲 effect 会重新预生成
            preparedChatBurst = null
            // 对齐到汇聚段起点 0.5，并先挂好粒子数据与过渡标记，保证首帧即可绘制
            chatProgress.snapTo(0.5f)
            chatBurst = burst
            chatRevealing = true
            // 设置用户后 targetStage 变为 Chat：聊天页立即以透明状态挂载，其透明度由 chatProgress 驱动
            currentUser = user
            // 在应用级协程作用域播放汇聚动画（1050ms 线性），结束后关闭粒子层并释放数据
            scope.launch {
                chatProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = AUTH_CONVERGE_MS, easing = LinearEasing)
                )
                chatRevealing = false
                chatBurst = null
            }
        }

        // 刷新网页 / 重启应用后：校验本地保存的 token 并恢复登录态
        LaunchedEffect(Unit) {
            // 仅当本地存在 token（sessionChecked 初始为 false）时才需要校验，且只执行一次
            if (!sessionChecked) {
                try {
                    // 用本地 token 请求个人资料，成功则按已登录用户走粒子过渡直接进入聊天主页
                    val profile = api.getProfile()
                    revealChat(profile.toUser())
                } catch (e: Throwable) {
                    // 协程取消必须原样抛出，不能当作登录失效处理，否则会破坏结构化并发
                    if (e is CancellationException) throw e
                    // 令牌失效（过期/被顶下线/服务端重启）：清除本地令牌并回到登录页
                    api.clearToken()
                } finally {
                    // 无论校验成功或失败都结束「会话检查中」状态，退出启动加载页
                    sessionChecked = true
                }
            }
        }

        /**
         * 统一处理登录/注册的异步请求
         * @param request 实际的 API 调用（login 或 register）
         */
        fun handleAuthRequest(request: suspend () -> LoginResponse) {
            // 防重入：已有请求在进行时直接忽略本次提交
            if (loading) return
            // 进入加载态并清空上一次错误提示
            loading = true
            authError = null
            // 在应用级作用域发起请求，避免表单重组/切换导致请求被意外取消
            scope.launch {
                try {
                    val response = request()
                    // 请求成功：把响应中的用户信息转换为 UI 层 User，并通过粒子汇聚过渡进入聊天页
                    revealChat(response.user.toUser())
                } catch (e: Throwable) {
                    // 协程取消原样抛出；其余异常转为用户可读错误文案（默认提示检查后端服务）
                    if (e is CancellationException) throw e
                    authError = e.toUserMessage("网络连接失败，请确认后端服务已启动")
                } finally {
                    // 请求结束（成功或失败）都退出加载态，恢复表单可交互
                    loading = false
                }
            }
        }

        // 由 currentUser 推导当前阶段：有用户为 Chat，否则为 Auth
        val targetStage: AppStage = currentUser?.let { AppStage.Chat(it) } ?: AppStage.Auth

        // 登录页空闲时预生成进入聊天页的粒子场，避免登录成功瞬间计算卡顿
        LaunchedEffect(targetStage, chatRevealing) {
            // 仅在会话检查完成、处于登录区、未在播放过渡且尚无缓存时预生成
            if (sessionChecked && targetStage is AppStage.Auth && !chatRevealing && preparedChatBurst == null) {
                // 延迟 1400ms，等待登录页开场粒子汇聚与表单入场动画结束，避免争抢主线程
                delay(1400.milliseconds)
                // 延迟期间状态可能已变化，再次确认缓存仍为空才生成
                if (preparedChatBurst == null) {
                    // 聊天页为全屏卡片：使用 161×121 网格（粒子数为原 72×54 的 5 倍）且不做圆角裁剪（rounded=false）
                    preparedChatBurst = prepareBurst(
                        seed = nextChatSeed(),
                        cols = 161,
                        rows = 121,
                        rounded = false
                    )
                }
            }
        }

        // 应用根容器：Surface 提供主题表面色，内层 Box 铺满并通过 onSizeChanged 记录像素尺寸
        Surface(modifier = Modifier) {
            Box(modifier = Modifier.fillMaxSize().onSizeChanged { rootSize = it }) {
                // 启动时会话校验尚未完成：展示居中的主题绿加载指示器，避免登录页一闪而过
                if (!sessionChecked) {
                    StartupLoadingScreen()
                } else {
                    // 登录成功/会话恢复时的全屏粒子汇聚层：先绘制在底层，
                    // 随后聊天页通过透明度淡入覆盖在上方，粒子被新页面逐渐遮住，过渡更自然
                    ChatRevealLayer(
                        visible = chatRevealing,
                        burst = chatBurst,
                        rootSize = rootSize,
                        progress = { chatProgress.value }
                    )
                    // 会话检查完成后按阶段渲染：未登录显示登录/注册切换容器，已登录显示聊天主页
                    when (targetStage) {
                        AppStage.Auth -> AuthStageContent(
                            showRegister = showRegister,
                            loading = loading,
                            serverError = authError,
                            onLogin = { username, password ->
                                handleAuthRequest { api.login(username, password) }
                            },
                            onRegister = { username, password ->
                                handleAuthRequest { api.register(username, password) }
                            },
                            onNavigateToRegister = {
                                authError = null
                                showRegister = true
                            },
                            onNavigateToLogin = {
                                authError = null
                                showRegister = false
                            }
                        )
                        is AppStage.Chat -> ChatStageContent(
                            // 用 graphicsLayer 控制整体透明度：在 layer 阶段直接读取粒子进度，
                            // 避免每帧触发 App 重组导致 ChatScreen 频繁重组和粒子卡顿
                            user = targetStage.user,
                            api = api,
                            chatRevealing = chatRevealing,
                            progress = { chatProgress.value },
                            // 被其他设备顶下线（会话失效）：清 token、退回登录页并弹出明确提示
                            onSessionInvalidated = {
                                api.clearToken()
                                currentUser = null
                                chatRevealing = false
                                chatBurst = null
                                showRegister = false
                                authError = null
                                kickedMessage = "账号已在其他设备登录，当前设备已下线"
                            },
                            // 主动退出登录：清 token、退回登录页，且不显示下线提示
                            onLogout = {
                                api.clearToken()
                                currentUser = null
                                chatRevealing = false
                                chatBurst = null
                                authError = null
                                showRegister = false
                                kickedMessage = null
                            },
                            onProfileUpdated = { currentUser = it }
                        )
                    }
                    // 过渡期间拦截点击，避免误触尚未显示的聊天页面
                    if (chatRevealing) {
                        TransitionInputBlocker()
                    }
                }
            }
        }

        // 被其他设备踢下线时显示明确提示弹窗
        kickedMessage?.let { message ->
            KickedMessageDialog(
                message = message,
                onDismiss = { kickedMessage = null }
            )
        }
    }
}

/**
 * 启动时校验本地 token 期间展示的加载页：
 * 使用主题色背景铺满全屏，居中显示主题绿圆形进度指示器。
 */
@Composable
private fun StartupLoadingScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(color = WeChatGreen)
    }
}

/**
 * 登录成功 / 会话恢复进入聊天页时的全屏粒子层：
 * 优先使用根布局实测像素尺寸构造全屏 Rect 作为 cardBounds，尚未测量到尺寸时传 null 由粒子层使用默认尺寸回退。
 *
 * @param visible 是否显示粒子层
 * @param burst 预生成的本场粒子数据
 * @param rootSize 根布局像素尺寸
 * @param progress 汇聚进度提供函数（0~0.5 吹散 / 0.5~1 汇聚）
 */
@Composable
private fun ChatRevealLayer(
    visible: Boolean,
    burst: BurstData?,
    rootSize: IntSize,
    progress: () -> Float
) {
    if (!visible || burst == null) return
    val bounds = if (rootSize.width > 0 && rootSize.height > 0) {
        Rect(0f, 0f, rootSize.width.toFloat(), rootSize.height.toFloat())
    } else {
        null
    }
    CardParticleOverlay(
        progress = progress,
        burst = burst,
        cardBounds = bounds,
        modifier = Modifier.fillMaxSize()
    )
}

/**
 * 登录/注册阶段内容：委托给 AuthScreenSwitcher 处理登录、注册表单与粒子切换动画。
 */
@Composable
private fun AuthStageContent(
    showRegister: Boolean,
    loading: Boolean,
    serverError: String?,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String) -> Unit,
    onNavigateToRegister: () -> Unit,
    onNavigateToLogin: () -> Unit
) {
    AuthScreenSwitcher(
        showRegister = showRegister,
        loading = loading,
        serverError = serverError,
        onLogin = onLogin,
        onRegister = onRegister,
        onNavigateToRegister = onNavigateToRegister,
        onNavigateToLogin = onNavigateToLogin
    )
}

/**
 * 已登录聊天阶段内容：使用 graphicsLayer 在绘制层读取粒子进度，
 * 在汇聚尾段 0.84~1 让聊天页整体透明度从 0 淡入到 1；非过渡状态直接不透明显示。
 */
@Composable
private fun ChatStageContent(
    user: User,
    api: ApiClient,
    chatRevealing: Boolean,
    progress: () -> Float,
    onSessionInvalidated: () -> Unit,
    onLogout: () -> Unit,
    onProfileUpdated: (User) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = if (chatRevealing) {
                    ((progress() - 0.84f) / 0.16f).coerceIn(0f, 1f)
                } else {
                    1f
                }
            }
    ) {
        ChatScreen(
            user = user,
            api = api,
            onSessionInvalidated = onSessionInvalidated,
            onLogout = onLogout,
            onProfileUpdated = onProfileUpdated
        )
    }
}

/**
 * 过渡期间拦截所有指针事件：全屏透明层消费按下/移动/抬起事件，
 * 动画结束后该层自动移除以恢复聊天页交互。
 */
@Composable
private fun TransitionInputBlocker() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            }
    )
}

/**
 * 被其他设备踢下线时的提示弹窗：点击遮罩/返回键或“知道了”按钮都会清空提示文案并关闭弹窗。
 */
@Composable
private fun KickedMessageDialog(message: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("下线提示") },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("知道了")
            }
        }
    )
}
