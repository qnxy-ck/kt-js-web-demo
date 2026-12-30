/**
 * 文件：RegisterScreen.kt
 * 职责：实现注册页 Composable [RegisterScreen]，包括账号/密码/确认密码表单、本地校验、错误展示与加载反馈。
 *
 * 结构与数据流：
 * - 与登录页共享 AuthBackground 背景、AuthComponents 基础组件和动画语言，但字段、校验规则和文案独立；
 * - 采用「受控外壳 + 本地表单状态」模式：loading、serverError、onRegister 等网络状态由父级 App
 *   经 AuthScreenSwitcher 传入；三项输入与本地校验错误由 remember 保存在页面内部；
 * - 本页不直接调用 ApiClient，点击注册 / 回车只做本地校验并触发 onRegister，真正的注册请求、
 *   自动登录与页面切换由父级 App.handleAuthRequest 完成；
 * - 表单输入区、提交按钮和返回登录入口拆分为独立组件，保持组合结构清晰易读。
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
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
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
 * 注册页面
 *
 * 视觉效果：
 * - Logo 呼吸缩放动画、顶部 loading 进度条、错误提示展开/收起动画与登录页保持一致；
 * - 卡片不播放独立入场动画，由外层 AuthScreenSwitcher 粒子汇聚负责页面切换；
 * - 账号、密码、确认密码、注册按钮、返回登录入口通过 StaggeredAppear(index = 0..4) 依次淡入上移。
 *
 * 交互说明：
 * - 支持点击“注册并登录”、确认密码框输入法完成键、认证区域按 Enter / 小键盘 Enter 提交；
 * - 本地校验覆盖：非空、账号 3~20 位、密码至少 3 位、两次密码一致；
 * - loading 为 true 时禁用输入与按钮，防止重复提交或请求中途跳转。
 *
 * @param loading 是否正在请求后端
 * @param serverError 后端/网络返回的错误信息
 * @param onRegister 注册回调（账号、密码）
 * @param onNavigateToLogin 返回登录页回调
 * @param onCardBoundsChanged 卡片根坐标边界变化回调，供外层粒子层对准真实卡片位置；默认空实现便于预览复用
 */
@Composable
fun RegisterScreen(
    loading: Boolean = false,
    serverError: String? = null,
    onRegister: (String, String) -> Unit,
    onNavigateToLogin: () -> Unit,
    onCardBoundsChanged: (Rect) -> Unit = {}
) {
    // 表单输入状态：remember 保存在当前组合生命周期内，离开注册页后销毁，不做持久化
    var username by remember { mutableStateOf("") }
    // 两个密码框均使用安全输入框 TextFieldState（替代已废弃的 PasswordVisualTransformation）
    val passwordState = rememberTextFieldState()
    val confirmPasswordState = rememberTextFieldState()
    // 本地校验错误（validate() 失败写入）：任一输入变化时立即清空
    var localError by remember { mutableStateOf<String?>(null) }
    // 错误展示优先级：本地错误优先于父级传入的服务端/网络错误
    val displayError = localError ?: serverError

    // 任一密码框内容变化时清除本地校验错误，与原受控输入框 onValueChange 行为一致
    LaunchedEffect(passwordState, confirmPasswordState) {
        snapshotFlow { passwordState.text to confirmPasswordState.text }.collect { localError = null }
    }

    /**
     * 注册表单校验：非空、账号 3~20 位、密码至少 3 位、两次密码一致。
     *
     * 按以下顺序短路校验，遇到首个不满足条件即写入 localError 并返回 false：
     * 1. 账号非空（isBlank 将空串与纯空白视为未填写）；
     * 2. 账号去除首尾空白后长度需在 3~20 之间；
     * 3. 密码非空；
     * 4. 密码长度至少 3 位（按原始输入计数，不做 trim）；
     * 5. 确认密码非空；
     * 6. 两次密码完全相等（区分大小写与空白）。
     * 仅做前端基础校验，账号查重、密码复杂度等以后端接口判定为准。
     */
    fun validate(): Boolean {
        val password = passwordState.text.toString()
        val confirmPassword = confirmPasswordState.text.toString()
        return when {
            username.isBlank() -> {
                localError = "请输入账号"
                false
            }
            username.trim().length !in 3..20 -> {
                localError = "账号长度需为 3~20 个字符"
                false
            }
            password.isBlank() -> {
                localError = "请输入密码"
                false
            }
            password.length < 3 -> {
                localError = "密码至少 3 位"
                false
            }
            confirmPassword.isBlank() -> {
                localError = "请再次输入密码"
                false
            }
            password != confirmPassword -> {
                localError = "两次输入的密码不一致"
                false
            }
            else -> true
        }
    }

    /**
     * 提交注册：
     * 1. loading 中直接返回，防止重复点击或连续回车重复提交；
     * 2. validate() 做本地校验，失败时已写入 localError 并中断；
     * 3. 校验通过后清空本地错误，账号去除首尾空白、密码保持原样后回调 onRegister；
     * 4. 父级 App.handleAuthRequest 负责调用 api.register、维护 loading/serverError 并自动登录。
     */
    fun submitRegister() {
        if (loading) return
        if (validate()) {
            localError = null
            onRegister(username.trim(), passwordState.text.toString())
        }
    }

    AuthBackground(
        modifier = Modifier
            // 铺满认证区域并避让系统安全区 / 软键盘，页面四周保留 16dp 边距
            .fillMaxSize()
            .safeContentPadding()
            .imePadding()
            .padding(16.dp)
            // 任意输入框聚焦时按 Enter / 小键盘 Enter 直接提交注册
            .previewKeySubmit { submitRegister() }
    ) {
        // 卡片不播放自身展开动画，由外层粒子汇聚统一过渡
        AuthFormCard(onCardBoundsChanged = onCardBoundsChanged) {
            // 顶部加载进度条（loading 时展开并占位）
            AuthLoadingIndicator(loading)
            // 呼吸缩放 Logo 与标题区
            AuthLogo(emoji = "✨", emojiSize = 28.sp, animationLabel = "register-logo")
            Spacer(Modifier.height(16.dp))
            AuthHeader(
                title = "创建新账号 🎉",
                subtitle = "注册成功后将自动登录并进入聊天"
            )
            Spacer(Modifier.height(20.dp))

            // 账号 / 密码 / 确认密码输入区，依次通过 StaggeredAppear 入场
            RegisterFormFields(
                username = username,
                onUsernameChange = {
                    username = it
                    localError = null
                },
                passwordState = passwordState,
                confirmPasswordState = confirmPasswordState,
                loading = loading,
                onSubmit = { submitRegister() }
            )

            // 本地校验错误与服务端错误共用同一展示区域
            AuthErrorText(displayError)
            Spacer(Modifier.height(20.dp))

            // 注册按钮与返回登录入口
            RegisterActions(
                loading = loading,
                onSubmit = { submitRegister() },
                onNavigateToLogin = onNavigateToLogin
            )
        }
    }
}

/**
 * 按 Enter / 小键盘 Enter 触发注册提交的按键预处理修饰符。
 * 只拦截 KeyDown 并消费事件，非 Enter 或 KeyUp 放行，避免一次按键触发两次提交。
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
 * 注册表单输入区：账号（index=0）、密码（index=1）、确认密码（index=2）依次入场。
 * 外层 StaggeredAppear 始终占位最终尺寸，只通过透明度/位移/缩放做入场动画，避免卡片高度被撑开。
 */
@Composable
private fun RegisterFormFields(
    username: String,
    onUsernameChange: (String) -> Unit,
    passwordState: TextFieldState,
    confirmPasswordState: TextFieldState,
    loading: Boolean,
    onSubmit: () -> Unit
) {
    // 账号输入框：受控值，输入时清空本地错误；ImeAction.Next 跳到密码框
    StaggeredAppear(index = 0, modifier = Modifier.fillMaxWidth()) {
        AuthUsernameField(
            value = username,
            onValueChange = onUsernameChange,
            label = "账号（3~20 位）",
            enabled = !loading
        )
    }
    Spacer(Modifier.height(12.dp))
    // 密码安全输入框：掩码显示，ImeAction.Next 让输入法下一项指向确认密码
    StaggeredAppear(index = 1, modifier = Modifier.fillMaxWidth()) {
        AuthPasswordField(
            state = passwordState,
            label = "密码（至少 3 位）",
            enabled = !loading,
            imeAction = ImeAction.Next
        )
    }
    Spacer(Modifier.height(12.dp))
    // 确认密码安全输入框：完成键与全局 Enter 都调用 submitRegister()，共用 loading 防重入与一致性校验
    StaggeredAppear(index = 2, modifier = Modifier.fillMaxWidth()) {
        AuthPasswordField(
            state = confirmPasswordState,
            label = "确认密码",
            enabled = !loading,
            imeAction = ImeAction.Done,
            onKeyboardAction = onSubmit
        )
    }
}

/**
 * 注册操作区：注册按钮（index=3）与返回登录入口（index=4）。
 * loading 时注册按钮禁用并原地显示进度圈 + “注册中...”，返回登录按钮也禁用，避免请求中途跳转。
 */
@Composable
private fun RegisterActions(
    loading: Boolean,
    onSubmit: () -> Unit,
    onNavigateToLogin: () -> Unit
) {
    // 主注册按钮：占满卡片内容宽度，固定 48dp 高度
    StaggeredAppear(index = 3, modifier = Modifier.fillMaxWidth()) {
        AuthPrimaryButton(
            text = "注册并登录",
            loadingText = "注册中...",
            loading = loading,
            onClick = onSubmit,
            modifier = Modifier.fillMaxWidth()
        )
    }
    Spacer(Modifier.height(6.dp))
    // 返回登录入口：已有账号说明 + TextButton，水平居中排布
    StaggeredAppear(index = 4, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = "已有账号？",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterVertically)
            )
            TextButton(
                onClick = onNavigateToLogin,
                enabled = !loading
            ) {
                Text("返回登录")
            }
        }
    }
}
