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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.rerere.rikkahub.data.service.AppLockGuard
import me.rerere.rikkahub.data.service.AppLockScheduleKind
import me.rerere.rikkahub.data.service.AppLockScheduleStore
import me.rerere.rikkahub.data.service.AppLockScheduler
import me.rerere.rikkahub.data.service.AppLockStore
import me.rerere.rikkahub.data.service.ScheduledAppLock
import me.rerere.rikkahub.ui.components.nav.BackButton
import org.koin.compose.koinInject


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingAppLockSchedulePage() {
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val palette = guardPalette()
    val cs = MaterialTheme.colorScheme

    // 定时任务读取: 取消/返回页面时刷新 (定时由 AI 通过 app_lock 工具设置, 本页只读+取消)
    var lockSchedule by remember { mutableStateOf<ScheduledAppLock?>(null) }
    var unlockSchedule by remember { mutableStateOf<ScheduledAppLock?>(null) }
    var extremeMode by remember { mutableStateOf(false) }
    var extremeMessage by remember { mutableStateOf<String?>(null) }
    var lockedPackages by remember { mutableStateOf<Set<String>>(emptySet()) }
    var refreshTick by remember { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(refreshTick) {
        lockSchedule = AppLockScheduleStore.get(context, AppLockScheduleKind.LOCK)
        unlockSchedule = AppLockScheduleStore.get(context, AppLockScheduleKind.UNLOCK)
        extremeMode = AppLockStore.isExtremeMode(context)
        extremeMessage = AppLockStore.getExtremeMessage(context)
        lockedPackages = AppLockStore.getLockedPackages(context)
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("应用锁") },
                navigationIcon = { BackButton() },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(bottom = 34.dp),
        ) {
            // 极端模式进行中: 置顶红玫瑰警示卡
            if (extremeMode) {
                item {
                    Spacer(Modifier.height(6.dp))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp)
                            .background(palette.heroBg, RoundedCornerShape(18.dp))
                            .border(1.4.dp, palette.roseHot, RoundedCornerShape(18.dp))
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                    ) {
                        Text(
                            "EXTREME LOCK",
                            fontSize = 10.sp,
                            letterSpacing = 1.8.sp,
                            color = palette.roseHot,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "极端锁定 · 进行中",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface,
                        )
                        if (!extremeMessage.isNullOrBlank()) {
                            Spacer(Modifier.height(11.dp))
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.chipSoft)
                                    .padding(horizontal = 13.dp, vertical = 10.dp),
                            ) {
                                Text(
                                    "他留的话",
                                    fontSize = 10.5.sp,
                                    letterSpacing = 0.8.sp,
                                    color = palette.roseHot,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    "「$extremeMessage」",
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = cs.onSurface,
                                )
                            }
                        }
                        Spacer(Modifier.height(11.dp))
                        Text(
                            "除了橘瓣，所有应用都已锁死。只有他能解除。",
                            fontSize = 11.5.sp,
                            lineHeight = 17.sp,
                            color = cs.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        GuardFold(title = "实在紧急怎么办") {
                            Text(
                                "比如手机要交给别人用：到系统设置里关掉橘瓣的无障碍服务，锁定会自动失效。事后重新打开即可，已设的锁不会丢。",
                                fontSize = 12.sp,
                                lineHeight = 19.sp,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(if (extremeMode) 14.dp else 6.dp))
                GuardHeroCard(
                    cap = "由他管理",
                    title = {
                        Text(
                            if (lockedPackages.isEmpty()) "没有应用被锁" else "已锁 ${lockedPackages.size} 个应用",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface,
                            letterSpacing = 0.5.sp,
                        )
                    },
                    subtitle = {
                        Text(
                            "直接在聊天里说「锁掉抖音」「明早八点解锁」，他来设定\n这里只看计划和取消",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = cs.onSurfaceVariant,
                        )
                    },
                )
            }

            // 手动锁定列表 (AI 锁了哪些应用, 可输密码解锁/由他解除)
            if (lockedPackages.isNotEmpty()) {
                item { GuardGroupLabel("锁定中") }
                item {
                    GuardCard {
                        lockedPackages.sorted().forEach { pkg ->
                            val label = appLabelOf(context, pkg)
                            val requirePin = AppLockStore.getRequirePin(context, pkg)
                            GuardRow(
                                title = label,
                                subtitle = if (requirePin) "需要密码解锁" else "只能由他解除",
                                leading = { GuardAppLetterIcon(label, pkg) },
                                trailing = {
                                    if (requirePin) {
                                        GuardMiniButton(text = "解锁", filled = false, onClick = {
                                            AppLockStore.unlockApp(context, pkg)
                                            AppLockGuard.refresh()
                                            refreshTick++
                                        })
                                    }
                                },
                            )
                            GuardRowDivider()
                        }
                    }
                }
            }

            item { GuardGroupLabel("AI 定时计划") }
            item {
                val unlockMsg = unlockSchedule?.message
                val lockMsg = lockSchedule?.message
                GuardCard {
                    GuardRow(
                        title = "定时解锁",
                        leading = if (unlockSchedule != null) ({ GuardTag("已计划", GuardTagStyle.Blue) }) else null,
                        subtitle = unlockSchedule?.let { sched ->
                            val msg = if (!unlockMsg.isNullOrBlank()) "\n他留的话：$unlockMsg" else ""
                            "${appLabelOf(context, sched.packageName)} · ${formatTime(sched.atEpochMs)} 自动解锁$msg"
                        } ?: "到时间会自动解除指定应用的锁定",
                        trailing = {
                            if (unlockSchedule != null) {
                                GuardMiniButton(text = "取消", filled = false, onClick = {
                                    AppLockScheduler.cancel(context, AppLockScheduleKind.UNLOCK)
                                    refreshTick++
                                })
                            }
                        },
                    )
                    if (unlockSchedule != null) GuardRowDivider()
                    GuardRow(
                        title = "定时上锁",
                        leading = if (lockSchedule != null) ({ GuardTag("已计划", GuardTagStyle.Warn) }) else null,
                        subtitle = lockSchedule?.let { sched ->
                            val msg = if (!lockMsg.isNullOrBlank()) "\n他留的话：$lockMsg" else ""
                            "${appLabelOf(context, sched.packageName)} · ${formatTime(sched.atEpochMs)} 自动锁上$msg"
                        } ?: "到时间会自动锁上指定应用",
                        trailing = {
                            if (lockSchedule != null) {
                                GuardMiniButton(text = "取消", filled = false, onClick = {
                                    AppLockScheduler.cancel(context, AppLockScheduleKind.LOCK)
                                    refreshTick++
                                })
                            }
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    GuardFold(title = "定时是怎么执行的") {
                        Text(
                            "到点由系统闹钟准时执行，橘瓣的进程被杀掉也生效；手机重启后计划会自动补挂，执行后会发通知告诉你。\n每种计划只保留一个，让 AI 再定一次会覆盖上一次。",
                            fontSize = 12.sp,
                            lineHeight = 19.sp,
                            color = cs.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }

            item { GuardFootnote("拦截依赖无障碍服务 · 不是系统级强制限制") }
        }
    }
}

private fun formatTime(epochMs: Long): String =
    java.text.SimpleDateFormat("M月d日 HH:mm", java.util.Locale.getDefault()).format(java.util.Date(epochMs))

private fun appLabelOf(context: android.content.Context, packageName: String): String = try {
    val info = context.packageManager.getApplicationInfo(packageName, 0)
    context.packageManager.getApplicationLabel(info).toString()
} catch (_: Exception) {
    packageName
}
