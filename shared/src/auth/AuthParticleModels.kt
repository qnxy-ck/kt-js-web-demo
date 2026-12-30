/*
 * AuthParticleModels.kt —— 粒子动画的数据模型、调色板与时长常量
 */
package org.example.demo.auth

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color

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
internal val LightParticlePalette = listOf(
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
internal val DarkParticlePalette = listOf(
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
internal val ParticleSizes = floatArrayOf(0.7f, 1.1f, 1.6f, 2.2f)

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
