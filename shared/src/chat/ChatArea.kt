/*
 * ChatArea.kt —— 右侧聊天区与消息气泡组件
 *
 * 包含 ChatArea、MessageBubble、MessageContent。
 */
@file:Suppress("DestructuringDeclaration")
package org.example.demo.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import org.example.demo.data.Chat
import org.example.demo.data.ChatType
import org.example.demo.data.Message
import org.example.demo.theme.WeChatGreen

/**
 * 右侧聊天区域：顶部标题栏 + 消息列表 + 底部输入区
 *
 * 纵向三段式结构（Column + weight）：
 * 1. 顶部标题栏：返回按钮（仅移动端，onBack != null）、会话头像/名称、群聊成员数；
 * 2. 中部消息列表：weight(1f) 占满剩余空间，加载历史时顶部显示 2dp 进度条，
 *    首次加载且暂无消息时居中显示圆形进度圈；消息以 [MessageBubble] 渲染并带新增/移动动画；
 * 3. 底部输入区：多行输入框 + 发送按钮，固定贴在底部，配合外层 imePadding 避让软键盘。
 *
 * @param chat 当前聊天
 * @param currentUserId 当前用户 id（优先用于判断消息是否为自己发送）
 * @param currentUsername 当前用户名（用于区分自己/对方消息气泡，在消息缺少 senderId 时兜底）
 * @param input 输入框内容
 * @param onInputChange 输入内容变化回调
 * @param onSend 发送消息回调
 * @param listState 消息列表滚动状态（由 ChatScreen 持有，便于自动滚动到底部）
 * @param loadingMessages 是否正在加载该会话的消息
 * @param onBack 移动端返回按钮回调（桌面端为 null 不显示）
 */
@Composable
internal fun ChatArea(
    chat: Chat,
    currentUserId: String,
    currentUsername: String,
    senderAvatars: Map<String, String>,
    chatAvatarText: String,
    input: String,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState,
    loadingMessages: Boolean,
    onBack: (() -> Unit)? = null,
    onGroupAvatarClick: (() -> Unit)? = null
) {
    // 输入框焦点控制器：发送消息后 / 切换会话（点击好友或群组）后主动获取焦点，
    // 保证可以直接连续输入与发送
    val inputFocusRequester = remember { FocusRequester() }

    // 每次切换到新的会话（chat.id 变化）时，等 ChatArea 完成挂载后聚焦输入框；
    // 稍作延迟以避开 AnimatedContent 入场切换阶段，握手机器可能尚未附加 FocusTarget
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
        // 顶部标题栏
        // 有返回按钮（移动端）时左右内边距收窄为 8dp，避免「‹ 返回」文字显得过于内缩；
        // 桌面端无返回按钮，使用 20dp 常规内边距。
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
            // 会话头像：群聊蓝色、私聊微信绿，与左侧 ChatItem 保持一致；
            // 群聊时头像可点击打开群组信息弹窗
            if (onGroupAvatarClick != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onGroupAvatarClick() }
                ) {
                    Avatar(
                        text = chatAvatarText,
                        size = 36.dp,
                        background = Color(0xFF5B8FF9)
                    )
                }
            } else {
                Avatar(
                    text = chatAvatarText,
                    size = 36.dp,
                    background = WeChatGreen
                )
            }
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

        // 消息列表：weight(1f) 占据标题栏与输入区之间的全部空间
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            // 首次加载（加载中且列表为空）显示居中圆形进度圈；其余情况渲染 LazyColumn
            if (loadingMessages && chat.messages.isEmpty()) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).size(32.dp),
                    strokeWidth = 3.dp,
                    color = WeChatGreen
                )
            } else {
                // 消息列表：以 message.id 为 key，新增/变化时配合 animateItem() 做位置与淡入动画；
                // 水平 18dp、垂直 12dp 内边距 + 14dp 行间距让气泡之间留出清晰呼吸感。
                val isGroupChat = chat.type == ChatType.GROUP
                val messages = chat.messages
                // 同一发送者用相同 key 判定连续消息段（缺少 senderId 的历史数据回退用 from）
                fun senderKey(message: Message): String =
                    message.senderId.ifBlank { message.from }

                // 判断是否需要显示「吸顶头像」：
                // 1. 顶部可见消息与上一条消息属于同一发送者（说明当前段的起点已滚出屏幕顶部）
                // 2. 或者首条可见消息本身被向上滚出了一部分（scrollOffset > 0），其行内头像即将被裁切
                val firstVisibleIndex = if (messages.isEmpty()) {
                    0
                } else {
                    listState.firstVisibleItemIndex.coerceIn(0, messages.lastIndex)
                }
                val stickyActive = isGroupChat && messages.isNotEmpty() && (
                    (firstVisibleIndex > 0 &&
                        senderKey(messages[firstVisibleIndex - 1]) == senderKey(messages[firstVisibleIndex])) ||
                        listState.firstVisibleItemScrollOffset > 0
                    )
                val stickyIndex = if (stickyActive) firstVisibleIndex else -1
                val stickyMessage = if (stickyIndex >= 0) messages.getOrNull(stickyIndex) else null

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(messages, key = { _, message -> message.id }) { index, message ->
                        Box(modifier = Modifier.animateItem()) {
                            // 是否为自己发送：优先比较稳定可靠的 senderId；
                            // 历史数据可能缺少 senderId（为空白），此时回退为按发送者名称 from 与当前用户名比较。
                            val isSelf = if (message.senderId.isNotBlank()) {
                                message.senderId == currentUserId
                            } else {
                                message.from == currentUsername
                            }
                            // 是否连续同一发送者消息段的第一条：
                            // 仅段首显示头像；后续同发送者消息留出相同宽度的占位，保证气泡左/右对齐一致。
                            val isRunStart = index == 0 || senderKey(messages[index - 1]) != senderKey(message)
                            // 若顶部吸顶头像正对应本条，则隐藏行内头像，避免出现两个头像
                            val showAvatar = isGroupChat && isRunStart && index != stickyIndex
                            // 群聊中对方消息仅在连续消息段首显示发送者昵称；私聊与自己消息不显示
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
                }

                // 群聊连续发言吸顶：将顶部可见消息发送者的头像与名称一起固定在消息视口顶部，
                // 即使该发送者最早的消息已滚出屏幕，也保证其头像和昵称始终可见。
                stickyMessage?.let { topMessage ->
                    val stickyIsSelf = if (topMessage.senderId.isNotBlank()) {
                        topMessage.senderId == currentUserId
                    } else {
                        topMessage.from == currentUsername
                    }
                    Row(
                        modifier = Modifier
                            .align(if (stickyIsSelf) Alignment.TopEnd else Alignment.TopStart)
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Avatar(
                            text = senderAvatars[topMessage.senderId] ?: topMessage.from,
                            size = 36.dp,
                            background = WeChatGreen
                        )
                        // 对方消息的吸顶同时固定发送者名称（自己消息原本就不显示名称）
                        if (!stickyIsSelf) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = topMessage.from,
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
            }
        }

        HorizontalDivider(color = DividerColor)

        // 输入区：输入框 weight(1f) 占满左侧，右侧为固定高度 44dp 的发送按钮
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(InputBarBg)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 多行消息输入框：
            // - onPreviewKeyEvent 拦截 Enter / 小键盘 Enter：未按 Shift 时直接发送并消费事件，
            //   按 Shift+Enter 时返回 false，交由输入框默认行为插入换行；
            // - maxLines = 4 限制最多增长到 4 行后内部滚动；
            // - 输入框始终可用（发送中不禁用），发送后主动 requestFocus 保证可以连续输入/发送。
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
                            // 保持输入框焦点，发送后可直接继续输入下一条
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
            // 发送按钮：只要有输入内容即可点击（发送中也不禁用，支持连续发送多条消息）；
            // 发送中的进度动画显示在对应待发送消息气泡旁，而不是按钮上。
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
}

/**
 * 消息气泡组件：自己消息靠右绿色气泡，对方消息靠左白色气泡
 *
 * 布局细节：
 * - 外层 Column 占满宽度，通过 horizontalAlignment 控制整列靠左（对方）或靠右（自己）；
 * - 群聊中对方消息在气泡上方显示发送者昵称（showSenderName = true）；
 * - 气泡最大宽度限制为 360dp，长消息自动换行，避免宽屏下一行横跨整个聊天区；
 * - 对方气泡额外加 1dp 边框与浅色背景区分，自己气泡无边框。
 *
 * @param message 消息数据
 * @param isSelf 是否自己发送
 * @param showSenderName 是否显示发送者名称（群聊中对方消息显示）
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
        // 私聊：保持原有布局，仅气泡左右对齐，不展示头像
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = if (isSelf) Alignment.End else Alignment.Start
        ) {
            MessageContent(message = message, isSelf = isSelf, showSenderName = showSenderName)
        }
        return
    }

    // 群聊：头像 + 消息内容横向排列；自己消息头像在右侧，对方消息头像在左侧。
    // 同一发送者连续消息中，仅第一条展示头像，其余消息用等宽 Spacer 占位保持气泡对齐。
    val avatarSize = 36.dp
    val avatarGap = 8.dp
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isSelf) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        if (!isSelf) {
            if (showAvatar) {
                Avatar(text = avatarText, size = avatarSize, background = WeChatGreen)
                Spacer(Modifier.width(avatarGap))
            } else {
                Spacer(Modifier.width(avatarSize + avatarGap))
            }
        }
        Column(
            modifier = Modifier.weight(1f, fill = false),
            horizontalAlignment = if (isSelf) Alignment.End else Alignment.Start
        ) {
            MessageContent(message = message, isSelf = isSelf, showSenderName = showSenderName)
        }
        if (isSelf) {
            if (showAvatar) {
                Spacer(Modifier.width(avatarGap))
                Avatar(text = avatarText, size = avatarSize, background = WeChatGreen)
            } else {
                Spacer(Modifier.width(avatarSize + avatarGap))
            }
        }
    }
}

/**
 * 消息气泡内容：可选发送者昵称 + 气泡本体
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
        // 对方消息用 OtherBubble 底色并加 1dp DividerColor 描边（深色主题下与背景拉开层次）。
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
