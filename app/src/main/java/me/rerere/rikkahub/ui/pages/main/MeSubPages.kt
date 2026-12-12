/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.main

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.rikkahub.BuildConfig
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.model.PrivilegeCards
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.pages.setting.GuardCard
import me.rerere.rikkahub.ui.pages.setting.GuardGroupLabel
import me.rerere.rikkahub.ui.pages.setting.GuardHeroCard
import me.rerere.rikkahub.ui.pages.setting.GuardPulseDot
import me.rerere.rikkahub.ui.pages.setting.GuardRow
import me.rerere.rikkahub.ui.pages.setting.GuardRowDivider
import me.rerere.rikkahub.ui.pages.setting.guardPalette
import org.koin.androidx.compose.koinViewModel

/**
 * 「我 › 陪伴」（演示稿 v13 t-guard）：玫瑰色状态卡显示开启了几项，下面 消息 / 互动 / 守护 三组入口。
 */
@Composable
fun CompanionPage() {
    val vm: MainVM = koinViewModel()
    val navController = LocalNavController.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val palette = guardPalette()

    val enabledNames = buildList {
        if (settings.proactiveMessageSetting.enabled) add("主动消息")
        if (settings.heartbeatSetting.enabled) add("心跳机制")
        if (settings.privilegeCardSetting.enabled) add("小乖特权卡")
        if (settings.wakeWordSetting.enabled) add("语音唤醒")
    }
    val partnerTitle = PrivilegeCards.resolveTitle(settings.displaySetting.partnerTitle)
    val cardSetting = settings.privilegeCardSetting
    val daddyCount = PrivilegeCards.DADDY.sumOf { cardSetting.countOf(it.side, it.id) }
    val babyCount = PrivilegeCards.BABY.sumOf { cardSetting.countOf(it.side, it.id) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WxColors.pageBackground)
    ) {
        WxSubTopBar(title = "陪伴")
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(bottom = 40.dp),
        ) {
            item("hero") {
                Spacer(Modifier.height(6.dp))
                GuardHeroCard(
                    cap = "陪伴",
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (enabledNames.isNotEmpty()) {
                                GuardPulseDot(palette.green)
                                Spacer(Modifier.width(4.dp))
                            }
                            Text(
                                text = if (enabledNames.isEmpty()) "还没有开启" else "${enabledNames.size} 项开启",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Medium,
                                color = WxColors.t1,
                            )
                        }
                    },
                    subtitle = {
                        Text(
                            text = if (enabledNames.isEmpty()) "打开下面任意一项，他就会更主动地陪你" else enabledNames.joinToString(" · "),
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = WxColors.t2,
                        )
                    },
                )
            }

            item("g_msg") { GuardGroupLabel("消息") }
            item("c_msg") {
                GuardCard {
                    CompanionLink(R.drawable.ic_lc_message_circle_heart, "主动消息", "按间隔主动找你说话") {
                        navController.navigate(Screen.SettingProactiveMessage)
                    }
                    CompanionDivider()
                    CompanionLink(R.drawable.ic_lc_heart_pulse, "心跳机制", "你久不回消息时关心你") {
                        navController.navigate(Screen.SettingHeartbeat)
                    }
                }
            }

            item("g_fun") { GuardGroupLabel("互动") }
            item("c_fun") {
                GuardCard {
                    CompanionLink(
                        R.drawable.ic_lc_ticket,
                        "小乖特权卡",
                        "$partnerTitle $daddyCount 张 · 宝宝 $babyCount 张",
                    ) {
                        navController.navigate(Screen.SettingPrivilegeCard)
                    }
                    CompanionDivider()
                    CompanionLink(R.drawable.ic_lc_sticker, "表情包库", null) {
                        navController.navigate(Screen.SettingStickerLibrary)
                    }
                    CompanionDivider()
                    CompanionLink(R.drawable.ic_lc_cake, "纪念日与生日", null) {
                        navController.navigate(Screen.SettingAnniversary)
                    }
                    CompanionDivider()
                    CompanionLink(R.drawable.ic_lc_droplet, "经期", null) {
                        navController.navigate(Screen.SettingPeriod)
                    }
                }
            }

            item("g_guard") { GuardGroupLabel("守护") }
            item("c_guard") {
                GuardCard {
                    CompanionLink(R.drawable.ic_lc_mic, "语音唤醒", null) {
                        navController.navigate(Screen.SettingWakeWord)
                    }
                    CompanionDivider()
                    CompanionLink(R.drawable.ic_lc_eye, "监测模式", null) {
                        navController.navigate(Screen.SettingWatchMode)
                    }
                    CompanionDivider()
                    CompanionLink(R.drawable.ic_lc_lock_keyhole, "应用锁", null) {
                        navController.navigate(Screen.SettingAppLockSchedule)
                    }
                }
            }

            item("bottom") { Spacer(Modifier.navigationBarsPadding()) }
        }
    }
}

/** 陪伴入口行：20dp 线条图标 + 标题 / 小字副标题 + 箭头（演示稿 .grow.gi） */
@Composable
private fun CompanionLink(icon: Int, title: String, subtitle: String?, onClick: () -> Unit) {
    GuardRow(
        title = title,
        subtitle = subtitle,
        leading = { RowIcon(icon) },
        onClick = onClick,
        trailing = { WxChevron() },
    )
}

/** 带图标行之间的分隔线，从文字起点开始（16 + 20 + 12） */
@Composable
private fun CompanionDivider() {
    Box(modifier = Modifier.padding(start = 48.dp)) { GuardRowDivider() }
}

/**
 * 「我 › 设置」（演示稿 v13 t-settings）：通用 / 其他 两组；
 * 原「我」页里的小工具（翻译、画图、Mini Apps）挪到这里第三组，入口不丢。
 */
@Composable
fun MeSettingsPage() {
    val navController = LocalNavController.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WxColors.pageBackground)
    ) {
        WxSubTopBar(title = "设置")
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 0.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("general") {
                WxCardGroup(title = { Text("通用") }, headerTop = 6.dp) {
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
                    item(
                        onClick = { navController.navigate(Screen.SettingAbout) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_info) },
                        trailingContent = { WxValueChevron(BuildConfig.VERSION_NAME) },
                        headlineContent = { Text("关于") },
                    )
                }
            }
            item("gadgets") {
                WxCardGroup(title = { Text("小工具") }) {
                    item(
                        onClick = { navController.navigate(Screen.Translator) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_languages) },
                        headlineContent = { Text(stringResource(R.string.chat_page_menu_ai_translator)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.ImageGen) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_wand_sparkles) },
                        headlineContent = { Text(stringResource(R.string.chat_page_menu_image_generation)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.MiniAppManager) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_rocket) },
                        headlineContent = { Text("Mini Apps") },
                    )
                }
            }
            item("bottom") { Spacer(Modifier.navigationBarsPadding()) }
        }
    }
}
