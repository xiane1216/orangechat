/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import android.content.Context
import android.os.Build
import android.os.LocaleList
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.UiFontChoice
import me.rerere.rikkahub.data.datastore.uiFontChoice
import me.rerere.rikkahub.data.datastore.withUiFont
import me.rerere.rikkahub.ui.theme.uiFontFamilyOf
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.pages.main.LcIcon
import me.rerere.rikkahub.ui.pages.main.RowIcon
import me.rerere.rikkahub.ui.pages.main.WxCardGroup
import me.rerere.rikkahub.ui.pages.main.WxColors
import me.rerere.rikkahub.ui.pages.main.WxSubTopBar
import me.rerere.rikkahub.ui.pages.main.WxValueChevron
import me.rerere.rikkahub.ui.pages.main.wxCard
import me.rerere.rikkahub.ui.theme.UiScaleSteps
import org.koin.androidx.compose.koinViewModel
import kotlin.math.roundToInt

/** 多语言选项：语言标签（空 = 跟随系统）+ 显示名（各语言自称，不翻译） */
private val AppLanguages = listOf(
    "" to null,
    "zh-CN" to "简体中文",
    "zh-TW" to "繁體中文（台灣）",
    "zh-HK" to "繁體中文（香港）",
    "en" to "English",
    "ja" to "日本語",
    "ko" to "한국어",
    "ru" to "Русский",
)

/** 当前 App 单独设置的语言标签（Android 13+），空 = 跟随系统 */
private fun currentAppLanguageTag(context: Context): String {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return ""
    return runCatching {
        val lm = context.getSystemService(android.app.LocaleManager::class.java)
        val list = lm?.applicationLocales
        if (list == null || list.size() == 0) "" else list.get(0).toLanguageTag()
    }.getOrDefault("")
}

/** 切换 App 语言（Android 13+ 系统级按应用语言，切换后界面会自动重建） */
private fun applyAppLanguage(context: Context, tag: String): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
    return runCatching {
        val lm = context.getSystemService(android.app.LocaleManager::class.java) ?: return false
        lm.applicationLocales = if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
        true
    }.getOrDefault(false)
}

/** 字体与语言分组：字体大小 / 字体粗细 / 多语言（显示设置、通用设置两处都放，保证能找到） */
@Composable
fun FontLanguageCardGroup(
    displaySetting: DisplaySetting,
    onUpdate: (DisplaySetting) -> Unit,
    modifier: Modifier = Modifier,
    headerTop: androidx.compose.ui.unit.Dp = 8.dp,
) {
    val navController = LocalNavController.current
    val context = LocalContext.current
    var showWeight by remember { mutableStateOf(false) }
    var showFamily by remember { mutableStateOf(false) }
    var showLanguage by remember { mutableStateOf(false) }
    var languageTag by remember { mutableStateOf(currentAppLanguageTag(context)) }
    val followSystem = stringResource(R.string.rely_language_follow_system)
    val languageName = AppLanguages.firstOrNull { it.first.equals(languageTag, ignoreCase = true) }?.second
        ?: if (languageTag.isEmpty()) followSystem else languageTag
    val sizeLabel = uiScaleLabel(displaySetting.uiScaleLevel)
    val weightLabel = if (displaySetting.lightFontWeight) stringResource(R.string.rely_font_weight_light)
    else stringResource(R.string.rely_font_weight_regular)

    WxCardGroup(
        modifier = modifier,
        title = { Text(stringResource(R.string.rely_font_group)) },
        headerTop = headerTop,
    ) {
        item(
            onClick = { navController.navigate(Screen.SettingFontSize) },
            leadingContent = { RowIcon(R.drawable.ic_lc_sliders_horizontal) },
            headlineContent = { Text(stringResource(R.string.rely_font_size)) },
            trailingContent = { WxValueChevron(sizeLabel) },
        )
        item(
            onClick = { showFamily = true },
            leadingContent = { RowIcon(R.drawable.ic_lc_file_text) },
            headlineContent = { Text("字体") },
            trailingContent = { WxValueChevron(uiFontLabel(displaySetting.uiFontChoice)) },
        )
        item(
            onClick = { showWeight = true },
            leadingContent = { RowIcon(R.drawable.ic_lc_message_square_text) },
            headlineContent = { Text(stringResource(R.string.rely_font_weight)) },
            trailingContent = { WxValueChevron(weightLabel) },
        )
        item(
            onClick = { showLanguage = true },
            leadingContent = { RowIcon(R.drawable.ic_lc_languages) },
            headlineContent = { Text(stringResource(R.string.rely_language)) },
            trailingContent = { WxValueChevron(languageName) },
        )
    }

    if (showFamily) {
        AlertDialog(
            onDismissRequest = { showFamily = false },
            title = { Text("字体") },
            text = {
                Column {
                    val current = displaySetting.uiFontChoice
                    UiFontOptions.forEach { choice ->
                        ChoiceRow(
                            text = uiFontLabel(choice),
                            selected = current == choice,
                            fontFamily = uiFontFamilyOf(choice),
                        ) {
                            onUpdate(displaySetting.withUiFont(choice))
                            showFamily = false
                        }
                    }
                    Text(
                        text = "MiSans、苹方内置常用字，少数生僻字会用手机自带字体显示。苹方为 Apple 字体，仅供个人使用。",
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = WxColors.t2,
                        modifier = Modifier.padding(top = 8.dp, start = 4.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showFamily = false }) { Text(stringResource(R.string.chat_page_cancel)) }
            },
        )
    }

    if (showWeight) {
        AlertDialog(
            onDismissRequest = { showWeight = false },
            title = { Text(stringResource(R.string.rely_font_weight)) },
            text = {
                Column {
                    ChoiceRow(
                        text = stringResource(R.string.rely_font_weight_regular),
                        selected = !displaySetting.lightFontWeight,
                    ) {
                        onUpdate(displaySetting.copy(lightFontWeight = false))
                        showWeight = false
                    }
                    ChoiceRow(
                        text = stringResource(R.string.rely_font_weight_light),
                        selected = displaySetting.lightFontWeight,
                    ) {
                        onUpdate(displaySetting.copy(lightFontWeight = true))
                        showWeight = false
                    }
                    Text(
                        text = stringResource(R.string.rely_font_weight_desc),
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = WxColors.t2,
                        modifier = Modifier.padding(top = 8.dp, start = 4.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showWeight = false }) { Text(stringResource(R.string.chat_page_cancel)) }
            },
        )
    }

    if (showLanguage) {
        val unsupported = stringResource(R.string.rely_language_unsupported)
        AlertDialog(
            onDismissRequest = { showLanguage = false },
            title = { Text(stringResource(R.string.rely_language)) },
            text = {
                Column {
                    AppLanguages.forEach { (tag, name) ->
                        run {
                            ChoiceRow(
                                text = name ?: followSystem,
                                selected = tag.equals(languageTag, ignoreCase = true),
                            ) {
                                showLanguage = false
                                if (applyAppLanguage(context, tag)) {
                                    languageTag = tag
                                } else {
                                    Toast.makeText(context, unsupported, Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguage = false }) { Text(stringResource(R.string.chat_page_cancel)) }
            },
        )
    }
}

/** 界面字体选项（顺序即对话框里的顺序） */
private val UiFontOptions = listOf(UiFontChoice.SYSTEM, UiFontChoice.MISANS, UiFontChoice.PINGFANG)

private fun uiFontLabel(choice: String): String = when (choice) {
    UiFontChoice.MISANS -> "MiSans"
    UiFontChoice.PINGFANG -> "苹方"
    else -> "手机自带"
}

/** 对话框里的单选行：文字 + 选中时右侧小勾 */
@Composable
private fun ChoiceRow(
    text: String,
    selected: Boolean,
    fontFamily: androidx.compose.ui.text.font.FontFamily? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            fontFamily = fontFamily,
            color = if (selected) MaterialTheme.colorScheme.primary else WxColors.t1,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            LcIcon(id = R.drawable.ic_lc_check, tint = MaterialTheme.colorScheme.primary, size = 16.dp)
        }
    }
}

/** 档位名：第 1 档「小」，第 2 档「标准」，最后一档「大」，其余「第 N 档」 */
@Composable
private fun uiScaleLabel(level: Int): String = when (level.coerceIn(0, UiScaleSteps.lastIndex)) {
    0 -> stringResource(R.string.rely_font_size_small)
    1 -> stringResource(R.string.rely_font_size_standard)
    UiScaleSteps.lastIndex -> stringResource(R.string.rely_font_size_large)
    else -> stringResource(R.string.rely_font_size_level, level.coerceIn(0, UiScaleSteps.lastIndex) + 1)
}

/**
 * 「字体大小」页（微信式）：上方预览，下方 7 档滑块；拖动即时生效，整个 App 一起缩放（聊天页除外）。
 */
@Composable
fun SettingFontSizePage(vm: SettingVM = koinViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val level = settings.displaySetting.uiScaleLevel.coerceIn(0, UiScaleSteps.lastIndex)

    fun setLevel(newLevel: Int) {
        val l = newLevel.coerceIn(0, UiScaleSteps.lastIndex)
        val current = vm.settings.value
        if (current.displaySetting.uiScaleLevel != l) {
            vm.updateSettings(current.copy(displaySetting = current.displaySetting.copy(uiScaleLevel = l)))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WxColors.pageBackground)
    ) {
        WxSubTopBar(title = stringResource(R.string.rely_font_size))
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("preview") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .wxCard(WxColors.card, WxColors.cardBorder, corner = 14.dp)
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                ) {
                    Text(
                        text = stringResource(R.string.rely_font_size_preview_title),
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        color = WxColors.t1,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.rely_font_size_preview_body),
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = WxColors.t2,
                    )
                }
            }
            item("slider") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .wxCard(WxColors.card, WxColors.cardBorder, corner = 14.dp)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("A", fontSize = 12.sp, color = WxColors.t2)
                        Spacer(Modifier.weight(1f))
                        Text(uiScaleLabel(level), fontSize = 12.sp, color = WxColors.t2)
                        Spacer(Modifier.weight(1f))
                        Text("A", fontSize = 18.sp, color = WxColors.t2)
                    }
                    Slider(
                        value = level.toFloat(),
                        onValueChange = { setLevel(it.roundToInt()) },
                        valueRange = 0f..UiScaleSteps.lastIndex.toFloat(),
                        steps = UiScaleSteps.size - 2,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = WxColors.divider,
                        ),
                    )
                    Text(
                        text = stringResource(R.string.rely_font_size_desc),
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = WxColors.t3,
                    )
                }
            }
            item("bottom") { Spacer(Modifier.navigationBarsPadding()) }
        }
    }
}
