/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.main

import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.service.VoiceCallService
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.utils.navigateToChatPage
import org.koin.androidx.compose.koinViewModel
import kotlin.uuid.Uuid

/**
 * 微信式联系人资料页。
 * 备注名只由宝宝自己设置；昵称 / Rely ID / 地区由助手通过 set_my_profile 工具自己设置。
 */
@Composable
fun ContactProfilePage(id: String) {
    val vm: MainVM = koinViewModel()
    val navController = LocalNavController.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val assistantId = remember(id) { runCatching { Uuid.parse(id) }.getOrNull() }
    val assistant = assistantId?.let { aid -> settings.assistants.firstOrNull { it.id == aid } }

    var editingRemark by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WxColors.pageBackground)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            WxSubTopBar(
                title = "",
                actions = {
                    if (assistant != null) {
                        LcIcon(
                            id = R.drawable.ic_lc_star,
                            tint = if (assistant.contactStarred) SoftTint.Gold else WxColors.t2,
                            size = 20.dp,
                            contentDescription = stringResource(R.string.rely_starred),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    vm.updateAssistant(assistant.id) { it.copy(contactStarred = !it.contactStarred) }
                                },
                        )
                    }
                },
            )

            if (assistant == null) {
                Text(
                    text = stringResource(R.string.rely_contact_not_found),
                    style = MaterialTheme.typography.bodyMedium,
                    color = WxColors.t2,
                    modifier = Modifier.padding(24.dp),
                )
                return@Column
            }

            val displayName = assistant.contactDisplayName()
            val aid = assistant.id.toString()
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 演示稿 v11 .pcard：头像 + 名字 + 昵称一行，下面两颗胶囊按钮「发消息」「语音通话」
                item("header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .wxCard(WxColors.card, WxColors.cardBorder, corner = 20.dp)
                            .padding(16.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SquareAvatar(
                                avatar = assistant.avatar,
                                name = displayName,
                                size = 56.dp,
                                corner = 10.dp,
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = displayName,
                                    style = WxType.profileName,
                                    color = WxColors.t1,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(5.dp))
                                ProfileLine(label = stringResource(R.string.rely_profile_nickname), value = assistant.contactNickname)
                                ProfileLine(label = "Rely ID", value = assistant.contactRelyId)
                                ProfileLine(label = stringResource(R.string.rely_profile_region), value = assistant.contactRegion)
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ProfilePill(
                                icon = R.drawable.ic_lc_message_circle,
                                text = stringResource(R.string.rely_send_message),
                                modifier = Modifier.weight(1f),
                            ) {
                                vm.openChatWithAssistant(assistant.id) { chatId ->
                                    navigateToChatPage(navController, chatId)
                                }
                            }
                            ProfilePill(
                                icon = R.drawable.ic_lc_phone,
                                text = stringResource(R.string.rely_voice_call),
                                modifier = Modifier.weight(1f),
                            ) {
                                vm.openVoiceCallWithAssistant(assistant.id) { chatId ->
                                    // 同一时刻只允许一路通话: 已有通话时回到那一路
                                    val activeId = VoiceCallService.activeConversationId.value
                                    navController.navigate(Screen.VoiceCall(activeId ?: chatId.toString()))
                                }
                            }
                        }
                    }
                }

                item("info") {
                    WxCardGroup {
                        item(
                            onClick = { editingRemark = assistant.contactRemark.ifBlank { displayName } },
                            leadingContent = { RowIcon(R.drawable.ic_lc_user_round_pen) },
                            trailingContent = { WxValueChevron(displayName) },
                            headlineContent = { Text(stringResource(R.string.rely_remark)) },
                        )
                        item(
                            onClick = { navController.navigate(Screen.AssistantBasic(aid)) },
                            leadingContent = { RowIcon(R.drawable.ic_lc_id_card) },
                            headlineContent = { Text(stringResource(R.string.rely_persona)) },
                        )
                        item(
                            onClick = { navController.navigate(Screen.AssistantPrompt(aid)) },
                            leadingContent = { RowIcon(R.drawable.ic_lc_scroll_text) },
                            headlineContent = { Text(stringResource(R.string.rely_prompt)) },
                        )
                        item(
                            onClick = { navController.navigate(Screen.AssistantMemory(aid)) },
                            leadingContent = { RowIcon(R.drawable.ic_lc_brain) },
                            headlineContent = { Text(stringResource(R.string.rely_memory)) },
                        )
                        item(
                            onClick = { navController.navigate(Screen.AssistantDetail(aid)) },
                            leadingContent = { RowIcon(R.drawable.ic_lc_settings_2) },
                            headlineContent = { Text(stringResource(R.string.rely_more_settings)) },
                        )
                    }
                }

                item("block") {
                    WxCardGroup {
                        item(
                            leadingContent = { RowIcon(R.drawable.ic_lc_ban) },
                            trailingContent = {
                                WxSwitch(
                                    checked = assistant.contactBlocked,
                                    onCheckedChange = { vm.setContactBlocked(assistant.id, it) },
                                )
                            },
                            headlineContent = { Text(stringResource(R.string.rely_add_blacklist)) },
                        )
                    }
                }

                item("bottom") {
                    Spacer(Modifier.navigationBarsPadding())
                }
            }
        }
    }

    editingRemark?.let { initial ->
        var value by remember { mutableStateOf(initial) }
        AlertDialog(
            onDismissRequest = { editingRemark = null },
            title = { Text(stringResource(R.string.rely_set_remark)) },
            text = {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(assistant?.name.orEmpty()) },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = assistant
                    if (target != null) {
                        val trimmed = value.trim()
                        // 与助手名相同或留空 = 不设备注，显示助手名
                        val newRemark = if (trimmed == target.name) "" else trimmed
                        vm.updateAssistant(target.id) { it.copy(contactRemark = newRemark) }
                    }
                    editingRemark = null
                }) { Text(stringResource(R.string.chat_page_save)) }
            },
            dismissButton = {
                TextButton(onClick = { editingRemark = null }) {
                    Text(stringResource(R.string.chat_page_cancel))
                }
            },
        )
    }
}

@Composable
private fun ProfileLine(label: String, value: String) {
    Text(
        text = stringResource(R.string.rely_profile_line, label, value.ifBlank { stringResource(R.string.rely_none) }),
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 20.sp),
        color = WxColors.t2,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** 资料卡里的胶囊按钮（演示稿 .pill）：高 40，圆角 20，细描边，17dp 图标 + 14sp 文字 */
@Composable
private fun ProfilePill(
    icon: Int,
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = modifier
            .height(40.dp)
            .clip(shape)
            .background(WxColors.t1.copy(alpha = 0.03f))
            .border(1.dp, WxColors.cardBorder, shape)
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LcIcon(id = icon, tint = WxColors.t2, size = 17.dp)
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            style = WxType.rowTitle.copy(fontSize = 14.sp),
            color = WxColors.t1,
            maxLines = 1,
        )
    }
}
