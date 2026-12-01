/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.rikkahub.service.WakeWordEngine
import me.rerere.rikkahub.service.WakeWordService
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import org.koin.compose.koinInject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingWakeWordPage(vm: SettingVM = koinInject()) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val wakeWord = settings.wakeWordSetting
    val palette = guardPalette()

    // 昵称实时校验反馈 (空串 = 通过)
    var validationError by remember { mutableStateOf("") }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            vm.updateSettings(settings.copy(wakeWordSetting = wakeWord.copy(enabled = true)))
            WakeWordService.start(context)
        }
    }

    fun updateSetting(newSetting: me.rerere.rikkahub.data.datastore.WakeWordSetting) {
        vm.updateSettings(settings.copy(wakeWordSetting = newSetting))
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("语音唤醒") },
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
                    cap = "唤醒词",
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "「${wakeWord.wakeWord}」",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                letterSpacing = 0.5.sp,
                            )
                            Spacer(Modifier.width(12.dp))
                            GuardWaveBars(palette.rose, animate = wakeWord.enabled)
                        }
                    },
                    subtitle = {
                        Text(
                            if (wakeWord.enabled) "正在听你说话 · 全程本地识别，录音不出手机\n喊一声就会弹出聊天页，他立刻知道你在叫他"
                            else "已关闭 · 开启后喊昵称就能把他叫到眼前",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                )
            }

            item { GuardGroupLabel("总开关") }
            item {
                GuardCard {
                    GuardRow(
                        title = "启用语音唤醒",
                        subtitle = "喊昵称唤醒，麦克风只在本机监听",
                        trailing = {
                            GuardSwitch(
                                checked = wakeWord.enabled,
                                onCheckedChange = { enabled ->
                                    if (enabled) {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context, Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) {
                                            updateSetting(wakeWord.copy(enabled = true))
                                            WakeWordService.start(context)
                                        } else {
                                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    } else {
                                        updateSetting(wakeWord.copy(enabled = false))
                                        WakeWordService.stop(context)
                                    }
                                }
                            )
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    GuardFold(title = "隐私与工作方式") {
                        Text(
                            "识别完全在手机本地完成，不联网、不保存任何录音。\n" +
                                "喊唤醒词后会震动一下并自动弹出聊天页，以你的名义发一条昵称消息，他自动回复。\n" +
                                "语音通话期间会暂停监听让出麦克风，挂断后自动恢复。\n" +
                                "全天候常驻后台（通知栏常驻），建议把橘瓣加入电池优化白名单，避免后台被杀。",
                            fontSize = 12.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }

            if (wakeWord.enabled) {
                item { GuardGroupLabel("唤醒词") }
                item {
                    GuardCard {
                        GuardTextField(
                            label = "昵称（2~6 个汉字）",
                            value = wakeWord.wakeWord,
                            onValueChange = { value ->
                                validationError = runCatching {
                                    WakeWordEngine.buildKeywordLine(context, value)
                                    ""
                                }.getOrElse { it.message ?: "唤醒词不可用" }
                                updateSetting(wakeWord.copy(wakeWord = value))
                            },
                            help = "改完自动生效，常用如：小橙、小豆、宝宝",
                            isError = validationError.isNotBlank(),
                            errorText = validationError.ifBlank { null },
                        )
                    }
                }

                item { GuardGroupLabel("识别灵敏度") }
                item {
                    GuardCard {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            listOf(
                                0 to "高灵敏",
                                1 to "均衡",
                                2 to "抗噪",
                            ).forEach { (value, label) ->
                                GuardChip(
                                    text = label,
                                    selected = wakeWord.sensitivity == value,
                                    onClick = { updateSetting(wakeWord.copy(sensitivity = value)) },
                                )
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        GuardFold(title = "怎么选灵敏度") {
                            Text(
                                "被环境声误触发就调低，喊不动他就调高，改完立即生效。\n高灵敏：小声嘟囔也能喊到他，但电视的声音可能误触。\n抗噪：外面再吵也稳得住，但需要喊得清楚一点。",
                                fontSize = 12.sp,
                                lineHeight = 19.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }

                item { GuardGroupLabel("触发冷却") }
                item {
                    GuardCard {
                        GuardTextField(
                            label = "两次唤醒的最小间隔（秒）",
                            value = wakeWord.cooldownSeconds.toString(),
                            onValueChange = { value ->
                                val seconds = value.toIntOrNull()?.coerceIn(5, 300) ?: 30
                                updateSetting(wakeWord.copy(cooldownSeconds = seconds))
                            },
                            help = "防止连喊刷屏，默认 30 秒",
                            number = true,
                        )
                    }
                }
            }
        }
    }
}

// 灵敏度选择 chip (玫瑰粉选中态)
@Composable
private fun GuardChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val palette = guardPalette()
    val cs = MaterialTheme.colorScheme
    val dark = LocalDarkMode.current
    val idleBorder = if (dark) palette.line else androidx.compose.ui.graphics.Color(0xFFD9CCC6)
    Text(
        text = text,
        fontSize = 12.5.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        color = if (selected) androidx.compose.ui.graphics.Color.White else cs.onSurfaceVariant,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) palette.rose else androidx.compose.ui.graphics.Color.Transparent)
            .border(1.dp, if (selected) palette.rose else idleBorder, RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 9.dp),
    )
}
