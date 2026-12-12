/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import me.rerere.rikkahub.ui.pages.main.WxColors
import me.rerere.rikkahub.ui.pages.main.WxSubTopBar
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.Award
import com.composables.icons.lucide.Crown
import com.composables.icons.lucide.Gamepad2
import com.composables.icons.lucide.Heart
import com.composables.icons.lucide.History
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Minus
import com.composables.icons.lucide.Moon
import com.composables.icons.lucide.PenLine
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.RotateCcw
import com.composables.icons.lucide.Shield
import com.composables.icons.lucide.Smile
import com.composables.icons.lucide.Star
import com.composables.icons.lucide.Users
import com.composables.icons.lucide.Wind
import org.koin.compose.koinInject
import me.rerere.rikkahub.data.model.PrivilegeCardDef
import me.rerere.rikkahub.data.model.PrivilegeCardLog
import me.rerere.rikkahub.data.model.PrivilegeCardSetting
import me.rerere.rikkahub.data.model.PrivilegeCards
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val LogTimeFormat = SimpleDateFormat("MM月dd日 HH:mm", Locale.getDefault())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingPrivilegeCardPage(vm: SettingVM = koinInject()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val setting = settings.privilegeCardSetting
    var showResetDialog by remember { mutableStateOf(false) }
    // 卡名/说明里的称呼跟随显示设置的对TA称呼（默认 Daddy -> "爸爸"）
    val title = PrivilegeCards.resolveTitle(settings.displaySetting.partnerTitle)

    fun adjust(side: String, card: PrivilegeCardDef, delta: Int) {
        val s = settings.privilegeCardSetting
        val current = s.countOf(side, card.id)
        val newCount = (current + delta).coerceIn(0, PrivilegeCardSetting.MAX_COUNT)
        if (newCount == current) return
        val log = PrivilegeCardLog(
            side = side, cardId = card.id, cardName = card.name,
            delta = newCount - current, by = "manual",
        )
        vm.updateSettings(
            settings.copy(
                privilegeCardSetting = s.copy(
                    counts = s.counts + ("${side}.${card.id}" to newCount),
                    logs = (listOf(log) + s.logs).take(PrivilegeCardSetting.MAX_LOGS),
                )
            )
        )
    }

    val palette = guardPalette()
    val daddyTotal = PrivilegeCards.DADDY.sumOf { setting.countOf(it.side, it.id) }
    val babyTotal = PrivilegeCards.BABY.sumOf { setting.countOf(it.side, it.id) }

    // 演示稿 v13 t-pc：状态卡显示两边剩余张数；十种卡分两张卡片，每行卡名 + 一行小字规则 + − N + 步进，
    // 用完显示「没了」；使用记录带来源小标签
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WxColors.pageBackground)
    ) {
        WxSubTopBar(title = "小乖特权卡")
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(bottom = 40.dp),
        ) {
            item {
                Spacer(Modifier.height(6.dp))
                GuardHeroCard(
                    cap = "小乖特权卡",
                    title = {
                        Row(
                            modifier = Modifier.padding(top = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            HeroNumber(daddyTotal, "${title}的卡")
                            HeroNumber(babyTotal, "宝宝的卡")
                        }
                    },
                )
            }

            item { GuardGroupLabel("总开关") }
            item {
                GuardCard {
                    GuardRow(
                        title = "启用小乖特权卡",
                        subtitle = "聊天里可以用卡、发卡，自动记账",
                        trailing = {
                            GuardSwitch(
                                checked = setting.enabled,
                                onCheckedChange = { enabled ->
                                    vm.updateSettings(
                                        settings.copy(privilegeCardSetting = setting.copy(enabled = enabled))
                                    )
                                }
                            )
                        }
                    )
                }
            }

            if (setting.enabled) {
                item {
                    Box(modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp)) {
                        GuardFold(title = "怎么玩") {
                            Text(
                                "${title}的卡由你发给他，他在关键时刻使用（消气、和好、亲亲抱抱、哄睡、认错）；\n" +
                                    "宝宝的卡由他发给你，你用他必须认（无敌、熬夜、玩游戏、陪朋友、${title}听话）。\n" +
                                    "在聊天里说「我要用熬夜卡」或「给你发一张和好卡」，他会自动用工具记账。下面的加减号用于你手动补卡或扣卡。",
                                fontSize = 12.sp,
                                lineHeight = 19.sp,
                                color = WxColors.t2,
                            )
                        }
                    }
                }

                item { GuardGroupLabel("${title}的卡 · 我发给他的") }
                item {
                    GuardCard {
                        PrivilegeCards.DADDY.forEachIndexed { index, card ->
                            val displayCard = PrivilegeCards.withTitle(card, title)
                            if (index > 0) GuardRowDivider()
                            GuardRow(
                                title = displayCard.name,
                                subtitle = displayCard.desc,
                                trailing = {
                                    GuardStepper(
                                        value = setting.countOf(card.side, card.id),
                                        onMinus = { adjust(card.side, card, -1) },
                                        onPlus = { adjust(card.side, card, 1) },
                                        showEmpty = true,
                                    )
                                }
                            )
                        }
                    }
                }

                item { GuardGroupLabel("宝宝的卡 · 他发给我的") }
                item {
                    GuardCard {
                        PrivilegeCards.BABY.forEachIndexed { index, card ->
                            val displayCard = PrivilegeCards.withTitle(card, title)
                            if (index > 0) GuardRowDivider()
                            GuardRow(
                                title = displayCard.name,
                                subtitle = displayCard.desc,
                                trailing = {
                                    GuardStepper(
                                        value = setting.countOf(card.side, card.id),
                                        onMinus = { adjust(card.side, card, -1) },
                                        onPlus = { adjust(card.side, card, 1) },
                                        showEmpty = true,
                                    )
                                }
                            )
                        }
                    }
                }

                item { GuardGroupLabel("使用记录") }
                item {
                    GuardCard {
                        if (setting.logs.isEmpty()) {
                            GuardRow(
                                title = "还没有记录",
                                subtitle = "AI 或你第一次动卡之后，会记在这里",
                            )
                        } else {
                            setting.logs.take(20).forEachIndexed { index, log ->
                                if (index > 0) GuardRowDivider()
                                GuardRow(
                                    title = when {
                                        log.delta < 0 -> "使用了「${log.cardName}」"
                                        log.delta == 1 -> "增加一张「${log.cardName}」"
                                        else -> "「${log.cardName}」+${log.delta}"
                                    },
                                    subtitle = buildString {
                                        append(LogTimeFormat.format(Date(log.at)))
                                        if (log.note.isNotBlank()) append(" · ${log.note}")
                                    },
                                    trailing = {
                                        if (log.by == "ai") {
                                            GuardTag("聊天中")
                                        } else {
                                            GuardTag("手动调整", GuardTagStyle.Blue)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(12.dp)) }
                item {
                    GuardCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showResetDialog = true }
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Text("重置所有卡牌", fontSize = 15.sp, color = Color(0xFFD07A72))
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "全部恢复为默认 3 张，并清空使用记录",
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = WxColors.t2,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("重置所有卡牌？") },
            text = { Text("十种卡将全部恢复为默认 3 张，使用记录会被清空，此操作无法撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.updateSettings(
                        settings.copy(privilegeCardSetting = setting.copy(counts = emptyMap(), logs = emptyList()))
                    )
                    showResetDialog = false
                }) { Text("重置") }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text("取消") }
            }
        )
    }
}

/** 状态卡里的大数字（演示稿 .hnum）：20sp 数字 + 12sp 次文字说明 */
@Composable
private fun HeroNumber(value: Int, label: String) {
    Column {
        Text(
            text = value.toString(),
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
            color = WxColors.t1,
        )
        Spacer(Modifier.height(2.dp))
        Text(text = label, fontSize = 12.sp, color = WxColors.t2)
    }
}
