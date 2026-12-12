/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import me.rerere.rikkahub.ui.pages.main.WxColors
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import kotlin.math.abs
import kotlin.math.sin

/*
 * 监测模式 / 语音唤醒 / 应用锁 三个"守护"页面的共享视觉组件。
 * 与纪念日页同一套设计语言: 玫瑰粉强调色板(分深浅两套), 渐变状态卡, 分组小标签, 收纳说明。
 */

internal data class GuardPalette(
    val rose: Color,        // 主玫瑰: 开关选中态/声波/标签底
    val roseDeep: Color,    // 深玫瑰: 收纳标题/hero 小标
    val roseHot: Color,     // 高亮玫瑰: 极端模式描边/警告文案/填充小按钮
    val heroBg: Brush,      // 状态卡渐变底
    val heroBorder: Color,  // 状态卡描边
    val line: Color,        // 分隔线/描边
    val green: Color,       // 运行中呼吸点
    val foldBg: Color,      // 收纳条底色
    val chipSoft: Color,    // 小按钮底色
)

@Composable
internal fun guardPalette(): GuardPalette {
    return if (LocalDarkMode.current) {
        GuardPalette(
            rose = Color(0xFFB98F89),
            roseDeep = Color(0xFFCDA5A0),
            roseHot = Color(0xFFD8B0AA),
            heroBg = Brush.linearGradient(listOf(Color(0xFF332C29), Color(0xFF2B2523))),
            heroBorder = Color(0xFFCDA5A0).copy(alpha = 0.28f),
            line = Color(0xFF322B29),
            green = Color(0xFF8FC9A0),
            foldBg = Color(0xFF241F1D),
            chipSoft = Color(0xFF3A2E2B),
        )
    } else {
        GuardPalette(
            rose = Color(0xFFD3A9A3),
            roseDeep = Color(0xFFC4958E),
            roseHot = Color(0xFFB0736B),
            heroBg = Brush.linearGradient(listOf(Color(0xFFFBF6F4), Color(0xFFF6ECE9))),
            heroBorder = Color(0xFFD3A9A3).copy(alpha = 0.35f),
            line = Color(0xFFEBDFDA),
            green = Color(0xFF7FBF8E),
            foldBg = Color(0xFFF6EDEA),
            chipSoft = Color(0xFFF3E4E1),
        )
    }
}

// 分组小标签 (与纪念日 GroupLabel 同款)
@Composable
internal fun GuardGroupLabel(text: String, isFirst: Boolean = false) {
    Text(
        text = text,
        color = WxColors.t2,
        fontSize = 10.sp,
        letterSpacing = 1.4.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(
            start = 17.dp,
            top = if (isFirst) 6.dp else 20.dp,
            bottom = 7.dp,
        ),
    )
}

// 圆角卡片, 自带左右边距
@Composable
internal fun GuardCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(WxColors.card)
            .border(1.dp, WxColors.cardBorder, RoundedCornerShape(16.dp)),
        content = content,
    )
}

// 卡片内行分隔线
@Composable
internal fun GuardRowDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(WxColors.divider)
    )
}

// 设置行: 左标题+副标题(可选前置标签/图标), 右侧自定义
@Composable
internal fun GuardRow(
    title: String,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(
            Modifier
                .weight(1f)
                .then(if (leading != null) Modifier.padding(start = 12.dp) else Modifier)
        ) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Normal, color = WxColors.t1)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    subtitle, fontSize = 12.sp, color = WxColors.t2,
                    lineHeight = 17.sp,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        trailing()
    }
}

// 玫瑰粉开关
@Composable
internal fun GuardSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val palette = guardPalette()
    val cs = MaterialTheme.colorScheme
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedTrackColor = palette.rose,
            checkedThumbColor = Color.White,
            uncheckedTrackColor = cs.surfaceContainerHighest,
            uncheckedThumbColor = cs.outline,
            uncheckedBorderColor = Color.Transparent,
        ),
    )
}

// 小标签 (玫瑰/蓝灰/高亮)
internal enum class GuardTagStyle { Rose, Blue, Warn }

@Composable
internal fun GuardTag(text: String, style: GuardTagStyle = GuardTagStyle.Rose) {
    val palette = guardPalette()
    val dark = LocalDarkMode.current
    val bg = when (style) {
        GuardTagStyle.Rose -> palette.rose
        GuardTagStyle.Blue -> if (dark) Color(0xFF7A86A0) else Color(0xFFA9B4C9)
        GuardTagStyle.Warn -> palette.roseHot
    }
    Text(
        text = text,
        color = Color.White,
        fontSize = 9.sp,
        letterSpacing = 0.7.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 2.5.dp),
    )
}

// 收纳说明: 一行标题 + 箭头, 点击展开
@Composable
internal fun GuardFold(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = guardPalette()
    var open by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (open) -135f else 45f, label = "foldArrow")

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .background(palette.foldBg)
            .border(1.dp, palette.line.copy(alpha = 0.7f), RoundedCornerShape(13.dp)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { open = !open }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                color = palette.roseDeep, letterSpacing = 0.3.sp,
                modifier = Modifier.weight(1f),
            )
            val arrowColor = MaterialTheme.colorScheme.onSurfaceVariant
            Canvas(Modifier.size(9.dp).graphicsLayer { rotationZ = rotation }) {
                val w = 1.7.dp.toPx()
                drawLine(arrowColor, Offset(size.width * 0.12f, size.width * 0.34f), Offset(size.width * 0.5f, size.width * 0.72f), w, StrokeCap.Round)
                drawLine(arrowColor, Offset(size.width * 0.88f, size.width * 0.34f), Offset(size.width * 0.5f, size.width * 0.72f), w, StrokeCap.Round)
            }
        }
        AnimatedVisibility(
            visible = open,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column {
                Box(
                    Modifier
                        .padding(horizontal = 16.dp)
                        .fillMaxWidth()
                        .height(1.dp)
                        .drawBehind {
                            val dash = 4.dp.toPx()
                            val gap = 4.dp.toPx()
                            var x = 0f
                            val stroke = 1.dp.toPx()
                            val y = size.height / 2
                            while (x < size.width) {
                                drawLine(
                                    palette.line,
                                    Offset(x, y),
                                    Offset(minOf(x + dash, size.width), y),
                                    stroke,
                                )
                                x += dash + gap
                            }
                        }
                )
                Column(
                    Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                    content = content,
                )
            }
        }
    }
}

// hero 状态卡: 渐变底 + 玫瑰描边 + 右上角圆环装饰
@Composable
internal fun GuardHeroCard(
    cap: String,
    title: @Composable () -> Unit,
    subtitle: (@Composable () -> Unit)? = null,
    borderColor: Color? = null,
) {
    val palette = guardPalette()
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(palette.heroBg)
            .border(1.dp, borderColor ?: palette.heroBorder, RoundedCornerShape(20.dp)),
    ) {
        // 右上角圆环装饰
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = 27.dp, y = -27.dp)
                .size(106.dp)
                .clip(CircleShape)
                .border(21.dp, palette.rose.copy(alpha = 0.12f), CircleShape)
        )
        Column(Modifier.padding(horizontal = 20.dp, vertical = 17.dp)) {
            Text(
                cap, fontSize = 10.sp, letterSpacing = 1.6.sp,
                color = palette.roseDeep, fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(7.dp))
            title()
            subtitle?.let {
                Spacer(Modifier.height(7.dp))
                it()
            }
        }
    }
}

// 运行中呼吸点: 外圈扩散 + 实心点 (布局固定 22dp)
@Composable
internal fun GuardPulseDot(color: Color) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val t by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing)),
        label = "t",
    )
    Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size((8 + 12 * t).dp)
                .clip(CircleShape)
                .border(1.6.dp, color.copy(alpha = (1 - t) * 0.55f), CircleShape)
        )
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
    }
}

// 声波条: animate=false 时静止低幅
@Composable
internal fun GuardWaveBars(color: Color, animate: Boolean, height: Dp = 22.dp) {
    val transition = rememberInfiniteTransition(label = "wave")
    val p by transition.animateFloat(
        initialValue = 0f, targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing)),
        label = "p",
    )
    val phases = listOf(0f, 0.9f, 1.8f, 0.5f, 1.3f)
    val bases = listOf(8f, 16f, 11f, 19f, 7f)
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.height(height),
    ) {
        phases.forEachIndexed { i, ph ->
            val scale = if (animate) 0.5f + 0.5f * (0.5f + 0.5f * sin(p + ph)) else 0.35f
            Box(
                Modifier
                    .width(3.dp)
                    .height((bases[i] * scale).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (animate) color else color.copy(alpha = 0.4f))
            )
        }
    }
}

// 应用首字母圆角块 (无图标场景), 颜色由包名 hash 决定
private val letterColors = listOf(
    Color(0xFF3D3D45), Color(0xFF4E9E5F), Color(0xFFD46560), Color(0xFF5B7FBF),
    Color(0xFFC98F4E), Color(0xFF7E6BB8), Color(0xFF4FA3A5), Color(0xFFB86B7E),
)

@Composable
internal fun GuardAppLetterIcon(name: String, packageName: String, size: Dp = 38.dp) {
    val dark = LocalDarkMode.current
    val base = letterColors[abs(packageName.hashCode()) % letterColors.size]
    val c = if (dark) lerp(base, Color.White, 0.18f) else base
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(11.dp))
            .background(c),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.take(1),
            color = Color.White,
            fontSize = (size.value * 0.4f).sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

// 胶囊小按钮
@Composable
internal fun GuardMiniButton(text: String, filled: Boolean = true, onClick: () -> Unit) {
    val palette = guardPalette()
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .then(
                if (filled) Modifier.background(palette.chipSoft)
                else Modifier.border(1.dp, palette.line, RoundedCornerShape(50))
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
            color = if (filled) palette.roseHot else cs.onSurfaceVariant,
            letterSpacing = 0.3.sp,
        )
    }
}

// 页面内轻量输入框: 小标签 + 底线输入 + 帮助/错误文字 (lines>1 时多行)
@Composable
internal fun GuardTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    help: String? = null,
    isError: Boolean = false,
    errorText: String? = null,
    number: Boolean = false,
    lines: Int = 1,
    modifier: Modifier = Modifier,
) {
    val palette = guardPalette()
    val cs = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val lineColor = when {
        isError -> cs.error
        focused -> palette.rose
        else -> palette.line
    }
    Column(modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(label, fontSize = 10.5.sp, color = cs.onSurfaceVariant, letterSpacing = 0.5.sp)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = lines <= 1,
            maxLines = if (lines <= 1) 1 else lines,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
            keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 5.dp),
        )
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 7.dp)
                .height(1.4.dp)
                .background(lineColor)
        )
        val msg = if (isError && !errorText.isNullOrBlank()) errorText else help
        if (!msg.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                msg, fontSize = 11.sp,
                color = if (isError) cs.error else cs.onSurfaceVariant.copy(alpha = 0.75f),
            )
        }
    }
}

// 页面底部脚注
@Composable
internal fun GuardFootnote(text: String) {
    Text(
        text = text,
        fontSize = 11.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        lineHeight = 17.sp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 6.dp),
    )
}

// 小数字框（演示稿 .miniv）：细描边圆角 8，13sp 居中，可直接改；输入合法（valid 返回 true）时才写回
@Composable
internal fun GuardMiniNumber(
    value: Int,
    valid: (Int) -> Boolean,
    onCommit: (Int) -> Unit,
) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    Box(
        Modifier
            .defaultMinSize(minWidth = 44.dp)
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, WxColors.cardBorder, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicTextField(
            value = text,
            onValueChange = { input ->
                val digits = input.filter { it.isDigit() }.take(5)
                text = digits
                val n = digits.toIntOrNull()
                if (n != null && valid(n)) onCommit(n)
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.sp,
                color = WxColors.t1,
                textAlign = TextAlign.Center,
            ),
            cursorBrush = SolidColor(WxColors.t2),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.width(34.dp),
        )
    }
}

// 步进器（演示稿 .step）：− N +，圆形细描边小按钮；count 为 0 且 showEmpty 时中间换成「没了」小标签
@Composable
internal fun GuardStepper(
    value: Int,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    showEmpty: Boolean = false,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (showEmpty && value <= 0) {
            GuardTag("没了", GuardTagStyle.Warn)
            Spacer(Modifier.width(6.dp))
        } else {
            GuardStepButton(me.rerere.rikkahub.R.drawable.ic_lc_minus, "减少", onMinus)
            Text(
                text = value.toString(),
                fontSize = 14.sp,
                color = WxColors.t1,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(26.dp),
            )
        }
        GuardStepButton(me.rerere.rikkahub.R.drawable.ic_lc_plus, "增加", onPlus)
    }
}

@Composable
private fun GuardStepButton(icon: Int, description: String, onClick: () -> Unit) {
    val palette = guardPalette()
    Box(
        Modifier
            .size(24.dp)
            .clip(CircleShape)
            .border(1.dp, palette.line, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = description,
            tint = WxColors.t2,
            modifier = Modifier.size(13.dp),
        )
    }
}
