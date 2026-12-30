/**
 * 文件：Theme.kt
 * 职责：定义应用统一的 Material 3 配色方案与主题入口 [AppTheme]。
 *
 * 设计说明：
 * - 以微信风格绿色 [WeChatGreen] 作为品牌主色，登录/注册页与聊天页共享同一套语义色；
 * - 分别提供浅色 [LightColors] 与深色 [DarkColors] 两套调色板，由 [AppTheme] 根据系统外观自动切换；
 * - 界面组件统一通过 MaterialTheme.colorScheme 的语义角色取色，而不是各自硬编码颜色，
 *   这样切换深浅色或后续调整品牌色时无需逐个修改页面。
 */
package org.example.demo.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** 微信风格主色（登录前、登录后统一使用） */
// 浅色主题直接将其作为 primary；深色主题为避免在暗底上发灰，改用更亮的 #2BD67B 作为 primary。
val WeChatGreen = Color(0xFF07C160)

/**
 * 浅色主题调色板
 *
 * 只显式覆盖应用实际使用的 Material 3 颜色角色，未列出的角色（如 tertiary、errorContainer 等）
 * 由 [lightColorScheme] 的默认值补全，避免维护无意义的色值。
 */
private val LightColors = lightColorScheme(
    // 品牌主色与主色上的内容色：用于主按钮、输入框聚焦指示、进度指示器、链接等强调元素
    primary = WeChatGreen,
    onPrimary = Color.White,
    // 主色容器：浅绿底色配深绿文字，可用于选中态、标签或强调区块
    primaryContainer = Color(0xFFDDF6E8),
    onPrimaryContainer = Color(0xFF085C31),
    // 辅助色：比主色更柔和沉稳的绿色，用于次级强调元素
    secondary = Color(0xFF4C9A6A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE7F4EC),
    onSecondaryContainer = Color(0xFF1F4D31),
    // 页面底色与底色上的正文色：AuthBackground 以及认证页切换容器都使用 background 作为页面底色
    background = Color(0xFFF5F5F5),
    onBackground = Color(0xFF191919),
    // 卡片、弹层等承托表面：登录/注册卡片容器使用 surface，卡片内正文使用 onSurface
    surface = Color.White,
    onSurface = Color(0xFF191919),
    // 弱强调表面：surfaceVariant 用作顶部线性进度条轨道；onSurfaceVariant 用于副标题、提示等次要文字
    surfaceVariant = Color(0xFFEDEDED),
    onSurfaceVariant = Color(0xFF8A8A8A),
    // 与 background 同值的容器底色，用于需要与页面背景自然融合的容器表面
    surfaceContainer = Color(0xFFF5F5F5),
    // 细描边：登录/注册卡片 1dp 边框使用 outlineVariant，在白色卡片与浅灰背景之间提供克制分隔
    outlineVariant = Color(0xFFE3E3E3),
    // 错误文字：用于表单校验错误、后端/网络错误提示等
    error = Color(0xFFFA5151)
)

/**
 * 深色主题调色板
 *
 * 深色下品牌绿适当提亮（#2BD67B），并搭配深色 onPrimary 保证按钮文字对比度；
 * 背景层次大致由页面底色 #121212、容器 #161616、卡片表面 #1E1E1E 到弱强调表面 #2A2A2A 逐级抬升。
 */
private val DarkColors = darkColorScheme(
    // 提亮后的品牌主色：适配深色背景，避免 #07C160 在暗底上显得沉闷；onPrimary 用深绿反衬亮绿按钮
    primary = Color(0xFF2BD67B),
    onPrimary = Color(0xFF062D17),
    // 深绿主色容器与浅绿前景色，保持与浅色主题相同的语义层级
    primaryContainer = Color(0xFF0E3B24),
    onPrimaryContainer = Color(0xFFB8F4D0),
    // 辅助色在深色下同样提亮，onSecondary 使用深色以保证对比度
    secondary = Color(0xFF7BC79A),
    onSecondary = Color(0xFF0A2E1A),
    secondaryContainer = Color(0xFF173B28),
    onSecondaryContainer = Color(0xFFBFEBD1),
    // 页面底色与正文色：深色页面使用近黑底色与浅灰正文，降低大面积高亮造成的视觉疲劳
    background = Color(0xFF121212),
    onBackground = Color(0xFFECECEC),
    // 卡片表面比页面底色略亮，形成清晰的层级；正文使用 onSurface 保持可读性
    surface = Color(0xFF1E1E1E),
    onSurface = Color(0xFFECECEC),
    // 进度条轨道与次要文字：在深色表面上保持柔和但可辨识的对比度
    surfaceVariant = Color(0xFF2A2A2A),
    onSurfaceVariant = Color(0xFFA8A8A8),
    // 深色容器底色，比页面底色略深一点，用于需要与背景融合的容器表面
    surfaceContainer = Color(0xFF161616),
    // 深色卡片边框：比卡片表面略亮，既勾勒轮廓又不会过于抢眼
    outlineVariant = Color(0xFF3A3A3A),
    // 错误文字在深色下提亮为 #FF6B6B，确保在深色卡片上足够醒目
    error = Color(0xFFFF6B6B)
)

/**
 * 应用统一主题：绿色系，自动适配系统深色/浅色模式
 *
 * 通过 [isSystemInDarkTheme] 读取当前系统外观并选择 [DarkColors] 或 [LightColors]；
 * 当系统深浅色设置变化时，该 Composable 会重组并切换到对应调色板。
 * 本应用不启用动态取色，也不覆盖字体排版与形状，未显式指定的部分沿用 Material 3 默认值。
 *
 * @param content 需要包裹在主题作用域内的 Composable 内容，
 * 其内部可通过 [MaterialTheme.colorScheme] 访问当前配色。
 */
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        // 按系统当前深浅色外观二选一；无需额外保存主题状态，外观变化会自动触发重组
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        // 通过 MaterialTheme 的 CompositionLocal 向下提供配色，确保所有子组件读取同一套颜色
        content = content
    )
}
