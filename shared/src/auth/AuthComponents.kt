/**
 * 文件：AuthComponents.kt
 * 职责：登录页与注册页共用的认证表单基础组件，避免页面组件嵌套过深并复用统一样式。
 *
 * 包含：
 * - [AuthFormCard]：卡片容器（宽度上限 420dp、圆角/边框/底色取自主题、内部可滚动、上报根坐标边界）；
 * - [AuthLoadingIndicator]：请求中顶部线性进度条；
 * - [AuthLogo]：固定 72dp 外框内的呼吸缩放品牌 Logo；
 * - [AuthHeader]：统一标题/副标题层级；
 * - [AuthUsernameField]、[AuthPasswordField]：账号与安全密码输入框；
 * - [AuthErrorText]：带展开/收起动画的错误提示；
 * - [AuthPrimaryButton]：带 loading 进度圈的主提交按钮。
 *
 * 视觉约定：
 * - 除 Logo 品牌渐变（#07C160 -> #4AD98C）外，颜色优先使用 MaterialTheme.colorScheme 语义色，
 *   自动适配浅色/深色主题；
 * - 动画时长与登录页/注册页保持一致，卡片本身不播放独立入场动画，
 *   页面切换由 AuthScreenSwitcher 的粒子汇聚负责，表单项由 StaggeredAppear 依次入场。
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

/**
 * 认证表单卡片容器：负责卡片外观、尺寸上报和内部滚动布局。
 *
 * 布局与视觉：
 * - 宽度上限 420dp：宽屏/桌面端保持紧凑的阅读宽度，窄屏由 fillMaxWidth() 占满可用宽度；
 * - 24dp 圆角、1dp outlineVariant 细边框、surface 卡片底色，全部取自主题；
 * - 内容纵向排列并水平居中，28dp 内边距提供呼吸感；padding 位于 verticalScroll 之前，
 *   滚动视口缩进在 28dp 内边距之内，滚动内容不会贴到卡片圆角边缘；
 * - verticalScroll 让矮屏/软键盘弹出时可滚动查看完整表单。
 *
 * 边界上报：
 * - onGloballyPositioned 在布局完成或位置/尺寸变化时回调，把卡片在根坐标系中的矩形上报给父级：
 *   positionInRoot() 给出卡片左上角像素坐标，配合 coords.size 得到 right/bottom 构造 Rect；
 *   AuthScreenSwitcher 将该 Rect 存入 cardBounds，CardParticleOverlay 据此把粒子网格映射到真实卡片区域；
 * - loading 条出现/消失或错误文案展开导致卡片尺寸变化时，会自动重新上报最新边界。
 *
 * @param onCardBoundsChanged 卡片在根坐标系中的边界变化回调，供外层粒子层对齐
 * @param content 卡片内部表单内容
 */
@Composable
internal fun AuthFormCard(
    onCardBoundsChanged: (Rect) -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier
            // 宽度上限 420dp，窄屏时 fillMaxWidth() 占满可用宽度；布局变化时同步上报根坐标边界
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
        // 内边距放在 verticalScroll 之前，确保滚动内容不会贴到卡片圆角边缘
        Column(
            modifier = Modifier
                .padding(28.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content
        )
    }
}

/**
 * 提交请求时卡片顶部的线性加载进度条及与 Logo 的间距。
 *
 * - 不定进度条与 loading 双向绑定：进入时 150ms 淡入 + 200ms 垂直展开，
 *   退出时 150ms 淡出 + 200ms 垂直收起；
 * - 颜色取自主题：primary 作为进度指示色，surfaceVariant 作为轨道底色；展开期间会占据卡片高度；
 * - 仅加载时在进度条与 Logo 之间补 10dp 间距；进度条隐藏时该 Spacer 不存在，不占用额外布局空间。
 */
@Composable
internal fun AuthLoadingIndicator(loading: Boolean) {
    AnimatedVisibility(
        visible = loading,
        enter = fadeIn(tween(150)) + expandVertically(tween(200)),
        exit = fadeOut(tween(150)) + shrinkVertically(tween(200))
    ) {
        // 主题色进度条；展开/收起期间占据卡片高度，使用方可通过 onCardBoundsChanged 同步粒子边界
        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
    }
    if (loading) Spacer(Modifier.height(10.dp))
}

/**
 * 呼吸动画 Logo：外层固定 72dp 稳定布局，内层在 58~68dp 间往复缩放。
 *
 * 动画与布局说明：
 * - 用尺寸动画代替缩放变换，避免放大时被布局边界裁切上下部分；
 * - rememberInfiniteTransition 创建随组合存活、无限循环的过渡，label 仅用于调试与动画检查工具识别；
 * - logoSize 在 58~68 之间往复：1600ms 正向播放后由 RepeatMode.Reverse 反向播放，形成呼吸节奏；
 * - FastOutSlowInEasing 让放大/缩小两端更柔和；读取 logoSize 会驱动内层 Logo 重新测量尺寸；
 * - 外层固定 72dp 作为尺寸稳定器与边界约束：内层最大 68dp 仍留有余量，
 *   因此呼吸动画不会推动卡片其它内容，也不会超出外层布局边界；
 * - 内层使用固定品牌绿渐变（#07C160 -> #4AD98C）而非主题色，深浅色模式下保持一致的品牌识别；
 *   clip(CircleShape) 将背景裁成圆形，并让内部 emoji 居中显示。
 *
 * @param emoji Logo 内的 emoji 图标
 * @param emojiSize emoji 字号
 * @param animationLabel 动画调试标签
 */
@Composable
internal fun AuthLogo(
    emoji: String,
    emojiSize: TextUnit,
    animationLabel: String
) {
    val logoTransition = rememberInfiniteTransition(label = animationLabel)
    val logoSize by logoTransition.animateFloat(
        initialValue = 58f,
        targetValue = 68f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "$animationLabel-pulse"
    )
    // 固定 72dp 外框作为尺寸稳定器：内层呼吸动画最大 68dp，不会推动卡片其它内容
    Box(
        modifier = Modifier.size(72.dp),
        contentAlignment = Alignment.Center
    ) {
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
            Text(emoji, fontSize = emojiSize)
        }
    }
}

/**
 * 页面标题与副标题：标题使用 headlineMedium + SemiBold 建立视觉层级；
 * 副标题使用 bodyMedium 与 onSurfaceVariant 弱化，并居中排布。
 */
@Composable
internal fun AuthHeader(title: String, subtitle: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.SemiBold,
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center
    )
}

/**
 * 账号输入框，登录与注册共用样式：
 * 受控组件，单行输入，10dp 圆角，ImeAction.Next 提示输入法下一项（通常为密码框/确认密码框）。
 */
@Composable
internal fun AuthUsernameField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    enabled: Boolean
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Next),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * 安全密码输入框，登录与注册共用样式。
 *
 * - OutlinedSecureTextField 只把显示内容混淆为掩码，TextFieldState 仍保存原始输入；
 * - autoCorrectEnabled = false 关闭自动纠错，keyboardType = Password 提示输入法按密码键盘展示；
 * - onKeyboardAction 在输入法完成/下一步动作时触发，可为 null（如注册页密码框仅切换到确认密码）；
 * - 请求期间通过 enabled = !loading 禁止编辑。
 *
 * @param state 密码输入框状态（TextFieldState）
 * @param label 输入框标签
 * @param enabled 是否可编辑
 * @param imeAction 输入法动作类型（Next / Done）
 * @param onKeyboardAction 输入法完成/下一步动作回调（可为 null）
 */
@Composable
internal fun AuthPasswordField(
    state: androidx.compose.foundation.text.input.TextFieldState,
    label: String,
    enabled: Boolean,
    imeAction: ImeAction,
    onKeyboardAction: (() -> Unit)? = null
) {
    OutlinedSecureTextField(
        state = state,
        label = { Text(label) },
        enabled = enabled,
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = imeAction
        ),
        onKeyboardAction = onKeyboardAction?.let { action -> { action() } },
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * 表单错误提示，支持展开/收起动画：
 * - visible 由 message != null 驱动，本地校验错误与服务端/网络错误共用同一展示区域；
 * - 出现时 200ms 淡入 + 垂直展开，消失时 150ms 淡出 + 垂直收起；隐藏时不占据布局高度；
 * - 可见分支内使用 orEmpty() 保证文案非空安全；error 色在浅色/深色主题下自动映射。
 */
@Composable
internal fun AuthErrorText(message: String?) {
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(tween(200)) + expandVertically(tween(200)),
        exit = fadeOut(tween(150)) + shrinkVertically(tween(150))
    ) {
        Text(
            text = message.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        )
    }
}

/**
 * 主提交按钮：loading 时禁用并显示圆形进度圈 + loadingText。
 *
 * - 固定 48dp 高度，10dp 圆角，便于点击；
 * - 按钮内加载指示器 18dp、线宽 2dp，使用 onPrimary 保证在 primary 按钮底色上清晰可见；
 * - 顶部线性进度条与按钮内圆形指示器共享同一个 loading 状态，形成全局 + 局部的双重加载反馈。
 *
 * @param text 默认按钮文案
 * @param loadingText 加载中文案
 * @param loading 是否正在提交请求
 * @param onClick 点击回调
 * @param modifier 由调用方传入宽度/权重修饰符
 */
@Composable
internal fun AuthPrimaryButton(
    text: String,
    loadingText: String,
    loading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        enabled = !loading,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.height(48.dp),
    ) {
        // 加载中：按钮原地切换为 18dp 圆形进度圈 + 加载文案
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary
            )
            Spacer(Modifier.width(8.dp))
            Text(loadingText)
        } else {
            Text(text)
        }
    }
}
