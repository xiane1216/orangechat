/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.sleep

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.gadgetbridge.SleepSummary
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.ui.components.liquid.LocalLiquidGlass
import me.rerere.rikkahub.ui.components.liquid.liquidGlass
import me.rerere.rikkahub.ui.pages.main.LcIcon

/**
 * 聊天里的「一起睡觉」记录 (仿 [通话记录]): 普通文本消息, 模型读那行字, 气泡识别前缀画成卡片/小标签.
 */
object SleepRecord {
    const val PREFIX = "[一起睡觉]"
    const val ENDED = "宝宝结束了睡觉"
    const val SYNCING = "手环同步中"
    const val NOT_SYNCED = "手环还没同步"
    const val NO_DATA = "手环没记到这段睡眠"
    /** 记录卡里带了手环睡眠数据的标志 (ended() 里的固定写法) */
    const val BAND = "手环记的睡眠"

    fun build(text: String): String = "$PREFIX $text"

    fun hm(min: Int): String = "${min / 60}:${(min % 60).toString().padStart(2, '0')}"
    private fun awake(min: Int): String = if (min < 60) "${min}分" else hm(min)
    private fun clock(ms: Long): String =
        java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ms))

    fun ended(togetherMs: Long, band: SleepSummary?, syncing: Boolean = false, synced: Boolean = false): String {
        val together = hm((togetherMs / 60_000L).toInt())
        val tail = when {
            band != null -> {
                val total = band.deepSleep + band.lightSleep + band.remSleep
                "手环记的睡眠 ${hm(total)}（${clock(band.timestamp)} 入睡，${clock(band.wakeupTime)} 醒来；" +
                    "深睡 ${hm(band.deepSleep)}，浅睡 ${hm(band.lightSleep)}，REM ${hm(band.remSleep)}，清醒 ${awake(band.awakeDuration)}）"
            }
            syncing -> SYNCING
            // 手环同步好了但这段时间没有睡眠: 一直醒着
            synced -> "手环记的睡眠 0:00（一直醒着，清醒 ${awake((togetherMs / 60_000L).toInt())}）"
            else -> NOT_SYNCED
        }
        return build("$ENDED · 一起睡了 $together · $tail")
    }

    /** 去掉前缀后的单行文字, 不是记录返回 null */
    fun parse(raw: String): String? {
        val t = raw.trim()
        if (!t.startsWith(PREFIX)) return null
        val body = t.removePrefix(PREFIX).trim()
        if (body.isEmpty() || body.contains('\n')) return null
        return body
    }

    data class Card(
        val together: String,
        val band: String?,
        val sleepAt: String?,
        val wakeAt: String?,
        val deep: Int, val light: Int, val rem: Int, val awake: Int,
        val syncing: Boolean,
        val noData: Boolean,
    )

    private fun toMin(s: String): Int {
        if (s.endsWith("分")) return s.removeSuffix("分").toIntOrNull() ?: 0
        val p = s.split(":")
        return (p.getOrNull(0)?.toIntOrNull() ?: 0) * 60 + (p.getOrNull(1)?.toIntOrNull() ?: 0)
    }

    fun parseCard(body: String): Card? {
        if (!body.startsWith(ENDED)) return null
        val together = Regex("一起睡了 (\\d+:\\d{2})").find(body)?.groupValues?.get(1) ?: return null
        val band = Regex("手环记的睡眠 (\\d+:\\d{2})").find(body)?.groupValues?.get(1)
        fun g(r: String) = Regex(r).find(body)?.groupValues?.get(1)
        return Card(
            together = together,
            band = band,
            sleepAt = g("(\\d{2}:\\d{2}) 入睡"),
            wakeAt = g("(\\d{2}:\\d{2}) 醒来"),
            deep = g("深睡 ([\\d:]+)")?.let(::toMin) ?: 0,
            light = g("浅睡 ([\\d:]+)")?.let(::toMin) ?: 0,
            rem = g("REM ([\\d:]+)")?.let(::toMin) ?: 0,
            awake = g("清醒 ([\\d:]+分?)")?.let(::toMin) ?: 0,
            syncing = band == null && body.contains(SYNCING),
            noData = false,
        )
    }
}

private val DeepC = Color(0xFF8C7FB8)
private val LightC = Color(0xFFB9AED6)
private val RemC = Color(0xFF8FA7C4)
private val AwakeC = Color(0xFFCDB9A0)

/** 气泡里的睡觉记录: 结束卡片, 或者一行小标签 (月亮 + 文字) */
@Composable
fun SleepRecordBubble(body: String) {
    val card = remember(body) { SleepRecord.parseCard(body) }
    if (card == null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LcIcon(id = R.drawable.ic_lc_moon, tint = LocalContentColor.current, size = 14.dp)
            Spacer(Modifier.width(6.dp))
            Text(text = body)
        }
        return
    }
    SleepRecordCard(card)
}

/**
 * 聊天列表里的睡觉提醒: 不算谁发的, 居中显示 (像「撤回了一条消息」那样).
 * 小标签是一行居中小字, 结束记录是居中的小卡片.
 */
@Composable
fun SleepNoticeBlock(body: String) {
    val card = remember(body) { SleepRecord.parseCard(body) }
    val onSurface = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
    val sub = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
        if (card == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LcIcon(id = R.drawable.ic_lc_moon, tint = sub, size = 12.dp)
                Spacer(Modifier.width(5.dp))
                Text(body, color = sub, fontSize = 12.sp)
            }
        } else {
            val cardShape = RoundedCornerShape(16.dp)
            Box(
                Modifier
                    .clip(cardShape)
                    .then(
                        // 液态玻璃: 结束卡片换成折射玻璃 (形状不变)
                        if (LocalLiquidGlass.current != null) {
                            Modifier.liquidGlass(cardShape)
                        } else {
                            Modifier
                                .background(onSurface.copy(alpha = 0.06f))
                                .border(0.5.dp, onSurface.copy(alpha = 0.06f), cardShape)
                        }
                    )
                    .padding(horizontal = 14.dp, vertical = 11.dp)
            ) {
                androidx.compose.runtime.CompositionLocalProvider(LocalContentColor provides onSurface) {
                    SleepRecordCard(card)
                }
            }
        }
    }
}

@Composable
private fun SleepRecordCard(c: SleepRecord.Card) {
    val fg = LocalContentColor.current
    val sub = fg.copy(alpha = 0.55f)
    var open by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .widthIn(min = 210.dp, max = 240.dp)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { open = !open }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LcIcon(id = R.drawable.ic_lc_moon, tint = sub, size = 12.dp)
            Spacer(Modifier.width(5.dp))
            Text("一起睡觉 · 宝宝结束了睡觉", color = sub, fontSize = 10.5.sp)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            Stat("一起睡了", c.together, fg, sub)
            Stat("手环记的睡眠", c.band ?: "--:--", if (c.band == null) sub else fg, sub)
        }
        Spacer(Modifier.height(10.dp))
        if (c.band != null) {
            val total = (c.deep + c.light + c.rem + c.awake).coerceAtLeast(1)
            val anim = remember { Animatable(0f) }
            LaunchedEffect(Unit) { anim.animateTo(1f, tween(900)) }
            Row(
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                listOf(c.deep to DeepC, c.light to LightC, c.rem to RemC, c.awake to AwakeC).forEach { (m, col) ->
                    if (m > 0) Box(Modifier.weight(m.toFloat() / total).height(4.dp)) {
                        Box(
                            Modifier.fillMaxWidth(anim.value).height(4.dp).background(col)
                        )
                    }
                }
            }
            Spacer(Modifier.height(7.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                if (c.deep > 0) Legend("深睡 ${SleepRecord.hm(c.deep)}", DeepC, sub)
                if (c.light > 0) Legend("浅睡 ${SleepRecord.hm(c.light)}", LightC, sub)
                if (c.rem > 0) Legend("REM ${SleepRecord.hm(c.rem)}", RemC, sub)
                Legend(if (c.awake < 60) "醒 ${c.awake}分" else "醒 ${SleepRecord.hm(c.awake)}", AwakeC, sub)
            }
            if (open && c.sleepAt != null && c.wakeAt != null) {
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(0.5.dp).background(fg.copy(alpha = 0.08f)))
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${c.sleepAt} 入睡", color = sub, fontSize = 9.5.sp)
                    Text("${c.wakeAt} 醒来", color = sub, fontSize = 9.5.sp)
                }
            }
        } else {
            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(fg.copy(alpha = 0.07f)))
            Spacer(Modifier.height(7.dp))
            Text(
                when {
                    c.syncing -> "手环同步中，好了自动补上"
                    c.noData -> "手环同步了，但没记到这段睡眠"
                    else -> "手环还没同步"
                },
                color = sub, fontSize = 9.5.sp
            )
        }
    }
}

@Composable
private fun Stat(label: String, value: String, fg: Color, sub: Color) {
    Column {
        Text(label, color = sub, fontSize = 10.sp)
        Text(value, color = fg, fontSize = 21.sp, fontWeight = FontWeight.Light)
    }
}

@Composable
private fun Legend(text: String, dot: Color, sub: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(5.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(3.dp))
        Text(text, color = sub, fontSize = 9.5.sp)
    }
}

/** 圆形头像: 图片 / emoji / 占位 */
@Composable
fun SleepAvatar(avatar: Avatar, size: androidx.compose.ui.unit.Dp) {
    Box(
        modifier = Modifier.size(size).clip(CircleShape).background(Color(0x33FFFFFF)),
        contentAlignment = Alignment.Center
    ) {
        when (avatar) {
            is Avatar.Image -> AsyncImage(
                model = avatar.url, contentDescription = null,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop
            )
            is Avatar.Emoji -> Text(avatar.content, fontSize = (size.value * 0.5f).sp)
            else -> {}
        }
    }
}

/** 他发来的睡觉邀请: 浮在当前页面上方 (再玩会 / 去睡觉) */
@Composable
fun SleepInviteOverlay(
    name: String,
    avatar: Avatar,
    text: String?,
    dark: Boolean,
    onLater: () -> Unit,
    onSleep: () -> Unit,
) {
    val cardBg = if (dark) Color(0xEE1E1E20) else Color(0xF2FFFFFF)
    val fg = if (dark) Color(0xFFEDEDED) else Color(0xFF232323)
    val sub = fg.copy(alpha = 0.55f)
    var handled by remember { mutableStateOf(false) }
    val anim = remember { Animatable(0f) }
    LaunchedEffect(Unit) { anim.animateTo(1f, tween(380)) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.32f * anim.value))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .padding(top = 12.dp * (1f - anim.value), start = 22.dp, end = 22.dp)
                .alpha(anim.value)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(cardBg)
                .border(0.5.dp, fg.copy(alpha = 0.06f), RoundedCornerShape(22.dp))
                .padding(horizontal = 18.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            SleepAvatar(avatar, 46.dp)
            Spacer(Modifier.height(8.dp))
            Text(name, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text("邀请你一起睡觉", color = sub, fontSize = 11.sp)
            if (!text.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(text, color = fg, fontSize = 13.sp, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "接受后，亮屏就是睡觉页；除了和他聊天，娱乐软件都打不开；想用就结束睡觉，他会知道。",
                color = sub, fontSize = 10.sp, textAlign = TextAlign.Center, lineHeight = 15.sp
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InviteBtn("再玩会", fg.copy(alpha = 0.07f), fg, Modifier.weight(1f)) {
                    if (!handled) { handled = true; onLater() }
                }
                InviteBtn("去睡觉", fg, if (dark) Color(0xFF1A1A1A) else Color.White, Modifier.weight(1f)) {
                    if (!handled) { handled = true; onSleep() }
                }
            }
        }
    }
}

@Composable
private fun InviteBtn(text: String, bg: Color, fg: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier.height(38.dp).clip(RoundedCornerShape(19.dp)).background(bg).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(text, color = fg, fontSize = 13.sp) }
}

/** 聊天页顶部「睡觉中」小胶囊, 点回睡觉页 */
@Composable
fun SleepingPill(dark: Boolean, onClick: () -> Unit) {
    val bg = if (dark) Color(0xCC2A2A2C) else Color(0xE6FFFFFF)
    val fg = if (dark) Color(0xFFE6E6E6) else Color(0xFF333333)
    Box(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 70.dp), contentAlignment = Alignment.TopCenter) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(bg)
                .border(0.5.dp, fg.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 11.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LcIcon(id = R.drawable.ic_lc_moon, tint = fg, size = 12.dp)
            Spacer(Modifier.width(5.dp))
            Text("睡觉中 · 回睡觉页", color = fg, fontSize = 10.5.sp)
        }
    }
}
