/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import me.rerere.rikkahub.ui.theme.LocalUiFontFamily
import androidx.compose.foundation.background
import me.rerere.rikkahub.ui.pages.main.WxCardGroup
import me.rerere.rikkahub.ui.pages.main.WxColors
import me.rerere.rikkahub.ui.pages.main.WxSubTopBar
import me.rerere.rikkahub.ui.pages.main.WxSwitch

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import kotlin.math.roundToInt
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.ChatFontFamily
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.richtext.MarkdownBlock
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.theme.CustomColors
import me.rerere.rikkahub.utils.plus
import org.koin.androidx.compose.koinViewModel

@Composable
fun SettingDisplayMessagePage(vm: SettingVM = koinViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var displaySetting by remember(settings) { mutableStateOf(settings.displaySetting) }
    val context = LocalContext.current

    fun updateDisplaySetting(setting: DisplaySetting) {
        displaySetting = setting
        vm.updateSettings(settings.copy(displaySetting = setting))
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val fontDir = remember { File(context.filesDir, "custom_fonts").apply { mkdirs() } }
    val fontPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            val destFile = File(fontDir, "custom_font_${System.currentTimeMillis()}.ttf")
            context.contentResolver.openInputStream(it)?.use { input ->
                destFile.outputStream().use { output -> input.copyTo(output) }
            }
            updateDisplaySetting(
                displaySetting.copy(
                    chatFontFamily = ChatFontFamily.CUSTOM,
                    customFontPath = destFile.absolutePath
                )
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WxColors.pageBackground)
    ) {
        WxSubTopBar(title = "消息显示")
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 消息显示设置
            item {
                // 演示稿 v13 t-msg：开关行只留标题（说明句不再占一行），分 消息显示 / 思考 / 字体 三组
                WxCardGroup(
                    title = { Text(stringResource(R.string.setting_page_message_display_settings)) },
                    headerTop = 6.dp,
                ) {
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_show_user_avatar_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_show_user_avatar_desc)) },
                        trailingContent = {
                            WxSwitch(
                                checked = displaySetting.showUserAvatar,
                                onCheckedChange = {
                                    updateDisplaySetting(displaySetting.copy(showUserAvatar = it))
                                }
                            )
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_show_assistant_bubble_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_show_assistant_bubble_desc)) },
                        trailingContent = {
                            WxSwitch(
                                checked = displaySetting.showAssistantBubble,
                                onCheckedChange = {
                                    updateDisplaySetting(displaySetting.copy(showAssistantBubble = it))
                                }
                            )
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_chat_list_model_icon_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_chat_list_model_icon_desc)) },
                        trailingContent = {
                            WxSwitch(
                                checked = displaySetting.showModelIcon,
                                onCheckedChange = {
                                    updateDisplaySetting(displaySetting.copy(showModelIcon = it))
                                }
                            )
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_show_model_name_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_show_model_name_desc)) },
                        trailingContent = {
                            WxSwitch(
                                checked = displaySetting.showModelName,
                                onCheckedChange = {
                                    updateDisplaySetting(displaySetting.copy(showModelName = it))
                                }
                            )
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_show_date_below_name_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_show_date_below_name_desc)) },
                        trailingContent = {
                            WxSwitch(
                                checked = displaySetting.showDateBelowName,
                                onCheckedChange = {
                                    updateDisplaySetting(displaySetting.copy(showDateBelowName = it))
                                }
                            )
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_show_token_usage_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_show_token_usage_desc)) },
                        trailingContent = {
                            WxSwitch(
                                checked = displaySetting.showTokenUsage,
                                onCheckedChange = {
                                    updateDisplaySetting(displaySetting.copy(showTokenUsage = it))
                                }
                            )
                        },
                    )
                }
            }
            item {
                WxCardGroup(title = { Text("思考") }) {
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_show_thinking_content_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_show_thinking_content_desc)) },
                        trailingContent = {
                            WxSwitch(
                                checked = displaySetting.showThinkingContent,
                                onCheckedChange = {
                                    updateDisplaySetting(displaySetting.copy(showThinkingContent = it))
                                }
                            )
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_auto_collapse_thinking_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_auto_collapse_thinking_desc)) },
                        trailingContent = {
                            WxSwitch(
                                checked = displaySetting.autoCloseThinking,
                                onCheckedChange = {
                                    updateDisplaySetting(displaySetting.copy(autoCloseThinking = it))
                                }
                            )
                        },
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_enable_latex_rendering_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_enable_latex_rendering_desc)) },
                        trailingContent = {
                            WxSwitch(
                                checked = displaySetting.enableLatexRendering,
                                onCheckedChange = {
                                    updateDisplaySetting(displaySetting.copy(enableLatexRendering = it))
                                }
                            )
                        },
                    )
                }
            }
            item {
                WxCardGroup(title = { Text("字体") }, showSupporting = true) {
                    val chatFontFamilyOptions = listOf(
                        ChatFontFamily.DEFAULT to stringResource(R.string.setting_display_page_chat_font_family_default),
                        ChatFontFamily.SERIF to stringResource(R.string.setting_display_page_chat_font_family_serif),
                        ChatFontFamily.MONOSPACE to stringResource(R.string.setting_display_page_chat_font_family_monospace),
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_chat_font_family_title)) },
                        supportingContent = {
                            SingleChoiceSegmentedButtonRow(
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .fillMaxWidth()
                            ) {
                                chatFontFamilyOptions.forEachIndexed { index, (family, label) ->
                                    SegmentedButton(
                                        selected = displaySetting.chatFontFamily == family,
                                        onClick = { updateDisplaySetting(displaySetting.copy(chatFontFamily = family)) },
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index,
                                            chatFontFamilyOptions.size
                                        ),
                                    ) {
                                        Text(
                                            text = label,
                                            fontFamily = when (family) {
                                                ChatFontFamily.DEFAULT -> (LocalUiFontFamily.current ?: FontFamily.Default)
                                                ChatFontFamily.SERIF -> FontFamily.Serif
                                                ChatFontFamily.MONOSPACE -> FontFamily.Monospace
                                                ChatFontFamily.CUSTOM -> (LocalUiFontFamily.current ?: FontFamily.Default)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    )
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_font_size_title)) },
                        supportingContent = {
                            Column {
                                // 无级字号: 拖动时只改本地状态实时预览, 松手才写入设置 (避免逐帧写盘)
                                var fontRatio by remember { mutableStateOf(displaySetting.fontSizeRatio) }
                                LaunchedEffect(displaySetting.fontSizeRatio) { fontRatio = displaySetting.fontSizeRatio }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Slider(
                                        value = fontRatio,
                                        onValueChange = { fontRatio = it },
                                        onValueChangeFinished = {
                                            updateDisplaySetting(displaySetting.copy(fontSizeRatio = fontRatio))
                                        },
                                        valueRange = 0.5f..2f,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(text = "${(fontRatio * 100).roundToInt()}%")
                                }
                                MarkdownBlock(
                                    content = stringResource(R.string.setting_display_page_font_size_preview),
                                    style = LocalTextStyle.current.copy(
                                        fontSize = LocalTextStyle.current.fontSize * fontRatio,
                                        lineHeight = LocalTextStyle.current.lineHeight * fontRatio,
                                        fontFamily = when (displaySetting.chatFontFamily) {
                                            ChatFontFamily.DEFAULT -> (LocalUiFontFamily.current ?: FontFamily.Default)
                                            ChatFontFamily.SERIF -> FontFamily.Serif
                                            ChatFontFamily.MONOSPACE -> FontFamily.Monospace
                                            ChatFontFamily.CUSTOM -> (LocalUiFontFamily.current ?: FontFamily.Default)
                                        }
                                    )
                                )
                            }
                        }
                    )
                    item(
                        headlineContent = { Text("思维链字体大小") },
                        supportingContent = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                var thinkRatio by remember { mutableStateOf(displaySetting.thinkingFontSizeRatio) }
                                LaunchedEffect(displaySetting.thinkingFontSizeRatio) { thinkRatio = displaySetting.thinkingFontSizeRatio }
                                Slider(
                                    value = thinkRatio,
                                    onValueChange = { thinkRatio = it },
                                    onValueChangeFinished = {
                                        updateDisplaySetting(displaySetting.copy(thinkingFontSizeRatio = thinkRatio))
                                    },
                                    valueRange = 0.5f..2.0f,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(text = "${(thinkRatio * 100).roundToInt()}%")
                            }
                        }
                    )
                }
            }

            // 自定义字体
            item {
                WxCardGroup(
                    title = { Text("自定义字体") },
                    showSupporting = true,
                ) {
                    item(
                        headlineContent = { Text("导入自定义字体") },
                        supportingContent = {
                            Text(
                                if (displaySetting.customFontPath.isNotBlank() && File(displaySetting.customFontPath).exists())
                                    "当前字体: ${File(displaySetting.customFontPath).name}"
                                else "支持 .ttf / .otf 字体文件"
                            )
                        },
                        trailingContent = {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (displaySetting.customFontPath.isNotBlank()) {
                                    TextButton(onClick = {
                                        File(displaySetting.customFontPath).delete()
                                        updateDisplaySetting(
                                            displaySetting.copy(
                                                customFontPath = "",
                                                chatFontFamily = ChatFontFamily.DEFAULT
                                            )
                                        )
                                    }) { Text("清除") }
                                }
                                TextButton(onClick = {
                                    fontPickerLauncher.launch(arrayOf("*/*"))
                                }) { Text("选择字体") }
                            }
                        },
                    )
                    if (displaySetting.customFontPath.isNotBlank() && File(displaySetting.customFontPath).exists()) {
                        item(
                            headlineContent = { Text("字体预览") },
                            supportingContent = {
                                val customFont = remember(displaySetting.customFontPath) {
                                    runCatching { FontFamily(Font(File(displaySetting.customFontPath))) }
                                        .getOrDefault(FontFamily.Default)
                                }
                                Text(
                                    text = "The quick brown fox jumps over the lazy dog. 你好世界！1234567890",
                                    fontFamily = customFont,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}