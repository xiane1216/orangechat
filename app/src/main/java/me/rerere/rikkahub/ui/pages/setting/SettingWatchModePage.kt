/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.rikkahub.data.service.WatchModeService
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.RiskConfirmDialog
import org.koin.compose.koinInject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingWatchModePage(vm: SettingVM = koinInject()) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val palette = guardPalette()
    val cs = MaterialTheme.colorScheme
    val watchEnabled = settings.proactiveMessageSetting.watchModeEnabled
    val watchPackages = settings.proactiveMessageSetting.watchPackages

    var showRiskDialog by remember { mutableStateOf(false) }

    // 查岗设置: AI 收到监测提醒后可请求截屏 (需你每次确认), 这里控制确认弹窗方式和截图留存
    val peekPrefs = remember { context.getSharedPreferences("peek_prefs", Context.MODE_PRIVATE) }
    var saveGallery by remember {
        mutableStateOf(peekPrefs.getBoolean("save_gallery", false))
    }
    var canOverlay by remember {
        mutableStateOf(android.provider.Settings.canDrawOverlays(context))
    }
    // 从系统设置授完悬浮窗权限回到本页时刷新状态
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                canOverlay = android.provider.Settings.canDrawOverlays(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    // 已装应用列表（名单行显示应用名 + 选择器数据源）
    var installedApps by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var showPicker by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val pm = context.packageManager
            installedApps = runCatching {
                pm.getInstalledApplications(0)
                    .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
                    .map { it.packageName to pm.getApplicationLabel(it).toString() }
                    .filter { it.first != context.packageName }
                    .sortedBy { it.second }
            }.getOrDefault(emptyList())
        }
    }

    fun updateWatchPackages(list: List<String>) {
        vm.updateSettings(
            settings.copy(
                proactiveMessageSetting = settings.proactiveMessageSetting.copy(watchPackages = list)
            )
        )
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("监测模式") },
                navigationIcon = { BackButton() },
                scrollBehavior = scrollBehavior,
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(bottom = 34.dp),
        ) {
            item {
                Spacer(Modifier.height(6.dp))
                GuardHeroCard(
                    cap = "当前状态",
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (watchEnabled) {
                                GuardPulseDot(palette.green)
                                Spacer(Modifier.width(9.dp))
                            }
                            Text(
                                if (watchEnabled) "监测中" else "未开启",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurface,
                                letterSpacing = 0.5.sp,
                            )
                        }
                    },
                    subtitle = {
                        Text(
                            if (watchEnabled)
                                "盯着名单里 ${watchPackages.size} 个应用\n他的回复会变成通知，不打断你手上的事"
                            else
                                "开启后，你打开名单里的应用时他会知道\n聊天里说「帮我监测抖音」也能添加",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = cs.onSurfaceVariant,
                        )
                    },
                )
            }

            item { GuardGroupLabel("总开关") }
            item {
                GuardCard {
                    GuardRow(
                        title = "启用监测模式",
                        subtitle = "名单里的应用被打开并停留几秒，他就会知道",
                        trailing = {
                            GuardSwitch(
                                checked = watchEnabled,
                                onCheckedChange = { enabled ->
                                    val newSetting = settings.proactiveMessageSetting.copy(watchModeEnabled = enabled)
                                    vm.updateSettings(settings.copy(proactiveMessageSetting = newSetting))
                                    if (enabled) {
                                        showRiskDialog = true
                                    } else {
                                        WatchModeService.stop(context)
                                    }
                                }
                            )
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    GuardFold(title = "这个功能到底会做什么") {
                        Text(
                            "打开名单里的应用并停留 5 秒后，他会收到一条「宝宝打开了某应用」的提醒并回复你。同一个应用 10 分钟最多提醒一次。\n他的回复以通知形式出现，消息也会留在聊天记录里。\n这是一个常驻前台服务，会持续小幅耗电，需要「使用情况访问」权限。",
                            fontSize = 12.sp,
                            lineHeight = 19.sp,
                            color = cs.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }

            if (watchEnabled) {
                item { GuardGroupLabel("查岗截图") }
                item {
                    GuardCard {
                        GuardRow(
                            title = "确认方式",
                            leading = { GuardTag(if (canOverlay) "悬浮窗" else "通知", GuardTagStyle.Rose) },
                            subtitle = if (canOverlay) "他想看屏幕时，确认框直接盖在你正在用的应用上"
                            else "当前用通知横幅确认，体验稍差一点",
                            trailing = {
                                if (!canOverlay) {
                                    GuardMiniButton(text = "去开启", filled = false, onClick = {
                                        try {
                                            context.startActivity(
                                                Intent(
                                                    android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                    android.net.Uri.parse("package:${context.packageName}")
                                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        } catch (e: Exception) {
                                            Log.e("SettingWatchMode", "open overlay settings failed", e)
                                        }
                                    })
                                }
                            },
                        )
                        GuardRowDivider()
                        GuardRow(
                            title = "截图保存到相册",
                            subtitle = "关着：截图只发给他，不在相册留底",
                            trailing = {
                                GuardSwitch(
                                    checked = saveGallery,
                                    onCheckedChange = {
                                        saveGallery = it
                                        peekPrefs.edit().putBoolean("save_gallery", it).apply()
                                    }
                                )
                            }
                        )
                        Spacer(Modifier.height(8.dp))
                        GuardFold(title = "查岗是怎么运作的") {
                            Text(
                                "收到监测提醒后，他可以主动「看一眼」你的屏幕：你会先收到确认弹窗，同意后截图才会发给他；不给看或 30 秒不理他，他就收不到图。看不看由他自己判断，不是每次都看。",
                                fontSize = 12.sp,
                                lineHeight = 19.sp,
                                color = cs.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }

                item { GuardGroupLabel("监测名单 · ${watchPackages.size} / 10") }
                item {
                    GuardCard {
                        watchPackages.forEach { pkg ->
                            val name = installedApps.find { it.first == pkg }?.second ?: pkg
                            GuardRow(
                                title = name,
                                subtitle = pkg,
                                leading = { GuardAppLetterIcon(name, pkg) },
                                trailing = {
                                    GuardDeleteButton {
                                        updateWatchPackages(watchPackages - pkg)
                                    }
                                },
                            )
                            GuardRowDivider()
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = watchPackages.size < 10) { showPicker = true }
                                .padding(vertical = 14.dp),
                        ) {
                            GuardPlusIcon()
                            Spacer(Modifier.width(7.dp))
                            Text(
                                if (watchPackages.size >= 10) "名单已满（最多 10 个）" else "添加应用",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (watchPackages.size >= 10) cs.onSurfaceVariant.copy(alpha = 0.5f) else palette.roseDeep,
                            )
                        }
                    }
                }

                item { GuardGroupLabel("更多") }
                item {
                    GuardCard {
                        Spacer(Modifier.height(8.dp))
                        GuardFold(title = "独立性与提醒格式") {
                            Text(
                                "监测模式独立于激进模式和主动消息，可以单独使用，也可以同时开启。\n你也可以直接在聊天里让他添加或移出名单，比如「帮我监测微博」。\n提醒以「[监测提醒] 宝宝打开了某应用」的形式发给他，收到后他一定会回复你。",
                                fontSize = 12.sp,
                                lineHeight = 19.sp,
                                color = cs.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }

            item { GuardFootnote("名单最多 10 个应用 · 打开应用并停留几秒才会触发提醒") }
        }
    }

    if (showRiskDialog) {
        RiskConfirmDialog(
            title = "开启监测模式",
            message = "监测模式是一个常驻前台服务，会持续关注你打开了哪些应用，并小幅耗电。需要开启使用情况访问权限。确定开启吗？",
            onConfirm = {
                showRiskDialog = false
                val newSetting = settings.proactiveMessageSetting.copy(watchModeEnabled = true)
                vm.updateSettings(settings.copy(proactiveMessageSetting = newSetting))
                try {
                    context.startForegroundService(Intent(context, WatchModeService::class.java))
                } catch (e: Exception) {
                    Log.e("SettingWatchMode", "Failed to start watch mode service", e)
                }
            },
            onDismiss = { showRiskDialog = false }
        )
    }

    if (showPicker) {
        WatchAppPickerDialog(
            installedApps = installedApps,
            selected = watchPackages,
            onPick = { pkg ->
                if (watchPackages.size < 10 && !watchPackages.contains(pkg)) {
                    updateWatchPackages(watchPackages + pkg)
                }
            },
            onDismiss = { showPicker = false }
        )
    }
}

// 名单行删除按钮: 圆底细 X
@Composable
private fun GuardDeleteButton(onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    androidx.compose.foundation.layout.Box(
        Modifier
            .size(30.dp)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(12.dp)) {
            val w = 1.8.dp.toPx()
            drawLine(color, Offset(0f, 0f), Offset(size.width, size.height), w, StrokeCap.Round)
            drawLine(color, Offset(size.width, 0f), Offset(0f, size.height), w, StrokeCap.Round)
        }
    }
}

// 加号图标
@Composable
private fun GuardPlusIcon() {
    val color = guardPalette().roseDeep
    Canvas(Modifier.size(13.dp)) {
        val w = 1.9.dp.toPx()
        drawLine(color, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), w, StrokeCap.Round)
        drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), w, StrokeCap.Round)
    }
}

/**
 * 监测名单选应用弹窗：从已安装的可启动应用里挑选，支持搜索。
 * 点击即加入名单（已添加的重复点击无副作用），不自动关闭方便连续添加。
 */
@Composable
private fun WatchAppPickerDialog(
    installedApps: List<Pair<String, String>>,
    selected: List<String>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(installedApps, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) installedApps
        else installedApps.filter {
            it.second.lowercase().contains(q) || it.first.lowercase().contains(q)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("完成") }
        },
        title = { Text("选择要监测的应用") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜索应用") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (installedApps.isEmpty()) {
                    Text("正在加载应用列表...")
                }
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(filtered) { (pkg, name) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(pkg) }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(name, modifier = Modifier.weight(1f))
                            if (selected.contains(pkg)) {
                                Text(
                                    "已添加",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    )
}
