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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Avatar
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

    Column(modifier = Modifier.fillMaxSize()) {
    MainTopBar(title = "我")
    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f),
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 6.dp, bottom = bottomSpace),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 演示稿 .mecard：头像 50 圆角 9，名字 17，问候 12 次文字色，右侧箭头；点卡片改昵称，点头像换头像
        item("profile") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp)
                    .wxCard(WxColors.card, WxColors.cardBorder, corner = 16.dp)
                    .clickable { editingName = settings.displaySetting.userNickname }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SquareAvatar(
                    avatar = settings.displaySetting.userAvatar,
                    name = userName,
                    size = 50.dp,
                    corner = 9.dp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { imagePicker.launch("image/*") },
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 14.dp),
                ) {
                    Text(
                        text = userName,
                        style = WxType.profileName,
                        color = WxColors.t1,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Greeting(
                        style = WxType.greeting.copy(color = WxColors.t2),
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                WxChevron()
            }
        }

        item("common") {
            WxCardGroup(
                modifier = Modifier.padding(horizontal = 6.dp),
                title = { Text("常用") },
            ) {
                item(
                    onClick = { navController.navigate(Screen.SettingDisplay) },
                    leadingContent = { RowIcon(R.drawable.ic_lc_monitor_smartphone) },
                    headlineContent = { Text("显示设置") },
                )
                item(
                    onClick = { navController.navigate(Screen.Assistant) },
                    leadingContent = { RowIcon(R.drawable.ic_lc_bot) },
                    headlineContent = { Text("助手") },
                )
                item(
                    onClick = { navController.navigate(Screen.CompanionHub) },
                    leadingContent = { RowIcon(R.drawable.ic_lc_heart_handshake) },
                    headlineContent = { Text("陪伴") },
                )
            }
        }

        item("tools") {
            WxCardGroup(
                modifier = Modifier.padding(horizontal = 6.dp),
                title = { Text("常用工具") },
            ) {
                item(
                    onClick = { navController.navigate(Screen.Favorite) },
                    leadingContent = { RowIcon(R.drawable.ic_lc_star) },
                    headlineContent = { Text(stringResource(R.string.favorite_page_title)) },
                )
                item(
                    onClick = { navController.navigate(Screen.History) },
                    leadingContent = { RowIcon(R.drawable.ic_lc_messages_square) },
                    headlineContent = { Text("聊天历史") },
                )
                item(
                    onClick = { navController.navigate(Screen.Stats) },
                    leadingContent = { RowIcon(R.drawable.ic_lc_chart_no_axes_column) },
                    headlineContent = { Text("统计数据") },
                )
            }
        }

        item("settings") {
            Column {
                Spacer(Modifier.height(8.dp))
                WxCardGroup(modifier = Modifier.padding(horizontal = 6.dp)) {
                    item(
                        onClick = { navController.navigate(Screen.MeSettings) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_settings) },
                        headlineContent = { Text("设置") },
                    )
                }
            }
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
