/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.LiquidGlassSetting
import me.rerere.rikkahub.ui.components.liquid.LiquidGlassDefaults
import me.rerere.rikkahub.ui.components.ui.ColorPickerDialog
import me.rerere.rikkahub.ui.pages.main.LcIcon
import me.rerere.rikkahub.ui.pages.main.WxCardGroup
import me.rerere.rikkahub.ui.pages.main.WxColors
import me.rerere.rikkahub.ui.pages.main.WxSubTopBar
import me.rerere.rikkahub.ui.pages.main.WxSwitch
import me.rerere.rikkahub.ui.pages.main.WxValueChevron
import org.koin.androidx.compose.koinViewModel

/**
 * 显示设定 → 外观 → 液态玻璃 (演示「液态B」的设置面板).
 * 开关关掉时其余选项变灰不可点; 颜色自定义页的「气泡液体玻璃」开关绑的也是这里的 enabled.
 */
@Composable
fun SettingDisplayLiquidGlassPage(vm: SettingVM = koinViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val liquid = settings.displaySetting.liquidGlass
    val on = liquid.enabled

    fun update(block: (LiquidGlassSetting) -> LiquidGlassSetting) {
        val cur = vm.settings.value
        val ds = cur.displaySetting
        vm.updateSettings(
            cur.copy(
                displaySetting = ds.copy(
                    liquidGlass = block(ds.liquidGlass),
                    // 旧版液体玻璃已停用, 顺手清掉
                    bubbleLiquidGlassEnabled = false,
                )
            )
        )
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val path = withContext(Dispatchers.IO) { LiquidGlassDefaults.importWallpaper(context, uri) }
                if (path != null) update { it.copy(wallpaperPath = path) }
            }
        }
    }

    var showColorPicker by remember { mutableStateOf(false) }
    if (showColorPicker) {
        ColorPickerDialog(
            initialColor = liquid.myColor,
            defaultColor = Color(LiquidGlassDefaults.DEFAULT_MY_COLOR),
            onConfirm = { picked ->
                // 「重置」回到默认粉; 底色不带透明度 (浓淡单独调)
                val argb = (picked ?: LiquidGlassDefaults.DEFAULT_MY_COLOR) or 0xFF000000
                update { it.copy(myColor = argb, myColorTransparent = false) }
            },
            onDismiss = { showColorPicker = false },
        )
    }

    val dimModifier = if (on) Modifier else Modifier.alpha(0.4f)
    val presetName = when {
        liquid.myColorTransparent -> "透明"
        else -> LiquidGlassDefaults.presets.firstOrNull { (it.second and 0xFFFFFFFF) == (liquid.myColor and 0xFFFFFFFF) }?.first
            ?: "自定义"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WxColors.pageBackground)
    ) {
        WxSubTopBar(title = "液态玻璃")
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("switch") {
                WxCardGroup(headerTop = 6.dp) {
                    item(
                        onClick = { update { it.copy(enabled = !on) } },
                        headlineContent = { Text("开启液态玻璃") },
                        supportingContent = { Text("开启后固定深色，不跟随系统深浅和颜色自定义") },
                        keepSupporting = true,
                        trailingContent = {
                            WxSwitch(
                                checked = on,
                                onCheckedChange = { checked -> update { it.copy(enabled = checked) } },
                            )
                        },
                    )
                }
            }
            item("refraction") {
                WxCardGroup {
                    item(
                        modifier = dimModifier,
                        headlineContent = { Text("折射") },
                        trailingContent = { Text("${liquid.refraction}") },
                        keepSupporting = true,
                        supportingContent = {
                            Slider(
                                value = liquid.refraction.toFloat(),
                                onValueChange = { v -> update { it.copy(refraction = v.toInt().coerceIn(0, 100)) } },
                                valueRange = 0f..100f,
                                enabled = on,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                    )
                }
            }
            item("wallpaper") {
                WxCardGroup {
                    item(
                        modifier = dimModifier,
                        onClick = if (on) {
                            {
                                picker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        } else null,
                        headlineContent = { Text("聊天壁纸") },
                        trailingContent = { WxValueChevron("从相册选") },
                    )
                    item(
                        modifier = dimModifier,
                        onClick = if (on) {
                            {
                                LiquidGlassDefaults.clearWallpaper(context)
                                update { it.copy(wallpaperPath = "") }
                            }
                        } else null,
                        headlineContent = { Text("换回默认壁纸") },
                        trailingContent = { WxValueChevron("") },
                    )
                }
            }
            item("mycolor") {
                WxCardGroup {
                    item(
                        modifier = dimModifier,
                        headlineContent = { Text("我的气泡底色") },
                        trailingContent = { Text(presetName) },
                        keepSupporting = true,
                        supportingContent = {
                            Column {
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    LiquidGlassDefaults.presets.forEach { (name, argb) ->
                                        ColorSwatch(
                                            color = Color(argb),
                                            selected = presetName == name,
                                            enabled = on,
                                            onClick = { update { it.copy(myColor = argb, myColorTransparent = false) } },
                                        )
                                    }
                                    TransparentSwatch(
                                        selected = liquid.myColorTransparent,
                                        enabled = on,
                                        onClick = { update { it.copy(myColorTransparent = true) } },
                                    )
                                    CustomSwatch(
                                        color = if (presetName == "自定义") Color(liquid.myColor) else null,
                                        enabled = on,
                                        onClick = { showColorPicker = true },
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("浓淡", fontSize = 12.sp, color = WxColors.t2)
                                    Spacer(Modifier.width(12.dp))
                                    Slider(
                                        value = liquid.myColorAlpha.toFloat(),
                                        onValueChange = { v -> update { it.copy(myColorAlpha = v.toInt().coerceIn(0, 40)) } },
                                        valueRange = 0f..40f,
                                        enabled = on && !liquid.myColorTransparent,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        "${liquid.myColorAlpha}",
                                        fontSize = 12.sp,
                                        color = WxColors.t2,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.width(28.dp),
                                    )
                                }
                            }
                        },
                    )
                }
            }
            item("bottom") { Spacer(Modifier.navigationBarsPadding()) }
        }
    }
}

@Composable
private fun ColorSwatch(color: Color, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (selected) 2.dp else 0.5.dp,
                color = if (selected) WxColors.t1 else WxColors.divider,
                shape = CircleShape,
            )
            .clickable(enabled = enabled, onClick = onClick)
    )
}

/** 透明: 空心圆 + 一道斜线 */
@Composable
private fun TransparentSwatch(selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val line = WxColors.t3
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) WxColors.t1 else WxColors.divider,
                shape = CircleShape,
            )
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawLine(
                color = line,
                start = Offset(size.width * 0.25f, size.height * 0.75f),
                end = Offset(size.width * 0.75f, size.height * 0.25f),
                strokeWidth = 1.5.dp.toPx(),
            )
        }
    }
}

/** 自定义: 选过自定义色就显示那个色, 中间一个 + */
@Composable
private fun CustomSwatch(color: Color?, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(color ?: Color.Transparent)
            .border(
                width = if (color != null) 2.dp else 1.dp,
                color = if (color != null) WxColors.t1 else WxColors.divider,
                shape = CircleShape,
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        LcIcon(id = R.drawable.ic_lc_plus, tint = if (color != null) Color(0xFF3A2A33) else WxColors.t2, size = 14.dp)
    }
}
