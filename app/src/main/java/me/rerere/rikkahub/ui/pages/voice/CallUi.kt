/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.voice

import me.rerere.rikkahub.ui.theme.withUiFont
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import me.rerere.rikkahub.service.VoiceCallService
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

private const val TAG = "CallUi"

/** 通话头像保存路径 (通话页 / 来电卡片 / 通话小窗共用) */
internal val Context.voiceCallAvatarFile: File
    get() = File(filesDir, "voice_call_avatar.jpg")

/**
 * 通话界面配色: 低饱和, 跟随应用深浅色 (LocalDarkMode).
 * 数值对应设计稿 voice-demo 里的 CSS 变量.
 */
@Immutable
internal class CallColors(
    val ink: Color,
    val sub: Color,
    val faint: Color,
    /** 磨砂底 (通话页底部按键栏, 背后是模糊头像) */
    val glass: Color,
    /** 无真实背景模糊时用的更实一点的底 (浮在聊天页上的来电卡片 / 小窗) */
    val glassSolid: Color,
    val glassBtn: Color,
    val btnInk: Color,
    val btnOn: Color,
    val btnOnInk: Color,
    val hang: Color,
    val ok: Color,
    val accent: Color,
    /** 通话页背景头像上的蒙层 (API 31+ 有真实模糊) */
    val veilTint: Color,
    /** API 31 以下没有模糊, 蒙层加重 */
    val veilTintNoBlur: Color,
    /** 来电卡片背后压暗聊天页 */
    val scrim: Color,
)

private val LightCallColors = CallColors(
    ink = Color(0xFF1C1C1E),
    sub = Color(0x993C3C43),
    faint = Color(0x523C3C43),
    glass = Color(0x9EFFFFFF),
    glassSolid = Color(0xEBFFFFFF),
    glassBtn = Color(0xA8FFFFFF),
    btnInk = Color(0xFF1C1C1E),
    btnOn = Color(0xFF1C1C1E),
    btnOnInk = Color(0xFFFFFFFF),
    hang = Color(0xFFDD9A9A),
    ok = Color(0xFF9CC5A8),
    accent = Color(0xFFD9A3A6),
    veilTint = Color(0x8CFAF7F7),
    veilTintNoBlur = Color(0xD9FAF7F7),
    scrim = Color(0x2E000000),
)

private val DarkCallColors = CallColors(
    ink = Color(0xFFF2F2F7),
    sub = Color(0x9EEBEBF5),
    faint = Color(0x4DEBEBF5),
    glass = Color(0x9E26262A),
    glassSolid = Color(0xEB26262A),
    glassBtn = Color(0x24FFFFFF),
    btnInk = Color(0xFFFFFFFF),
    btnOn = Color(0xFFFFFFFF),
    btnOnInk = Color(0xFF1C1C1E),
    hang = Color(0xFFC98A8C),
    ok = Color(0xFF86B294),
    accent = Color(0xFFE0B8BA),
    veilTint = Color(0x9E0A0A0C),
    veilTintNoBlur = Color(0xD90A0A0C),
    scrim = Color(0x66000000),
)

@Composable
internal fun rememberCallColors(): CallColors =
    if (LocalDarkMode.current) DarkCallColors else LightCallColors

/** 没有头像时的深色渐变底 */
internal val CallAvatarFallbackBrush: Brush = Brush.radialGradient(
    colors = listOf(Color(0xFF4A4A50), Color(0xFF0D0D10)),
)

/**
 * 通话头像 (圆形). version 变化时重新读取文件 (换头像后刷新).
 * 用 文件路径 + 修改时间 作为内存缓存 key, 避免换图后 Coil 仍显示旧图.
 */
@Composable
internal fun CallAvatarImage(
    size: Dp,
    modifier: Modifier = Modifier,
    version: Int = 0,
    fallbackText: String = "D",
) {
    val context = LocalContext.current
    val file = remember { context.voiceCallAvatarFile }
    val stamp = remember(version) { if (file.exists()) file.lastModified() else 0L }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(CallAvatarFallbackBrush),
        contentAlignment = Alignment.Center,
    ) {
        if (stamp > 0L) {
            val request = remember(stamp) {
                ImageRequest.Builder(context)
                    .data(file)
                    .memoryCacheKey("${file.absolutePath}#$stamp")
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = "头像",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = fallbackText,
                color = Color.White,
                fontSize = (size.value * 0.36f).sp,
                fontWeight = FontWeight.Light,
            )
        }
    }
}

/**
 * 通话动画时钟 + 平滑后的说话音量.
 *
 * 性能关键: 两个值都是 FloatState, 只在 Canvas / graphicsLayer 的绘制阶段读取,
 * 每帧只触发重绘, 不会让整页重组 (旧实现 28 根 animateFloatAsState 每 50ms 全页重组导致卡顿).
 */
@Stable
internal class CallAnimState {
    /** 平滑后的说话音量 0..1 (只在 AI 说话时上升) */
    val level = mutableFloatStateOf(0f)

    /** 动画时间 (秒) */
    val time = mutableFloatStateOf(0f)
}

/** 从 uiState 算出目标音量: 只看 AI 说话 (Speaking) 时播放侧的振幅 */
private fun speakingLevelOf(state: VoiceCallUiState): Float {
    if (state.status != VoiceCallStatus.Speaking) return 0f
    val amps = state.amplitudes
    if (amps.isEmpty()) return 0.55f // 系统 TTS 没有振幅数据: 给一个中等值
    val recent = amps.takeLast(4)
    val avg = recent.sum() / recent.size
    return (0.25f + avg * 0.9f).coerceIn(0f, 1f)
}

@Composable
internal fun rememberCallAnimState(stateFlow: StateFlow<VoiceCallUiState>): CallAnimState {
    val anim = remember { CallAnimState() }
    LaunchedEffect(stateFlow) {
        var target = 0f
        // 振幅只写进普通变量, 不进 Compose 状态, 由帧循环平滑后再写 level
        launch {
            stateFlow.collect { target = speakingLevelOf(it) }
        }
        var start = -1L
        while (isActive) {
            withFrameNanos { now ->
                if (start < 0L) start = now
                anim.time.floatValue = ((now - start) / 1_000_000L) / 1000f
                val cur = anim.level.floatValue
                val next = cur + (target - cur) * 0.08f
                if (abs(next - cur) > 0.0005f) {
                    anim.level.floatValue = next
                } else if (cur != target) {
                    anim.level.floatValue = target
                }
            }
        }
    }
    return anim
}

/**
 * 小音波 (状态胶囊里 4 根 / 小窗里 3 根), 单个 Canvas 绘制.
 */
@Composable
internal fun CallWaveform(
    anim: CallAnimState,
    color: Color,
    bars: Int,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val level = anim.level.floatValue
        val t = anim.time.floatValue * 1000f
        val step = size.width / bars
        val barW = step * 0.45f
        val h = size.height
        for (i in 0 until bars) {
            val s = if (bars >= 4) {
                0.5f + 0.5f * sin(t / 170f + i * 1.3f) * sin(t / 410f + i * 0.7f)
            } else {
                0.5f + 0.5f * sin(t / 170f + i * 1.5f)
            }
            val barH = max(h * 0.2f, (0.18f + level * (0.35f + 0.65f * s)) * h).coerceAtMost(h)
            drawRoundRect(
                color = color,
                topLeft = Offset(i * step + (step - barW) / 2f, (h - barH) / 2f),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}

/**
 * 通话计时文字: 只有自己这一小块每秒重组.
 */
@Composable
internal fun CallTimerText(
    startTime: Long,
    color: Color,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(startTime) {
        while (true) {
            now = System.currentTimeMillis()
            delay(500)
        }
    }
    val text by remember(startTime) {
        derivedStateOf { formatCallDuration(if (startTime > 0L) now - startTime else 0L) }
    }
    Text(
        text = text,
        color = color,
        fontSize = fontSize,
        style = TextStyle(fontFeatureSettings = "tnum").withUiFont(),
        modifier = modifier,
    )
}

/** mm:ss (超过一小时 h:mm:ss) */
internal fun formatCallDuration(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}

/**
 * 绑定 VoiceCallService 拿到实例.
 * autoCreate = false 时只连接已在运行的服务 (通话小窗用, 不会因为绑定把服务拉起来/续命).
 */
@Composable
internal fun rememberBoundVoiceCallService(autoCreate: Boolean): VoiceCallService? {
    val context = LocalContext.current
    var service by remember { mutableStateOf<VoiceCallService?>(null) }
    DisposableEffect(autoCreate) {
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                service = (binder as? VoiceCallService.LocalBinder)?.getService()
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                service = null
            }
        }
        val bound = try {
            context.bindService(
                Intent(context, VoiceCallService::class.java),
                connection,
                if (autoCreate) Context.BIND_AUTO_CREATE else 0
            )
        } catch (e: Exception) {
            Log.e(TAG, "bindService 失败", e)
            false
        }
        onDispose {
            if (bound) {
                try {
                    context.unbindService(connection)
                } catch (e: Exception) {
                    Log.e(TAG, "unbindService 失败", e)
                }
            }
            service = null
        }
    }
    return service
}
