/*
 * AuthParticleFactory.kt —— 粒子场预生成、轨迹与缓动数学
 */
@file:Suppress("DestructuringDeclaration")
package org.example.demo.auth

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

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
 * - 约 1.99 万个微小尘埃粒子（原 3900 个的 5 倍），按圆角卡片网格随机抖动采样
 * - 130~249 个较大柔光尘埃（原 26~49 个的 5 倍）
 *
 * 该函数是纯计算、无副作用：相同 [seed] 与参数必然得到完全相同的 [BurstData]。
 * 调用方通常在页面空闲阶段提前调用一次（耗时约数毫秒），动画期间只读取结果。
 *
 * @param seed 随机种子；调用方通过「随机数 xor 递增计数器」混合生成
 * @param cols 微观粒子采样网格列数（默认 139）
 * @param rows 微观粒子采样网格行数（默认 143，与 139 列相乘约 19877 个采样点，为原 62×64 的 5 倍）
 * @param rounded 是否按圆角卡片裁剪采样点；登录/注册卡片为 true，聊天页全屏卡片为 false
 * @return 预计算好的整场粒子数据（宏观风格、分组批次、大颗粒列表）
 */
internal fun prepareBurst(
    seed: Int,
    cols: Int = 139,
    rows: Int = 143,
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

    // 大颗粒柔光尘埃：数量 130~249（原 26~49 的 5 倍），在卡片归一化范围内拒绝采样（圆角模式同样需落在圆角矩形内）
    val largeCount = 130 + random.nextInt(120)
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
        .map { entry ->
            val specs = entry.value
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

/** 固定区间 [0.84, 1] 的 smoothstep 缓动：用 3t² - 2t³ 在吹散末尾将透明度平滑衰减到 0 */
internal fun smoothstep(x: Float): Float {
    // 先把 x 归一化并夹到 0..1，再套用平滑多项式，避免在边界处产生速度突变
    val t = ((x - 0.84f) / 0.16f).coerceIn(0f, 1f)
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
internal fun outboundPosition(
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
internal fun inboundPosition(
    spec: DustSpec,
    home: Offset,
    cardCenter: Offset,
    maxScatter: Float,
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

/** 三次缓出函数：1 - (1-t)³，起步速度最快、末端减速到 0，t 被假定在 0..1 内 */
internal fun easeOutCubic(t: Float): Float {
    val inv = 1f - t
    return 1f - inv * inv * inv
}
