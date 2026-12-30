/**
 * 文件：LoginScreen.kt
 * 职责：实现登录页 Composable [LoginScreen]，包括账号/密码表单、本地校验、错误展示与加载反馈。
 *
 * 结构与数据流：
 * - 页面背景由 [AuthBackground] 提供，卡片、Logo、输入框、按钮等基础组件来自 AuthComponents.kt；
 * - 采用「受控外壳 + 本地表单状态」模式：网络请求相关状态（loading、serverError、onLogin）由父级 App
 *   经 AuthScreenSwitcher 传入；账号、密码、本地校验错误作为页面内部状态由 remember 保存；
 * - 本页不直接调用 ApiClient，点击登录 / 按回车只做本地校验并触发 onLogin，真正的异步请求、token 保存
 *   与页面跳转由父级 App.handleAuthRequest 负责；
 * - 卡片内部组件按功能拆分为 [LoginFormFields]、[LoginActionsRow] 等私有组件，避免组合嵌套过深；
 * - 所有颜色优先使用 MaterialTheme.colorScheme 语义色，自动适配浅色/深色主题（Logo 品牌渐变除外）。
 */
package org.example.demo.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContentPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 登录表单
 *
 * 视觉效果：
 * - Logo 使用呼吸缩放动画，顶部在 loading 时展开细进度条；
 * - 卡片不播放独立入场动画，登录/注册切换由 AuthScreenSwitcher 的粒子汇聚负责；
 * - 表单项通过 StaggeredAppear(index = 0/1/2) 依次淡入上移，卡片高度保持稳定；
 * - 错误提示使用展开/收起动画，提交按钮内显示加载进度圈和“登录中...”文案。
 *
 * 交互说明：
 * - 支持点击“登录”按钮、密码框输入法完成键、认证区域按 Enter / 小键盘 Enter 提交；
 * - loading 为 true 时禁用所有输入与按钮，防止重复提交或请求中途切换页面；
 * - 本地校验只检查账号和密码非空，账号提交前去除首尾空白，密码保持原样。
 *
 * @param loading 是否正在请求后端
 * @param serverError 后端/网络返回的错误信息（由 App 传入）
 * @param onLogin 登录回调（账号、密码）
 * @param onNavigateToRegister 跳转到注册页面回调
 * @param onCardBoundsChanged 卡片根坐标边界变化回调，供外层粒子层对准真实卡片位置；默认空实现便于预览复用
 */
@Composable
fun LoginScreen(
    loading: Boolean = false,
    serverError: String? = null,
    onLogin: (String, String) -> Unit,
    onNavigateToRegister: () -> Unit,
    onCardBoundsChanged: (Rect) -> Unit = {}
) {
    // 表单输入状态：remember 保存在当前组合生命周期内，离开登录页后销毁，不做持久化
    var username by remember { mutableStateOf("") }
    // 密码使用跨平台安全输入框的 TextFieldState（替代已废弃的 PasswordVisualTransformation）
    val passwordState = rememberTextFieldState()
    // 本地校验错误（如账号/密码为空）：任一输入变化时立即清空，让错误提示及时消失
    var localError by remember { mutableStateOf<String?>(null) }
    // 错误展示优先级：本地校验错误优先于父级传入的服务端/网络错误
    val displayError = localError ?: serverError

    // 密码变化时清除本地校验错误，与原受控输入框 onValueChange 行为一致
    LaunchedEffect(passwordState) {
        snapshotFlow { passwordState.text }.collect { localError = null }
    }

    /**
     * 表单非空校验：账号、密码依次校验，遇到第一个不满足条件即写入 localError 并返回 false。
     * isBlank() 将空串和纯空白都视为未填写；密码只判空，不裁剪空白。
     */
    fun validate(): Boolean {
        return when {
            username.isBlank() -> {
                localError = "请输入账号"
                false
            }
            passwordState.text.isBlank() -> {
                localError = "请输入密码"
                false
            }
            else -> true
        }
    }

    /**
     * 提交登录：
     * 1. loading 中直接返回，避免重复点击或连续回车重复提交；
     * 2. 调用 validate() 做本地校验，失败时已写入 localError 并中断；
     * 3. 校验通过后清空本地错误，账号去除首尾空白、密码保持原样后回调 onLogin；
     * 4. 网络请求、loading、serverError 由父级 App.handleAuthRequest 负责。
     */
    fun submitLogin() {
        if (loading) return
        if (validate()) {
            localError = null
            onLogin(username.trim(), passwordState.text.toString())
        }
    }

    AuthBackground(
        modifier = Modifier
            // 铺满认证区域并避让系统安全区 / 软键盘，页面四周保留 16dp 边距
            .fillMaxSize()
            .safeContentPadding()
            .imePadding()
            .padding(16.dp)
            // 任意输入框聚焦时按 Enter / 小键盘 Enter 直接提交登录
            .previewKeySubmit { submitLogin() }
    ) {
        // 卡片不播放自身展开动画，由外层粒子汇聚统一过渡
        AuthFormCard(onCardBoundsChanged = onCardBoundsChanged) {
            // 顶部加载进度条（loading 时展开并占位）
            AuthLoadingIndicator(loading)
            // 呼吸缩放 Logo 与标题区
            AuthLogo(emoji = "💬", emojiSize = 30.sp, animationLabel = "login-logo")
            Spacer(Modifier.height(16.dp))
            AuthHeader(
                title = "欢迎回来 👋",
                subtitle = "登录后开始聊天"
            )
            Spacer(Modifier.height(22.dp))

            // 账号 / 密码输入区，依次通过 StaggeredAppear 入场
            LoginFormFields(
                username = username,
                onUsernameChange = {
                    username = it
                    localError = null
                },
                passwordState = passwordState,
                loading = loading,
                onSubmit = { submitLogin() }
            )

            // 本地校验错误与服务端错误共用同一错误展示区域
            AuthErrorText(displayError)
            Spacer(Modifier.height(22.dp))

            // 登录 / 注册按钮行
            LoginActionsRow(
                loading = loading,
                onSubmit = { submitLogin() },
                onNavigateToRegister = onNavigateToRegister
            )
        }
    }
}

/**
 * 按 Enter / 小键盘 Enter 触发提交的按键预处理修饰符。
 * 在输入框处理按键前拦截 KeyDown 并消费事件（返回 true），非 Enter 或 KeyUp 放行，避免一次按键触发两次提交。
 */
private fun Modifier.previewKeySubmit(onSubmit: () -> Unit): Modifier =
    onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown &&
            (event.key == Key.Enter || event.key == Key.NumPadEnter)
        ) {
            onSubmit()
            true
        } else {
            false
        }
    }

/**
 * 登录表单输入区：账号输入框（index=0）与密码输入框（index=1）依次入场。
 * 外层 StaggeredAppear 始终占位最终尺寸，只通过透明度/位移/缩放做入场动画，防止卡片高度跳动。
 *
 * @param username 账号输入值（受控）
 * @param onUsernameChange 账号输入回调（同时清空本地错误）
 * @param passwordState 密码输入框状态
 * @param loading 请求中禁用输入
 * @param onSubmit 密码框完成键提交回调
 */
@Composable
private fun LoginFormFields(
    username: String,
    onUsernameChange: (String) -> Unit,
    passwordState: androidx.compose.foundation.text.input.TextFieldState,
    loading: Boolean,
    onSubmit: () -> Unit
) {
    // 账号输入框：每次输入同步清空 localError；请求期间禁止编辑；ImeAction.Next 跳到密码框
    StaggeredAppear(index = 0, modifier = Modifier.fillMaxWidth()) {
        AuthUsernameField(
            value = username,
            onValueChange = onUsernameChange,
            label = "账号",
            enabled = !loading
        )
    }
    Spacer(Modifier.height(12.dp))
    // 密码安全输入框：只做显示掩码，完成键与全局 Enter 监听共用 submitLogin() 的 loading 防重入
    StaggeredAppear(index = 1, modifier = Modifier.fillMaxWidth()) {
        AuthPasswordField(
            state = passwordState,
            label = "密码",
            enabled = !loading,
            imeAction = ImeAction.Done,
            onKeyboardAction = onSubmit
        )
    }
}

/**
 * 登录页按钮行：登录按钮（提交）与注册按钮（切页）等宽排列（StaggeredAppear index=2）。
 * loading 时两个按钮都禁用：登录按钮原地显示进度圈，注册按钮禁止在请求中途切走导致状态错乱。
 */
@Composable
private fun LoginActionsRow(
    loading: Boolean,
    onSubmit: () -> Unit,
    onNavigateToRegister: () -> Unit
) {
    StaggeredAppear(index = 2, modifier = Modifier.fillMaxWidth()) {
        // 两个按钮各占 weight(1f) 等宽，间距 8dp，高度固定 48dp
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 主按钮：loading 时禁用并原地切换为“加载圈 + 登录中...”
            AuthPrimaryButton(
                text = "登录",
                loadingText = "登录中...",
                loading = loading,
                onClick = onSubmit,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = onNavigateToRegister,
                enabled = !loading,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
            ) {
                Text("注册")
            }
        }
    }
}
