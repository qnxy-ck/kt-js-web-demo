/*
 * AuthScreenSwitcher.kt —— 登录/注册切换容器与表单项入场动画
 *
 * 粒子引擎已拆分到同目录文件：
 * - AuthParticleModels.kt：粒子模型、调色板与时长常量
 * - AuthParticleFactory.kt：粒子场生成与轨迹计算
 * - AuthParticleOverlay.kt：粒子层 Canvas 绘制
 */
package org.example.demo.auth

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import kotlin.random.Random

/**
 * 登录/注册页切换容器
 *
 * 完整流程（2100ms，参考 Telegram ThanosEffect，线性时间轴，点击后立即开始运动无停顿）：
 * 1. 切换瞬间旧页面移除，原卡片位置化为细密的彩色尘埃颗粒
 * 2. 前半段：按随机扫掠方向依次激活（类似消息被逐片吹散），
 *    被激活的颗粒顺着本场随机风向 + 重力 + 扰动飘散出屏幕
 * 3. 后半段：新一批尘埃从屏幕外四周沿随机方向飞入，按扫掠顺序汇聚拼回新卡片
 * 4. 汇聚完成时新页面（注册/登录）淡入，表单项依次落地
 *
 * 粒子数据在页面空闲时提前生成，点击切换时直接使用，避免点击卡顿。
 *
 * 参数说明：
 * @param showRegister 由外部状态决定的当前应显示页面（true=注册页，false=登录页），其变化触发切换动画
 * @param loading 登录/注册请求进行中标志，透传给表单用于禁用按钮与展示加载态
 * @param serverError 服务端/网络错误文案，透传给表单展示
 * @param onLogin 登录提交回调（用户名、密码）
 * @param onRegister 注册提交回调（用户名、密码）
 * @param onNavigateToRegister 表单内「去注册」入口回调，由上层更新 showRegister
 * @param onNavigateToLogin 表单内「去登录」入口回调，由上层更新 showRegister
 *
 * 状态机要点：
 * - displayedRegister 记录当前真正挂载并已落地的页面；toRegister 记录本次过渡的目标页面；
 * - animating 控制切页粒子过渡，introPlaying 控制首次进入的开场汇聚；
 * - 切页过渡一开始就把内容区切到目标页面并设为透明挂载，用于提前测量卡片边界、预热内部布局，
 *   待汇聚进度到 0.84 之后再淡入，避免粒子结束后页面再展开或闪烁。
 */
@Composable
fun AuthScreenSwitcher(
    showRegister: Boolean,
    loading: Boolean,
    serverError: String?,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String) -> Unit,
    onNavigateToRegister: () -> Unit,
    onNavigateToLogin: () -> Unit
) {
    // 当前已落地的页面（过渡完成后才更新为 toRegister）
    var displayedRegister by remember { mutableStateOf(showRegister) }
    // 本次过渡的目标页面：过渡期间内容区先按该值透明挂载，保证新页面提前完成布局与测量
    var toRegister by remember { mutableStateOf(showRegister) }
    // 是否正在执行登录/注册切换的粒子过渡（过渡期间拦截点击并驱动粒子层绘制）
    var animating by remember { mutableStateOf(false) }
    // 首次进入页面时播放一次“粒子从屏幕外汇聚成登录页”的开场动画
    var introPlaying by remember { mutableStateOf(true) }
    // 过渡计数器：与随机数一起混合进种子，避免相同毫秒内多次切换出现重复粒子场
    var transitionCounter by remember { mutableStateOf(0) }
    // 空闲时预生成的下一场粒子；activeBurst 为当前正在播放的粒子数据
    var preparedBurst by remember { mutableStateOf<BurstData?>(null) }
    // 初始即同步生成一场粒子（供开场汇聚阶段立刻使用），避免首帧为空
    var activeBurst by remember {
        mutableStateOf<BurstData?>(prepareBurst(Random.nextLong().toInt()))
    }
    // 当前页面卡片的实际屏幕边界（px），用于让粒子汇聚到真实卡片位置
    var cardBounds by remember { mutableStateOf<Rect?>(null) }
    // 统一时间轴进度：0~0.5 吹散、0.5~1 汇聚；初始设为 0.5 以便开场直接播放汇聚段
    val progress = remember { Animatable(0.5f) }

    /** 生成新的随机种子（随机数 + 递增计数器混合，保证每次都不同） */
    fun nextSeed(): Int {
        // 计数器先自增，作为随机数之外的第二重熵源
        transitionCounter += 1
        // 64 位随机数与计数器乘以黄金比例常数 0x9E3779B9 后异或，截断为 32 位种子
        return (Random.nextLong() xor (transitionCounter.toLong() * 0x9E3779B9L)).toInt()
    }

    // 开场：直接复用切页汇聚阶段（progress 0.5 -> 1），粒子从屏幕外飞回拼成登录页
    LaunchedEffect(Unit) {
        // 显式对齐到汇聚段起点，避免重组或状态恢复时进度漂移
        progress.snapTo(0.5f)
        // 线性推进到 1（耗时 AUTH_CONVERGE_MS），期间 transitioning=true 且内容按进度淡入
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = AUTH_CONVERGE_MS, easing = LinearEasing)
        )
        // 开场结束：关闭开场标记并释放当前粒子，触发空闲预生成逻辑准备下一场
        introPlaying = false
        activeBurst = null
    }

    // 空闲时预生成粒子（开场结束后 / 每次过渡结束后），避免点击瞬间计算卡顿
    LaunchedEffect(animating, introPlaying) {
        // 仅在非过渡且无缓存时生成；先延迟 100ms 让出主线程，避免与首屏/收尾绘制争抢
        if (!animating && !introPlaying && preparedBurst == null) {
            delay(100.milliseconds)
            // 延迟后生成并写入缓存；若期间缓存已被其他路径填充，则用新场次覆盖旧缓存，不影响正确性
            preparedBurst = prepareBurst(nextSeed())
        }
    }

    // 外部传入的 showRegister 变化时启动切页过渡；首次组合或开场期间不触发
    LaunchedEffect(showRegister) {
        // 目标与当前落地页一致（含首次组合）时无需动画
        if (showRegister == displayedRegister) return@LaunchedEffect
        // 开场动画正在占用 progress 时间轴，忽略此时的切页请求
        if (introPlaying) return@LaunchedEffect
        // 记录目标页并优先取用预生成粒子；若缓存缺失则同步补生成（降级路径）
        toRegister = showRegister
        activeBurst = preparedBurst ?: prepareBurst(nextSeed())
        preparedBurst = null
        // 进入过渡态：内容区立即透明挂载 toRegister，粒子层开始绘制
        animating = true
        // 暂不播放旧页面消散，直接从汇聚阶段开始：新页面粒子从屏幕外飘散而来
        progress.snapTo(0.5f)
        // 线性播放汇聚段（0.5 -> 1），与开场共用同一套汇聚轨迹数学
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = AUTH_CONVERGE_MS, easing = LinearEasing)
        )
        // 汇聚完成：正式落地目标页面、关闭过渡并释放粒子；空闲 effect 会重新预生成下一场
        displayedRegister = toRegister
        animating = false
        activeBurst = null
    }

    // 当前归一化进度（0~1），同时驱动粒子位置与页面内容透明度
    val p = progress.value
    // 开场或切页任一进行中都属于过渡态
    val transitioning = animating || introPlaying
    // 过渡期间内容区提前切到目标页（透明状态），非过渡期展示已落地页面
    val contentRegister = if (animating) toRegister else displayedRegister
    // 内容透明度：仅在汇聚尾段 0.84~1 线性淡入，与粒子拼合完成时刻衔接；非过渡期恒为 1
    val contentAlpha = if (!transitioning) {
        1f
    } else {
        ((p - 0.84f) / 0.16f).coerceIn(0f, 1f)
    }

    // 根容器：铺满可用区域并绘制主题背景，粒子层与页面内容按顺序叠加其上
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (transitioning) {
            // 过渡 / 开场期间：粒子层
            activeBurst?.let { burst ->
                // 全屏 Canvas 绘制当前场次粒子；若 cardBounds 尚未测量，Overlay 内部回退到默认卡片尺寸
                CardParticleOverlay(
                    progress = { p },
                    burst = burst,
                    cardBounds = cardBounds,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // 目标页面从过渡开始就以透明状态挂载并布局：既能提前测量卡片真实位置，
        // 也让页面内部动画在粒子汇聚完成前结束，避免粒子结束后再出现展开或闪烁。
        key("auth-content") {
            // 使用 graphicsLayer 的 alpha 做整体淡入，不触发重新布局，也不影响内部测量的卡片边界
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = contentAlpha }
            ) {
                // 根据目标页面挂载对应表单，并把卡片边界回调上抛供粒子层对齐
                if (contentRegister) {
                    RegisterScreen(
                        loading = loading,
                        serverError = serverError,
                        onRegister = onRegister,
                        onNavigateToLogin = onNavigateToLogin,
                        onCardBoundsChanged = { cardBounds = it }
                    )
                } else {
                    LoginScreen(
                        loading = loading,
                        serverError = serverError,
                        onLogin = onLogin,
                        onNavigateToRegister = onNavigateToRegister,
                        onCardBoundsChanged = { cardBounds = it }
                    )
                }
            }
        }

        if (transitioning) {
            // 动画期间拦截点击，避免重复触发切换
            // 用全屏透明 Box 消费所有指针事件（按下/移动/抬起），遮挡下方表单交互
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            // 持续消费指针事件，直到过渡结束该层被移除
                            while (true) {
                                awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        }
                    }
            )
        }
    }
}

/**
 * 单个表单项依次落入动画
 *
 * 每个表单项根据 [index] 延迟 20ms + index*40ms 启动，再用 220ms 从
 * alpha=0、向下偏移 14px、缩放 0.97 过渡到完全可见，形成瀑布式入场。
 *
 * @param index 表单项在页面中的序号，决定入场延迟
 * @param modifier 外层 Box 的修饰符
 * @param content 被包裹的表单内容；始终参与布局并占满最终尺寸
 */
@Composable
fun StaggeredAppear(
    index: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    // 始终占位完整布局，只通过透明度/位移/轻微缩放依次入场，
    // 避免表单项逐个出现时撑高卡片导致页面从中间向上下展开
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        // 按序号错峰启动：基础等待 20ms，之后每项递增 40ms
        delay((20L + index * 40L).milliseconds)
        // 220ms 内从 0 动画到 1，驱动下方的透明度与位移缩放
        progress.animateTo(targetValue = 1f, animationSpec = tween(220))
    }
    val p = progress.value
    // 仅用 graphicsLayer 做视觉变换，不改变布局位置与尺寸，因此不会引起卡片重排
    Box(
        modifier = modifier.graphicsLayer {
            // 透明度 0→1
            alpha = p
            // 纵向位移 14px→0，从下方轻轻上浮
            translationY = (1f - p) * 14f
            // 轻微放大 0.97→1，增强「落入」感
            val scale = 0.97f + 0.03f * p
            scaleX = scale
            scaleY = scale
        }
    ) {
        content()
    }
}
