/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.main

import androidx.compose.foundation.LocalIndication
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.ai.tools.CONTACT_STATUS_DEFAULT
import androidx.compose.ui.draw.shadow
import me.rerere.rikkahub.data.datastore.getAssistantById
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.utils.navigateToChatPage
import java.time.LocalDate
import java.time.ZoneId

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
            title = stringResource(R.string.rely_tab_messages),
            actions = {
                MainTopBarLcIcon(
                    id = R.drawable.ic_lc_search,
                    contentDescription = stringResource(R.string.rely_search),
                    onClick = { navController.navigate(Screen.MessageSearch) },
                )
                MainTopBarLcIcon(
                    id = R.drawable.ic_lc_circle_plus,
                    contentDescription = stringResource(R.string.rely_new_chat),
                    onClick = { navigateToChatPage(navController) },
                )
            }
        )

        // 按时间分组（演示稿 v13）：置顶 / 今天 / 昨天 / 近 7 天 默认展开；本月及更早按月份默认收起。
        // 组标题吸顶，点一下展开 / 收起，右侧小数字是组内条数（按已加载的会话计）。
        // 展开 / 收起状态存成「与默认相反的组」集合（进程内全局状态），切 tab 回来还记得。
        val toggled = chatGroupToggles.value
        val today = remember { LocalDate.now() }
        val loaded = conversations.itemSnapshotList.items
        val groups = remember(loaded, today) { buildChatGroups(loaded, today) }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(bottom = bottomSpace),
        ) {
            // iOS 风头部：当前联系人圆头像 + 上方状态小气泡 + 名字
            item("hero") {
                val heroAssistant = settings.getCurrentAssistant()
                ChatsHero(
                    avatar = heroAssistant.avatar,
                    name = heroAssistant.contactDisplayName(),
                    status = heroAssistant.contactStatus.ifBlank { CONTACT_STATUS_DEFAULT },
                    onClick = { navController.navigate(Screen.ContactProfile(heroAssistant.id.toString())) },
                )
            }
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
            groups.forEach { group ->
                val open = group.defaultOpen != (group.key in toggled)
                stickyHeader(key = "group_" + group.key) {
                    ChatGroupHeader(
                        title = chatGroupLabel(group.key),
                        count = group.count,
                        open = open,
                        onToggle = {
                            val current = chatGroupToggles.value
                            chatGroupToggles.value =
                                if (group.key in current) current - group.key else current + group.key
                        },
                    )
                }
                if (open) {
                    items(
                        count = group.count,
                        key = { i -> conversations.peek(group.start + i)?.id?.toString() ?: "pos_${group.start + i}" },
                    ) { i ->
                        val index = group.start + i
                        if (index >= conversations.itemCount) return@items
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
                            // 列表第一行：他自己设的昵称；没设就用备注 / 助手名
                            assistantName = assistant?.let { a -> a.contactNickname.trim().ifBlank { a.contactDisplayName() } }
                                ?: stringResource(R.string.assistant_page_default_assistant),
                            loading = jobs.containsKey(conversation.id),
                            showDivider = i < group.count - 1,
                            isFirst = i == 0,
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
            // 末尾若是收起的组，列表不会再访问后面的会话，分页就不会继续加载；
            // 这里访问一下最后一条，让分页把更早的会话也加载进来（月份分组才完整）。
            item("load_more") {
                val count = conversations.itemCount
                if (count > 0) {
                    conversations[count - 1]
                }
                Spacer(Modifier.height(1.dp))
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
                Text(stringResource(R.string.rely_delete_chat_confirm, target.title.ifBlank { stringResource(R.string.chat_page_new_message) }))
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
    showDivider: Boolean,
    isFirst: Boolean = false,
    onClick: () -> Unit,
    onPin: () -> Unit,
    onRegenerateTitle: () -> Unit,
    onMoveToFolder: () -> Unit,
    onMoveToAssistant: () -> Unit,
    onDelete: () -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }
    // 宝宝 12-21：列表第一行显示他的昵称，不再显示对话标题
    val title = assistantName
    Box {
        // iOS 风：同一分组的会话连成一张白色圆角卡片（首行上圆角、末行下圆角）
        val rowShape = RoundedCornerShape(
            topStart = if (isFirst) 20.dp else 0.dp,
            topEnd = if (isFirst) 20.dp else 0.dp,
            bottomStart = if (!showDivider) 20.dp else 0.dp,
            bottomEnd = if (!showDivider) 20.dp else 0.dp,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .clip(rowShape)
                .background(WxColors.card)
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = LocalIndication.current,
                    onClick = onClick,
                    onLongClick = { showMenu = true },
                )
                .padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SquareAvatar(avatar = avatar, name = assistantName, size = 44.dp, corner = 22.dp)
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
                                fontWeight = FontWeight.SemiBold,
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
                    }
                }
                if (showDivider) {
                    HorizontalDivider(
                        modifier = Modifier.align(Alignment.BottomStart),
                        thickness = 0.5.dp,
                        color = WxColors.divider,
                    )
                }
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
                leadingIcon = { LcIcon(id = if (conversation.isPinned) R.drawable.ic_lc_pin_off else R.drawable.ic_lc_pin, size = 20.dp) },
                onClick = {
                    showMenu = false
                    onPin()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_page_regenerate_title)) },
                leadingIcon = { LcIcon(id = R.drawable.ic_lc_refresh_cw, size = 20.dp) },
                onClick = {
                    showMenu = false
                    onRegenerateTitle()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_page_move_to_folder)) },
                leadingIcon = { LcIcon(id = R.drawable.ic_lc_folder_input, size = 20.dp) },
                onClick = {
                    showMenu = false
                    onMoveToFolder()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_page_move_to_assistant)) },
                leadingIcon = { LcIcon(id = R.drawable.ic_lc_forward, size = 20.dp) },
                onClick = {
                    showMenu = false
                    onMoveToAssistant()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_page_delete)) },
                leadingIcon = { LcIcon(id = R.drawable.ic_lc_trash_2, size = 20.dp) },
                onClick = {
                    showMenu = false
                    onDelete()
                },
            )
        }
    }
}

/** 聊天分组里「与默认相反」的组（默认展开的被收起、默认收起的被展开），进程内记住 */
private val chatGroupToggles = mutableStateOf(emptySet<String>())

/** 一个时间分组：标题、在分页列表里的起始下标、条数、默认是否展开 */
private data class ChatGroup(
    val key: String,
    val start: Int,
    val count: Int,
    val defaultOpen: Boolean,
)

/** 会话所属分组标题：置顶 / 今天 / 昨天 / 近 7 天 / 本月 / M月（今年）/ yyyy年M月 */
private fun chatGroupKey(conversation: Conversation, today: LocalDate): String {
    if (conversation.isPinned) return "置顶"
    val date = conversation.updateAt.atZone(ZoneId.systemDefault()).toLocalDate()
    return when {
        !date.isBefore(today) -> "今天"
        date == today.minusDays(1) -> "昨天"
        !date.isBefore(today.minusDays(6)) -> "近 7 天"
        date.year == today.year && date.monthValue == today.monthValue -> "本月"
        date.year == today.year -> "${date.monthValue}月"
        else -> "${date.year}年${date.monthValue}月"
    }
}

/** 列表已按置顶、更新时间倒序，同组会话是连续的，按顺序切段即可 */
private fun buildChatGroups(items: List<Conversation>, today: LocalDate): List<ChatGroup> {
    val result = mutableListOf<ChatGroup>()
    var currentKey: String? = null
    var start = 0
    items.forEachIndexed { index, conversation ->
        val key = chatGroupKey(conversation, today)
        if (key != currentKey) {
            if (currentKey != null) {
                result.add(ChatGroup(currentKey!!, start, index - start, isDefaultOpen(currentKey!!)))
            }
            currentKey = key
            start = index
        }
    }
    if (currentKey != null) {
        result.add(ChatGroup(currentKey!!, start, items.size - start, isDefaultOpen(currentKey!!)))
    }
    return result
}

private fun isDefaultOpen(key: String): Boolean =
    key == "置顶" || key == "今天" || key == "昨天" || key == "近 7 天"

/** 分组 key（简体，内部逻辑用）→ 当前语言的显示文字 */
@Composable
private fun chatGroupLabel(key: String): String = when (key) {
    "置顶" -> stringResource(R.string.rely_group_pinned)
    "今天" -> stringResource(R.string.rely_group_today)
    "昨天" -> stringResource(R.string.rely_group_yesterday)
    "近 7 天" -> stringResource(R.string.rely_group_last7)
    "本月" -> stringResource(R.string.rely_group_this_month)
    else -> {
        val ym = Regex("^(\\d+)年(\\d+)月$").matchEntire(key)
        val m = Regex("^(\\d+)月$").matchEntire(key)
        when {
            ym != null -> stringResource(R.string.rely_group_year_month, ym.groupValues[1].toInt(), ym.groupValues[2].toInt())
            m != null -> stringResource(R.string.rely_group_month, m.groupValues[1].toInt())
            else -> key
        }
    }
}

/** 分组标题（演示稿 .gh）：高 34，12sp 次文字色，左侧 13dp 下箭头（收起时转 -90°），右侧条数小胶囊，吸顶时用页面底色 */
@Composable
private fun ChatGroupHeader(
    title: String,
    count: Int,
    open: Boolean,
    onToggle: () -> Unit,
) {
    val rotation by animateFloatAsState(if (open) 0f else -90f, label = "groupChevron")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .background(WxColors.pageBackground)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggle,
            )
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LcIcon(
            id = R.drawable.ic_lc_chevron_down,
            tint = WxColors.t3,
            size = 13.dp,
            modifier = Modifier.rotate(rotation),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = title,
            style = WxType.sectionTitle,
            color = WxColors.t2,
            modifier = Modifier.weight(1f),
        )
        val pillShape = RoundedCornerShape(9.dp)
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.sp,
            ),
            color = WxColors.t3,
            modifier = Modifier
                .clip(pillShape)
                .then(
                    if (open) Modifier
                    else Modifier
                        .background(WxColors.card)
                        .border(1.dp, WxColors.cardBorder, pillShape)
                )
                .padding(horizontal = 7.dp),
        )
    }
}


/** 消息页头部（iOS 风）：状态小气泡 + 圆头像 + 名字，点头像进他的资料页 */
@Composable
private fun ChatsHero(
    avatar: Avatar,
    name: String,
    status: String,
    onClick: () -> Unit,
) {
    val heroTop = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.03f).dp
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = heroTop, bottom = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = status,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp),
            color = WxColors.t1,
            maxLines = 1,
            modifier = Modifier
                .shadow(4.dp, RoundedCornerShape(16.dp), clip = false,
                    ambientColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.05f),
                    spotColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.07f))
                .clip(RoundedCornerShape(16.dp))
                .background(WxColors.card)
                .padding(horizontal = 12.dp, vertical = 5.dp),
        )
        Spacer(Modifier.height(10.dp))
        SquareAvatar(
            avatar = avatar,
            name = name,
            size = 68.dp,
            corner = 34.dp,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onClick),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
            color = WxColors.t1,
            maxLines = 1,
        )
    }
}
