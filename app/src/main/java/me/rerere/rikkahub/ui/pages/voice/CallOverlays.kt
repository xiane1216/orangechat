/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.voice

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 来电小卡片 (AI 主动发起语音通话时, 浮在当前页面上方)
 *
 * - 背后的聊天页保持可见, 只轻微压暗; 卡片本身磨砂半透明
 * - 头像 66dp, 不带波纹; 名字细体; 一行小字 (来电理由或 "邀请你语音通话…")
 * - 拒接 / 接听 两个 48dp 圆按钮, 实心电话图标 (拒接 = 旋转 135°)
 * - 进入即震动, 离开停止; 返回键 = 拒接
 * - 卡片外的触摸全部拦截, 不会误点到背后的聊天
 */
@Composable
fun IncomingCallOverlay(
    callerName: String,
    reason: String?,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    val context = LocalContext.current
    val colors = rememberCallColors()

    // 防重复点击: 接听/拒接只响应一次
    var handled by remember { mutableStateOf(false) }
    val accept = {
        if (!handled) {
            handled = true
            onAccept()
        }
    }
    val decline = {
        if (!handled) {
            handled = true
            onDecline()
        }
    }

    // 来电震动: 出现开始, 消失停止 (响 0.8s 停 0.8s 循环)
    DisposableEffect(Unit) {
        val vibrator = incomingCallVibrator(context)
        runCatching {
            if (vibrator != null && vibrator.hasAmplitudeControl()) {
                vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 800), 0))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(longArrayOf(0, 800, 800), 0)
            }
        }
        onDispose {
            runCatching { vibrator?.cancel() }
        }
    }

    // 返回键 = 拒接
    BackHandler { decline() }

    // 入场: 淡入 + 轻微放大上浮
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val progress by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "incoming_card",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = progress }
            .background(colors.scrim)
            // 拦截卡片外的所有触摸 (点击/滑动都不传给背后的页面)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .graphicsLayer {
                    val s = 0.95f + 0.05f * progress
                    scaleX = s
                    scaleY = s
                    translationY = (1f - progress) * 20.dp.toPx()
                }
                .fillMaxWidth(0.8f)
                .widthIn(max = 300.dp)
                .shadow(elevation = 20.dp, shape = RoundedCornerShape(28.dp))
                .clip(RoundedCornerShape(28.dp))
                .background(colors.glassSolid)
                .padding(start = 22.dp, end = 22.dp, top = 26.dp, bottom = 22.dp),
        ) {
            CallAvatarImage(size = 66.dp)
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = callerName,
                color = colors.ink,
                fontSize = 21.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = 0.8.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = reason?.takeIf { it.isNotBlank() } ?: "邀请你语音通话…",
                color = colors.sub,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(24.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(64.dp),
                verticalAlignment = Alignment.Top,
            ) {
                RoundCallButton(
                    label = "拒接",
                    color = colors.hang,
                    labelColor = colors.ink,
                    iconRotation = 135f,
                    onClick = decline,
                )
                RoundCallButton(
                    label = "接听",
                    color = colors.ok,
                    labelColor = colors.ink,
                    iconRotation = 0f,
                    onClick = accept,
                )
            }
        }
    }
}

/** 实心电话圆按钮 + 下方小字 (来电卡片用) */
@Composable
private fun RoundCallButton(
    label: String,
    color: Color,
    labelColor: Color,
    iconRotation: Float,
    onClick: () -> Unit,
    size: Dp = 48.dp,
    iconSize: Dp = 21.dp,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(color)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = CallIcons.PhoneFilled,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier
                    .size(iconSize)
                    .rotate(iconRotation),
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = label, color = labelColor, fontSize = 11.5.sp)
    }
}

private fun incomingCallVibrator(context: Context): Vibrator? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

/**
 * 通话小窗 (类似微信): 通话进行中、但通话页不在最上层时, 浮在 App 内任意页面上.
 *
 * - 宽 68dp 磨砂小卡: 头像 40dp + 小音波 + 计时
 * - 轻点回到通话页; 拖动后松手贴到最近的左/右边
 * - 只在 App 内显示, 不需要悬浮窗权限
 * - 外层 BoxWithConstraints 没有触摸处理, 小卡以外的区域不拦截触摸
 */
@Composable
fun MiniCallWindow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = rememberCallColors()
    val density = LocalDensity.current
    val service = rememberBoundVoiceCallService(autoCreate = false)
    val fallbackFlow = remember { MutableStateFlow(VoiceCallUiState()) }
    val stateFlow: StateFlow<VoiceCallUiState> = service?.uiState ?: fallbackFlow
    val anim = rememberCallAnimState(stateFlow)
    val startTime by remember(stateFlow) {
        stateFlow.map { it.callStartTime }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = 0L)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val maxW = constraints.maxWidth.toFloat()
        val maxH = constraints.maxHeight.toFloat()
        val cardW = with(density) { 68.dp.toPx() }
        val cardH = with(density) { 86.dp.toPx() }
        val margin = with(density) { 12.dp.toPx() }
        val topLimit = with(density) { 40.dp.toPx() }

        var x by remember(maxW) { mutableFloatStateOf((maxW - cardW - margin).coerceAtLeast(0f)) }
        var y by remember(maxH) { mutableFloatStateOf(with(density) { 110.dp.toPx() }) }
        val scope = rememberCoroutineScope()
        val snapJob = remember { arrayOfNulls<Job>(1) }

        fun snapToEdge() {
            val target = if (x + cardW / 2f < maxW / 2f) margin else (maxW - cardW - margin)
            snapJob[0]?.cancel()
            snapJob[0] = scope.launch {
                animate(
                    initialValue = x,
                    targetValue = target,
                    animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                ) { value, _ -> x = value }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                .width(68.dp)
                .shadow(elevation = 12.dp, shape = RoundedCornerShape(20.dp))
                .clip(RoundedCornerShape(20.dp))
                .background(colors.glassSolid)
                .pointerInput(maxW, maxH) {
                    detectDragGestures(
                        onDragStart = { snapJob[0]?.cancel() },
                        onDragEnd = { snapToEdge() },
                        onDragCancel = { snapToEdge() },
                    ) { change, dragAmount ->
                        change.consume()
                        x = (x + dragAmount.x).coerceIn(0f, (maxW - cardW).coerceAtLeast(0f))
                        y = (y + dragAmount.y).coerceIn(topLimit, (maxH - cardH).coerceAtLeast(topLimit))
                    }
                }
                .clickable(onClick = onClick)
                .padding(top = 10.dp, bottom = 8.dp),
        ) {
            CallAvatarImage(size = 40.dp)
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CallWaveform(
                    anim = anim,
                    color = colors.accent,
                    bars = 3,
                    modifier = Modifier.size(width = 14.dp, height = 10.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                CallTimerText(
                    startTime = startTime,
                    color = colors.ink,
                    fontSize = 11.sp,
                )
            }
        }
    }
}
