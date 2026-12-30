package org.example.demo.data

import androidx.compose.ui.platform.ClipEntry

/** Web 端（Browser Clipboard API）构造纯文本剪贴板条目 */
actual fun plainTextClipEntry(text: String): ClipEntry = ClipEntry.withPlainText(text)
