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

    val sProactive = stringResource(R.string.rely_proactive_message)
    val sHeartbeat = stringResource(R.string.rely_heartbeat)
    val sPrivilege = stringResource(R.string.rely_privilege_card)
    val sWakeWord = stringResource(R.string.rely_wake_word)
    val enabledNames = buildList {
        if (settings.proactiveMessageSetting.enabled) add(sProactive)
        if (settings.heartbeatSetting.enabled) add(sHeartbeat)
        if (settings.privilegeCardSetting.enabled) add(sPrivilege)
        if (settings.wakeWordSetting.enabled) add(sWakeWord)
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
        WxSubTopBar(title = stringResource(R.string.rely_companion))
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(bottom = 40.dp),
        ) {
            item("hero") {
                Spacer(Modifier.height(6.dp))
                GuardHeroCard(
                    cap = stringResource(R.string.rely_companion),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (enabledNames.isNotEmpty()) {
                                GuardPulseDot(palette.green)
                                Spacer(Modifier.width(4.dp))
                            }
                            Text(
                                text = if (enabledNames.isEmpty()) stringResource(R.string.rely_companion_none_on) else stringResource(R.string.rely_companion_on_count, enabledNames.size),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Medium,
                                color = WxColors.t1,
                            )
                        }
                    },
                    subtitle = {
                        Text(
                            text = if (enabledNames.isEmpty()) stringResource(R.string.rely_companion_hint) else enabledNames.joinToString(" · "),
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = WxColors.t2,
                        )
                    },
                )
            }

            item("g_msg") { GuardGroupLabel(stringResource(R.string.rely_group_message)) }
            item("c_msg") {
                GuardCard {
                    CompanionLink(R.drawable.ic_lc_message_circle_heart, sProactive, stringResource(R.string.rely_proactive_desc)) {
                        navController.navigate(Screen.SettingProactiveMessage)
                    }
                    CompanionDivider()
                    CompanionLink(R.drawable.ic_lc_heart_pulse, sHeartbeat, stringResource(R.string.rely_heartbeat_desc)) {
                        navController.navigate(Screen.SettingHeartbeat)
                    }
                }
            }

            item("g_fun") { GuardGroupLabel(stringResource(R.string.rely_group_interact)) }
            item("c_fun") {
                GuardCard {
                    CompanionLink(
                        R.drawable.ic_lc_ticket,
                        sPrivilege,
                        stringResource(R.string.rely_privilege_count, partnerTitle, daddyCount, babyCount),
                    ) {
                        navController.navigate(Screen.SettingPrivilegeCard)
                    }
                    CompanionDivider()
                    CompanionLink(R.drawable.ic_lc_sticker, stringResource(R.string.rely_sticker_library), null) {
                        navController.navigate(Screen.SettingStickerLibrary)
                    }
                    CompanionDivider()
                    CompanionLink(R.drawable.ic_lc_cake, stringResource(R.string.rely_anniversary), null) {
                        navController.navigate(Screen.SettingAnniversary)
                    }
                    CompanionDivider()
                    CompanionLink(R.drawable.ic_lc_droplet, stringResource(R.string.rely_period), null) {
                        navController.navigate(Screen.SettingPeriod)
                    }
                    CompanionDivider()
                    CompanionLink(R.drawable.ic_lc_sparkles, "玩具", null) {
                        navController.navigate(Screen.SettingToy)
                    }
                    CompanionDivider()
                    CompanionLink(R.drawable.ic_lc_book_open, "学习", null) {
                        navController.navigate(Screen.SettingStudy)
                    }
                }
            }

            item("g_guard") { GuardGroupLabel(stringResource(R.string.rely_group_guard)) }
            item("c_guard") {
                GuardCard {
                    CompanionLink(R.drawable.ic_lc_mic, sWakeWord, null) {
                        navController.navigate(Screen.SettingWakeWord)
                    }
                    CompanionDivider()
                    CompanionLink(R.drawable.ic_lc_eye, stringResource(R.string.rely_watch_mode), null) {
                        navController.navigate(Screen.SettingWatchMode)
                    }
                    CompanionDivider()
                    CompanionLink(R.drawable.ic_lc_lock_keyhole, stringResource(R.string.rely_app_lock), null) {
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
        WxSubTopBar(title = stringResource(R.string.rely_settings))
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 0.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("general") {
                WxCardGroup(title = { Text(stringResource(R.string.rely_settings_general_group)) }, headerTop = 6.dp) {
                    item(
                        onClick = { navController.navigate(Screen.SettingDisplayGeneral) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_sliders_horizontal) },
                        headlineContent = { Text(stringResource(R.string.rely_general_settings)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.SettingDisplayNotification) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_bell_ring) },
                        headlineContent = { Text(stringResource(R.string.rely_notification_tts)) },
                    )
                }
            }
            item("gadgets") {
                WxCardGroup(title = { Text(stringResource(R.string.rely_gadgets)) }) {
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
