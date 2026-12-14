/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.rerere.rikkahub.data.toy.ToyManager
import me.rerere.rikkahub.ui.pages.main.WxColors
import me.rerere.rikkahub.ui.pages.main.WxSubTopBar
import me.rerere.rikkahub.ui.theme.LocalDarkMode

/** 陪伴 › 玩具：连接 + 吮吸模式 + 档位 + 停止。模式数和档位数按设备自动生成 */
@Composable
fun SettingToyPage() {
    val context = LocalContext.current
    ToyManager.init(context)
    val s by ToyManager.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val dark = LocalDarkMode.current
    val ink = if (dark) Color(0xFFE8E8E8) else Color(0xFF222222)
    val onInk = if (dark) Color(0xFF111111) else Color.White

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        scope.launch { ToyManager.ensureConnected() }
    }

    fun connect() {
        if (!ToyManager.hasPermission()) permLauncher.launch(ToyManager.permissionsNeeded())
        else scope.launch { ToyManager.ensureConnected() }
    }

    LaunchedEffect(Unit) {
        if (ToyManager.pairedName() != null && !s.connected && ToyManager.hasPermission()) {
            ToyManager.ensureConnected()
        }
    }

    val modes = s.profile?.suckModes ?: 8
    val levels = s.profile?.suckLevels ?: 5
    val title = s.profile?.displayName ?: ToyManager.pairedName() ?: "玩具"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WxColors.pageBackground)
    ) {
        WxSubTopBar(title = "玩具")
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 40.dp),
        ) {
            item("dev_label") { GuardGroupLabel("设备", isFirst = true) }
            item("dev") {
                ToyCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(7.dp).clip(CircleShape)
                                .background(if (s.connected) Color(0xFF4CAF7D) else WxColors.t3)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = WxColors.t1)
                                if (s.connected && s.battery != null) {
                                    Spacer(Modifier.width(6.dp))
                                    Text("${s.battery}%", fontSize = 11.sp, color = WxColors.t2)
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            val sub = when {
                                s.scanning -> "正在找玩具"
                                s.connecting -> "正在连接"
                                s.connected && s.level > 0 ->
                                    "模式${s.mode} · ${s.level}档" + (s.stepRemaining?.let { " · 还剩${it}秒" } ?: "")
                                s.connected -> "已连接"
                                else -> s.message ?: "未连接"
                            }
                            Text(sub, fontSize = 11.sp, color = WxColors.t2)
                        }
                        val busy = s.scanning || s.connecting
                        Text(
                            if (s.connected) "断开" else "连接",
                            fontSize = 12.sp,
                            color = if (s.connected) WxColors.t1 else onInk,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .then(
                                    if (s.connected) Modifier.border(1.dp, WxColors.cardBorder, RoundedCornerShape(14.dp))
                                    else Modifier.background(if (busy) WxColors.t3 else ink)
                                )
                                .clickable(enabled = !busy) { if (s.connected) ToyManager.disconnect() else connect() }
                                .padding(horizontal = 13.dp, vertical = 5.dp),
                        )
                    }
                }
            }

            item("mode_label") { GuardGroupLabel("吮吸模式") }
            item("modes") {
                ToyCard {
                    val rows = (1..modes).chunked(4)
                    rows.forEachIndexed { ri, row ->
                        if (ri > 0) Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { m ->
                                val sel = s.level > 0 && s.mode == m
                                Text(
                                    "模式 $m",
                                    fontSize = 12.sp,
                                    color = if (sel) WxColors.t1 else WxColors.t2,
                                    fontWeight = if (sel) FontWeight.Medium else FontWeight.Normal,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(1.dp, if (sel) ink else WxColors.cardBorder, RoundedCornerShape(8.dp))
                                        .clickable { ToyManager.setNow(m, if (s.level > 0) s.level else 1) }
                                        .padding(vertical = 9.dp),
                                )
                            }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }

            item("lv_label") { GuardGroupLabel("档位") }
            item("levels") {
                ToyCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (1..levels).forEach { l ->
                            val sel = s.level == l
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(30.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .then(
                                        if (sel) Modifier.background(ink)
                                        else Modifier.border(1.dp, WxColors.cardBorder, RoundedCornerShape(8.dp))
                                    )
                                    .clickable { ToyManager.setNow(if (s.mode > 0) s.mode else 1, l) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("$l", fontSize = 12.sp, color = if (sel) onInk else WxColors.t2)
                            }
                        }
                    }
                }
            }

            item("stop") {
                Spacer(Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(WxColors.card)
                        .border(1.dp, WxColors.cardBorder, RoundedCornerShape(10.dp))
                        .clickable { ToyManager.stopAsync() }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("停止", fontSize = 14.sp, color = WxColors.t1)
                }
            }

            item("note") {
                Text(
                    "连上一次后，他在聊天里也能调模式、档位和时长。他没说多久就一直开着，直到他喊停或你点停止。",
                    fontSize = 11.sp,
                    color = WxColors.t3,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun ToyCard(content: @Composable () -> Unit) {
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
