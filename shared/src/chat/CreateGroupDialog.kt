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
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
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
import org.example.demo.data.User
import org.example.demo.theme.WeChatGreen

/**
 * 创建群聊弹窗：输入群名称、搜索联系人、多选成员
 *
 * 交互说明：
 * - 群名称、搜索词、已选成员集合均为弹窗内部草稿状态（关闭即丢弃）；
 * - 搜索为本地实时过滤：按好友昵称包含关系匹配（忽略大小写）；
 * - 成员列表点击整行即可切换勾选，勾选框为 20dp 圆形（选中填充微信绿 + 白色对勾）；
 * - 创建请求进行中（[creating] = true）：输入框/搜索框/成员选择/取消按钮全部禁用，顶部显示进度条，
 *   创建按钮显示进度圈；仅当群名称非空且至少选中一名成员时「创建」才可点击。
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

    // 本地实时过滤好友：昵称包含搜索词即命中，忽略大小写；搜索词为空时 contains 恒为 true，显示全部
    val filteredFriends = friends.filter { it.name.contains(searchQuery, ignoreCase = true) }

    // Dialog 外层：此处直接透传 onDismiss；保存中禁止关闭的拦截由上层 ChatScreen 的 onDismiss 包装完成
    Dialog(onDismissRequest = onDismiss) {
        // 入场/出场动画：AnimatedVisibility 固定 visible = true，实际仅借用进入动画
        // 实现弹窗出现时的淡入 + 从 0.92 倍缩放放大效果（200ms）；退出淡出 150ms。
        AnimatedVisibility(
            visible = true,
            enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.92f, animationSpec = tween(200)),
            exit = fadeOut(tween(150))
        ) {
        // 弹窗卡片：宽度最多 440dp 自适应屏幕，固定高度 540dp（同时受 heightIn 约束），
        // 内部 Column 用 fillMaxSize 撑满，便于中间成员列表 weight(1f) 滚动。
        Surface(
            modifier = Modifier
                .padding(12.dp)
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .heightIn(max = 540.dp)
                .height(540.dp),
            shape = RoundedCornerShape(12.dp),
            color = DialogBg
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                // 弹窗标题
                Text(
                    text = "发起群聊",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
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

                // 群名称输入框（单行，创建中禁用）
                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it },
                    label = { Text("群名称") },
                    enabled = !creating,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp)
                )
                Spacer(Modifier.height(8.dp))

                // 联系人搜索框（单行，创建中禁用）：输入即触发上面的 filteredFriends 重新过滤
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("搜索联系人") },
                    enabled = !creating,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp)
                )
                Spacer(Modifier.height(10.dp))

                // 已选成员计数标题：实时展示 selectedMembers 数量
                Text(
                    text = "选择成员（${selectedMembers.size}）",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(Modifier.height(4.dp))

                // 成员列表：weight(1f) 占满中间剩余高度并内部滚动，避免好友较多时把底部按钮顶出弹窗
                LazyColumn(
                    modifier = Modifier.weight(1f)
                ) {
                    items(filteredFriends, key = { it.id }) { user ->
                        // 选中态以用户名为标识（onCreateGroup 提交的也是用户名列表）
                        val selected = selectedMembers.contains(user.name)
                        // 整行可点击切换选中：已选则从集合移除，未选则加入；创建中禁用点击
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !creating) {
                                    selectedMembers = if (selected) {
                                        selectedMembers - user.name
                                    } else {
                                        selectedMembers + user.name
                                    }
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // 自绘圆形勾选框（20dp）：选中时填充微信绿并显示白色「✓」，
                            // 未选中时透明底 + 1dp 分割线色描边
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) WeChatGreen else Color.Transparent)
                                    .border(
                                        BorderStroke(1.dp, if (selected) WeChatGreen else DividerColor),
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Text("✓", color = Color.White, fontSize = 12.sp)
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            // 好友头像 + 昵称（昵称 weight(1f) 占满右侧剩余空间）
                            Avatar(text = user.avatar, size = 36.dp, background = WeChatGreen)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = user.name,
                                modifier = Modifier.weight(1f),
                                color = TextPrimary
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // 底部按钮行：取消 / 创建 等宽（各 weight(1f)），间距 10dp，高度 42dp
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // 取消按钮：创建进行中禁用，防止中断请求后状态不一致
                    Button(
                        onClick = onDismiss,
                        enabled = !creating,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CancelButtonBg,
                            contentColor = TextPrimary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) {
                        Text("取消")
                    }
                    // 创建按钮：三重启用条件 —— 未在创建中、群名称非空、至少选中一名成员；
                    // onClick 内再次校验并转为 List 后回调上层发起创建请求；
                    // 创建中按钮内显示 18dp 白色进度圈，替代「创建」文字。
                    Button(
                        onClick = {
                            if (groupName.isNotBlank() && selectedMembers.isNotEmpty()) {
                                onCreateGroup(groupName, selectedMembers.toList())
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = WeChatGreen),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).height(42.dp),
                        enabled = !creating && groupName.isNotBlank() && selectedMembers.isNotEmpty()
                    ) {
                        if (creating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                        } else {
                            Text("创建", color = Color.White)
                        }
                    }
                }
            }
        }
        }
    }
}
