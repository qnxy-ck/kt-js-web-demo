/*
 * AuthParticleOverlay.kt —— 粒子层 Canvas 批量绘制
 */
package org.example.demo.auth

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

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
            (1f - smoothstep(local)).coerceIn(0f, 1f)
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
                        inboundPosition(spec, home, cardCenter, maxScatter, local)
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
                    inboundPosition(spec, home, cardCenter, maxScatter, local)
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
