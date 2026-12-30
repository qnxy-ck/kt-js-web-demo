/*
 * ChatColors.kt —— 聊天界面配色（自动适配深浅色主题）
 *
 * 每个颜色都是 @Composable getter，在组合/重绘时实时响应系统主题切换。
 */
package org.example.demo.chat

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// ===== 微信风格配色（自动适配深浅色主题） =====
// 说明：每个颜色都写成 `@Composable get()`，而不是普通顶层 val。
// 这样每次重组时都会重新调用 isSystemInDarkTheme()，系统切换深浅色时界面即时更新，
// 且这些 getter 只能在 @Composable 作用域内读取（本文件内的组件 / size 等均可访问）。
// 命名约定：XxxBg 为背景色，XxxFg 为前景（文字）色，XxxBubble 为消息气泡底色。

// 左侧边栏整体背景（浅色：浅灰 #EDEDED；深色：#1B1B1B）
internal val SidebarBg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF1B1B1B) else Color(0xFFEDEDED)
// 侧边栏列表项选中态背景（浅色：#DCDCDC；深色：#2E2E2E）
internal val SidebarSelected: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF2E2E2E) else Color(0xFFDCDCDC)
// 右侧聊天区整体背景（浅色：#F5F5F5；深色：#121212）
internal val ChatBg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF121212) else Color(0xFFF5F5F5)
// 聊天区顶部标题栏背景（浅色与 ChatBg 一致；深色略亮为 #181818，便于区分层次）
internal val HeaderBg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF181818) else Color(0xFFF5F5F5)
// 通用分割线颜色（标题栏下、输入区上、侧边栏内等）
internal val DividerColor: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF2E2E2E) else Color(0xFFE3E3E3)
// 自己发送的消息气泡底色（浅色：微信绿 #95EC69；深色：深绿 #2E7D4F）
internal val SelfBubble: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF2E7D4F) else Color(0xFF95EC69)
// 对方发送的消息气泡底色（浅色：纯白 #FFFFFF；深色：#242424）
internal val OtherBubble: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF242424) else Color(0xFFFFFFFF)
// 主要文字颜色（标题、昵称、消息正文等）
internal val TextPrimary: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFFECECEC) else Color(0xFF191919)
// 次要文字颜色（预览文本、时间提示、分组标题、占位符等）
internal val TextSecondary: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF9E9E9E) else Color(0xFF8A8A8A)
// 桌面端侧边栏拖拽分隔条颜色
internal val ResizeHandleColor: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF3A3A3A) else Color(0xFFD8D8D8)
// 右侧「未选择聊天」占位图标的圆角底块颜色
internal val EmptyIconBg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF2A2A2A) else Color(0xFFDADADA)
// 底部消息输入栏背景
internal val InputBarBg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF1A1A1A) else Color(0xFFFFFFFF)
// 「发送」按钮禁用态背景（输入为空或正在发送时），使用淡绿色暗示不可点击
internal val SendDisabledBg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF2B4A36) else Color(0xFFA8E3BD)
// 弹窗（个人信息 / 发起群聊）的卡片背景
internal val DialogBg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF1E1E1E) else Color(0xFFFFFFFF)
// 弹窗中「取消」等次要按钮的背景
internal val CancelButtonBg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF2A2A2A) else Color(0xFFF2F2F2)
// 「群组」类型标签背景（浅色为淡蓝，深色为深蓝）
internal val GroupTagBg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF1E2A44) else Color(0xFFE6F0FF)
// 「群组」类型标签文字颜色
internal val GroupTagFg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF7FA7FF) else Color(0xFF2F6BFF)
// 「联系人」类型标签背景（浅色为淡绿，深色为深绿）
internal val ContactTagBg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF1C3328) else Color(0xFFE6F7EE)
// 「联系人」类型标签文字颜色
internal val ContactTagFg: Color
    @Composable get() = if (isSystemInDarkTheme()) Color(0xFF6BD69A) else Color(0xFF1A8F52)
