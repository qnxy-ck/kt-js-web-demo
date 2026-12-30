package org.example.demo

import androidx.compose.ui.window.ComposeViewport

/**
 * Web 端应用入口（WasmJS）
 *
 * 将共享的 [App] 界面挂载到浏览器页面中：
 * - 由 Compose Multiplatform 的 [ComposeViewport] 接管页面上的容器节点
 * - 与桌面端共用同一套 UI、状态管理与网络层代码
 */
fun main() {
    ComposeViewport {
        App()
    }
}
