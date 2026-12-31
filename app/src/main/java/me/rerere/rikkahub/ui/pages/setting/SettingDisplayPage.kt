/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.pages.main.RowIcon
import me.rerere.rikkahub.ui.pages.main.WxCardGroup
import me.rerere.rikkahub.ui.pages.main.WxColors
import me.rerere.rikkahub.ui.pages.main.WxSubTopBar
import org.koin.androidx.compose.koinViewModel

/**
 * 显示设置（演示稿 v13 t-disp）：8 个入口拆成 外观 / 聊天 / 其他 三组，每组一张卡，
 * 行高 52，Lucide 线条图标，只留名称和小箭头；顶栏换成居中 16sp 小标题。
 */
@Composable
fun SettingDisplayPage(vm: SettingVM = koinViewModel()) {
    val navController = LocalNavController.current
    val settings by vm.settings.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WxColors.pageBackground)
    ) {
        WxSubTopBar(title = stringResource(R.string.setting_display_page_title))
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("font") {
                FontLanguageCardGroup(
                    displaySetting = settings.displaySetting,
                    onUpdate = { vm.updateSettings(vm.settings.value.copy(displaySetting = it)) },
                    headerTop = 6.dp,
                )
            }
            item("look") {
                WxCardGroup(title = { Text("外观") }) {
                    item(
                        onClick = { navController.navigate(Screen.SettingDisplayTheme) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_sun_moon) },
                        headlineContent = { Text("主题外观") },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingDisplayColor) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_palette) },
                        headlineContent = { Text("颜色自定义") },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingDisplayTransparency) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_blend) },
                        headlineContent = { Text("透明度设置") },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingDisplayIllustration) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_image) },
                        headlineContent = { Text("插图素材") },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingDisplayLiquidGlass) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_glass_water) },
                        headlineContent = { Text("液态玻璃") },
                    )
                }
            }
            item("sleep") {
                SleepLockCardGroup()
            }
            item("chat") {
                WxCardGroup(title = { Text("聊天") }) {
                    item(
                        onClick = { navController.navigate(Screen.SettingDisplayMessage) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_message_square_text) },
                        headlineContent = { Text("消息显示") },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingDisplayCodeInteraction) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_code_xml) },
                        headlineContent = { Text("代码与交互") },
                    )
                }
            }
            item("other") {
                WxCardGroup(title = { Text("其他") }) {
                    item(
                        onClick = { navController.navigate(Screen.SettingDisplayGeneral) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_sliders_horizontal) },
                        headlineContent = { Text("通用设置") },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingDisplayNotification) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_bell_ring) },
                        headlineContent = { Text("通知与TTS") },
                    )
                }
            }
            item("bottom") { Spacer(Modifier.navigationBarsPadding()) }
        }
    }
}

/** 显示 → 睡觉锁屏: 从相册选壁纸 / 恢复默认夜空 / 压暗 / 预览 */
@Composable
private fun SleepLockCardGroup() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val SS = me.rerere.rikkahub.data.service.SleepSession
    val version by SS.wallpaperVersion.collectAsStateWithLifecycle()
    val hasCustom = androidx.compose.runtime.remember(version) { SS.hasCustomWallpaper(context) }
    var dim by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(SS.isDim(context)) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) SS.setWallpaper(context, uri) }

    WxCardGroup(title = { Text("睡觉锁屏") }) {
        item(
            onClick = {
                picker.launch(
                    androidx.activity.result.PickVisualMediaRequest(
                        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                    )
                )
            },
            leadingContent = { RowIcon(R.drawable.ic_lc_image) },
            headlineContent = { Text("睡觉锁屏壁纸") },
            trailingContent = { Text(if (hasCustom) "相册图片" else "默认夜空", color = WxColors.t2) },
        )
        if (hasCustom) {
            item(
                onClick = { SS.clearWallpaper(context) },
                leadingContent = { RowIcon(R.drawable.ic_lc_moon) },
                headlineContent = { Text("换回默认夜空") },
            )
        }
        item(
            onClick = { dim = !dim; SS.setDim(context, dim) },
            leadingContent = { RowIcon(R.drawable.ic_lc_sun_moon) },
            headlineContent = { Text("壁纸压暗一点") },
            trailingContent = {
                androidx.compose.material3.Switch(
                    checked = dim,
                    onCheckedChange = { dim = it; SS.setDim(context, it) }
                )
            },
        )
        item(
            onClick = {
                runCatching {
                    context.startActivity(
                        android.content.Intent(context, me.rerere.rikkahub.ui.activity.SleepActivity::class.java)
                            .putExtra(me.rerere.rikkahub.ui.activity.SleepActivity.EXTRA_PREVIEW, true)
                    )
                }
            },
            leadingContent = { RowIcon(R.drawable.ic_lc_eye) },
            headlineContent = { Text("预览睡觉锁屏") },
        )
    }
}
