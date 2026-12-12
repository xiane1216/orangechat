/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.rikkahub.data.service.HeartbeatService
import me.rerere.rikkahub.ui.pages.main.WxColors
import me.rerere.rikkahub.ui.pages.main.WxSubTopBar
import org.koin.compose.koinInject

/**
 * 陪伴 › 心跳机制（演示稿 v13 t-hb）：玫瑰色状态卡直接显示当前时长；分钟数改成 − 30 + 小步进（原来是输入框）；
 * 说明收进可点开的折叠条。
 */
@Composable
fun SettingHeartbeatPage(vm: SettingVM = koinInject()) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val heartbeat = settings.heartbeatSetting
    val palette = guardPalette()

    fun setMinutes(minutes: Int) {
        val newSetting = heartbeat.copy(idleMinutes = minutes.coerceIn(1, 1440))
        if (newSetting.idleMinutes == heartbeat.idleMinutes) return
        vm.updateSettings(settings.copy(heartbeatSetting = newSetting))
        if (newSetting.enabled) HeartbeatService.scheduleNext(context, newSetting)
    }

    // 步进：60 分钟以内每次 5 分钟，更长每次 15 分钟
    fun step(up: Boolean) {
        val m = heartbeat.idleMinutes
        val unit = if (m < 60 || (!up && m <= 60)) 5 else 15
        setMinutes(if (up) m + unit else (m - unit).coerceAtLeast(5))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WxColors.pageBackground)
    ) {
        WxSubTopBar(title = "心跳机制")
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(bottom = 40.dp),
        ) {
            item {
                Spacer(Modifier.height(6.dp))
                GuardHeroCard(
                    cap = "心跳机制",
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (heartbeat.enabled) {
                                GuardPulseDot(palette.green)
                                Spacer(Modifier.width(4.dp))
                            }
                            Text(
                                text = if (heartbeat.enabled) "${heartbeat.idleMinutes} 分钟" else "已关闭",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Medium,
                                color = WxColors.t1,
                            )
                        }
                    },
                    subtitle = {
                        Text(
                            text = "你连续 ${heartbeat.idleMinutes} 分钟没回消息时，AI 主动关心你",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = WxColors.t2,
                        )
                    },
                )
            }

            item { GuardGroupLabel("总开关") }
            item {
                GuardCard {
                    GuardRow(
                        title = "启用心跳机制",
                        subtitle = "久不回消息时，他会主动来找你",
                        trailing = {
                            GuardSwitch(
                                checked = heartbeat.enabled,
                                onCheckedChange = { enabled ->
                                    val newSetting = heartbeat.copy(enabled = enabled)
                                    vm.updateSettings(settings.copy(heartbeatSetting = newSetting))
                                    if (enabled) {
                                        HeartbeatService.scheduleNext(context, newSetting)
                                    } else {
                                        HeartbeatService.cancel(context)
                                    }
                                }
                            )
                        }
                    )
                }
            }

            item { GuardGroupLabel("闲置触发时长") }
            item {
                GuardCard {
                    GuardRow(
                        title = "多久没发消息后触发",
                        subtitle = "默认 30 分钟",
                        trailing = {
                            GuardStepper(
                                value = heartbeat.idleMinutes,
                                onMinus = { step(up = false) },
                                onPlus = { step(up = true) },
                            )
                        }
                    )
                }
            }

            item {
                Box(modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp)) {
                    GuardFold(title = "说明") {
                        Text(
                            "只有你连续 ${heartbeat.idleMinutes} 分钟没发新消息时才会触发\n" +
                                "正常聊天过程中（你持续发消息）不会触发\n" +
                                "触发后 AI 可自主决定：调用工具（如查监控）、主动说话、或保持沉默\n" +
                                "AI 觉得没话说可回复 [PASS] 保持安静",
                            fontSize = 12.sp,
                            lineHeight = 19.sp,
                            color = WxColors.t2,
                        )
                    }
                }
            }
        }
    }
}
