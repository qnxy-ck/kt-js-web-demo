/*
 * 文件：AuthScreenSwitcher.kt
 * 所属模块：shared（Compose Multiplatform 公共 UI 层）
 * 主要职责：
 * 1. 提供登录/注册表单切换容器 AuthScreenSwitcher，以 Telegram ThanosEffect 风格的
 *    「卡片化为彩色尘埃 → 吹散 → 汇聚 → 新页面淡入」粒子动画完成切换；
 * 2. 提供表单项依次落入动画 StaggeredAppear；
 * 3. 负责粒子数据的随机风格建模（BurstStyle / DustSpec / BurstData）、预生成（prepareBurst）
 *    与批量绘制（CardParticleOverlay），供 App.kt 中登录成功进入聊天页的过渡复用。
 *
 * 设计要点：
 * - 粒子数据与随机种子在页面空闲时提前计算，点击切换瞬间只做动画插值与绘制，避免主线程卡顿；
 * - 所有运动轨迹由归一化时间 local（0~1）解析计算，无逐帧物理模拟状态，便于任意时刻对齐进度；
 * - 卡片四角按圆角矩形采样，粒子原位与真实卡片布局对齐（由外部传入的 cardBounds 测量得到）。
 */
package org.example.demo.auth

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * 登录/注册切换总时长（毫秒），参考 Telegram ThanosEffect 约 2.1s。
 * 完整时间轴（progress 0~1）：0~0.5 为旧卡片吹散阶段，0.5~1 为新卡片汇聚阶段；
 * 使用线性缓动，点击后立即进入运动无停顿。
 */
private const val AUTH_TRANSITION_MS = 2100

/**
 * 单程粒子汇聚时长（毫秒）：开场、切页与登录成功进入聊天页都播放汇聚阶段。
 * 取总时长的一半（1050ms），与完整时间轴后半段（0.5~1）严格对应，
 * 因此这些场景只需把 progress 从 0.5 动画到 1 即可复用同一套汇聚数学。
 */
internal const val AUTH_CONVERGE_MS = AUTH_TRANSITION_MS / 2

/**
 * 五颜六色的粒子调色板（亮色主题：使用高饱和深色系，增强浅色背景上的对比度与辨识度）。
 * 固定 10 个颜色，下标与 DustSpec.colorIndex（0..9）一一对应。
 */
private val LightParticlePalette = listOf(
    Color(0xFFB91C1C), // 红
    Color(0xFFC2410C), // 橙
    Color(0xFFB45309), // 琥珀
    Color(0xFF15803D), // 绿
    Color(0xFF0F766E), // 青
    Color(0xFF0369A1), // 天蓝
    Color(0xFF1D4ED8), // 蓝
    Color(0xFF4338CA), // 靛蓝
    Color(0xFF7E22CE), // 紫
    Color(0xFFBE185D)  // 玫红
)

/**
 * 五颜六色的粒子调色板（深色主题，提高亮度保证可见）。
 * 与亮色调色板同样保持 10 个颜色，保证 colorIndex 取模逻辑通用。
 */
private val DarkParticlePalette = listOf(
    Color(0xFF4ADE80),
    Color(0xFF60A5FA),
    Color(0xFF22D3EE),
    Color(0xFFA78BFA),
    Color(0xFFF472B6),
    Color(0xFFFB923C),
    Color(0xFFFBBF24),
    Color(0xFFF87171),
    Color(0xFF2DD4BF),
    Color(0xFF818CF8)
)

/**
 * 微观粒子尺寸桶（单位 dp），下标即 DustSpec.sizeBucket：
 * 0=最细尘埃（约 50%，绘制时再乘以 smallAlpha 压低不透明度）、
 * 1=中等（约 35%）、2=较大（约 15%）；3 预留给大颗粒柔光尘埃。
 * 实际绘制线宽还会乘以 BurstStyle.sizeScale 与主题 sizeBoost。
 */
private val ParticleSizes = floatArrayOf(0.7f, 1.1f, 1.6f, 2.2f)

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
            delay(100)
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
        delay(20L + index * 40L)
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

/**
 * 单次切换的宏观尘埃风格
 *
 * 每次切换都重新随机：
 * - 风向与风速（整团尘埃飘向随机方向）
 * - 重力
 * - 旧卡片被吹散的扫掠方向
 * - 新卡片汇聚时的来向
 * - 扩散范围、粒子大小、颜色轮换
 */
internal data class BurstStyle(
    /** 全局扩散幅度倍率（约 0.88~1.26），统一缩放粒子轨迹的位移距离 */
    val spreadScale: Float,
    /** 全局粒子尺寸倍率（约 0.85~1.25），作用于线宽与柔光半径 */
    val sizeScale: Float,
    /** 全局风向 X 分量（风速 1.6~2.8 × cos(随机风向角)） */
    val windX: Float,
    /** 全局风向 Y 分量（风速 1.6~2.8 × sin(随机风向角)） */
    val windY: Float,
    /** 向下重力加速度（0.35~1.45），吹散阶段作用于 Y 轴位移 */
    val gravityY: Float,
    /** 吹散扫掠方向单位向量 X 分量，决定旧卡片上粒子被激活的先后顺序 */
    val outSweepX: Float,
    /** 吹散扫掠方向单位向量 Y 分量 */
    val outSweepY: Float,
    /** 汇聚扫掠方向单位向量 X 分量，决定新卡片粒子飞入并归位的先后顺序 */
    val inSweepX: Float,
    /** 汇聚扫掠方向单位向量 Y 分量 */
    val inSweepY: Float,
    /** 汇聚来向「阵风」的中心角度（弧度） */
    val inGustAngle: Float,
    /** 粒子采用阵风方向飞入的概率（0.30~0.60），其余粒子从全圆周随机来向 */
    val inGustShare: Float,
    /** 阵风来向的角散布半宽（0.35~0.90 弧度） */
    val inGustSpread: Float,
    /** 调色板起始偏移（0..9），让每场粒子主色调轮换 */
    val colorOffset: Int
)

/**
 * 尘埃粒子规格
 *
 * 每个粒子保存：
 * - 卡片内的归一化原位 (nx, ny)
 * - 吹散阶段的激活时间、速度、加速度、扰动
 * - 汇聚阶段的激活时间、飞行时长、屏幕外起点、弧线、扰动
 */
internal data class DustSpec(
    /** 粒子在卡片内的归一化原位 X（0=左边缘，1=右边缘），乘以卡片宽度即可得到 home */
    val nx: Float,
    /** 粒子在卡片内的归一化原位 Y（0=上边缘，1=下边缘），乘以卡片高度即可得到 home */
    val ny: Float,
    /** 尺寸桶下标（0..2 为微观尘埃，3 为大颗粒柔光尘埃） */
    val sizeBucket: Int,
    /** 调色板颜色下标（0..9） */
    val colorIndex: Int,
    /** 吹散阶段激活时间（归一化 local 0~0.44），此前粒子停在原位维持卡片形状 */
    val outAct: Float,
    /** 吹散阶段粒子自身初速度 X 分量 */
    val outVelX: Float,
    /** 吹散阶段粒子自身初速度 Y 分量 */
    val outVelY: Float,
    /** 吹散阶段额外随机加速度 X 分量（±0.5） */
    val outAccX: Float,
    /** 吹散阶段额外随机加速度 Y 分量（±0.4），并与重力叠加 */
    val outAccY: Float,
    /** 吹散阶段正弦扰动幅度（0.05~0.21） */
    val outTurbAmp: Float,
    /** 吹散阶段扰动角频率（5~16） */
    val outTurbFreq: Float,
    /** 吹散阶段扰动初相（0~2π） */
    val outTurbPhase: Float,
    /** 汇聚阶段激活时间（归一化 local 0~0.40） */
    val inAct: Float,
    /** 汇聚阶段单粒子飞行时长（local 0.50~0.60） */
    val inDur: Float,
    /** 汇聚起点相对卡片中心的 X 偏移（以 maxScatter 为单位，模长 1.06~1.48，位于屏幕外） */
    val inStartX: Float,
    /** 汇聚起点相对卡片中心的 Y 偏移（以 maxScatter 为单位，位于屏幕外） */
    val inStartY: Float,
    /** 汇聚弧线弯曲系数（-0.9~0.9），决定贝塞尔控制点偏离直线的方向与幅度 */
    val inCurve: Float,
    /** 汇聚阶段扰动幅度（0.03~0.13），随接近原位逐渐衰减到 0 */
    val inTurbAmp: Float,
    /** 汇聚阶段扰动角频率（4~13） */
    val inTurbFreq: Float,
    /** 汇聚阶段扰动初相（0~2π） */
    val inTurbPhase: Float
)

/** 同一颜色+尺寸的粒子批次，便于用 drawPoints 批量绘制（positions 每帧复用，减少分配） */
internal class ParticleBatch(
    /** 该批次统一使用的调色板颜色下标 */
    val colorIndex: Int,
    /** 该批次统一使用的尺寸桶下标 */
    val sizeBucket: Int,
    /** 批次内所有粒子规格 */
    val specs: List<DustSpec>,
    /** 每帧复用的坐标缓冲：绘制前 clear 再填入当前帧坐标，避免每帧新建 List 产生 GC 压力 */
    val positions: ArrayList<Offset>
)

/** 预先计算好的整场粒子数据 */
internal data class BurstData(
    /** 本场宏观风格（风、重力、扫掠方向、扩散/尺寸倍率、配色偏移） */
    val style: BurstStyle,
    /** 微观尘埃批次：按「颜色 × 尺寸」分组，每组一次 drawPoints 批量绘制 */
    val batches: List<ParticleBatch>,
    /** 大颗粒柔光尘埃，逐颗用两枚同心圆绘制柔光光晕 */
    val largeParticles: List<DustSpec>
)

/**
 * 判断归一化卡片坐标 (u, v) 是否落在圆角矩形内部。
 *
 * 四角为半径 r（相对卡片边长比例，默认 0.055）的圆角：非角落区域直接判为内部；
 * 角落区域计算采样点到对应圆心的距离平方并与 r² 比较，避免在四角采样出方形毛刺。
 *
 * @param u 卡片内横向归一化坐标（0=左边缘，1=右边缘）
 * @param v 卡片内纵向归一化坐标（0=上边缘，1=下边缘）
 * @param r 圆角半径占卡片边长的比例
 * @return true 表示在卡片（含圆角）内部，可放置粒子
 */
private fun insideRoundedCard(u: Float, v: Float, r: Float = 0.055f): Boolean {
    // 到最近左右/上下边缘的距离（归一化）
    val dx = minOf(u, 1f - u)
    val dy = minOf(v, 1f - v)
    // 任一方向距离不小于圆角半径时，不在四角圆弧区域，必然在矩形内部
    if (dx >= r || dy >= r) return true
    // 位于角落区域：计算到该角圆心 (r, r) 的相对坐标，用勾股定理判断是否在圆内
    val cx = r - dx
    val cy = r - dy
    return cx * cx + cy * cy <= r * r
}

/** 计算粒子在随机扫掠方向上的归一化顺序（0 最先，1 最后） */
private fun sweepCoord(nx: Float, ny: Float, dirX: Float, dirY: Float): Float {
    // 以卡片中心为原点，把粒子位置投影到扫掠方向单位向量上
    val proj = (nx - 0.5f) * dirX + (ny - 0.5f) * dirY
    // 中心投影的最大绝对值（方向向量为单位向量时，|dx|+|dy| 恰为 L1 半径）
    val maxAbs = (abs(dirX) + abs(dirY)) * 0.5f
    // 方向退化为零向量时返回中性顺序 0.5，避免除以 0
    if (maxAbs <= 0.0001f) return 0.5f
    // 线性归一化到 0..1：最靠扫掠源头的粒子为 0（最先激活），末尾为 1（最后激活）
    return ((proj + maxAbs) / (2f * maxAbs)).coerceIn(0f, 1f)
}

/**
 * 按已确定的整场风格 [style]，为归一化原位 (nx, ny) 处的粒子生成全部运动参数。
 *
 * - 微观粒子（large=false）按 50% / 35% / 15% 分布到尺寸桶 0 / 1 / 2；
 * - 大颗粒（large=true）固定使用尺寸桶 3，绘制时额外叠加柔光；
 * - 所有随机量都取自同一个 [random] 流，保证同一种子可以完全复现整场粒子。
 *
 * @param random 本场粒子共用的伪随机数流
 * @param style 本场宏观风格（风、重力、扫掠、阵风、配色偏移）
 * @param nx 粒子在卡片内的归一化原位 X
 * @param ny 粒子在卡片内的归一化原位 Y
 * @param large 是否为大颗粒柔光尘埃
 * @return 完全确定的粒子运动规格
 */
private fun buildDust(
    random: Random,
    style: BurstStyle,
    nx: Float,
    ny: Float,
    large: Boolean
): DustSpec {
    // 2π 常量，用于随机角度与正弦相位
    val twoPi = 2f * PI.toFloat()
    // 先掷随机数决定尺寸桶：大颗粒固定第 3 桶；微观尘埃 50% 最细、35% 中等、15% 较大
    val sizeRoll = random.nextFloat()
    val bucket = if (large) 3 else when {
        sizeRoll < 0.50f -> 0
        sizeRoll < 0.85f -> 1
        else -> 2
    }

    // 吹散阶段：扫掠坐标映射到 0~0.34 的基础激活时间，再叠加 0~0.10 随机抖动打散整齐边界
    val outSweep = sweepCoord(nx, ny, style.outSweepX, style.outSweepY)
    val outAct = outSweep * 0.34f + random.nextFloat() * 0.10f

    // 粒子自身初速度：随机方向 0~2π，模长 0.12~0.84，与全局风向叠加后决定飞散方向
    val velAngle = random.nextFloat() * twoPi
    val velMag = 0.12f + random.nextFloat() * 0.72f
    val outVelX = cos(velAngle) * velMag
    val outVelY = sin(velAngle) * velMag

    // 汇聚阶段：独立的扫掠方向决定飞入顺序，基础激活 0~0.30 加 0~0.10 随机抖动
    val inSweep = sweepCoord(nx, ny, style.inSweepX, style.inSweepY)
    val inAct = inSweep * 0.30f + random.nextFloat() * 0.10f
    // 单颗粒子从屏幕外飞到原位的时长（local 0.50~0.60），保证 local=1 前全部归位
    val inDur = 0.50f + random.nextFloat() * 0.10f

    // 汇聚起点全部位于屏幕外侧（半径 > 屏幕对角线的一半），从四面八方飞入
    // 按 inGustShare 概率走「阵风」：围绕 inGustAngle ± inGustSpread 集中来向，否则全圆周均匀随机
    val useGust = random.nextFloat() < style.inGustShare
    val inAngle = if (useGust) {
        style.inGustAngle + (random.nextFloat() - 0.5f) * 2f * style.inGustSpread
    } else {
        random.nextFloat() * twoPi
    }
    // 起点半径 1.06~1.48 倍 maxScatter（maxScatter 为屏幕对角线一半），确保起点在可视区域外
    val inRadius = 1.06f + random.nextFloat() * 0.42f

    return DustSpec(
        nx = nx,
        ny = ny,
        sizeBucket = bucket,
        // 在 10 色调色板中随机取色并叠加本场起始偏移，使每场主色调不同
        colorIndex = (random.nextInt(10) + style.colorOffset) % 10,
        // 吹散阶段参数：激活时间、初速、随机加速度与正弦扰动
        outAct = outAct,
        outVelX = outVelX,
        outVelY = outVelY,
        outAccX = (random.nextFloat() - 0.5f) * 1.0f,
        outAccY = (random.nextFloat() - 0.5f) * 0.8f,
        outTurbAmp = 0.05f + random.nextFloat() * 0.16f,
        outTurbFreq = 5f + random.nextFloat() * 11f,
        outTurbPhase = random.nextFloat() * twoPi,
        // 汇聚阶段参数：激活时间、飞行时长、屏幕外起点极坐标、弧线弯曲与收敛扰动
        inAct = inAct,
        inDur = inDur,
        inStartX = cos(inAngle) * inRadius,
        inStartY = sin(inAngle) * inRadius,
        inCurve = (random.nextFloat() - 0.5f) * 1.8f,
        inTurbAmp = 0.03f + random.nextFloat() * 0.10f,
        inTurbFreq = 4f + random.nextFloat() * 9f,
        inTurbPhase = random.nextFloat() * twoPi
    )
}

/**
 * 生成一整场粒子数据：
 * - 约 3900 个微小尘埃粒子，按圆角卡片网格随机抖动采样
 * - 26~49 个较大柔光尘埃
 *
 * 该函数是纯计算、无副作用：相同 [seed] 与参数必然得到完全相同的 [BurstData]。
 * 调用方通常在页面空闲阶段提前调用一次（耗时约数毫秒），动画期间只读取结果。
 *
 * @param seed 随机种子；调用方通过「随机数 xor 递增计数器」混合生成
 * @param cols 微观粒子采样网格列数（默认 62）
 * @param rows 微观粒子采样网格行数（默认 64，与 62 列相乘约 3968 个采样点）
 * @param rounded 是否按圆角卡片裁剪采样点；登录/注册卡片为 true，聊天页全屏卡片为 false
 * @return 预计算好的整场粒子数据（宏观风格、分组批次、大颗粒列表）
 */
internal fun prepareBurst(
    seed: Int,
    cols: Int = 62,
    rows: Int = 64,
    rounded: Boolean = true
): BurstData {
    // 使用固定种子创建独立随机流，保证整场生成可复现且不污染全局随机源
    val random = Random(seed)
    val twoPi = 2f * PI.toFloat()
    // 以下依次抽取宏观风格参数：风向/风速、吹散扫掠角、汇聚扫掠角
    val windAngle = random.nextFloat() * twoPi
    val windStrength = 1.6f + random.nextFloat() * 1.2f
    val outSweepAngle = random.nextFloat() * twoPi
    val inSweepAngle = random.nextFloat() * twoPi
    // 组合本场 BurstStyle：扩散倍率 0.88~1.26、尺寸倍率 0.85~1.25、重力 0.35~1.45、阵风与配色偏移
    val style = BurstStyle(
        spreadScale = 0.88f + random.nextFloat() * 0.38f,
        sizeScale = 0.85f + random.nextFloat() * 0.40f,
        windX = cos(windAngle) * windStrength,
        windY = sin(windAngle) * windStrength,
        gravityY = 0.35f + random.nextFloat() * 1.1f,
        outSweepX = cos(outSweepAngle),
        outSweepY = sin(outSweepAngle),
        inSweepX = cos(inSweepAngle),
        inSweepY = sin(inSweepAngle),
        inGustAngle = random.nextFloat() * twoPi,
        inGustShare = 0.30f + random.nextFloat() * 0.30f,
        inGustSpread = 0.35f + random.nextFloat() * 0.55f,
        colorOffset = random.nextInt(10)
    )

    // 随机密度缺口概率（0%~6%）：随机跳过少量网格点，让尘埃分布更自然、不呈机械网格感
    val skipChance = random.nextFloat() * 0.06f
    // 预先按网格上限分配容量，避免循环中扩容
    val micro = ArrayList<DustSpec>(cols * rows)
    // 抖动幅度占单元格边长的比例（0.72 表示采样点在单元格中心 ±36% 范围内随机偏移）
    val cellJitter = 0.72f
    for (row in 0 until rows) {
        for (col in 0 until cols) {
            // 随机挖空少量采样点
            if (random.nextFloat() < skipChance) continue
            // 以单元格中心为基准加入均匀随机抖动，再归一化到卡片 0..1 坐标系
            val u = (col + 0.5f + (random.nextFloat() - 0.5f) * cellJitter) / cols
            val v = (row + 0.5f + (random.nextFloat() - 0.5f) * cellJitter) / rows
            // 圆角卡片模式下剔除四角圆角外的采样点
            if (rounded && !insideRoundedCard(u, v)) continue
            micro.add(buildDust(random, style, u, v, large = false))
        }
    }

    // 大颗粒柔光尘埃：数量 26~49，在卡片归一化范围内拒绝采样（圆角模式同样需落在圆角矩形内）
    val largeCount = 26 + random.nextInt(24)
    val large = ArrayList<DustSpec>(largeCount)
    // guard 限制最大尝试次数（上限 8 倍目标数量），避免极端情况下死循环
    var guard = 0
    while (large.size < largeCount && guard < largeCount * 8) {
        guard++
        val u = random.nextFloat()
        val v = random.nextFloat()
        if (rounded && !insideRoundedCard(u, v)) continue
        large.add(buildDust(random, style, u, v, large = true))
    }

    // 微观粒子按「颜色 × 尺寸」分桶（键 = colorIndex*3 + sizeBucket），
    // 每个桶对应一次 drawPoints 调用，显著减少绘制指令数量
    val batches = micro
        .groupBy { it.colorIndex * 3 + it.sizeBucket }
        .map { (_, specs) ->
            ParticleBatch(
                colorIndex = specs.first().colorIndex,
                sizeBucket = specs.first().sizeBucket,
                specs = specs,
                // 按粒子数预分配位置缓冲，运行期每帧复用
                positions = ArrayList(specs.size)
            )
        }
    return BurstData(style = style, batches = batches, largeParticles = large)
}

/**
 * 标准 smoothstep 插值：在 [edge0, edge1] 区间内用 3t² - 2t³ 做平滑过渡（两端导数为 0）。
 * 当区间退化（edge1 == edge0）时按阶跃函数处理。
 */
private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    // 退化区间：防止除以 0
    if (edge1 == edge0) return if (x < edge0) 0f else 1f
    // 先把 x 归一化并夹到 0..1，再套用平滑多项式，避免在边界处产生速度突变
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** 计算二次贝塞尔曲线在参数 t（0..1）处的点：B(t) = (1-t)²p0 + 2(1-t)t·p1 + t²p2 */
private fun quadBezier(p0: Offset, p1: Offset, p2: Offset, t: Float): Offset {
    val inv = 1f - t
    return Offset(
        x = inv * inv * p0.x + 2f * inv * t * p1.x + t * t * p2.x,
        y = inv * inv * p0.y + 2f * inv * t * p1.y + t * t * p2.y
    )
}

/**
 * 吹散阶段位置：
 * - 激活前停在卡片原位，保持卡片形状
 * - 激活后沿本场风向 + 自身速度飞出，叠加重力与横向扰动
 */
private fun outboundPosition(
    spec: DustSpec,
    home: Offset,
    maxScatter: Float,
    style: BurstStyle,
    local: Float
): Offset {
    // 以粒子激活时刻为原点计算已飞行时间 tau；未激活（tau<=0）时停在原位，保持卡片轮廓
    val tau = local - spec.outAct
    if (tau <= 0f) return home
    // 匀加速位移公式 d = v0·t + 0.5·a·t²：水平方向 = 全局风 + 粒子初速 + 随机加速度
    val dx = (style.windX + spec.outVelX) * tau + 0.5f * spec.outAccX * tau * tau
    // 垂直方向额外叠加全局重力 gravityY
    val dy = (style.windY + spec.outVelY) * tau + 0.5f * (style.gravityY + spec.outAccY) * tau * tau
    // 正弦/余弦正交扰动：幅度随 tau 线性增大，模拟气流中的左右摆动；
    // 两个相位采用不同频率比（0.83）与固定相移（1.1），避免轨迹变成规则直线
    val phase = tau * spec.outTurbFreq + spec.outTurbPhase
    val tx = sin(phase) * spec.outTurbAmp * tau
    val ty = cos(phase * 0.83f + 1.1f) * spec.outTurbAmp * tau
    // maxScatter（屏幕对角线一半）把归一化位移换算为像素位移，叠加到卡片内的原位坐标 home
    return Offset(
        home.x + (dx + tx) * maxScatter,
        home.y + (dy + ty) * maxScatter
    )
}

/**
 * 汇聚阶段位置：从屏幕外随机起点沿弧线飞回卡片原位，扰动随接近逐渐收敛
 */
private fun inboundPosition(
    spec: DustSpec,
    home: Offset,
    cardCenter: Offset,
    maxScatter: Float,
    style: BurstStyle,
    local: Float
): Offset {
    // 把全局 local 时间映射为该粒子的飞行进度 raw（0=尚未起飞仍停在起点，1=抵达原位）
    val raw = ((local - spec.inAct) / spec.inDur).coerceIn(0f, 1f)
    // 起点 = 卡片中心 + 屏幕外方向向量 × maxScatter（方向模长 1.06~1.48，确保在屏幕外）
    val start = Offset(
        cardCenter.x + spec.inStartX * maxScatter,
        cardCenter.y + spec.inStartY * maxScatter
    )
    // 缓出三次曲线：起步快、接近原位时减速，视觉上柔和地「吸附」回卡片
    val t = easeOutCubic(raw)
    // 弦向量（起点 -> 原位）及其长度，长度下限 1px 防止除零
    val dx = home.x - start.x
    val dy = home.y - start.y
    val len = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
    // 弦的单位法向量（旋转 90°），用于把贝塞尔控制点推离直线形成弧线
    val perpX = -dy / len
    val perpY = dx / len
    // 控制点偏移量 = 弦长 × 弯曲系数（-0.9~0.9），正负决定粒子绕行方向
    val curveOff = len * spec.inCurve
    // 二次贝塞尔控制点 = 弦中点沿法线偏移，使轨迹成为一条平滑弧线
    val control = Offset(
        (start.x + home.x) * 0.5f + perpX * curveOff,
        (start.y + home.y) * 0.5f + perpY * curveOff
    )
    // 先取弧线上的位置，再叠加随进度衰减（decay = 1-t）的高频扰动，接近原位时扰动收敛为 0
    val pos = quadBezier(start, control, home, t)
    val decay = 1f - t
    val phase = raw * spec.inTurbFreq + spec.inTurbPhase
    val tx = sin(phase) * spec.inTurbAmp * decay * maxScatter
    val ty = cos(phase * 0.83f + 1.1f) * spec.inTurbAmp * decay * maxScatter
    return Offset(pos.x + tx, pos.y + ty)
}

/**
 * 卡片尘埃层（Telegram ThanosEffect 风格）：
 * 0~0.5：卡片尘埃按随机扫掠顺序被随机风逐片吹散出屏幕
 * 0.5~1：新尘埃从屏幕外四周飞入，按随机扫掠顺序汇聚拼回新卡片
 *
 * 绘制策略与性能要点：
 * - 微观粒子按颜色×尺寸预先分批，每批每帧只 clear 并重填复用的 positions 列表，再调用一次
 *   drawPoints 批量绘制，把数千次绘制合并为几十次；
 * - 大颗粒单独逐颗绘制两枚同心圆（外层低透明柔光 + 内层较实核心）；
 * - 粒子位置全部由 progress 解析计算，不保存逐帧状态，Compose 只需按帧重绘 Canvas。
 *
 * @param progress 进度提供函数（返回 0~0.5 吹散旧卡片 / 0.5~1 汇聚新卡片）：
 *                 在 Canvas 绘制阶段调用读取，可使动画只重绘而不触发外层重组
 * @param burst 预生成的本场粒子数据
 * @param cardBounds 卡片实际屏幕边界（px）；为 null 或尺寸过小时回退到居中默认尺寸
 * @param modifier Canvas 的修饰符，调用方通常传入 fillMaxSize()
 */
@Composable
internal fun CardParticleOverlay(
    progress: () -> Float,
    burst: BurstData,
    cardBounds: Rect?,
    modifier: Modifier = Modifier
) {
    // 主题主色用于中途的全屏柔光呼吸效果
    val primary = MaterialTheme.colorScheme.primary
    // 根据背景色亮度自动判断深浅色主题，选用对应亮度/饱和度的调色板
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val palette = if (isDark) DarkParticlePalette else LightParticlePalette
    // 浅色背景上适度放大并提高不透明度，让彩色尘埃更明显
    val sizeBoost = if (isDark) 1f else 1.25f
    // 最细尺寸桶在深色主题下略降不透明度，避免过多高亮小点显得噪杂
    val smallAlpha = if (isDark) 0.88f else 1f
    val style = burst.style

    Canvas(modifier = modifier) {
        // 在绘制阶段读取当前进度：state 读取归属绘制阶段，每帧只触发 Canvas 重绘而不重组上层
        val progress = progress()
        // 先确定卡片在画布坐标系中的位置与尺寸：优先使用表单实测边界，未测得时用默认卡片尺寸兜底
        val cardWidth: Float
        val cardHeight: Float
        val left: Float
        val top: Float
        if (cardBounds != null && cardBounds.width > 1f && cardBounds.height > 1f) {
            // 使用 onCardBoundsChanged 上报的真实卡片边界，使粒子原位与页面卡片像素级对齐
            cardWidth = cardBounds.width
            cardHeight = cardBounds.height
            left = cardBounds.left
            top = cardBounds.top
        } else {
            // 回退方案：在画布内居中放置一个不超过 420×430dp 且四周留 16dp 余量的卡片区域
            cardWidth = minOf(size.width - 32.dp.toPx(), 420.dp.toPx())
            cardHeight = minOf(size.height - 32.dp.toPx(), 430.dp.toPx())
            left = (size.width - cardWidth) / 2f
            top = (size.height - cardHeight) / 2f
        }
        // 画布过小或尚未完成布局时直接跳过绘制，避免出现负尺寸/无效坐标
        if (cardWidth <= 0f || cardHeight <= 0f) return@Canvas

        // 卡片中心，作为柔光中心与汇聚起点的参考原点
        val cardCenter = Offset(left + cardWidth / 2f, top + cardHeight / 2f)

        // 柔光闪烁（中点附近最亮），全屏径向渐变无边界色块
        // sin(progress·π) 在 progress=0.5（吹散与汇聚交界）达到峰值 1，两端为 0
        val glow = sin(progress * PI).toFloat().coerceIn(0f, 1f)
        if (glow > 0.01f) {
            // 光晕半径取卡片对角线长度的 0.75 倍，保证渐变在屏幕内自然衰减到透明
            val glowRadius = sqrt(cardWidth * cardWidth + cardHeight * cardHeight) * 0.75f
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = 0.20f * glow),
                        primary.copy(alpha = 0.06f * glow),
                        Color.Transparent
                    ),
                    center = cardCenter,
                    radius = glowRadius
                ),
                topLeft = Offset.Zero,
                size = Size(size.width, size.height)
            )
        }

        // 以 progress=0.5 为分界：前半段 phase1=true 为吹散，后半段为汇聚
        val phase1 = progress < 0.5f
        // 将全局进度折算为当前阶段内部的归一化时间 local（0..1）
        val local = (if (phase1) progress / 0.5f else (progress - 0.5f) / 0.5f).coerceIn(0f, 1f)

        // 全屏范围参考半径（屏幕对角线的一半）
        val maxScatter = sqrt(size.width * size.width + size.height * size.height) * 0.5f

        // 吹散阶段末尾做整体淡出，保证残余粒子干净消失；汇聚阶段保持可见直到被新页面覆盖
        // 吹散段 local 0.84~1 用 smoothstep 平滑衰减到 0；汇聚段始终为 1
        val phaseAlpha = if (phase1) {
            (1f - smoothstep(0.84f, 1f, local)).coerceIn(0f, 1f)
        } else {
            1f
        }

        if (phaseAlpha > 0.01f) {
            // 批量绘制微粒（复用每批 positions 列表，减少每帧分配）
            burst.batches.forEach { batch ->
                val positions = batch.positions
                // 复用同一 ArrayList：清空旧坐标后写入本帧坐标，避免每帧分配新对象
                positions.clear()
                batch.specs.forEach { spec ->
                    // 归一化原位映射到真实卡片像素坐标
                    val home = Offset(left + spec.nx * cardWidth, top + spec.ny * cardHeight)
                    // 按当前阶段分派到吹散或汇聚轨迹函数，得到本帧该粒子的屏幕坐标
                    val pos = if (phase1) {
                        outboundPosition(spec, home, maxScatter, style, local)
                    } else {
                        inboundPosition(spec, home, cardCenter, maxScatter, style, local)
                    }
                    positions.add(pos)
                }
                // 线宽 = 尺寸桶基准 dp × 本场尺寸倍率 × 主题增亮倍率
                val strokeWidth = ParticleSizes[batch.sizeBucket].dp.toPx() * style.sizeScale * sizeBoost
                // 整体阶段淡出 × 最小尺寸桶专属透明度
                val alpha = (phaseAlpha * (if (batch.sizeBucket == 0) smallAlpha else 1f)).coerceIn(0f, 1f)
                // 透明度过低或批次为空时跳过绘制，节省 GPU 指令
                if (alpha > 0.01f && positions.isNotEmpty()) {
                    // 一次 drawPoints 绘制整批同色同尺寸粒子，圆头笔帽让细粒呈圆点
                    drawPoints(
                        points = positions,
                        pointMode = PointMode.Points,
                        color = palette[batch.colorIndex].copy(alpha = alpha),
                        strokeWidth = strokeWidth,
                        cap = StrokeCap.Round
                    )
                }
            }

            // 较大柔光粒子
            burst.largeParticles.forEach { spec ->
                // 与微粒共用同一套原位映射与轨迹计算，只是绘制方式不同
                val home = Offset(left + spec.nx * cardWidth, top + spec.ny * cardHeight)
                val center = if (phase1) {
                    outboundPosition(spec, home, maxScatter, style, local)
                } else {
                    inboundPosition(spec, home, cardCenter, maxScatter, style, local)
                }
                val color = palette[spec.colorIndex]
                // 汇聚阶段半径从 0.85 缓出增长到 1，配合落地时的轻微「凝聚」感
                val radius = 2.2.dp.toPx() * style.sizeScale * sizeBoost *
                    (if (phase1) 1f else 0.85f + 0.15f * easeOutCubic(local))
                // 外层：低透明度大半径柔光光晕
                drawCircle(
                    color = color.copy(alpha = (phaseAlpha * 0.22f).coerceIn(0f, 1f)),
                    radius = radius * 1.8f,
                    center = center
                )
                // 内层：较高透明度小半径亮核
                drawCircle(
                    color = color.copy(alpha = (phaseAlpha * 0.65f).coerceIn(0f, 1f)),
                    radius = radius * 0.55f,
                    center = center
                )
            }
        }
    }
}

/** 三次缓出函数：1 - (1-t)³，起步速度最快、末端减速到 0，t 被假定在 0..1 内 */
private fun easeOutCubic(t: Float): Float {
    val inv = 1f - t
    return 1f - inv * inv * inv
}
