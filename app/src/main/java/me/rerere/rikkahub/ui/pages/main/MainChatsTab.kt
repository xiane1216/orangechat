/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.main

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.BubbleChatAdd
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.Folder01
import me.rerere.hugeicons.stroke.Forward02
import me.rerere.hugeicons.stroke.Pin
import me.rerere.hugeicons.stroke.PinOff
import me.rerere.hugeicons.stroke.Refresh01
import me.rerere.hugeicons.stroke.Search01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.datastore.getAssistantById
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.utils.navigateToChatPage

@Composable
fun MainChatsTab(vm: MainVM, bottomSpace: Dp) {
    val navController = LocalNavController.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val conversations = vm.conversations.collectAsLazyPagingItems()
    val jobs by vm.conversationJobs.collectAsStateWithLifecycle(initialValue = emptyMap())

    var moveFolderTarget by remember { mutableStateOf<Conversation?>(null) }
    var moveAssistantTarget by remember { mutableStateOf<Conversation?>(null) }
    var deleteTarget by remember { mutableStateOf<Conversation?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        MainTopBar(
            title = "訊息",
            actions = {
                MainTopBarIcon(
                    icon = HugeIcons.Search01,
                    contentDescription = "搜索",
                    onClick = { navController.navigate(Screen.MessageSearch) },
                )
                MainTopBarIcon(
                    icon = HugeIcons.BubbleChatAdd,
                    contentDescription = "新聊天",
                    onClick = { navigateToChatPage(navController) },
                )
            }
        )

        // 全部 / 文件夹 筛选已去掉：列表始终显示全部会话（置顶在前）；长按菜单仍可「移到文件夹」
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(bottom = bottomSpace),
        ) {
            if (conversations.itemCount == 0) {
                item("empty") {
                    Text(
                        text = stringResource(R.string.chat_page_no_conversations),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                    )
                }
            }
            items(
                count = conversations.itemCount,
                key = conversations.itemKey { it.id.toString() },
            ) { index ->
                val conversation = conversations[index] ?: return@items
                val assistant = settings.getAssistantById(conversation.assistantId)
                val updateAtMillis = conversation.updateAt.toEpochMilli()
                val preview by produceState(
                    initialValue = vm.cachedPreview(conversation.id) ?: "",
                    conversation.id,
                    updateAtMillis,
                ) {
                    value = vm.lastMessagePreview(conversation.id, updateAtMillis)
                }
                ConversationRow(
                    conversation = conversation,
                    preview = preview,
                    avatar = assistant?.avatar ?: Avatar.Dummy,
                    assistantName = assistant?.contactDisplayName()
                        ?: stringResource(R.string.assistant_page_default_assistant),
                    loading = jobs.containsKey(conversation.id),
                    onClick = { navigateToChatPage(navController, conversation.id) },
                    onPin = { vm.togglePin(conversation) },
                    onRegenerateTitle = { vm.regenerateTitle(conversation) },
                    onMoveToFolder = { moveFolderTarget = conversation },
                    onMoveToAssistant = { moveAssistantTarget = conversation },
                    onDelete = { deleteTarget = conversation },
                )
            }
        }
    }

    // 移动到文件夹（文件夹属于该对话所在助手）
    moveFolderTarget?.let { target ->
        val targetFolders by remember(target.assistantId) {
            vm.foldersOfAssistant(target.assistantId)
        }.collectAsState(initial = emptyList())
        AlertDialog(
            onDismissRequest = { moveFolderTarget = null },
            title = { Text(stringResource(R.string.chat_page_move_to_folder)) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    item("none") {
                        DialogOption(
                            text = stringResource(R.string.chat_page_remove_from_folder),
                            selected = target.folderId == null,
                            onClick = {
                                vm.moveConversationToFolder(target, null)
                                moveFolderTarget = null
                                conversations.refresh()
                            },
                        )
                    }
                    items(targetFolders, key = { it.id.toString() }) { folder ->
                        DialogOption(
                            text = folder.name,
                            selected = target.folderId == folder.id,
                            onClick = {
                                vm.moveConversationToFolder(target, folder.id)
                                moveFolderTarget = null
                                conversations.refresh()
                            },
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { moveFolderTarget = null }) {
                    Text(stringResource(R.string.chat_page_cancel))
                }
            },
        )
    }

    // 移动到助手
    moveAssistantTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { moveAssistantTarget = null },
            title = { Text(stringResource(R.string.chat_page_move_to_assistant)) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(settings.assistants, key = { it.id.toString() }) { assistant ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .combinedClickable(onClick = {
                                    vm.moveConversationToAssistant(target, assistant.id)
                                    moveAssistantTarget = null
                                    conversations.refresh()
                                })
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SquareAvatar(
                                avatar = assistant.avatar,
                                name = assistant.contactDisplayName(),
                                size = 36.dp,
                                corner = 9.dp,
                            )
                            Text(
                                text = assistant.contactDisplayName(),
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (assistant.id == target.assistantId) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { moveAssistantTarget = null }) {
                    Text(stringResource(R.string.chat_page_cancel))
                }
            },
        )
    }

    // 删除确认
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.chat_page_delete)) },
            text = {
                Text("删除「${target.title.ifBlank { stringResource(R.string.chat_page_new_message) }}」？删除后无法恢复。")
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteConversation(target)
                    deleteTarget = null
                    conversations.refresh()
                }) { Text(stringResource(R.string.chat_page_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.chat_page_cancel))
                }
            },
        )
    }
}

@Composable
private fun DialogOption(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
    )
}

@Composable
private fun ConversationRow(
    conversation: Conversation,
    preview: String,
    avatar: Avatar,
    assistantName: String,
    loading: Boolean,
    onClick: () -> Unit,
    onPin: () -> Unit,
    onRegenerateTitle: () -> Unit,
    onMoveToFolder: () -> Unit,
    onMoveToAssistant: () -> Unit,
    onDelete: () -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }
    val title = conversation.title.ifBlank { stringResource(R.string.chat_page_new_message) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (conversation.isPinned) WxColors.card
                    else WxColors.card.copy(alpha = 0f)
                )
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = LocalIndication.current,
                    onClick = onClick,
                    onLongClick = { showMenu = true },
                )
                .padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SquareAvatar(avatar = avatar, name = assistantName, size = 42.dp, corner = 8.dp)
            Spacer(Modifier.width(12.dp))
            // 演示稿 .crow/.cbody：行高 72，文字块垂直居中，标题与预览间距 5，分隔线从文字起点开始
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(72.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(end = 16.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 15.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Normal,
                                letterSpacing = 0.sp,
                            ),
                            color = WxColors.t1,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = formatChatTime(conversation.updateAt),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                letterSpacing = 0.sp,
                            ),
                            color = WxColors.t3,
                        )
                    }
                    Row(
                        modifier = Modifier.padding(top = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = preview,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp,
                                letterSpacing = 0.sp,
                            ),
                            color = WxColors.t2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (loading) {
                            Box(
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                        }
                        if (conversation.isPinned) {
                            Icon(
                                imageVector = HugeIcons.Pin,
                                contentDescription = null,
                                tint = WxColors.t3,
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .size(12.dp),
                            )
                        }
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.align(Alignment.BottomStart),
                    thickness = 0.5.dp,
                    color = WxColors.divider,
                )
            }
        }

        DropdownMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false },
        ) {
            DropdownMenuItem(
                text = {
                    Text(
                        if (conversation.isPinned) stringResource(R.string.unpin_chat)
                        else stringResource(R.string.pin_chat)
                    )
                },
                leadingIcon = { Icon(if (conversation.isPinned) HugeIcons.PinOff else HugeIcons.Pin, null) },
                onClick = {
                    showMenu = false
                    onPin()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_page_regenerate_title)) },
                leadingIcon = { Icon(HugeIcons.Refresh01, null) },
                onClick = {
                    showMenu = false
                    onRegenerateTitle()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_page_move_to_folder)) },
                leadingIcon = { Icon(HugeIcons.Folder01, null) },
                onClick = {
                    showMenu = false
                    onMoveToFolder()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_page_move_to_assistant)) },
                leadingIcon = { Icon(HugeIcons.Forward02, null) },
                onClick = {
                    showMenu = false
                    onMoveToAssistant()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_page_delete)) },
                leadingIcon = { Icon(HugeIcons.Delete01, null) },
                onClick = {
                    showMenu = false
                    onDelete()
                },
            )
        }
    }
}
