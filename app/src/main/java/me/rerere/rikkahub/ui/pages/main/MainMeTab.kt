/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.main

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ChartColumn
import me.rerere.hugeicons.stroke.Eye
import me.rerere.hugeicons.stroke.Favourite
import me.rerere.hugeicons.stroke.Image02
import me.rerere.hugeicons.stroke.Image03
import me.rerere.hugeicons.stroke.InLove
import me.rerere.hugeicons.stroke.LanguageCircle
import me.rerere.hugeicons.stroke.Lock
import me.rerere.hugeicons.stroke.Mic01
import me.rerere.hugeicons.stroke.PencilEdit01
import me.rerere.hugeicons.stroke.Pulse01
import me.rerere.hugeicons.stroke.Rocket01
import me.rerere.hugeicons.stroke.Ticket01
import me.rerere.hugeicons.stroke.TransactionHistory
import me.rerere.hugeicons.stroke.WavingHand01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.data.model.PrivilegeCards
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.Greeting
import me.rerere.rikkahub.ui.context.LocalNavController
import org.koin.compose.koinInject

/**
 * 「我」：个人卡片 + 陪伴 + 常用工具 + 小工具。
 */
@Composable
fun MainMeTab(vm: MainVM, bottomSpace: Dp) {
    val navController = LocalNavController.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val filesManager: FilesManager = koinInject()
    val userName = settings.displaySetting.userNickname.ifBlank { "宝宝" }

    var editingName by remember { mutableStateOf<String?>(null) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            filesManager.createChatFilesByContents(listOf(it)).firstOrNull()?.let { localUri ->
                val current = vm.settings.value
                vm.updateSettings(
                    current.copy(
                        displaySetting = current.displaySetting.copy(
                            userAvatar = Avatar.Image(localUri.toString())
                        )
                    )
                )
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 12.dp, bottom = bottomSpace),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item("profile") {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceBright,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SquareAvatar(
                        avatar = settings.displaySetting.userAvatar,
                        name = userName,
                        size = 64.dp,
                        corner = 12.dp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { imagePicker.launch("image/*") },
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 16.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = userName,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            IconButton(
                                onClick = { editingName = settings.displaySetting.userNickname },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = HugeIcons.PencilEdit01,
                                    contentDescription = "编辑昵称",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        Greeting(
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }

        item("companion") {
            CardGroup(
                modifier = Modifier.padding(horizontal = 8.dp),
                title = { Text("陪伴") },
            ) {
                item(
                    onClick = { navController.navigate(Screen.SettingProactiveMessage) },
                    leadingContent = { TintedIcon(HugeIcons.WavingHand01, SoftTint.Pink) },
                    supportingContent = { Text("AI 在设定间隔内主动发消息，有记忆有上下文") },
                    headlineContent = { Text("主动消息") },
                )
                item(
                    onClick = { navController.navigate(Screen.SettingHeartbeat) },
                    leadingContent = { TintedIcon(HugeIcons.Pulse01, SoftTint.Coral) },
                    supportingContent = { Text("你连续 N 分钟没回消息时，AI 主动关心你（独立于主动消息）") },
                    headlineContent = { Text("心跳机制") },
                )
                item(
                    onClick = { navController.navigate(Screen.SettingStickerLibrary) },
                    leadingContent = { TintedIcon(HugeIcons.Image03, SoftTint.Gold) },
                    supportingContent = { Text("管理宝宝和 Daddy 的表情包：加图、改标签、删除") },
                    headlineContent = { Text("表情包库") },
                )
                item(
                    onClick = { navController.navigate(Screen.SettingAnniversary) },
                    leadingContent = { TintedIcon(HugeIcons.Favourite, SoftTint.Purple) },
                    supportingContent = { Text("让 AI 记得农历/阳历生日、在一起天数、节日和节气") },
                    headlineContent = { Text("纪念日与生日") },
                )
                item(
                    onClick = { navController.navigate(Screen.SettingPrivilegeCard) },
                    leadingContent = { TintedIcon(HugeIcons.Ticket01, SoftTint.Teal) },
                    supportingContent = {
                        val t = PrivilegeCards.resolveTitle(settings.displaySetting.partnerTitle)
                        Text("情侣特权券：${t}的卡与宝宝的卡，AI 聊天中自动查卡/用卡/发卡")
                    },
                    headlineContent = { Text("小乖特权卡") },
                )
                item(
                    onClick = { navController.navigate(Screen.SettingWakeWord) },
                    leadingContent = { TintedIcon(HugeIcons.Mic01, SoftTint.Blue) },
                    supportingContent = { Text("喊昵称唤醒 AI，自动弹出聊天页并回复（离线识别）") },
                    headlineContent = { Text("语音唤醒") },
                )
                item(
                    onClick = { navController.navigate(Screen.SettingWatchMode) },
                    leadingContent = { TintedIcon(HugeIcons.Eye, SoftTint.Green) },
                    supportingContent = { Text("打开名单里的应用并停留几秒，AI 会收到提醒并回复你") },
                    headlineContent = { Text("监测模式") },
                )
                item(
                    onClick = { navController.navigate(Screen.SettingAppLockSchedule) },
                    leadingContent = { TintedIcon(HugeIcons.Lock, SoftTint.Grey) },
                    supportingContent = { Text("查看和取消 AI 定时的应用锁定/解锁计划") },
                    headlineContent = { Text("应用锁") },
                )
            }
        }

        item("tools") {
            CardGroup(
                modifier = Modifier.padding(horizontal = 8.dp),
                title = { Text("常用工具") },
            ) {
                item(
                    onClick = { navController.navigate(Screen.Favorite) },
                    leadingContent = { TintedIcon(HugeIcons.InLove, SoftTint.Pink) },
                    headlineContent = { Text(stringResource(R.string.favorite_page_title)) },
                )
                item(
                    onClick = { navController.navigate(Screen.History) },
                    leadingContent = { TintedIcon(HugeIcons.TransactionHistory, SoftTint.Blue) },
                    headlineContent = { Text("聊天历史") },
                )
                item(
                    onClick = { navController.navigate(Screen.Stats) },
                    leadingContent = { TintedIcon(HugeIcons.ChartColumn, SoftTint.Green) },
                    headlineContent = { Text("统计数据") },
                )
            }
        }

        item("gadgets") {
            CardGroup(
                modifier = Modifier.padding(horizontal = 8.dp),
                title = { Text("小工具") },
            ) {
                item(
                    onClick = { navController.navigate(Screen.Translator) },
                    leadingContent = { TintedIcon(HugeIcons.LanguageCircle, SoftTint.Teal) },
                    headlineContent = { Text(stringResource(R.string.chat_page_menu_ai_translator)) },
                )
                item(
                    onClick = { navController.navigate(Screen.ImageGen) },
                    leadingContent = { TintedIcon(HugeIcons.Image02, SoftTint.Coral) },
                    headlineContent = { Text(stringResource(R.string.chat_page_menu_image_generation)) },
                )
                item(
                    onClick = { navController.navigate(Screen.MiniAppManager) },
                    leadingContent = { TintedIcon(HugeIcons.Rocket01, SoftTint.Purple) },
                    headlineContent = { Text("Mini Apps") },
                )
            }
        }
    }

    editingName?.let { current ->
        var value by remember { mutableStateOf(current) }
        AlertDialog(
            onDismissRequest = { editingName = null },
            title = { Text(stringResource(R.string.chat_page_edit_nickname)) },
            text = {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.chat_page_nickname_placeholder)) },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val s = vm.settings.value
                    vm.updateSettings(
                        s.copy(displaySetting = s.displaySetting.copy(userNickname = value.trim()))
                    )
                    editingName = null
                }) { Text(stringResource(R.string.chat_page_save)) }
            },
            dismissButton = {
                TextButton(onClick = { editingName = null }) {
                    Text(stringResource(R.string.chat_page_cancel))
                }
            },
        )
    }
}
