/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.activity

import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.R
import me.rerere.rikkahub.RouteActivity
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.getAssistantById
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.service.SleepSession
import me.rerere.rikkahub.service.ChatService
import me.rerere.rikkahub.ui.pages.main.LcIcon
import me.rerere.rikkahub.ui.pages.sleep.SleepAvatar
import me.rerere.rikkahub.ui.pages.sleep.SleepRecord
import me.rerere.rikkahub.ui.pages.voice.VoiceCallRecord
import org.koin.android.ext.android.inject
import kotlin.uuid.Uuid

/**
 * 一起睡觉的睡觉页 (iOS 锁屏风): 大时钟 + 他的消息像通知卡一样叠 + 左下聊天 + 右下长按结束 + 底部横杠回桌面.
 * showWhenLocked: 亮屏不用解锁直接看到. 被拦的应用会带 EXTRA_BLOCKED 打开这里, 弹「还在睡觉」.
 * EXTRA_PREVIEW: 设置里预览壁纸用, 不需要在睡觉中.
 */
class SleepActivity : ComponentActivity() {
    companion object {
        const val EXTRA_BLOCKED = "blocked_package"
        const val EXTRA_PREVIEW = "preview"
    }

    private val chatService: ChatService by inject()
    private val settingsStore: SettingsStore by inject()
    private val conversationRepo: ConversationRepository by inject()

    private val blockedState = mutableStateOf<String?>(null)
    private var preview = false

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        overridePendingTransition(0, 0)
        preview = intent.getBooleanExtra(EXTRA_PREVIEW, false)
        if (!preview && !SleepSession.isActive(this)) {
            finish(); return
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        blockedState.value = intent.getStringExtra(EXTRA_BLOCKED)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (preview) finish() // 睡觉中返回键不退出
            }
        })
        setContent { SleepScreen() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_BLOCKED)?.let { blockedState.value = it }
    }

    override fun onResume() {
        super.onResume()
        if (!preview && !SleepSession.isActive(this)) finish()
    }

    private fun openChat(convId: String?) {
        runCatching {
            startActivity(Intent(this, RouteActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                if (convId != null) putExtra("conversationId", convId)
            })
        }
    }

    private fun goHome() {
        runCatching {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun endSleep() {
        val ended = SleepSession.end(this) ?: run { finish(); return }
        val (convId, startMs) = ended
        runCatching { chatService.notifySleepEnded(Uuid.parse(convId), startMs, System.currentTimeMillis()) }
        openChat(convId)
        finish()
    }

    private data class Noti(val text: String, val atMs: Long)

    private fun loadWallpaper(): android.graphics.Bitmap? {
        val f = SleepSession.wallpaperFile(this)
        if (!f.exists()) return null
        return runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, o)
            var s = 1
            while (o.outWidth / (s * 2) >= 1080 || o.outHeight / (s * 2) >= 2200) s *= 2
            BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = s })
        }.getOrNull()
    }

    private fun isBright(bmp: android.graphics.Bitmap, dim: Boolean): Boolean {
        val small = android.graphics.Bitmap.createScaledBitmap(bmp, 24, 48, true)
        var sum = 0.0
        for (x in 0 until 24) for (y in 0 until 48) {
            val c = small.getPixel(x, y)
            sum += 0.299 * ((c shr 16) and 0xFF) + 0.587 * ((c shr 8) and 0xFF) + 0.114 * (c and 0xFF)
        }
        return sum / (24 * 48) > (if (dim) 175 else 150)
    }

    @Composable
    private fun SleepScreen() {
        val settings by settingsStore.settingsFlow.collectAsState()
        val wpVersion by SleepSession.wallpaperVersion.collectAsState()
        val convId = remember { SleepSession.conversationId(this) }
        val startMs = remember { if (preview) System.currentTimeMillis() else SleepSession.startMs(this) }
        val name = settings.displaySetting.partnerTitle.ifBlank { "Daddy" }

        var avatar by remember { mutableStateOf<Avatar>(Avatar.Dummy) }
        var notis by remember { mutableStateOf<List<Noti>>(emptyList()) }
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        var wallpaper by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
        var bright by remember { mutableStateOf(false) }
        var confirm by remember { mutableStateOf(false) }
        val blocked by blockedState
        val dim = remember(wpVersion) { SleepSession.isDim(this) }

        LaunchedEffect(wpVersion) {
            val bmp = withContext(Dispatchers.IO) { loadWallpaper() }
            wallpaper = bmp
            bright = bmp != null && withContext(Dispatchers.Default) { isBright(bmp, dim) }
        }
        LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
        // 他在睡觉期间发来的消息 → 通知卡 (5 秒刷一次)
        LaunchedEffect(convId) {
            val id = convId?.let { runCatching { Uuid.parse(it) }.getOrNull() } ?: return@LaunchedEffect
            while (true) {
                val conv = withContext(Dispatchers.IO) { runCatching { conversationRepo.getConversationById(id) }.getOrNull() }
                if (conv != null) {
                    settings.getAssistantById(conv.assistantId)?.let { avatar = it.avatar }
                    val tz = TimeZone.currentSystemDefault()
                    notis = conv.currentMessages
                        .filter { it.role == MessageRole.ASSISTANT }
                        .mapNotNull { m ->
                            val at = runCatching { m.createdAt.toInstant(tz).toEpochMilliseconds() }.getOrDefault(0L)
                            if (at < startMs) return@mapNotNull null
                            val t = m.parts.filterIsInstance<UIMessagePart.Text>().joinToString("") { it.text }.trim()
                            if (t.isBlank() || VoiceCallRecord.parse(t) != null || SleepRecord.parse(t) != null) null
                            else Noti(t, at)
                        }
                        .takeLast(4).reversed()
                }
                delay(5000)
            }
        }

        val fg = if (bright) Color(0xFF2A2A2A) else Color.White
        val sub = fg.copy(alpha = 0.7f)
        val cardBg = if (bright) Color(0xD9FFFFFF) else Color(0x40FFFFFF)
        val cardFg = if (bright) Color(0xFF222222) else Color.White
        val btnBg = if (bright) Color(0x99FFFFFF) else Color(0x33FFFFFF)

        Box(Modifier.fillMaxSize().background(Color(0xFF0B0D1A))) {
            val wp = wallpaper
            if (wp != null) {
                androidx.compose.foundation.Image(bitmap = wp.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (dim) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)))
            } else {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(Color(0xFF0B0D1A), Color(0xFF1B1D3A), Color(0xFF2A2440)))
                    )
                )
            }

            Column(
                modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(18.dp))
                LcIcon(id = R.drawable.ic_lc_lock_keyhole, tint = fg, size = 16.dp)
                Spacer(Modifier.height(6.dp))
                Text(fmt("HH:mm", now), color = fg, fontSize = 76.sp, fontWeight = FontWeight.Light)
                Text(fmt("M月d日 EEEE", now), color = sub, fontSize = 15.sp)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("和 $name 一起睡觉  ", color = sub, fontSize = 11.5.sp)
                    Text(elapsed(now - startMs), color = sub, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(22.dp))
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    notis.forEach { n -> NotiCard(n, name, avatar, now, cardBg, cardFg) }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 40.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(50.dp).clip(CircleShape).background(btnBg).clickable { openChat(convId) },
                        contentAlignment = Alignment.Center
                    ) { LcIcon(id = R.drawable.ic_lc_message_circle, tint = fg, size = 20.dp) }
                    HoldRing(fg = fg, bg = btnBg) {
                        vibrate()
                        if (preview) finish() else confirm = true
                    }
                }
                Spacer(Modifier.height(18.dp))
                Box(
                    Modifier.fillMaxWidth().height(28.dp).pointerInput(Unit) {
                        var total = 0f
                        detectVerticalDragGestures(
                            onDragStart = { total = 0f },
                            onDragEnd = { if (total < -40f) goHome() },
                        ) { _, dy -> total += dy }
                    },
                    contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.width(120.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(fg.copy(alpha = 0.8f)))
                }
                Spacer(Modifier.height(6.dp))
            }

            // 被拦: 还在睡觉
            AnimatedVisibility(visible = blocked != null && !confirm, enter = fadeIn(), exit = fadeOut()) {
                SheetDialog(
                    title = "还在和 $name 睡觉呢",
                    text = "这个现在打不开。想用就先结束睡觉，他会知道的。",
                    left = "回去睡觉", right = "结束睡觉",
                    onLeft = { blockedState.value = null },
                    onRight = { blockedState.value = null; confirm = true },
                )
            }
            AnimatedVisibility(visible = confirm, enter = fadeIn(), exit = fadeOut()) {
                SheetDialog(
                    title = "真的不睡了？",
                    text = "结束后，$name 会收到「宝宝结束了睡觉」，连同这次睡了多久和手环记的睡眠。",
                    left = "继续睡", right = "结束睡觉",
                    onLeft = { confirm = false },
                    onRight = { confirm = false; endSleep() },
                )
            }
        }
    }

    @Composable
    private fun NotiCard(n: Noti, name: String, avatar: Avatar, now: Long, bg: Color, fg: Color) {
        val inter = remember { FontFamily(Font(R.font.inter_bold, FontWeight.Bold)) }
        val mins = ((now - n.atMs) / 60_000L).coerceAtLeast(0)
        AnimatedVisibility(visible = true, enter = fadeIn() + slideInVertically { -it / 3 }) {
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(bg)
                    .border(0.5.dp, fg.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SleepAvatar(avatar, 34.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("@$name", color = fg, fontSize = 12.5.sp, fontFamily = inter, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(if (mins < 1) "现在" else "${mins}分钟前", color = fg.copy(alpha = 0.55f), fontSize = 10.5.sp)
                    }
                    Spacer(Modifier.height(1.dp))
                    Text(n.text, color = fg, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    /** 右下: 长按 1.2 秒, 细圆环走满 → 结束 (旁边不放文字, 免得长按选中) */
    @Composable
    private fun HoldRing(fg: Color, bg: Color, onDone: () -> Unit) {
        val progress = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()
        Box(
            Modifier.size(50.dp).clip(CircleShape).background(bg).pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val job = scope.launch {
                        progress.snapTo(0f)
                        progress.animateTo(1f, tween(1200, easing = LinearEasing))
                        onDone()
                        progress.snapTo(0f)
                    }
                    tryAwaitRelease()
                    if (job.isActive) {
                        job.cancel()
                        scope.launch { progress.animateTo(0f, tween(300)) }
                    }
                })
            },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.size(50.dp)) {
                drawArc(
                    color = fg, startAngle = -90f, sweepAngle = 360f * progress.value, useCenter = false,
                    topLeft = Offset(2f, 2f),
                    size = androidx.compose.ui.geometry.Size(size.width - 4f, size.height - 4f),
                    style = Stroke(width = 3f, cap = StrokeCap.Round)
                )
            }
            LcIcon(id = R.drawable.ic_lc_moon, tint = fg, size = 19.dp)
        }
    }

    @Composable
    private fun SheetDialog(title: String, text: String, left: String, right: String, onLeft: () -> Unit, onRight: () -> Unit) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier.padding(horizontal = 36.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(Color(0xF21E1E20)).padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(title, color = Color(0xFFEDEDED), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(8.dp))
                Text(text, color = Color(0x99EDEDED), fontSize = 11.5.sp, textAlign = TextAlign.Center, lineHeight = 17.sp)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(18.dp)).background(Color(0x14FFFFFF)).clickable(onClick = onLeft),
                        contentAlignment = Alignment.Center
                    ) { Text(left, color = Color(0xFFEDEDED), fontSize = 12.5.sp) }
                    Box(
                        Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFFEDEDED)).clickable(onClick = onRight),
                        contentAlignment = Alignment.Center
                    ) { Text(right, color = Color(0xFF1A1A1A), fontSize = 12.5.sp) }
                }
            }
        }
    }

    private fun fmt(p: String, ms: Long): String =
        java.text.SimpleDateFormat(p, java.util.Locale.CHINA).format(java.util.Date(ms))

    private fun elapsed(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60)
    }

    @Suppress("DEPRECATION")
    private fun vibrate() {
        runCatching {
            val v = getSystemService(VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }
}
