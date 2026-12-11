/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.main

import androidx.compose.foundation.background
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.Brain01
import me.rerere.hugeicons.stroke.BubbleChat
import me.rerere.hugeicons.stroke.Call02
import me.rerere.hugeicons.stroke.Edit01
import me.rerere.hugeicons.stroke.IdentityCard
import me.rerere.hugeicons.stroke.PencilEdit01
import me.rerere.hugeicons.stroke.QuillWrite01
import me.rerere.hugeicons.stroke.Setting07
import me.rerere.hugeicons.stroke.Star
import me.rerere.hugeicons.stroke.UserBlock01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.service.VoiceCallService
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.theme.CustomColors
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
            .background(CustomColors.topBarColors.containerColor)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackButton()
                Spacer(Modifier.weight(1f))
                if (assistant != null) {
                    IconButton(onClick = {
                        vm.updateAssistant(assistant.id) { it.copy(contactStarred = !it.contactStarred) }
                    }) {
                        Icon(
                            imageVector = HugeIcons.Star,
                            contentDescription = "星标",
                            tint = if (assistant.contactStarred) SoftTint.Gold else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (assistant == null) {
                Text(
                    text = "找不到这个联系人",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
                return@Column
            }

            val displayName = assistant.contactDisplayName()
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item("header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        SquareAvatar(
                            avatar = assistant.avatar,
                            name = displayName,
                            size = 66.dp,
                            corner = 12.dp,
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = displayName,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                IconButton(
                                    onClick = { editingRemark = assistant.contactRemark.ifBlank { displayName } },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        imageVector = HugeIcons.PencilEdit01,
                                        contentDescription = "编辑备注名",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            ProfileLine(label = "昵称", value = assistant.contactNickname)
                            ProfileLine(label = "Rely ID", value = assistant.contactRelyId)
                            ProfileLine(label = "地区", value = assistant.contactRegion)
                        }
                    }
                }

                item("remark") {
                    CardGroup(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        title = { Text("备注") },
                    ) {
                        item(
                            onClick = { editingRemark = assistant.contactRemark.ifBlank { displayName } },
                            leadingContent = { TintedIcon(HugeIcons.Edit01, SoftTint.Pink) },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 140.dp),
                                    )
                                    Icon(
                                        imageVector = HugeIcons.ArrowRight01,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            },
                            headlineContent = { Text("备注名") },
                        )
                    }
                }

                item("info") {
                    val aid = assistant.id.toString()
                    CardGroup(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        title = { Text("资料") },
                    ) {
                        item(
                            onClick = { navController.navigate(Screen.AssistantBasic(aid)) },
                            leadingContent = { TintedIcon(HugeIcons.IdentityCard, SoftTint.Purple) },
                            trailingContent = { ArrowIcon() },
                            headlineContent = { Text("人设") },
                        )
                        item(
                            onClick = { navController.navigate(Screen.AssistantMemory(aid)) },
                            leadingContent = { TintedIcon(HugeIcons.Brain01, SoftTint.Blue) },
                            trailingContent = { ArrowIcon() },
                            headlineContent = { Text("记忆") },
                        )
                        item(
                            onClick = { navController.navigate(Screen.AssistantPrompt(aid)) },
                            leadingContent = { TintedIcon(HugeIcons.QuillWrite01, SoftTint.Gold) },
                            trailingContent = { ArrowIcon() },
                            headlineContent = { Text("提示词") },
                        )
                        item(
                            onClick = { navController.navigate(Screen.AssistantDetail(aid)) },
                            leadingContent = { TintedIcon(HugeIcons.Setting07, SoftTint.Grey) },
                            trailingContent = { ArrowIcon() },
                            headlineContent = { Text("更多设置") },
                        )
                    }
                }

                item("block") {
                    CardGroup(
                        modifier = Modifier.padding(horizontal = 8.dp),
                    ) {
                        item(
                            onClick = { vm.setContactBlocked(assistant.id, !assistant.contactBlocked) },
                            leadingContent = { TintedIcon(HugeIcons.UserBlock01, SoftTint.Coral) },
                            trailingContent = {
                                Switch(
                                    checked = assistant.contactBlocked,
                                    onCheckedChange = { vm.setContactBlocked(assistant.id, it) },
                                )
                            },
                            supportingContent = { Text("他还能发，但消息会被拒收") },
                            headlineContent = { Text("加入黑名单") },
                        )
                    }
                }

                item("send") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceBright)
                            .clickable {
                                vm.openChatWithAssistant(assistant.id) { chatId ->
                                    navigateToChatPage(navController, chatId)
                                }
                            }
                            .padding(vertical = 15.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = HugeIcons.BubbleChat,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "发消息",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                item("voice_call") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceBright)
                            .clickable {
                                vm.openVoiceCallWithAssistant(assistant.id) { chatId ->
                                    // 同一时刻只允许一路通话: 已有通话时回到那一路
                                    val activeId = VoiceCallService.activeConversationId.value
                                    navController.navigate(Screen.VoiceCall(activeId ?: chatId.toString()))
                                }
                            }
                            .padding(vertical = 15.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = HugeIcons.Call02,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "语音通话",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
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
            title = { Text("设置备注名") },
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
        text = "$label：${value.ifBlank { "未设置" }}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 3.dp),
    )
}

@Composable
private fun ArrowIcon() {
    Icon(
        imageVector = HugeIcons.ArrowRight01,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(16.dp),
    )
}
