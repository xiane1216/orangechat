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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import me.rerere.rikkahub.ui.pages.main.WxColors
import me.rerere.rikkahub.ui.pages.main.WxSubTopBar
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.RiskConfirmDialog
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.data.service.ProactiveMessageService
import me.rerere.rikkahub.data.service.ProactiveMessageWorker
import org.koin.compose.koinInject
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingProactiveMessagePage(vm: SettingVM = koinInject()) {
    val context = LocalContext.current
    val navController = LocalNavController.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    var showProactiveRiskDialog by remember { mutableStateOf(false) }
    var showAggressiveRiskDialog by remember { mutableStateOf(false) }

    if (showProactiveRiskDialog) {
        RiskConfirmDialog(
            title = stringResource(R.string.risk_proactive_message_title),
            message = stringResource(R.string.risk_proactive_message_message),
            onConfirm = {
                showProactiveRiskDialog = false
                val newSetting = settings.proactiveMessageSetting.copy(enabled = true, aggressiveModeEnabled = false)
                vm.updateSettings(settings.copy(proactiveMessageSetting = newSetting))
                me.rerere.rikkahub.data.service.DeviceEventAiTriggerService.stop(context)
                ProactiveMessageService.triggerNow(context, newSetting)
            },
            onDismiss = { showProactiveRiskDialog = false }
        )
    }

    if (showAggressiveRiskDialog) {
        RiskConfirmDialog(
            title = stringResource(R.string.risk_proactive_message_title),
            message = stringResource(R.string.risk_proactive_message_message),
            onConfirm = {
                showAggressiveRiskDialog = false
                val newSetting = settings.proactiveMessageSetting.copy(aggressiveModeEnabled = true, enabled = false)
                vm.updateSettings(settings.copy(proactiveMessageSetting = newSetting))
                ProactiveMessageService.cancel(context)
                try {
                    val intent = android.content.Intent(context, me.rerere.rikkahub.data.service.DeviceEventAiTriggerService::class.java)
                    context.startForegroundService(intent)
                } catch (e: Exception) {
                    android.util.Log.e("SettingProactiveMessage", "Failed to start aggressive mode service", e)
                }
            },
            onDismiss = { showAggressiveRiskDialog = false }
        )
    }

    val proactive = settings.proactiveMessageSetting
    val palette = guardPalette()

    fun updateProactive(newSetting: me.rerere.rikkahub.data.datastore.ProactiveMessageSetting) {
        vm.updateSettings(settings.copy(proactiveMessageSetting = newSetting))
    }

    // 演示稿 v13 t-pro：玫瑰色状态卡 + 10sp 分组小标签 + 16 圆角卡，长说明收进可点开的折叠条；
    // 下次触发时间去掉了钟表 emoji，放进状态卡
    var nextTime by remember { mutableStateOf(ProactiveMessageService.getNextTriggerTime(context)) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(proactive) {
        nextTime = ProactiveMessageService.getNextTriggerTime(context)
        now = System.currentTimeMillis()
        while (true) {
            kotlinx.coroutines.delay(1_000L)
            now = System.currentTimeMillis()
            if (now % 10_000L < 1_000L) {
                nextTime = ProactiveMessageService.getNextTriggerTime(context)
            }
        }
    }

    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WxColors.pageBackground)
    ) {
        WxSubTopBar(title = "主动消息")
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(bottom = 40.dp),
        ) {
            item {
                Spacer(Modifier.height(6.dp))
                GuardHeroCard(
                    cap = "主动消息",
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (proactive.enabled) {
                                GuardPulseDot(palette.green)
                                Spacer(Modifier.width(4.dp))
                            }
                            Text(
                                text = if (proactive.enabled) "已开启" else "已关闭",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Medium,
                                color = WxColors.t1,
                            )
                        }
                    },
                    subtitle = {
                        val triggerTime = nextTime
                        val line1 = if (!proactive.enabled) {
                            "开启后，他会按间隔主动找你说话"
                        } else if (triggerTime != null && triggerTime > now) {
                            val remaining = triggerTime - now
                            val remainMinutes = remaining / 60_000
                            val remainSeconds = (remaining % 60_000) / 1000
                            val hm = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                                .format(java.util.Date(triggerTime))
                            "下次触发 $hm（剩余 ${remainMinutes}分${remainSeconds}秒）"
                        } else {
                            "等待调度中…"
                        }
                        Text(
                            text = if (proactive.enabled) "$line1\n你回复后计时重置，不回复就继续循环" else line1,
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
                        title = "启用主动消息",
                        subtitle = "按间隔主动找你说话",
                        trailing = {
                            GuardSwitch(
                                checked = proactive.enabled,
                                onCheckedChange = { enabled ->
                                    if (enabled) {
                                        showProactiveRiskDialog = true
                                    } else {
                                        updateProactive(proactive.copy(enabled = false))
                                        ProactiveMessageService.cancel(context)
                                    }
                                }
                            )
                        }
                    )
                    // 悬浮球开关（仅在主动消息启用时显示）
                    if (proactive.enabled) {
                        val hasOverlayPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            Settings.canDrawOverlays(context)
                        } else true
                        GuardRowDivider()
                        GuardRow(
                            title = "悬浮球提醒",
                            subtitle = if (hasOverlayPermission) "消息到达时用悬浮球提醒" else "需要先允许「显示在其他应用上层」",
                            trailing = {
                                GuardSwitch(
                                    checked = proactive.floatingBubbleEnabled,
                                    onCheckedChange = { enabled ->
                                        if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
                                            // 无 overlay 权限，引导用户去系统设置授权
                                            val intent = Intent(
                                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                Uri.parse("package:${context.packageName}")
                                            )
                                            overlayPermissionLauncher.launch(intent)
                                        } else {
                                            updateProactive(proactive.copy(floatingBubbleEnabled = enabled))
                                            if (!enabled) {
                                                me.rerere.rikkahub.data.service.FloatingBubbleService.dismiss(context)
                                            }
                                        }
                                    }
                                )
                            }
                        )
                    }
                }
            }

            item { GuardGroupLabel("间隔") }
            item {
                GuardCard {
                    GuardRow(
                        title = "最小间隔",
                        subtitle = "分钟",
                        trailing = {
                            GuardMiniNumber(
                                value = proactive.minIntervalMinutes,
                                valid = { it > 0 },
                                onCommit = { updateProactive(settings.proactiveMessageSetting.copy(minIntervalMinutes = it)) },
                            )
                        }
                    )
                    GuardRowDivider()
                    GuardRow(
                        title = "最大间隔",
                        subtitle = "分钟",
                        trailing = {
                            GuardMiniNumber(
                                value = proactive.maxIntervalMinutes,
                                valid = { it >= settings.proactiveMessageSetting.minIntervalMinutes },
                                onCommit = { updateProactive(settings.proactiveMessageSetting.copy(maxIntervalMinutes = it)) },
                            )
                        }
                    )
                }
            }

            // 激进模式（与主动消息互斥）
            item { GuardGroupLabel("激进模式") }
            item {
                GuardCard {
                    GuardRow(
                        title = "激进模式",
                        subtitle = "切换应用或锁屏时，想想要不要说话",
                        trailing = {
                            GuardSwitch(
                                checked = proactive.aggressiveModeEnabled,
                                onCheckedChange = { enabled ->
                                    if (enabled) {
                                        showAggressiveRiskDialog = true
                                    } else {
                                        updateProactive(proactive.copy(aggressiveModeEnabled = false))
                                        me.rerere.rikkahub.data.service.DeviceEventAiTriggerService.stop(context)
                                    }
                                }
                            )
                        }
                    )
                    if (proactive.aggressiveModeEnabled) {
                        GuardRowDivider()
                        GuardRow(
                            title = "最小间隔",
                            subtitle = "两次思考之间至少隔多少秒，最小 10 秒",
                            trailing = {
                                GuardMiniNumber(
                                    value = proactive.aggressiveMinIntervalSeconds,
                                    valid = { it >= 10 },
                                    onCommit = { updateProactive(settings.proactiveMessageSetting.copy(aggressiveMinIntervalSeconds = it)) },
                                )
                            }
                        )
                        GuardRowDivider()
                        GuardRow(
                            title = "防抖等待",
                            subtitle = "检测到操作后等几秒再思考，最小 3 秒",
                            trailing = {
                                GuardMiniNumber(
                                    value = proactive.aggressiveDebounceSeconds,
                                    valid = { it >= 3 },
                                    onCommit = { updateProactive(settings.proactiveMessageSetting.copy(aggressiveDebounceSeconds = it)) },
                                )
                            }
                        )
                    }
                }
            }
            item {
                Box(modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp)) {
                    GuardFold(title = "激进模式会多耗电吗") {
                        Text(
                            "这是一个常驻前台服务，会持续小幅耗电。需要开启使用情况访问权限。\n" +
                                "可以独立开启，不需要同时开启主动消息。\n" +
                                "AI 大多数时候会选择 [PASS] 跳过，只在觉得有话要说时才会发消息。\n" +
                                "检测到切换应用、开关屏、回桌面后，等「防抖等待」的秒数再思考（期间的新操作会重新计时）。",
                            fontSize = 12.sp,
                            lineHeight = 19.sp,
                            color = WxColors.t2,
                        )
                    }
                }
            }

            item { GuardGroupLabel("权限") }
            item {
                val isIgnoring = ProactiveMessageWorker.isIgnoringBatteryOptimizations(context)
                GuardCard {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val hasExactAlarm = ProactiveMessageWorker.canScheduleExactAlarms(context)
                        GuardRow(
                            title = "精确闹钟权限",
                            subtitle = if (hasExactAlarm) "已授予，定时触发将更准确" else "未授予，触发时间可能不精确（已用 WorkManager 兜底）",
                            trailing = {
                                if (hasExactAlarm) {
                                    GuardTag("已授予")
                                } else {
                                    GuardMiniButton("去开启") {
                                        try {
                                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.fromParts("package", context.packageName, null)
                                            }
                                            context.startActivity(intent)
                                        } catch (e: Exception) {
                                            val intent = Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)
                                            context.startActivity(intent)
                                        }
                                    }
                                }
                            }
                        )
                        GuardRowDivider()
                    }
                    GuardRow(
                        title = "电池优化",
                        subtitle = if (isIgnoring) "已忽略，后台触发更稳定" else "未忽略，系统可能限制后台活动导致消息无法准时触发",
                        trailing = {
                            if (isIgnoring) {
                                GuardTag("已忽略")
                            } else {
                                GuardMiniButton("去关闭") {
                                    try {
                                        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                            data = Uri.fromParts("package", context.packageName, null)
                                        }
                                        context.startActivity(intent)
                                    } catch (e: Exception) {
                                        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                        context.startActivity(intent)
                                    }
                                }
                            }
                        }
                    )
                }
            }
            item {
                Box(modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp)) {
                    GuardFold(title = "说明") {
                        Text(
                            "启用后，AI 会在设定的最小和最大间隔之间随机一个时间点主动给你发消息。你回复后计时器重置，重新开始随机计时；不回复则继续循环发消息。AI 可以自己思考选择要不要回复，如果觉得没什么好说的可以跳过。\n" +
                                "同时使用 AlarmManager + WorkManager 双重调度，确保消息能准时触发。\n" +
                                "强制跳转：开启后 AI 会自行判断是否需要拉起屏幕。",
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
