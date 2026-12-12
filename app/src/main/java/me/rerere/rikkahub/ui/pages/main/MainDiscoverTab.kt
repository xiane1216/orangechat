/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.main

import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.datastore.isNotConfigured
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.ui.components.ui.Select
import me.rerere.rikkahub.ui.components.ui.icons.DiscordIcon
import me.rerere.rikkahub.ui.components.ui.icons.TencentQQIcon
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.hooks.rememberColorMode
import me.rerere.rikkahub.ui.pages.setting.SettingVM
import me.rerere.rikkahub.ui.theme.ColorMode
import me.rerere.rikkahub.utils.joinQQGroup
import me.rerere.rikkahub.utils.openUrl
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

/**
 * 「发现」：原设置页的全部内容（陪伴相关项移到「我」），分组卡片 + 柔和着色图标。
 */
@Composable
fun MainDiscoverTab(bottomSpace: Dp, vm: SettingVM = koinViewModel()) {
    val navController = LocalNavController.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val filesManager: FilesManager = koinInject()

    if (settings.launchCount > 100 && (settings.launchCount - settings.sponsorAlertDismissedAt) >= 50) {
        AlertDialog(
            onDismissRequest = {
                vm.updateSettings(settings.copy(sponsorAlertDismissedAt = settings.launchCount))
            },
            icon = { LcIcon(id = R.drawable.ic_lc_hand_heart, size = 24.dp) },
            title = { Text(stringResource(R.string.setting_page_sponsor_alert_title)) },
            text = { Text(stringResource(R.string.setting_page_sponsor_alert_desc)) },
            confirmButton = {
                Button(onClick = {
                    vm.updateSettings(settings.copy(sponsorAlertDismissedAt = settings.launchCount))
                    navController.navigate(Screen.SettingDonate)
                }) {
                    Text(stringResource(R.string.setting_page_sponsor_alert_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    vm.updateSettings(settings.copy(sponsorAlertDismissedAt = settings.launchCount))
                }) {
                    Text(stringResource(R.string.setting_page_sponsor_alert_dismiss))
                }
            },
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        MainTopBar(title = stringResource(R.string.rely_tab_discover))
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 0.dp, bottom = bottomSpace),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (settings.isNotConfigured()) {
                item("configWarning") {
                    Card(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            ListItem(
                                headlineContent = { Text(stringResource(R.string.setting_page_config_api_title)) },
                                supportingContent = { Text(stringResource(R.string.setting_page_config_api_desc)) },
                                leadingContent = { LcIcon(id = R.drawable.ic_lc_triangle_alert, size = 22.dp) },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                            )
                            TextButton(onClick = { navController.navigate(Screen.SettingProvider) }) {
                                Text(stringResource(R.string.setting_page_config))
                            }
                        }
                    }
                }
            }

            item("general") {
                var colorMode by rememberColorMode()
                val selectedColorModeText = when (colorMode) {
                    ColorMode.SYSTEM -> stringResource(R.string.setting_page_color_mode_system)
                    ColorMode.LIGHT -> stringResource(R.string.setting_page_color_mode_light)
                    ColorMode.DARK -> stringResource(R.string.setting_page_color_mode_dark)
                }
                WxCardGroup(
                    modifier = Modifier.padding(horizontal = 6.dp),
                    title = { Text(stringResource(R.string.rely_settings_general_group)) },
                    headerTop = 6.dp,
                ) {
                    item(
                        leadingContent = { RowIcon(R.drawable.ic_lc_sun_moon) },
                        trailingContent = {
                            Select(
                                options = ColorMode.entries,
                                selectedOption = colorMode,
                                onOptionSelected = { colorMode = it },
                                optionToString = {
                                    when (it) {
                                        ColorMode.SYSTEM -> stringResource(R.string.setting_page_color_mode_system)
                                        ColorMode.LIGHT -> stringResource(R.string.setting_page_color_mode_light)
                                        ColorMode.DARK -> stringResource(R.string.setting_page_color_mode_dark)
                                    }
                                },
                                modifier = Modifier.width(150.dp)
                            )
                        },
                        headlineContent = { Text(stringResource(R.string.setting_page_color_mode)) },
                        supportingContent = { Text(selectedColorModeText) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingDisplay) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_monitor_smartphone) },
                        supportingContent = { Text(stringResource(R.string.setting_page_display_setting_desc)) },
                        headlineContent = { Text(stringResource(R.string.setting_page_display_setting)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.Assistant) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_bot) },
                        supportingContent = { Text(stringResource(R.string.setting_page_assistant_desc)) },
                        headlineContent = { Text(stringResource(R.string.setting_page_assistant)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.Extensions) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_puzzle) },
                        supportingContent = { Text(stringResource(R.string.setting_page_extensions_desc)) },
                        headlineContent = { Text(stringResource(R.string.setting_page_extensions)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingPlugins) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_blocks) },
                        supportingContent = { Text(stringResource(R.string.rely_plugin_manage_desc)) },
                        headlineContent = { Text(stringResource(R.string.rely_plugin_manage)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingSecurity) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_shield_check) },
                        supportingContent = { Text(stringResource(R.string.rely_security_settings_desc)) },
                        headlineContent = { Text(stringResource(R.string.rely_security_settings)) },
                    )
                }
            }

            item("modelServices") {
                WxCardGroup(
                    modifier = Modifier.padding(horizontal = 6.dp),
                    title = { Text(stringResource(R.string.rely_models_services)) },
                ) {
                    item(
                        onClick = { navController.navigate(Screen.SettingModels) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_sparkles) },
                        supportingContent = { Text(stringResource(R.string.setting_page_default_model_desc)) },
                        headlineContent = { Text(stringResource(R.string.setting_page_default_model)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingProvider) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_server) },
                        supportingContent = { Text(stringResource(R.string.setting_page_providers_desc)) },
                        headlineContent = { Text(stringResource(R.string.setting_page_providers)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingSearch) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_globe) },
                        supportingContent = { Text(stringResource(R.string.setting_page_search_service_desc)) },
                        headlineContent = { Text(stringResource(R.string.setting_page_search_service)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingSpeech) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_audio_lines) },
                        supportingContent = { Text(stringResource(R.string.setting_page_tts_service_desc)) },
                        headlineContent = { Text(stringResource(R.string.setting_page_tts_service)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingMcp) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_plug) },
                        supportingContent = { Text(stringResource(R.string.setting_page_mcp_desc)) },
                        headlineContent = { Text(stringResource(R.string.setting_page_mcp)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingWeb) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_server_cog) },
                        supportingContent = { Text(stringResource(R.string.setting_page_web_server_desc)) },
                        headlineContent = { Text(stringResource(R.string.setting_page_web_server)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingSystemTools) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_smartphone) },
                        supportingContent = { Text(stringResource(R.string.rely_system_tools_desc)) },
                        headlineContent = { Text(stringResource(R.string.rely_system_tools)) },
                    )
                }
            }

            item("connections") {
                WxCardGroup(
                    modifier = Modifier.padding(horizontal = 6.dp),
                    title = { Text(stringResource(R.string.rely_connections)) },
                ) {
                    item(
                        onClick = { navController.navigate(Screen.SettingWeixinBot) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_message_circle_more) },
                        supportingContent = { Text(stringResource(R.string.rely_weixin_bot_desc)) },
                        headlineContent = { Text(stringResource(R.string.rely_weixin_bot)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingQqBot) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_message_square) },
                        supportingContent = { Text(stringResource(R.string.rely_qq_bot_desc)) },
                        headlineContent = { Text("QQ Bot") },
                    )
                    item(
                        onClick = { navController.navigate(Screen.Workflows) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_workflow) },
                        supportingContent = { Text(stringResource(R.string.rely_workflow_desc)) },
                        headlineContent = { Text(stringResource(R.string.rely_workflow)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.Health) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_watch) },
                        supportingContent = { Text(stringResource(R.string.rely_health_desc)) },
                        headlineContent = { Text(stringResource(R.string.rely_health)) },
                    )
                }
            }

            item("data") {
                val storageState by produceState(-1 to 0L) {
                    value = filesManager.countChatFiles()
                }
                WxCardGroup(
                    modifier = Modifier.padding(horizontal = 6.dp),
                    title = { Text(stringResource(R.string.rely_data)) },
                ) {
                    item(
                        onClick = { navController.navigate(Screen.Backup) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_database_backup) },
                        supportingContent = { Text(stringResource(R.string.setting_page_data_backup_desc)) },
                        headlineContent = { Text(stringResource(R.string.setting_page_data_backup)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingFiles) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_hard_drive) },
                        supportingContent = {
                            if (storageState.first == -1) {
                                Text(stringResource(R.string.calculating))
                            } else {
                                Text(
                                    stringResource(
                                        R.string.setting_page_chat_storage_desc,
                                        storageState.first,
                                        storageState.second / 1024 / 1024.0
                                    )
                                )
                            }
                        },
                        headlineContent = { Text(stringResource(R.string.setting_page_chat_storage)) },
                    )
                }
            }

            item("about") {
                val context = LocalContext.current
                val shareText = stringResource(R.string.setting_page_share_text)
                val share = stringResource(R.string.setting_page_share)
                val noShareApp = stringResource(R.string.setting_page_no_share_app)
                WxCardGroup(
                    modifier = Modifier.padding(horizontal = 6.dp),
                    title = { Text(stringResource(R.string.rely_about)) },
                ) {
                    item(
                        onClick = { navController.navigate(Screen.SettingAbout) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_info) },
                        supportingContent = { Text(stringResource(R.string.setting_page_about_desc)) },
                        trailingContent = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                IconButton(onClick = { context.joinQQGroup("Qsm0whzbPsm1UyNpR683ulLyMZ2Pqrw0") }) {
                                    Icon(
                                        imageVector = TencentQQIcon,
                                        contentDescription = "QQ",
                                        tint = MaterialTheme.colorScheme.secondary
                                    )
                                }
                                IconButton(onClick = { context.openUrl("https://discord.gg/9weBqxe5c4") }) {
                                    Icon(
                                        imageVector = DiscordIcon,
                                        contentDescription = "Discord",
                                        tint = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                        },
                        headlineContent = { Text(stringResource(R.string.setting_page_about)) },
                    )
                    item(
                        onClick = { context.openUrl("https://github.com/sue1231513/orangechat") },
                        leadingContent = { RowIcon(R.drawable.ic_lc_book_open) },
                        supportingContent = { Text(stringResource(R.string.setting_page_documentation_desc)) },
                        headlineContent = { Text(stringResource(R.string.setting_page_documentation)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.Log) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_logs) },
                        supportingContent = { Text(stringResource(R.string.setting_page_request_logs_desc)) },
                        headlineContent = { Text(stringResource(R.string.setting_page_request_logs)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SecurityAudit) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_scan_search) },
                        supportingContent = { Text(stringResource(R.string.rely_security_audit_desc)) },
                        headlineContent = { Text(stringResource(R.string.rely_security_audit)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingDonate) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_hand_coins) },
                        supportingContent = { Text(stringResource(R.string.setting_page_donate_desc)) },
                        headlineContent = { Text(stringResource(R.string.setting_page_donate)) },
                    )
                    item(
                        onClick = {
                            val intent = Intent(Intent.ACTION_SEND)
                            intent.type = "text/plain"
                            intent.putExtra(Intent.EXTRA_TEXT, shareText)
                            try {
                                context.startActivity(Intent.createChooser(intent, share))
                            } catch (e: ActivityNotFoundException) {
                                Toast.makeText(context, noShareApp, Toast.LENGTH_SHORT).show()
                            }
                        },
                        leadingContent = { RowIcon(R.drawable.ic_lc_share_2) },
                        supportingContent = { Text(stringResource(R.string.setting_page_share_desc)) },
                        headlineContent = { Text(stringResource(R.string.setting_page_share)) },
                    )
                }
            }
        }
    }
}
