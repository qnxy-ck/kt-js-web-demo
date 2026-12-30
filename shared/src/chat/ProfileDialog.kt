/*
 * ProfileDialog.kt —— 当前用户个人信息编辑弹窗
 */
package org.example.demo.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.example.demo.data.User
import org.example.demo.data.displayUniqueId
import org.example.demo.data.firstGlyph
import org.example.demo.data.formatDateTime
import org.example.demo.theme.WeChatGreen

/**
 * 个人信息弹窗：查看账号，修改昵称和头像，保存后同步到服务端
 *
 * 交互与数据约定：
 * - “账号”（user.username）只读展示，不可修改；
 * - “昵称”输入框带本地 20 字长度限制，空白昵称禁用保存按钮；
 * - “头像”可选择预设 emoji 或“默认首字符”：内部用空字符串 "" 代表默认头像，
 *   默认头像字形随正在编辑的昵称实时变化（昵称清空时回退到用户名首字形）；
 * - 保存/关闭行为：saving 为 true 时禁止关闭弹窗、禁用所有输入与按钮，保存按钮显示“进度圈 + 保存中...”；
 * - 保存结果（成功关闭或失败提示）由外层的 ChatState.profileSaving / profileError 驱动。
 *
 * @param user 当前登录用户（提供账号、初始昵称与初始头像）
 * @param deviceName 当前设备名称
 * @param saving 是否正在提交保存
 * @param error 保存失败时的错误信息
 * @param onDismiss 关闭弹窗回调
 * @param onSave 保存回调（新昵称，新头像；空串表示默认首字符头像）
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
    // 兼容旧数据：若服务端存的是“用户名首字符”这一默认头像，则视为未自定义头像（""），
    // 这样编辑昵称时默认头像能继续跟随昵称变化，而不是被固定成旧的首字符
    val initialDefault = firstGlyph(user.name).uppercase()
    // 弹窗内草稿状态：只有点击“保存”才会通过 onSave 提交，取消/关闭则丢弃
    var displayName by remember { mutableStateOf(user.name) }
    // 空字符串表示使用默认首字符头像（随昵称自动变化）
    var avatar by remember { mutableStateOf(if (user.avatar == initialDefault) "" else user.avatar) }
    // 默认头像字形：取当前去首尾空白后的昵称首字形；昵称为空时回退到用户名，保证始终有字可显示
    val defaultGlyph = firstGlyph(displayName.trim().ifBlank { user.username }).uppercase()
    // 预览头像取实际选择值，空串时使用上面的默认字形
    val currentGlyph = avatar.ifBlank { defaultGlyph }

    // Dialog 关闭请求（点击遮罩/返回键/Esc）：保存进行中直接忽略，避免请求中途丢失状态
    Dialog(onDismissRequest = { if (!saving) onDismiss() }) {
        ChatDialogCard(maxWidth = 420.dp) {
            // 标题：左对齐铺满
            ChatDialogTitle("个人信息")
            Spacer(Modifier.height(14.dp))
            // 大号头像 + 当前昵称预览：随昵称输入或头像选择实时更新
            ProfileAvatarPreview(
                avatarGlyph = currentGlyph,
                displayName = displayName.trim().ifBlank { user.username }
            )
            Spacer(Modifier.height(10.dp))
            // 只读身份信息：账号、唯一 ID、注册时间、当前设备均不可修改
            ProfileIdentityRows(user = user, deviceName = deviceName)
            Spacer(Modifier.height(8.dp))
            // 昵称输入框：onValueChange 拦截超过 20 个字符的输入，保存中禁用
            ProfileNicknameField(
                displayName = displayName,
                enabled = !saving,
                onNameChange = { if (it.length <= 20) displayName = it }
            )
            Spacer(Modifier.height(14.dp))
            // 头像选择区：第 0 项为动态默认首字符头像，其后为预设 emoji，每行 6 个
            Text(
                text = "选择头像",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            AvatarPickerGrid(
                presets = ProfileAvatarPresets,
                selectedAvatar = avatar,
                defaultGlyph = defaultGlyph,
                enabled = !saving,
                onSelect = { avatar = it }
            )
            // 服务端返回的保存错误：出现/消失时淡入淡出，左对齐显示在按钮上方
            ProfileSaveError(error)
            Spacer(Modifier.height(16.dp))
            // 底部按钮行：取消 / 保存等宽排列；保存中禁用并显示进度圈 + “保存中...”
            ChatDialogActions(
                confirmText = "保存",
                onCancel = onDismiss,
                onConfirm = { onSave(displayName, avatar) },
                cancelEnabled = !saving,
                confirmEnabled = !saving && displayName.isNotBlank(),
                loading = saving,
                loadingText = "保存中..."
            )
        }
    }
}

/**
 * 大号头像与昵称实时预览：头像取当前实际选择值或默认首字符，
 * 昵称取输入框实时内容（为空时回退用户名）。
 */
@Composable
private fun ProfileAvatarPreview(avatarGlyph: String, displayName: String) {
    Avatar(text = avatarGlyph, size = 72.dp, background = WeChatGreen)
    Spacer(Modifier.height(8.dp))
    Text(
        text = displayName,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = TextPrimary
    )
}

/**
 * 只读身份信息：账号、唯一 ID（可复制）、注册时间（UTC Instant 按本地时区展示）与当前设备。
 */
@Composable
private fun ProfileIdentityRows(user: User, deviceName: String) {
    ProfileInfoRow(label = "账号", value = user.username)
    ProfileInfoRow(label = "唯一 ID", value = displayUniqueId(user.id), copyable = true)
    if (user.createdAt.toEpochMilliseconds() > 0L) {
        ProfileInfoRow(label = "注册时间", value = formatDateTime(user.createdAt))
    }
    ProfileInfoRow(label = "当前设备", value = deviceName)
}

/**
 * 昵称输入框：onValueChange 中拦截超过 20 个字符的输入；保存中禁用。
 */
@Composable
private fun ProfileNicknameField(
    displayName: String,
    enabled: Boolean,
    onNameChange: (String) -> Unit
) {
    OutlinedTextField(
        value = displayName,
        onValueChange = onNameChange,
        label = { Text("昵称") },
        singleLine = true,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth()
    )
}

/**
 * 保存失败错误提示：error 非空时显示在最下方，出现 150ms 淡入、消失 100ms 淡出。
 */
@Composable
private fun ProfileSaveError(error: String?) {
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
}
