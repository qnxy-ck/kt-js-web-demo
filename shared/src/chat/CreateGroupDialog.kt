/*
 * CreateGroupDialog.kt —— 发起群聊弹窗
 */
@file:Suppress("DestructuringDeclaration")
package org.example.demo.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.example.demo.data.User
import org.example.demo.theme.WeChatGreen

/**
 * 创建群聊弹窗：输入群名称、搜索联系人、多选成员
 *
 * 交互说明：
 * - 群名称、搜索词、已选成员集合均为弹窗内部草稿状态（关闭即丢弃）；
 * - 搜索为本地实时过滤：按好友昵称包含关系匹配（忽略大小写）；
 * - 成员列表点击整行即可切换勾选，勾选框为 20dp 圆形（选中填充微信绿 + 白色对勾）；
 * - 创建请求进行中（creating = true）：输入框/搜索框/成员选择/取消按钮全部禁用，顶部显示进度条，
 *   创建按钮显示进度圈；仅当群名称非空且至少选中一名成员时“创建”才可点击。
 *
 * @param friends 可选联系人列表
 * @param creating 是否正在提交创建群聊请求
 * @param onDismiss 取消/关闭回调
 * @param onCreateGroup 创建回调（群名称、选中的成员用户名列表）
 */
@Composable
internal fun CreateGroupDialog(
    friends: List<User>,
    creating: Boolean,
    onDismiss: () -> Unit,
    onCreateGroup: (String, List<String>) -> Unit
) {
    // 弹窗内草稿状态：群名称、已选成员用户名集合（Set 保证不重复）、搜索关键字
    var groupName by remember { mutableStateOf("") }
    var selectedMembers by remember { mutableStateOf(setOf<String>()) }
    var searchQuery by remember { mutableStateOf("") }
    // 本地实时过滤好友：昵称包含搜索词即命中，忽略大小写；搜索词为空时显示全部
    val filteredFriends = friends.filter { it.name.contains(searchQuery, ignoreCase = true) }

    // Dialog 外层直接透传 onDismiss；保存中禁止关闭的拦截由上层 ChatScreen 的 onDismiss 包装完成
    Dialog(onDismissRequest = onDismiss) {
        // 借 AnimatedVisibility 固定 visible=true 实现弹窗淡入 + 0.92 倍缩放进入、150ms 淡出退出动画
        AnimatedVisibility(
            visible = true,
            enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.92f, animationSpec = tween(200)),
            exit = fadeOut(tween(150))
        ) {
            // 弹窗卡片：宽度最多 440dp、高度 540dp，内部 Column 撑满便于中间成员列表 weight(1f) 滚动
            ChatDialogCard(
                maxWidth = 440.dp,
                modifier = Modifier.heightIn(max = 540.dp).height(540.dp),
                columnModifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(20.dp),
                horizontalAlignment = Alignment.Start
            ) {
                // 标题
                ChatDialogTitle("发起群聊")
                // 创建中：标题下方显示 2dp 细进度条，提示请求正在进行
                if (creating) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = WeChatGreen,
                        trackColor = Color.Transparent
                    )
                }
                Spacer(Modifier.height(16.dp))
                // 群名称输入框与联系人搜索框（创建中禁用）
                CreateGroupTextFields(
                    groupName = groupName,
                    onGroupNameChange = { groupName = it },
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    enabled = !creating
                )
                Spacer(Modifier.height(10.dp))
                // 已选成员计数标题
                Text(
                    text = "选择成员（${selectedMembers.size}）",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(Modifier.height(4.dp))
                // 成员列表：weight(1f) 占满中间剩余高度并内部滚动，避免好友较多时把底部按钮顶出弹窗
                CreateGroupMemberList(
                    friends = filteredFriends,
                    selectedMembers = selectedMembers,
                    enabled = !creating,
                    modifier = Modifier.weight(1f),
                    onToggle = { name ->
                        selectedMembers = if (name in selectedMembers) {
                            selectedMembers - name
                        } else {
                            selectedMembers + name
                        }
                    }
                )
                Spacer(Modifier.height(10.dp))
                // 底部按钮行：取消 / 创建等宽排列；创建中显示进度圈并禁用所有操作
                ChatDialogActions(
                    confirmText = "创建",
                    onCancel = onDismiss,
                    onConfirm = {
                        if (groupName.isNotBlank() && selectedMembers.isNotEmpty()) {
                            onCreateGroup(groupName, selectedMembers.toList())
                        }
                    },
                    cancelEnabled = !creating,
                    confirmEnabled = !creating && groupName.isNotBlank() && selectedMembers.isNotEmpty(),
                    loading = creating
                )
            }
        }
    }
}

/**
 * 群名称与联系人搜索输入框：均为单行受控输入，创建中禁用；
 * 搜索框输入变化实时更新外层 searchQuery 以触发 filteredFriends 重新过滤。
 */
@Composable
private fun CreateGroupTextFields(
    groupName: String,
    onGroupNameChange: (String) -> Unit,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    enabled: Boolean
) {
    OutlinedTextField(
        value = groupName,
        onValueChange = onGroupNameChange,
        label = { Text("群名称") },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(8.dp)
    )
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = searchQuery,
        onValueChange = onSearchQueryChange,
        label = { Text("搜索联系人") },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(8.dp)
    )
}

/**
 * 可多选的联系人列表：使用 LazyColumn 按用户 id 作为 key，
 * 每行复用 ChatFriendSelectionRow 的勾选框 + 头像 + 昵称布局。
 *
 * @param modifier 外部传入的 weight(1f) 等尺寸修饰符
 * @param onToggle 点击整行切换成员选中状态
 */
@Composable
private fun CreateGroupMemberList(
    friends: List<User>,
    selectedMembers: Set<String>,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onToggle: (String) -> Unit
) {
    LazyColumn(modifier = modifier) {
        items(friends, key = { it.id }) { user ->
            ChatFriendSelectionRow(
                friend = user,
                selected = user.name in selectedMembers,
                enabled = enabled,
                onClick = { onToggle(user.name) }
            )
        }
    }
}
