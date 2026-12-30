/*
 * ChatArea.kt —— 右侧聊天区与消息气泡组件
 *
 * 文件职责：
 * 1. 提供 ChatArea 组合根：顶部标题栏 + 消息列表 + 底部输入区；
 * 2. 将标题栏、消息列表/吸顶头像、输入栏拆分为独立组件，降低组合嵌套；
 * 3. 提供消息气泡组件，区分自己/对方气泡、群聊头像与连续消息段对齐。
 *
 * 架构约定：
 * - 只负责展示与交互事件转发，所有业务状态由 ChatState 管理；
 * - 颜色通过 ChatColors.kt 的 @Composable getter 获取，自动适配深浅色主题。
 */
@file:Suppress("DestructuringDeclaration")
package org.example.demo.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import org.example.demo.api.chat.ChatType
import org.example.demo.data.Message
import org.example.demo.theme.WeChatGreen

/**
 * 右侧聊天区域：顶部标题栏 + 消息列表 + 底部输入区
 *
 * 纵向三段式结构（Column + weight）：
 * 1. 顶部 ChatHeader：返回按钮（仅移动端）、会话头像/名称、群聊成员数，加载消息时显示细进度条；
 * 2. 中部 ChatMessageList：weight(1f) 占满剩余空间，消息带新增/移动动画，群聊连续消息顶部显示吸顶头像；
 * 3. 底部 ChatInputBar：多行输入框 + 发送按钮，配合外层 imePadding 避让软键盘。
 *
 * @param chat 当前聊天
 * @param currentUserId 当前用户 id（优先用于判断消息是否为自己发送）
 * @param currentUsername 当前用户名（历史消息缺少 senderId 时回退比较）
 * @param senderAvatars 用户 id -> 头像字符映射
 * @param chatAvatarText 标题栏头像显示文本
 * @param input 输入框内容
 * @param onInputChange 输入内容变化回调
 * @param onSend 发送消息回调
 * @param listState 消息列表滚动状态
 * @param loadingMessages 是否正在加载历史消息
 * @param onBack 移动端返回按钮回调（桌面端为 null 不显示）
 * @param onGroupAvatarClick 群聊点击标题栏头像打开群组资料卡回调
 */
@Composable
internal fun ChatArea(
    chat: org.example.demo.data.Chat,
    currentUserId: String,
    currentUsername: String,
    senderAvatars: Map<String, String>,
    chatAvatarText: String,
    input: String,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    listState: LazyListState,
    loadingMessages: Boolean,
    onBack: (() -> Unit)? = null,
    onGroupAvatarClick: (() -> Unit)? = null
) {
    // 输入框焦点控制器：发送消息后 / 切换会话后主动获取焦点，保证可以直接连续输入与发送
    val inputFocusRequester = remember { FocusRequester() }

    // 每次切换到新会话时等待 ChatArea 完成挂载后聚焦输入框；
    // 稍作延迟以避开 AnimatedContent 入场切换阶段，此时 FocusTarget 可能尚未附加
    LaunchedEffect(chat.id) {
        delay(80.milliseconds)
        try {
            inputFocusRequester.requestFocus()
        } catch (_: IllegalStateException) {
            // 输入框尚未附加到布局树时忽略焦点请求
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ChatBg)
    ) {
        // 顶部标题栏（包含会话信息、群聊成员数与消息加载进度条）
        ChatHeader(
            chat = chat,
            chatAvatarText = chatAvatarText,
            loadingMessages = loadingMessages,
            onBack = onBack,
            onGroupAvatarClick = onGroupAvatarClick
        )
        // 消息列表：weight(1f) 占满标题栏与输入区之间的全部空间
        ChatMessageList(
            chat = chat,
            currentUserId = currentUserId,
            currentUsername = currentUsername,
            senderAvatars = senderAvatars,
            listState = listState,
            loadingMessages = loadingMessages,
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
        HorizontalDivider(color = DividerColor)
        // 底部消息输入区：多行输入框 + 发送按钮
        ChatInputBar(
            input = input,
            onInputChange = onInputChange,
            onSend = onSend,
            inputFocusRequester = inputFocusRequester
        )
    }
}

/**
 * 聊天区顶部标题栏与消息加载进度条：
 * - 移动端 onBack 非空时显示“‹ 返回”按钮，左右内边距收窄为 8dp；
 * - 群聊头像为蓝色底且可点击打开群组信息，私聊头像为微信绿底；
 * - 群聊标题下方显示成员数量；加载历史消息时在分割线下显示 2dp 细进度条。
 */
@Composable
private fun ChatHeader(
    chat: org.example.demo.data.Chat,
    chatAvatarText: String,
    loadingMessages: Boolean,
    onBack: (() -> Unit)?,
    onGroupAvatarClick: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(HeaderBg)
            .padding(horizontal = if (onBack != null) 8.dp else 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 移动端返回按钮：触发 closeChat() 清空当前会话，回到列表页
        if (onBack != null) {
            TextButton(onClick = onBack) {
                Text("‹ 返回", color = TextPrimary)
            }
        }
        ChatHeaderAvatar(
            text = chatAvatarText,
            onClick = onGroupAvatarClick
        )
        Spacer(Modifier.width(10.dp))
        // 标题列占满剩余宽度，名称过长省略；群聊在下方额外显示成员数量副标题
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = chat.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (chat.type == ChatType.GROUP) {
                Text(
                    text = "${chat.participants.size} 位成员",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }
    }
    HorizontalDivider(color = DividerColor)
    // 加载消息时的细进度条：已有消息时仅在标题栏下方显示，不遮挡现有内容
    if (loadingMessages) {
        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth().height(2.dp),
            color = WeChatGreen,
            trackColor = Color.Transparent
        )
    }
}

/**
 * 标题栏会话头像：群聊可点击打开群组信息（蓝色底），私聊为普通头像（微信绿底）。
 * 点击区域裁剪为 8dp 圆角并绑定点击手势。
 */
@Composable
private fun ChatHeaderAvatar(text: String, onClick: (() -> Unit)?) {
    if (onClick != null) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onClick)
        ) {
            Avatar(text = text, size = 36.dp, background = Color(0xFF5B8FF9))
        }
    } else {
        Avatar(text = text, size = 36.dp, background = WeChatGreen)
    }
}

/**
 * 消息列表区：加载态、消息列表与群聊吸顶头像。
 *
 * - 首次加载且消息为空时居中显示圆形进度圈；
 * - 消息列表以 message.id 为 key，配合 animateItem() 做新增/移动动画；
 * - 群聊连续同一发送者消息段首显示头像，顶部可见段跨过屏幕时显示吸顶头像；
 * - 水平 18dp、垂直 12dp 内边距 + 14dp 行间距保证气泡阅读舒适。
 */
@Composable
private fun ChatMessageList(
    chat: org.example.demo.data.Chat,
    currentUserId: String,
    currentUsername: String,
    senderAvatars: Map<String, String>,
    listState: LazyListState,
    loadingMessages: Boolean,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        // 首次加载（加载中且列表为空）显示居中圆形进度圈
        if (loadingMessages && chat.messages.isEmpty()) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center).size(32.dp),
                strokeWidth = 3.dp,
                color = WeChatGreen
            )
            return@Box
        }

        // 是否群聊决定是否展示发送者头像/昵称与吸顶逻辑
        val isGroupChat = chat.type == ChatType.GROUP
        val messages = chat.messages
        // 计算当前吸顶头像对应的消息（段首已滚出屏幕或首条消息被向上裁切时）
        val sticky = computeStickyMessage(messages, isGroupChat, listState)

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            itemsIndexed(messages, key = { _, message -> message.id }) { index, message ->
                // 是否为自己发送：优先比较稳定的 senderId，历史数据缺失时按发送者名称回退
                val isSelf = isSelfMessage(message, currentUserId, currentUsername)
                // 是否连续同一发送者消息段的第一条：仅段首显示头像，后续消息留等宽占位保证气泡对齐
                val isRunStart = index == 0 || senderKey(messages[index - 1]) != senderKey(message)
                // 若顶部吸顶头像正对应本条，则隐藏行内头像，避免出现两个头像
                val showAvatar = isGroupChat && isRunStart && index != sticky.index
                MessageBubble(
                    message = message,
                    isSelf = isSelf,
                    showSenderName = isGroupChat && !isSelf && isRunStart,
                    isGroup = isGroupChat,
                    showAvatar = showAvatar,
                    avatarText = senderAvatars[message.senderId] ?: message.from
                )
            }
        }

        sticky.message?.let { topMessage ->
            StickyMessageHeader(
                message = topMessage,
                isSelf = isSelfMessage(topMessage, currentUserId, currentUsername),
                avatarText = senderAvatars[topMessage.senderId] ?: topMessage.from
            )
        }
    }
}

/**
 * 群聊吸顶状态：
 * - index 为需要吸顶的消息下标（-1 表示当前不需要吸顶）；
 * - message 为对应的顶部可见消息（null 表示无需展示吸顶头像）。
 */
private data class StickyMessageState(val index: Int, val message: Message?)

/**
 * 计算当前是否需要吸顶头像及吸顶消息：
 * 1. 顶部可见消息与上一条消息属于同一发送者（说明当前段起点已滚出屏幕顶部）；
 * 2. 或首条可见消息本身被向上滚出一部分（scrollOffset > 0），其行内头像即将被裁切。
 * 非群聊或消息为空时直接返回无需吸顶状态。
 */
private fun computeStickyMessage(
    messages: List<Message>,
    isGroupChat: Boolean,
    listState: LazyListState
): StickyMessageState {
    if (!isGroupChat || messages.isEmpty()) return StickyMessageState(-1, null)
    val firstVisibleIndex = listState.firstVisibleItemIndex.coerceIn(0, messages.lastIndex)
    val sameSenderAsPrevious = firstVisibleIndex > 0 &&
        senderKey(messages[firstVisibleIndex - 1]) == senderKey(messages[firstVisibleIndex])
    val offsetPastTop = listState.firstVisibleItemScrollOffset > 0
    val stickyActive = sameSenderAsPrevious || offsetPastTop
    val stickyIndex = if (stickyActive) firstVisibleIndex else -1
    return StickyMessageState(
        index = stickyIndex,
        message = if (stickyIndex >= 0) messages.getOrNull(stickyIndex) else null
    )
}

/**
 * 群聊连续发送时固定在顶部的头像与昵称：
 * 自己消息靠右吸顶，对方消息靠左吸顶；对方消息同时在头像右侧显示发送者昵称。
 */
@Composable
private fun BoxScope.StickyMessageHeader(
    message: Message,
    isSelf: Boolean,
    avatarText: String
) {
    Row(
        modifier = Modifier
            .align(if (isSelf) Alignment.TopEnd else Alignment.TopStart)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Avatar(text = avatarText, size = 36.dp, background = WeChatGreen)
        if (!isSelf) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = message.from,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(ChatBg.copy(alpha = 0.92f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }
    }
}

/**
 * 判断消息是否为自己发送：优先比较稳定可靠的 senderId；历史数据可能缺少 senderId（为空白），
 * 此时回退为按发送者名称 from 与当前用户名比较。
 */
private fun isSelfMessage(message: Message, currentUserId: String, currentUsername: String): Boolean =
    if (message.senderId.isNotBlank()) {
        message.senderId == currentUserId
    } else {
        message.from == currentUsername
    }

/**
 * 连续同一发送者消息段判定 key：优先使用 senderId，缺失 senderId 的历史数据回退用 from。
 */
private fun senderKey(message: Message): String = message.senderId.ifBlank { message.from }

/**
 * 底部消息输入区：输入框 weight(1f) 占满左侧，右侧为固定高度 44dp 的发送按钮。
 *
 * 输入框说明：
 * - onPreviewKeyEvent 拦截 Enter / 小键盘 Enter：未按 Shift 时直接发送并消费事件，
 *   Shift+Enter 返回 false 交由输入框默认行为插入换行；
 * - maxLines = 4 限制最多增长到 4 行后内部滚动；
 * - 输入框始终可用（发送中不禁用），发送后主动 requestFocus 保证可以连续输入/发送；
 * - 发送中的进度动画显示在对应待发送消息气泡旁，而不是按钮上。
 */
@Composable
private fun ChatInputBar(
    input: String,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    inputFocusRequester: FocusRequester
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(InputBarBg)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 多行消息输入框
        OutlinedTextField(
            value = input,
            onValueChange = onInputChange,
            modifier = Modifier
                .weight(1f)
                .focusRequester(inputFocusRequester)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown &&
                        (event.key == Key.Enter || event.key == Key.NumPadEnter) &&
                        !event.isShiftPressed
                    ) {
                        onSend()
                        inputFocusRequester.requestFocus()
                        true
                    } else {
                        false
                    }
                },
            placeholder = { Text("输入消息...", color = TextSecondary) },
            maxLines = 4,
            shape = RoundedCornerShape(8.dp),
            keyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = {
                onSend()
                inputFocusRequester.requestFocus()
            })
        )
        Spacer(Modifier.width(10.dp))
        // 发送按钮：只要有输入内容即可点击（发送中也不禁用，支持连续发送多条消息）
        Button(
            onClick = {
                onSend()
                inputFocusRequester.requestFocus()
            },
            enabled = input.isNotBlank(),
            colors = ButtonDefaults.buttonColors(
                containerColor = WeChatGreen,
                disabledContainerColor = SendDisabledBg
            ),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.height(44.dp)
        ) {
            Text("发送", color = Color.White)
        }
    }
}

/**
 * 消息气泡组件：自己消息靠右绿色气泡，对方消息靠左白色气泡。
 *
 * 布局细节：
 * - 私聊不展示头像，仅按 isSelf 控制整列靠左/靠右；
 * - 群聊横向排列“头像 + 气泡内容”，自己消息头像在右、对方头像在左；
 * - 同一发送者连续消息中仅第一条展示头像，其余消息用等宽占位保持气泡对齐；
 * - 群聊对方消息在气泡上方显示发送者昵称（showSenderName = true）。
 *
 * @param message 消息数据
 * @param isSelf 是否自己发送
 * @param showSenderName 是否显示发送者名称（群聊中对方消息段首显示）
 * @param isGroup 是否群聊
 * @param showAvatar 是否展示行内头像
 * @param avatarText 头像显示字符
 */
@Composable
private fun MessageBubble(
    message: Message,
    isSelf: Boolean,
    showSenderName: Boolean,
    isGroup: Boolean = false,
    showAvatar: Boolean = false,
    avatarText: String = ""
) {
    if (!isGroup) {
        // 私聊：保持简单布局，仅气泡左右对齐，不展示头像
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = if (isSelf) Alignment.End else Alignment.Start
        ) {
            MessageContent(message = message, isSelf = isSelf, showSenderName = showSenderName)
        }
        return
    }

    // 群聊：头像 + 消息内容横向排列；头像尺寸 36dp，与气泡间距 8dp
    val avatarSize = 36.dp
    val avatarGap = 8.dp
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isSelf) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        // 对方消息：左侧头像或等宽占位
        if (!isSelf) {
            MessageAvatarSlot(show = showAvatar, text = avatarText, size = avatarSize, gap = avatarGap)
        }
        Column(
            modifier = Modifier.weight(1f, fill = false),
            horizontalAlignment = if (isSelf) Alignment.End else Alignment.Start
        ) {
            MessageContent(message = message, isSelf = isSelf, showSenderName = showSenderName)
        }
        // 自己消息：右侧头像或等宽占位
        if (isSelf) {
            MessageAvatarSlot(show = showAvatar, text = avatarText, size = avatarSize, gap = avatarGap, trailing = true)
        }
    }
}

/**
 * 群聊消息左右头像或等宽占位：show 为 true 时绘制头像与间距，否则仅绘制同宽 Spacer，
 * 保证同一段连续消息的气泡保持对齐；trailing 控制间距在头像前还是头像后。
 */
@Composable
private fun MessageAvatarSlot(
    show: Boolean,
    text: String,
    size: androidx.compose.ui.unit.Dp,
    gap: androidx.compose.ui.unit.Dp,
    trailing: Boolean = false
) {
    if (show) {
        if (trailing) Spacer(Modifier.width(gap))
        Avatar(text = text, size = size, background = WeChatGreen)
        if (!trailing) Spacer(Modifier.width(gap))
    } else {
        Spacer(Modifier.width(size + gap))
    }
}

/**
 * 消息气泡内容：可选发送者昵称 + 待发送进度圈 + 气泡本体。
 * 群聊对方消息的发送者昵称使用小号次要文字置于气泡上方左侧。
 */
@Composable
private fun MessageContent(
    message: Message,
    isSelf: Boolean,
    showSenderName: Boolean
) {
    // 群聊对方消息的发送者昵称：小号次要文字，置于气泡上方左侧
    if (showSenderName) {
        Text(
            text = message.from,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            modifier = Modifier.padding(start = 4.dp, bottom = 3.dp)
        )
    }
    // 气泡行：待发送消息在气泡左侧显示小进度圈，确认后随占位消息一起替换为真实消息
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (message.isPending) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = WeChatGreen
            )
            Spacer(Modifier.width(6.dp))
        }
        // 气泡主体：最大宽度 360dp；自己消息用 SelfBubble 底色且无边框，
        // 对方消息用 OtherBubble 底色并加 1dp DividerColor 描边（深色主题下与背景拉开层次）
        Box(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (isSelf) SelfBubble else OtherBubble)
                .border(
                    width = if (isSelf) 0.dp else 1.dp,
                    color = if (isSelf) Color.Transparent else DividerColor,
                    shape = RoundedCornerShape(8.dp)
                )
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            // 消息正文统一使用 TextPrimary，保证在浅色/深色气泡底色上都有足够对比度
            Text(
                text = message.content,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )
        }
    }
}
