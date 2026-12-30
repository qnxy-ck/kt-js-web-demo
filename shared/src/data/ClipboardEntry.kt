package org.example.demo.data

import androidx.compose.ui.platform.ClipEntry

/**
 * 创建包含纯文本的剪贴板条目。
 *
 * Compose 新版 Clipboard API 的 [ClipEntry] 在不同平台构造方式不同，
 * 通过 expect/actual 封装，供公共 UI 代码以 suspend 方式写入系统剪贴板。
 */
expect fun plainTextClipEntry(text: String): ClipEntry
