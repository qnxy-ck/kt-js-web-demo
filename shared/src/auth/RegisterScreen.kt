/**
 * 文件：RegisterScreen.kt
 * 职责：实现注册页 Composable [RegisterScreen]，包括账号/密码/确认密码表单、本地校验、错误展示与加载反馈。
 *
 * 结构与数据流：
 * - 与登录页 [LoginScreen] 共享 [AuthBackground] 背景、卡片视觉与动画语言，但表单字段、校验规则与按钮文案独立实现；
 * - 组件采用「受控外壳 + 本地表单状态」模式：loading、serverError、onRegister 等网络相关状态由父级 App 经
 *   AuthScreenSwitcher 传入，三项输入与本地校验错误则由 remember 保存在页面内部；
 * - 本页不直接调用 ApiClient，点击注册/回车只做本地校验并触发 onRegister，真正的异步注册、自动登录与页面切换由父级完成；
 * - 所有颜色优先使用 MaterialTheme.colorScheme 语义色，自动适配浅色/深色主题（Logo 品牌渐变与 emoji 除外）。
 */
package org.example.demo.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContentPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 注册页面
 *
 * 与登录页共用 [AuthBackground] 背景与动画风格，但内容不同：
 * - 标题和引导文案为注册场景
 * - 多一个「确认密码」输入框并做一致性校验
 * - 主按钮为「注册并登录」
 * - 提供返回登录页入口
 *
 * 当前实现补充（上方为概览，实际效果以代码为准）：
 * - [AuthBackground] 已简化为跟随主题的纯色背景，不再绘制漂浮圆形/渐变；卡片本身不播放独立的入场动画，
 *   登录/注册切换由 AuthScreenSwitcher 的粒子汇聚负责，卡片内各区域通过 StaggeredAppear(index = 0..4) 依次淡入上移；
 * - 本地校验覆盖非空、账号 3~20 位、密码至少 3 位、两次密码一致，通过后回调 onRegister；
 *   真正的注册接口调用、自动登录、loading 与 serverError 维护均由父级 App.handleAuthRequest 负责；
 * - 支持点击「注册并登录」、确认密码框输入法的完成键，以及认证区域任意输入框聚焦时按 Enter / 小键盘 Enter 提交。
 *
 * @param loading 是否正在请求后端
 * @param serverError 后端/网络返回的错误信息
 * @param onRegister 注册回调（账号、密码）
 * @param onNavigateToLogin 返回登录页回调
 * @param onCardBoundsChanged 卡片在根坐标系中的边界（单位 px）变化回调，供外层粒子层对准真实卡片位置；默认空实现便于独立预览或复用
 */
@Composable
fun RegisterScreen(
    loading: Boolean = false,
    serverError: String? = null,
    onRegister: (String, String) -> Unit,
    onNavigateToLogin: () -> Unit,
    onCardBoundsChanged: (Rect) -> Unit = {}
) {
    // 表单状态
    // username 保存原始账号输入，password / confirmPassword 分别保存两次密码输入；均由 remember 保存在当前组合生命周期内，
    // 重组不会丢失，离开注册页后销毁且不做持久化
    var username by remember { mutableStateOf("") }
    // 两次密码输入均使用跨平台安全输入框的 TextFieldState（替代已废弃的 PasswordVisualTransformation）
    val passwordState = rememberTextFieldState()
    val confirmPasswordState = rememberTextFieldState()
    // 本地校验错误：validate() 失败时写入；任一输入框的 onValueChange 都会清空它，使用户修正输入时错误立即消失
    var localError by remember { mutableStateOf<String?>(null) }

    // 任一密码框内容变化时清除本地校验错误，与原受控输入框的 onValueChange 行为一致
    LaunchedEffect(passwordState, confirmPasswordState) {
        snapshotFlow { passwordState.text to confirmPasswordState.text }.collect { localError = null }
    }

    // 错误展示优先级：本地校验错误优先于父级传入的服务端/网络错误，本地错误清空后才回退显示 serverError
    // 注意 onValueChange 只清空 localError，不会直接清除父级的 serverError；父级会在重新请求或切换页面时将其置空
    val displayError = localError ?: serverError

    // Logo 呼吸缩放动画（与登录页一致）
    // 用尺寸动画代替缩放变换，避免放大时被布局边界裁切上下部分
    // rememberInfiniteTransition 创建随组合存活、无限循环的过渡，label 仅用于调试与动画检查工具识别
    // logoSize 在 58f~68f（下文按 dp 使用）之间往复：1600ms 正向播放后由 RepeatMode.Reverse 反向播放，形成呼吸节奏
    // FastOutSlowInEasing 让放大/缩小两端更柔和；读取 logoSize 会驱动内层 Logo 重新测量尺寸
    val logoTransition = rememberInfiniteTransition(label = "register-logo")
    val logoSize by logoTransition.animateFloat(
        initialValue = 58f,
        targetValue = 68f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "register-logo-pulse"
    )

    /**
     * 注册表单校验：非空、用户名长度、密码长度、两次密码一致
     *
     * 按以下顺序短路校验，遇到首个不满足的条件即写入 localError 并返回 false：
     * 1. 账号非空（isBlank 将空串与纯空白都视为未填写）；
     * 2. 去除账号首尾空白后的长度需在 3~20 个字符之间（与输入框标签提示一致）；
     * 3. 密码非空；
     * 4. 密码长度至少 3 位（按原始输入计数、不做 trim，因此前后空格也会计入长度）；
     * 5. 确认密码非空；
     * 6. 两次密码完全相等（区分大小写与空白）。
     * 仅做前端基础校验，不检查账号是否已被占用、密码复杂度或特殊字符，最终合法性以后端接口判定为准。
     * 该函数只更新 localError，不发起请求，也不负责清除已有的 localError（通过后由 submitRegister 清除）。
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
     * 提交注册
     *
     * 流程：
     * 1. loading 为 true 时直接返回，避免请求进行中重复点击或回车造成重复注册/登录请求；
     * 2. 调用 validate() 执行本地校验，失败时由 validate() 写入 localError 并中断；
     * 3. 校验通过后清空本地错误，将账号去除首尾空白（密码保持原样，避免改变用户输入）后回调 onRegister；
     * 4. 父级 App.handleAuthRequest 负责调用 api.register、维护 loading/serverError，注册成功后会保存令牌、自动登录并进入聊天页。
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
            // 铺满认证区域；外层 AuthScreenSwitcher 已提供同色全屏底
            .fillMaxSize()
            // 避开状态栏、刘海/挖孔等系统安全区
            .safeContentPadding()
            // 软键盘弹出时补充底部内边距，确保卡片底部、按钮与返回登录入口仍可滚动到可见区域
            .imePadding()
            // 页面四周留白，窄屏时卡片与屏幕边缘保持 16dp 距离
            .padding(16.dp)
            // 在注册表单任意输入框聚焦时，按 Enter 直接注册
            // onPreviewKeyEvent 处于按键事件的预览阶段：在输入框处理按键前拦截 Enter / 小键盘 Enter 的 KeyDown
            // 返回 true 表示事件已被消费，阻止继续向下传递；非 Enter 或 KeyUp 返回 false 放行，避免一次按键触发两次提交
            // 即使 loading 中 submitRegister() 直接返回，这里仍会消费 Enter，因此不会产生额外副作用
            .then(
                Modifier.onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown &&
                        (event.key == Key.Enter || event.key == Key.NumPadEnter)
                    ) {
                        submitRegister()
                        true
                    } else {
                        false
                    }
                }
            )
    ) {
        // 卡片不播放自身入场/展开动画，由外层粒子汇聚统一负责过渡
        // 卡片宽度上限 420dp：宽屏/桌面端保持紧凑的阅读宽度，窄屏则由 fillMaxWidth() 占满可用宽度
        // onGloballyPositioned 在布局完成或位置/尺寸变化时回调，把卡片在根坐标系中的矩形上报给父级：
        // positionInRoot() 给出卡片左上角的像素坐标，配合 coords.size 得到 right/bottom，构造 Rect(left, top, right, bottom)
        // AuthScreenSwitcher 将该 Rect 存入 cardBounds，CardParticleOverlay 据此把粒子网格映射到真实卡片区域；
        // 顶部进度条、错误提示或校验失败提示出现/消失导致卡片高度和位置变化时，该回调会自动重新上报最新边界
        // 视觉样式全部取自主题：24dp 圆角、1dp outlineVariant 细边框、surface 作为卡片底色
        Card(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    val pos = coords.positionInRoot()
                    onCardBoundsChanged(
                        Rect(pos.x, pos.y, pos.x + coords.size.width, pos.y + coords.size.height)
                    )
                },
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            ) {
                // 卡片内容纵向排列并水平居中：28dp 内边距提供呼吸感，verticalScroll 让矮屏/软键盘弹出时可滚动查看完整表单
                // padding 位于 verticalScroll 之前，滚动视口缩进在 28dp 内边距之内，滚动内容不会贴到卡片圆角边缘
                Column(
                    modifier = Modifier
                        .padding(28.dp)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // 提交时顶部进度条
                    // 不定进度条与 loading 双向绑定：进入时 150ms 淡入 + 200ms 垂直展开，退出时 150ms 淡出 + 200ms 垂直收起
                    // 颜色取自主题：primary 作为进度指示色，surfaceVariant 作为轨道底色；展开期间会占据卡片高度
                    AnimatedVisibility(
                        visible = loading,
                        enter = fadeIn(tween(150)) + expandVertically(tween(200)),
                        exit = fadeOut(tween(150)) + shrinkVertically(tween(200))
                    ) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    }
                    // 仅加载时在进度条与 Logo 之间补 10dp 间距；进度条隐藏时该 Spacer 不存在，不占用额外布局空间
                    if (loading) Spacer(Modifier.height(10.dp))

                    // 呼吸动画 Logo（与登录页一致的绿色圆形，图标不同）
                    // 外层固定 72dp 作为尺寸稳定器与边界约束：内层 Logo 在 58~68dp 间呼吸，最大 68dp 仍留有余量，
                    // 因此呼吸动画不会推动卡片其它内容，也不会超出外层布局边界
                    Box(
                        modifier = Modifier.size(72.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        // 内层使用固定品牌绿渐变（#07C160 -> #4AD98C）而非主题色，深浅色模式下保持一致的品牌识别
                        // clip(CircleShape) 将背景裁成圆形，并让内部 emoji 居中显示
                        Box(
                            modifier = Modifier
                                .size(logoSize.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(Color(0xFF07C160), Color(0xFF4AD98C))
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("✨", fontSize = 28.sp)
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    // 标题区域（与登录页文案区分）
                    // 标题使用 headlineMedium + SemiBold 建立视觉层级；副标题使用 bodyMedium 与 onSurfaceVariant 弱化，并居中排布
                    Text(
                        text = "创建新账号 🎉",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "注册成功后将自动登录并进入聊天",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(20.dp))

                    // StaggeredAppear 占位说明：每个表单项从首帧起就占据最终尺寸与位置，只通过 graphicsLayer 的透明度/下移/轻微缩放依次入场，
                    // 因此卡片高度保持稳定，不会随表单项逐个出现被从中间撑开；index 0..4 的延迟依次约为 20/60/100/140/180ms（20ms + index*40ms），每项动画 220ms
                    // 外层 Modifier.fillMaxWidth() 让占位区域撑满卡片内容宽度，保证动画前后布局尺寸一致
                    // 账号输入框
                    // 受控值绑定 username，每次输入同步清空 localError；enabled = !loading 防止请求期间继续编辑
                    // 标签提示「3~20 位」；ImeAction.Next 提示输入法下一项（密码框）
                    StaggeredAppear(index = 0, modifier = Modifier.fillMaxWidth()) {
    OutlinedTextField(
                            value = username,
                            onValueChange = {
                                username = it
                                localError = null
                            },
                            label = { Text("账号（3~20 位）") },
                            singleLine = true,
                            enabled = !loading,
                            keyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Next),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
}
                    Spacer(Modifier.height(12.dp))

                    // 密码输入框（安全输入框）
                    // index = 1：密码框晚于账号框入场；OutlinedSecureTextField 只把显示内容混淆为掩码，TextFieldState 仍保存原始输入
                    // 输入变化时由 LaunchedEffect 清空 localError；ImeAction.Next 让输入法下一项指向确认密码框
                    // 请求期间通过 enabled = !loading 禁止编辑
                    StaggeredAppear(index = 1, modifier = Modifier.fillMaxWidth()) {
                        OutlinedSecureTextField(
                            state = passwordState,
                            label = { Text("密码（至少 3 位）") },
                            enabled = !loading,
                            keyboardOptions = KeyboardOptions(
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Next
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(12.dp))

                    // 确认密码输入框（安全输入框）
                    // index = 2：最后一个输入框入场；同样以掩码显示，内容变化时由 LaunchedEffect 清空本地错误
                    // ImeAction.Done 让输入法右下角显示「完成」，onKeyboardAction 与全局 Enter 监听都调用 submitRegister()
                    // 两条提交路径共用 loading 防重入与 validate() 的两次密码一致性校验
                    StaggeredAppear(index = 2, modifier = Modifier.fillMaxWidth()) {
                        OutlinedSecureTextField(
                            state = confirmPasswordState,
                            label = { Text("确认密码") },
                            enabled = !loading,
                            keyboardOptions = KeyboardOptions(
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            onKeyboardAction = { submitRegister() },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    // 错误提示（展开/收起动画）
                    // visible 由 displayError != null 驱动，本地校验错误与服务端/网络错误共用同一展示区域
                    // 出现时 200ms 淡入 + 垂直展开，消失时 150ms 淡出 + 垂直收起；隐藏时不占据布局高度
                    // 可见分支内使用 orEmpty() 保证文案非空安全；error 色在浅色/深色主题下分别映射为 #FA5151 / #FF6B6B
                    AnimatedVisibility(
                        visible = displayError != null,
                        enter = fadeIn(tween(200)) + expandVertically(tween(200)),
                        exit = fadeOut(tween(150)) + shrinkVertically(tween(150))
                    ) {
                        Text(
                            text = displayError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                        )
                    }

                    Spacer(Modifier.height(20.dp))

                    // 注册按钮
                    // index = 3：主按钮在表单之后入场；按钮占满卡片内容宽度、固定 48dp 高度，便于点击
                    // loading 时禁用点击并原地切换为「圆形加载指示器 + 注册中...」文案，退出加载后恢复为「注册并登录」
                    // 顶部线性进度条与按钮内圆形指示器共享同一个 loading 状态，形成全局 + 局部的双重加载反馈
                    StaggeredAppear(index = 3, modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { submitRegister() },
                        enabled = !loading,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        if (loading) {
                            // 按钮内加载指示器：18dp、线宽 2dp，使用 onPrimary 保证在 primary 按钮底色上清晰可见
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("注册中...")
                        } else {
                            Text("注册并登录")
                        }
                    }
                    }

                    Spacer(Modifier.height(6.dp))

                    // 返回登录入口
                    // index = 4：最后一批入场；Row 水平居中排布「已有账号？」说明文字与 TextButton 返回登录入口
                    // TextButton 的 onClick 仅通知父级切换页面，loading 时同样禁用，避免请求进行中跳走导致状态错乱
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
            }
    }
}
