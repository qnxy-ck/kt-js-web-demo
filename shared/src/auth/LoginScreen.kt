/**
 * 文件：LoginScreen.kt
 * 职责：实现登录页 Composable [LoginScreen]，包括账号/密码表单、本地校验、错误展示与加载反馈。
 *
 * 结构与数据流：
 * - 页面背景由 [AuthBackground] 提供；本页只负责居中卡片及其内部内容；
 * - 组件采用「受控外壳 + 本地表单状态」模式：网络请求相关状态（loading、serverError、登录回调）由父级 App 经
 *   AuthScreenSwitcher 传入，账号、密码、本地校验错误则作为页面内部状态由 remember 保存；
 * - 本页不直接调用 ApiClient，点击登录/回车只做本地校验并触发 onLogin，真正的异步请求、令牌保存与页面跳转由父级完成；
 * - 所有颜色优先使用 MaterialTheme.colorScheme 语义色，以便自动适配浅色/深色主题（Logo 品牌渐变除外）。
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
 * 登录表单
 *
 * 登录页包含丰富的动画效果：
 * - 背景渐变动画与缓慢漂浮的装饰圆形
 * - 卡片入场：淡入 + 上滑 + 缩放
 * - 顶部 Logo 呼吸缩放动画
 * - 错误提示展开/收起动画
 * - 提交时顶部进度条 + 按钮内旋转加载动画
 *
 * 当前实现补充（上方为早期动画概览，实际效果以代码为准）：
 * - [AuthBackground] 已简化为跟随主题的纯色背景，不再绘制漂浮圆形/渐变；
 *   卡片本身也不再播放独立的入场动画，登录/注册切换由 AuthScreenSwitcher 的粒子汇聚负责，
 *   卡片内部表单项则通过 StaggeredAppear 依次淡入上移；
 * - 本组件不直接发起网络请求：登录请求由父级 App.handleAuthRequest 调用 ApiClient 完成，
 *   本组件只根据 [loading] 展示加载态、把 [serverError] 作为错误文案，并通过 [onLogin] 上报通过本地校验的输入；
 * - 支持点击「登录」按钮、密码框输入法的完成键，以及认证区域任意输入框聚焦时按 Enter / 小键盘 Enter 提交。
 *
 * @param loading 是否正在请求后端
 * @param serverError 后端/网络返回的错误信息（由 App 传入）
 * @param onLogin 登录回调（账号、密码）
 * @param onNavigateToRegister 跳转到注册页面回调
 * @param onCardBoundsChanged 卡片在根坐标系中的边界（单位 px）变化回调，供外层粒子层对准真实卡片位置；默认空实现便于独立预览或复用
 */
@Composable
fun LoginScreen(
    loading: Boolean = false,
    serverError: String? = null,
    onLogin: (String, String) -> Unit,
    onNavigateToRegister: () -> Unit,
    onCardBoundsChanged: (Rect) -> Unit = {}
) {
    // 表单输入状态
    // 使用 remember 保存在当前组合生命周期内，重组时不会丢失；离开登录页（如切到注册页或进入聊天页）后即销毁，不做持久化
    var username by remember { mutableStateOf("") }
    // 密码使用跨平台安全输入框的 TextFieldState（替代已废弃的 PasswordVisualTransformation）
    val passwordState = rememberTextFieldState()
    // 本地校验错误（如账号/密码为空）
    // 仅在 validate() 失败时写入；任一输入框内容变化都会清空它，使用户修改输入时错误提示立即消失
    var localError by remember { mutableStateOf<String?>(null) }

    // 密码变化时清除本地校验错误，与原受控输入框的 onValueChange 行为一致
    LaunchedEffect(passwordState) {
        snapshotFlow { passwordState.text }.collect { localError = null }
    }

    // 错误展示优先级：本地校验错误优先于父级传入的服务端/网络错误，本地错误清空后才回退显示 serverError
    // 注意 onValueChange 只清空 localError，不会直接清除父级持有的 serverError；父级会在重新请求或切换页面时将其置空
    val displayError = localError ?: serverError

    // Logo 呼吸缩放动画
    // 用尺寸动画代替缩放变换，避免放大时被布局边界裁切上下部分
    // rememberInfiniteTransition 创建随组合存活、无限循环的过渡，label 仅用于调试与动画检查工具识别
    // logoSize 在 58f~68f（下文按 dp 使用）之间往复：1600ms 正向播放后由 RepeatMode.Reverse 反向播放，形成呼吸节奏
    // FastOutSlowInEasing 让放大/缩小两端更柔和；读取 logoSize 会驱动内层 Logo 重新测量尺寸
    val logoTransition = rememberInfiniteTransition(label = "login-logo")
    val logoSize by logoTransition.animateFloat(
        initialValue = 58f,
        targetValue = 68f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "logo-pulse"
    )

    /**
     * 表单非空校验
     *
     * 校验顺序为先账号后密码，遇到第一个不满足的条件即写入 localError 并返回 false；
     * isBlank() 会把空串和纯空白（空格、制表符等）都视作未填写；密码只判空，不裁剪空白。
     * 该函数只做本地校验，不发起请求，也不负责清除已有的 localError（校验通过后由 submitLogin 清除）。
     *
     * @return true 表示校验通过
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
     * 提交登录
     *
     * 流程：
     * 1. loading 为 true 时直接返回，避免请求进行中重复点击或连续回车造成重复提交；
     * 2. 调用 validate() 做本地非空校验，失败时由 validate() 写入 localError 并中断；
     * 3. 校验通过后清空本地错误，将账号去除首尾空白（密码保持原样，避免改变用户输入）后回调 onLogin；
     * 4. 真正的网络请求、loading 切换与 serverError 赋值由父级 App.handleAuthRequest 负责。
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
            // 铺满认证区域；外层 AuthScreenSwitcher 已提供同色全屏底
            .fillMaxSize()
            // 避开状态栏、刘海/挖孔等系统安全区
            .safeContentPadding()
            // 软键盘弹出时补充底部内边距，确保卡片底部与按钮仍可滚动到可见区域
            .imePadding()
            // 页面四周留白，窄屏时卡片与屏幕边缘保持 16dp 距离
            .padding(16.dp)
            // 在表单任意输入框聚焦时，按 Enter 直接登录
            // onPreviewKeyEvent 处于按键事件的预览阶段：在输入框处理按键前拦截 Enter / 小键盘 Enter 的 KeyDown
            // 返回 true 表示事件已被消费，阻止继续向下传递；非 Enter 或 KeyUp 返回 false 放行，避免一次按键触发两次提交
            // 即使 loading 中 submitLogin() 直接返回，这里仍会消费 Enter，因此不会产生额外副作用
            .then(
                Modifier.onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown &&
                        (event.key == Key.Enter || event.key == Key.NumPadEnter)
                    ) {
                        submitLogin()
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
        // loading 条出现/消失或错误文案展开导致卡片尺寸变化时，该回调会自动重新上报最新边界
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

                    // 呼吸动画 Logo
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
                            Text("💬", fontSize = 30.sp)
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    // 标题区域
                    // 标题使用 headlineMedium + SemiBold 建立视觉层级；副标题使用 bodyMedium 与 onSurfaceVariant 弱化，并居中排布
                    Text(
                        text = "欢迎回来 👋",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "登录后开始聊天",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(22.dp))

                    // 账号输入框（依次落入动画）
                    // StaggeredAppear 占位说明：其内部始终以完整布局占位，只通过 graphicsLayer 做透明度/下移/轻微缩放的入场动画，
                    // 因此表单项逐个出现时卡片高度保持稳定，不会从中间向上下被撑开；index 0/1/2 分别延迟约 20/60/100ms 开始，每项动画 220ms
                    // 外层 Modifier.fillMaxWidth() 让占位区域撑满卡片内容宽度，保证动画前后布局尺寸一致
                    // 账号框为受控组件：value 绑定 username，每次输入同步清空 localError，使用户修正输入时校验错误立即消失
                    // enabled = !loading：请求期间锁定输入，防止提交后内容被修改；ImeAction.Next 提示输入法下一项（通常为密码框）
                    StaggeredAppear(index = 0, modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = username,
                            onValueChange = {
                                username = it
                                localError = null
                            },
                            label = { Text("账号") },
                            singleLine = true,
                            enabled = !loading,
                            keyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Next),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(12.dp))

                    // 密码输入框（安全输入框，掩码显示，按完成键触发登录）
                    // index = 1 使密码框晚于账号框入场；OutlinedSecureTextField 只把显示内容混淆为掩码，TextFieldState 仍保存原始输入
                    // onKeyboardAction 与全局 Enter 监听都调用 submitLogin()，两条提交路径共用 loading 防重入与本地校验
                    // 请求期间同样通过 enabled = !loading 禁止编辑；输入变化时由 LaunchedEffect 清空本地错误
                    StaggeredAppear(index = 1, modifier = Modifier.fillMaxWidth()) {
                        OutlinedSecureTextField(
                            state = passwordState,
                            label = { Text("密码") },
                            enabled = !loading,
                            keyboardOptions = KeyboardOptions(
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            onKeyboardAction = { submitLogin() },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    // 错误提示（展开/收起动画）
                    // visible 由 displayError != null 驱动，本地错误与服务端/网络错误共用同一展示区域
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

                    Spacer(Modifier.height(22.dp))

                    // 登录 / 注册按钮
                    // index = 2：按钮行最后一批入场；Row 中两个按钮各用 weight(1f) 等宽排布，间距 8dp，高度固定 48dp 便于点击
                    // 登录按钮点击调用 submitLogin()；loading 时禁用并原地切换为按钮内加载态
                    // 注册按钮为 OutlinedButton，仅通知父级切换页面；loading 时同样禁用，避免请求进行中切走导致状态错乱
                    StaggeredAppear(index = 2, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { submitLogin() },
                            enabled = !loading,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                        ) {
                            if (loading) {
                                // 登录加载动画
                                // 顶部线性进度条与按钮内圆形指示器共享同一个 loading 状态，形成全局 + 局部的双重加载反馈
                                // 按钮内指示器 18dp、线宽 2dp，并使用 onPrimary 保证在 primary 按钮底色上清晰可见
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("登录中...")
                            } else {
                                Text("登录")
                            }
                        }

                        OutlinedButton(
                            onClick = { onNavigateToRegister() },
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
            }
    }
}
