/**
 * 文件：AuthBackground.kt
 * 职责：为登录页与注册页提供统一的认证区背景容器 [AuthBackground]。
 *
 * 当前实现采用跟随主题的纯色背景（MaterialTheme.colorScheme.background），
 * 与聊天页等其它页面的底色保持一致；页面切换的视觉重点交给 AuthScreenSwitcher 的粒子动画，
 * 登录/注册的区分则通过卡片内的标题、表单与按钮体现，不再额外绘制漂浮圆形或渐变装饰。
 */
package org.example.demo.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * 登录/注册页统一背景
 *
 * 采用简洁的纯色背景（与聊天页保持一致），不再使用装饰性漂浮圆形/渐变，
 * 页面区分通过卡片内容与切换过渡动画体现。
 *
 * 行为说明：
 * - 使用 [MaterialTheme.colorScheme] 的 `background` 语义色，浅色/深色主题切换时底色会自动更新；
 * - 在调用方修饰符处理后的可用空间内铺满，并将 `content` 在水平和垂直方向居中；
 * - 安全区、输入法避让与外边距不在此处处理，由调用方（登录页/注册页）通过传入的
 *   [modifier] 组合 `safeContentPadding()`、`imePadding()` 与 `padding()` 完成；
 * - 调用方传入的 [modifier] 排序在内部 `fillMaxSize()` 与 `background()` 之前，
 *   因此 `background` 只覆盖经调用方 padding 约束后的 Box 区域；外层 AuthScreenSwitcher
 *   已铺设同色背景，被 padding 留出的边缘不会露出异色。
 *
 * @param modifier 调用方附加到根 [Box] 上的修饰符，用于尺寸、系统栏/输入法避让及内边距控制。
 * @param content 位于 [BoxScope] 中的页面内容，可直接使用 `align` 等 Box 作用域能力进行定位。
 */
@Composable
fun AuthBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        // 填满调用方修饰符约束后的可用空间；单独使用时也能撑满父容器
        modifier = modifier
            .fillMaxSize()
            // 语义化背景色（浅色 #F5F5F5 / 深色 #121212），随系统主题自动切换
            .background(MaterialTheme.colorScheme.background),
        // 内容在可用区域内水平、垂直居中；外边距由调用方 modifier 决定
        contentAlignment = Alignment.Center,
        // 将 BoxScope 直接传给内容，子项可使用 Box 作用域内的对齐与定位 API
        content = content
    )
}
