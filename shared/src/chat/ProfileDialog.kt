/*
 * ProfileDialog.kt —— 当前用户个人信息编辑弹窗
 */
package org.example.demo.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import org.example.demo.data.displayUniqueId
import org.example.demo.data.firstGlyph
import org.example.demo.data.formatDateTime
import org.example.demo.data.User
import org.example.demo.theme.WeChatGreen

/**
 * 个人信息弹窗：查看账号，修改昵称和头像，保存后同步到服务端
 *
 * 交互与数据约定：
 * - 「账号」（user.username）只读展示，不可修改；
 * - 「昵称」输入框带本地 20 字长度限制，空白昵称禁用保存按钮；
 * - 「头像」可选择预设 emoji 或「默认首字符」：内部用空字符串 "" 代表默认头像，
 *   默认头像字形随正在编辑的昵称实时变化（昵称清空时回退到用户名首字形）；
 * - 保存/关闭行为：saving 为 true 时禁止关闭弹窗、禁用所有输入与按钮，保存按钮显示「保存中...」；
 * - 保存结果（成功关闭或失败提示）由外层的 ChatState.profileSaving / profileError 驱动。
 *
 * @param user 当前登录用户（提供账号、初始昵称与初始头像）
 * @param saving 是否正在提交保存
 * @param error 保存失败时的错误信息（为 null 时不显示错误行）
 * @param onDismiss 关闭弹窗回调
 * @param onSave 保存回调，参数依次为（新昵称，新头像；空串表示默认首字符头像）
 */
@Composable
internal fun ProfileDialog(
    user: User,
    deviceName: String,
    saving: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    // 兼容旧数据：若服务端存的是「用户名首字符」这一默认头像，则视为未自定义头像（""），
    // 这样编辑昵称时默认头像能继续跟随昵称变化，而不是被固定成旧的首字符。
    val initialDefault = firstGlyph(user.name).uppercase()
    // 弹窗内的草稿状态：只有点击「保存」才会通过 onSave 提交，取消/关闭则丢弃
    var displayName by remember { mutableStateOf(user.name) }
    // 空字符串表示使用默认首字符头像（随昵称自动变化）
    var avatar by remember { mutableStateOf(if (user.avatar == initialDefault) "" else user.avatar) }
    // 默认头像字形：取当前（去首尾空白后的）昵称首字形；昵称为空时回退到用户名，保证始终有字可显示
    val defaultGlyph = firstGlyph(displayName.trim().ifBlank { user.username }).uppercase()
    // 预览头像取实际选择值，空串时使用上面的默认字形
    val currentGlyph = avatar.ifBlank { defaultGlyph }

    // Dialog 关闭请求（点击遮罩/按返回键/Esc）：保存进行中直接忽略，避免请求中途丢失状态
    Dialog(onDismissRequest = { if (!saving) onDismiss() }) {
        // 卡片最大宽度 420dp 且自适应屏幕（fillMaxWidth 配合 padding 12dp 防止窄屏贴边）
        Surface(
            modifier = Modifier
                .padding(12.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = DialogBg
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 标题：左对齐铺满
                Text(
                    text = "个人信息",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(14.dp))
                // 大号头像实时预览：会随昵称输入或下方头像选择即时更新
                Avatar(
                    text = currentGlyph,
                    size = 72.dp,
                    background = WeChatGreen
                )
                Spacer(Modifier.height(8.dp))
                // 当前昵称预览（随输入实时变化），与联系人信息弹窗的头部排版保持一致
                Text(
                    text = displayName.trim().ifBlank { user.username },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Spacer(Modifier.height(10.dp))

                // 只读身份信息：账号、唯一 ID、注册时间、当前设备均不可修改（与联系人信息弹窗一致）
                ProfileInfoRow(label = "账号", value = user.username)
                ProfileInfoRow(label = "唯一 ID", value = displayUniqueId(user.id), copyable = true)
                if (user.createdAt > 0L) {
                    ProfileInfoRow(label = "注册时间", value = formatDateTime(user.createdAt))
                }
                ProfileInfoRow(label = "当前设备", value = deviceName)
                Spacer(Modifier.height(8.dp))

                // 昵称输入框：onValueChange 中拦截超过 20 个字符的输入；保存中禁用
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { if (it.length <= 20) displayName = it },
                    label = { Text("昵称") },
                    singleLine = true,
                    enabled = !saving,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(14.dp))

                // 头像选择区标题
                Text(
                    text = "选择头像",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))

                // 头像候选网格：第 0 项为特殊占位 "__default__"（渲染为默认首字符头像），
                // 其后为 12 个预设 emoji；按每行 6 个 chunked 分组渲染。
                val tiles = listOf("__default__") + ProfileAvatarPresets
                tiles.chunked(6).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { item ->
                            val isDefault = item == "__default__"
                            // 默认项显示动态首字符；预设项显示对应 emoji
                            val glyph = if (isDefault) defaultGlyph else item
                            // 选中判定：默认项看 avatar 是否为空串；预设项看是否与当前 avatar 完全相等
                            val selected = if (isDefault) avatar.isBlank() else avatar == item
                            // 圆形头像候选块：选中态使用主题 primary 色系 + 2dp 主色描边，
                            // 未选中态使用 surfaceVariant 底色 + 1dp outlineVariant 细描边；
                            // 点击默认项把 avatar 置空串（表示跟随昵称的默认头像），点击预设项写入该 emoji。
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    .border(
                                        BorderStroke(
                                            if (selected) 2.dp else 1.dp,
                                            if (selected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        CircleShape
                                    )
                                    .clickable(enabled = !saving) { avatar = if (isDefault) "" else glyph },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = glyph, fontSize = 20.sp, color = TextPrimary)
                            }
                        }
                    }
                }

                // 服务端返回的保存错误：出现/消失时淡入淡出，左对齐显示在按钮上方
                AnimatedVisibility(
                    visible = error != null,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(100))
                ) {
                    Text(
                        text = error.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                }
                Spacer(Modifier.height(16.dp))

                // 底部按钮行：取消 / 保存 等宽（各 weight(1f)），间距 10dp，统一高度 42dp
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onDismiss,
                        enabled = !saving,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CancelButtonBg,
                            contentColor = TextPrimary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) {
                        Text("取消")
                    }
                    // 保存按钮：仅当未在保存中且昵称非空白时可用；
                    // 保存中禁用并显示「进度圈 + 保存中...」反馈，防止重复提交。
                    Button(
                        onClick = { onSave(displayName, avatar) },
                        enabled = !saving && displayName.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = WeChatGreen),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) {
                        if (saving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("保存中...", color = Color.White)
                        } else {
                            Text("保存", color = Color.White)
                        }
                    }
                }
            }
        }
    }
}
