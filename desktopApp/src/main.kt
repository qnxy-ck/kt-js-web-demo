package org.example.demo

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Dimension

/**
 * 桌面端应用入口（JVM）
 *
 * 创建 Compose Desktop 窗口并加载共享的 [App] 界面；
 * 限制窗口最小尺寸，保证左侧联系人栏与右侧聊天区可以同时展示。
 */
fun main() {
    // macOS：让原生窗口标题栏/外观跟随系统深浅色（默认 AWT 应用会固定为浅色）
    // 必须在 AWT / Compose 初始化前设置系统属性，运行期切换系统主题时标题栏也会同步变化
    System.setProperty("apple.awt.application.appearance", "system")
    application {
        // 初始窗口尺寸 1000x700dp
        val state = rememberWindowState(width = 1000.dp, height = 700.dp)
        Window(
            onCloseRequest = ::exitApplication,
            state = state,
            title = "kt-js-web-demo"
        ) {
            // 最小窗口 820x560px：宽度高于移动端断点 720dp，保证桌面端始终显示双栏布局
            LaunchedEffect(Unit) {
                window.minimumSize = Dimension(820, 560)
            }
            // 加载 Web 与桌面端共享的 Compose Multiplatform 界面
            App()
        }
    }
}
