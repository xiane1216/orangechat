/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.rerere.rikkahub.data.service.AppLockScheduleKind
import me.rerere.rikkahub.data.service.AppLockScheduleStore
import me.rerere.rikkahub.data.service.AppLockScheduler
import me.rerere.rikkahub.data.service.AppLockStore
import me.rerere.rikkahub.data.service.ScheduledAppLock
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingAppLockSchedulePage() {
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    // 定时任务读取: 取消/返回页面时刷新 (定时由 AI 通过 app_lock 工具设置, 本页只读+取消)
    var lockSchedule by remember { mutableStateOf<ScheduledAppLock?>(null) }
    var unlockSchedule by remember { mutableStateOf<ScheduledAppLock?>(null) }
    var extremeMode by remember { mutableStateOf(false) }
    var extremeMessage by remember { mutableStateOf<String?>(null) }
    var refreshTick by remember { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(refreshTick) {
        lockSchedule = AppLockScheduleStore.get(context, AppLockScheduleKind.LOCK)
        unlockSchedule = AppLockScheduleStore.get(context, AppLockScheduleKind.UNLOCK)
        extremeMode = AppLockStore.isExtremeMode(context)
        extremeMessage = AppLockStore.getExtremeMessage(context)
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopBar(title = "应用锁", scrollBehavior = scrollBehavior)
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "应用锁由 AI 通过 app_lock 工具管理：直接在聊天里说「帮我锁掉抖音」「定时明早八点解锁」就能设置。这里可以查看和取消 AI 定好的计划。",
                fontSize = 13.sp,
                lineHeight = 20.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 4.dp),
            )

            if (extremeMode) {
                CardGroup {
                    item(
                        headlineContent = { Text("极端锁定 · 进行中") },
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("除本应用外全部锁定，只有他能解除。")
                                if (!extremeMessage.isNullOrBlank()) {
                                    Text("他留的话：${extremeMessage}")
                                }
                                Text(
                                    "实在紧急（比如手机要给别人用）：去系统设置里关掉本应用的无障碍服务，锁定会自动失效。",
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                )
                            }
                        },
                    )
                }
            }

            CardGroup {
                val unlockMsg = unlockSchedule?.message
                item(
                    headlineContent = { Text("定时解锁") },
                    supportingContent = {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                unlockSchedule?.let { sched ->
                                    "${appLabelOf(context, sched.packageName)} · ${formatTime(sched.atEpochMs)} 自动解锁"
                                } ?: "到时间会自动解除指定应用的锁定（未设置）"
                            )
                            if (!unlockMsg.isNullOrBlank()) {
                                Text("他留的话：$unlockMsg")
                            }
                        }
                    },
                    trailingContent = {
                        if (unlockSchedule != null) {
                            TextButton(onClick = {
                                AppLockScheduler.cancel(context, AppLockScheduleKind.UNLOCK)
                                refreshTick++
                            }) { Text("取消") }
                        }
                    },
                )
            }

            CardGroup {
                val lockMsg = lockSchedule?.message
                item(
                    headlineContent = { Text("定时上锁") },
                    supportingContent = {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                lockSchedule?.let { sched ->
                                    "${appLabelOf(context, sched.packageName)} · ${formatTime(sched.atEpochMs)} 自动锁上"
                                } ?: "到时间会自动锁上指定应用（未设置）"
                            )
                            if (!lockMsg.isNullOrBlank()) {
                                Text("他留的话：$lockMsg")
                            }
                        }
                    },
                    trailingContent = {
                        if (lockSchedule != null) {
                            TextButton(onClick = {
                                AppLockScheduler.cancel(context, AppLockScheduleKind.LOCK)
                                refreshTick++
                            }) { Text("取消") }
                        }
                    },
                )
            }

            Text(
                text = "到点由系统闹钟准时执行，应用进程被杀掉也生效；执行后会发通知告诉你。",
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@androidx.compose.runtime.Composable
private fun LargeTopBar(
    title: String,
    scrollBehavior: androidx.compose.material3.TopAppBarScrollBehavior,
) {
    androidx.compose.material3.LargeFlexibleTopAppBar(
        title = { Text(title) },
        navigationIcon = { BackButton() },
        scrollBehavior = scrollBehavior,
    )
}

private fun formatTime(epochMs: Long): String =
    SimpleDateFormat("M月d日 HH:mm", Locale.getDefault()).format(Date(epochMs))

private fun appLabelOf(context: android.content.Context, packageName: String): String = try {
    val info = context.packageManager.getApplicationInfo(packageName, 0)
    context.packageManager.getApplicationLabel(info).toString()
} catch (_: Exception) {
    packageName
}
