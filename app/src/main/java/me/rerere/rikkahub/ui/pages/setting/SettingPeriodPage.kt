/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.period.PeriodLogic
import me.rerere.rikkahub.ui.pages.main.WxColors
import me.rerere.rikkahub.ui.pages.main.WxSubTopBar
import me.rerere.rikkahub.ui.pages.main.WxSwitch
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import org.koin.compose.koinInject

private val PeriodBrown = Color(0xFFA0703C)

@Composable
private fun periodAccent(): Color = if (LocalDarkMode.current) Color(0xFFE8899B) else Color(0xFFD9667C)

/** 陪伴 › 经期：状态卡 + 月历 + 最近记录 + 告诉他 */
@Composable
fun SettingPeriodPage(vm: SettingVM = koinInject()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val display = settings.displaySetting
    val today = remember { LocalDate.now() }
    val accent = periodAccent()
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    var pickDay by remember { mutableStateOf<LocalDate?>(null) }

    fun update(transform: (DisplaySetting) -> DisplaySetting) {
        vm.updateSettings(settings.copy(displaySetting = transform(settings.displaySetting)))
    }

    val status = PeriodLogic.status(display, today)
    val (title, sub) = PeriodLogic.statusTitle(status)
    val inPeriod = PeriodLogic.isInPeriod(status)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WxColors.pageBackground)
    ) {
        WxSubTopBar(title = "经期")
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(bottom = 40.dp),
        ) {
            // 状态卡
            item("status") {
                Spacer(Modifier.height(6.dp))
                PeriodCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Normal, color = WxColors.t1)
                            if (sub.isNotEmpty()) {
                                Spacer(Modifier.height(3.dp))
                                Text(sub, fontSize = 11.sp, color = WxColors.t2)
                            }
                        }
                        if (!inPeriod) {
                            PillButton("褐色", PeriodBrown) { update { PeriodLogic.markSpotting(it, today) } }
                            Spacer(Modifier.width(6.dp))
                        }
                        PillButton(if (inPeriod) "走了" else "来了", accent) {
                            update { if (inPeriod) PeriodLogic.markEnd(it, today) else PeriodLogic.markStart(it, today) }
                        }
                    }
                }
            }

            // 月历
            item("cal_label") { GuardGroupLabel("日历") }
            item("cal") {
                PeriodCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "‹", fontSize = 16.sp, color = WxColors.t2,
                            modifier = Modifier.clickable { month = month.minusMonths(1) }.padding(horizontal = 8.dp),
                        )
                        Text(
                            "${month.year}年${month.monthValue}月",
                            fontSize = 12.sp, color = WxColors.t1, textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "›", fontSize = 16.sp, color = WxColors.t2,
                            modifier = Modifier.clickable { month = month.plusMonths(1) }.padding(horizontal = 8.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row {
                        "日一二三四五六".forEach {
                            Text(
                                it.toString(), fontSize = 11.sp, color = WxColors.t3,
                                textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    val first = month.atDay(1)
                    val lead = first.dayOfWeek.value % 7
                    val cells = lead + month.lengthOfMonth()
                    val rows = (cells + 6) / 7
                    for (r in 0 until rows) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            for (c in 0 until 7) {
                                val idx = r * 7 + c - lead
                                Box(
                                    modifier = Modifier.weight(1f).aspectRatio(1.15f),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (idx in 0 until month.lengthOfMonth()) {
                                        val date = month.atDay(idx + 1)
                                        DayCell(
                                            date = date,
                                            mark = PeriodLogic.dayMark(display, date, today),
                                            isToday = date == today,
                                            accent = accent,
                                            onClick = if (!date.isAfter(today)) ({ pickDay = date }) else null,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("粉色是经期，浅粉是预测，小棕点是褐色 · 点日期补记", fontSize = 11.sp, color = WxColors.t2)
                }
            }

            // 最近记录
            val recent = PeriodLogic.sorted(display.periodRecords).takeLast(4).reversed()
            if (recent.isNotEmpty()) {
                item("rec_label") { GuardGroupLabel("最近记录") }
                item("rec") {
                    PeriodCard {
                        val all = PeriodLogic.sorted(display.periodRecords)
                        recent.forEachIndexed { i, r ->
                            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(WxColors.divider))
                            val s = LocalDate.parse(r.start)
                            val e = r.end?.let { LocalDate.parse(it) }
                            val left = "${s.monthValue}月${s.dayOfMonth}日 - " +
                                (e?.let { "${it.monthValue}月${it.dayOfMonth}日" } ?: "进行中")
                            val right = if (e != null) "${ChronoUnit.DAYS.between(s, e) + 1} 天" else {
                                val prev = all.getOrNull(all.indexOf(r) - 1)
                                prev?.let { "周期 ${ChronoUnit.DAYS.between(LocalDate.parse(it.start), s)} 天" } ?: ""
                            }
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                                Text(left, fontSize = 12.sp, color = WxColors.t1, modifier = Modifier.weight(1f))
                                Text(right, fontSize = 12.sp, color = WxColors.t2)
                            }
                        }
                    }
                }
            }

            // 告诉他
            item("ai_label") { GuardGroupLabel("告诉他") }
            item("ai") {
                PeriodCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("聊天时自动告诉他", fontSize = 13.sp, color = WxColors.t1, modifier = Modifier.weight(1f))
                        WxSwitch(
                            checked = display.periodEnabled,
                            onCheckedChange = { v -> update { it.copy(periodEnabled = v) } },
                        )
                    }
                    if (display.periodEnabled) {
                        Spacer(Modifier.height(8.dp))
                        val card = PeriodLogic.buildCard(display, today)
                        val preview = card
                            ?.substringAfter("】")
                            ?.substringBefore("\n")
                            ?.let { "他现在看到：$it" }
                            ?: "今天不在前后几天，他什么都不会看到"
                        Text(
                            preview,
                            fontSize = 11.sp,
                            lineHeight = 17.sp,
                            color = WxColors.t2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(WxColors.pageBackground)
                                .padding(8.dp),
                        )
                    }
                }
            }

            item("bottom") { Spacer(Modifier.navigationBarsPadding()) }
        }
    }

    pickDay?.let { date ->
        val mark = PeriodLogic.dayMark(display, date, today)
        AlertDialog(
            onDismissRequest = { pickDay = null },
            title = { Text("${date.monthValue}月${date.dayOfMonth}日", fontSize = 15.sp) },
            text = {
                Column {
                    DialogOption("这天来了") { update { PeriodLogic.markStart(it, date) }; pickDay = null }
                    DialogOption("这天走了") { update { PeriodLogic.markEnd(it, date) }; pickDay = null }
                    DialogOption("这天有褐色") { update { PeriodLogic.markSpotting(it, date) }; pickDay = null }
                    if (mark == 2 || mark == 3) {
                        DialogOption("取消这天的记录") { update { PeriodLogic.clearDay(it, date) }; pickDay = null }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pickDay = null }) { Text("关闭", fontSize = 13.sp) }
            },
        )
    }
}

@Composable
private fun PeriodCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(WxColors.card)
            .border(1.dp, WxColors.cardBorder, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) { content() }
}

@Composable
private fun PillButton(text: String, color: Color, onClick: () -> Unit) {
    Text(
        text,
        fontSize = 12.sp,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, color, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 5.dp),
    )
}

@Composable
private fun DialogOption(text: String, onClick: () -> Unit) {
    Text(
        text,
        fontSize = 14.sp,
        color = WxColors.t1,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
    )
}

@Composable
private fun DayCell(date: LocalDate, mark: Int, isToday: Boolean, accent: Color, onClick: (() -> Unit)?) {
    val bg = when (mark) {
        2 -> accent
        1 -> accent.copy(alpha = 0.16f)
        else -> Color.Transparent
    }
    val fg = when (mark) {
        2 -> Color.White
        1 -> accent
        else -> WxColors.t1
    }
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(bg)
            .then(if (isToday) Modifier.border(1.dp, WxColors.t2, CircleShape) else Modifier)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text("${date.dayOfMonth}", fontSize = 11.sp, color = fg)
        if (mark == 3) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 2.dp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(PeriodBrown)
            )
        }
    }
}
