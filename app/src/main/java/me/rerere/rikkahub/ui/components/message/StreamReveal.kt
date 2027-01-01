package me.rerere.rikkahub.ui.components.message

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlin.math.max
import kotlin.math.min

/**
 * 流式正文匀速显示 (纯 UI 层, 数据层/落库不动).
 *
 * DeepSeek 常见节奏是思考吐十来秒, 正文 0.4 秒内一口气到齐; 直接整段画出来就是「卡一下吐一大段」.
 * 这里按帧把已到达的文字一点点放出来:
 * - 流式中: 速度 = max(25 字/秒, 积压 / 2.5 秒), 积压越多追得越快, 但不跳
 * - 流完后: 剩下的按 max(25 字/秒, 积压 / 3 秒) 放完 (开始放尾时定速, 线性收尾), 不瞬间跳满
 * - 第一次组合时就已完成的消息 (历史) 直接显示全文
 *
 * 已显示字数存在这里 (列表项之外), 滑出再滑回不会重播; 放完即删条目, 之后按历史消息处理.
 * 复制/引用/撤回仍用完整文本, 这里只影响画面.
 */
object StreamReveal {
    /** key = 消息 id + 内容块索引 -> 已显示的字符数 (UTF-16 下标, 总在码点边界上) */
    internal val revealed = mutableStateMapOf<String, Int>()

    /** 正在放字的条目数: 流完后的收尾阶段也 > 0, 列表自动滚动据此继续跟随 */
    var animating by mutableIntStateOf(0)
        private set

    fun key(messageId: String, partIndex: Int) = "$messageId#$partIndex"

    internal fun begin() { animating++ }
    internal fun end() { animating = (animating - 1).coerceAtLeast(0) }
}

private const val REVEAL_MIN_CHARS_PER_SEC = 25.0
private const val REVEAL_STREAMING_CATCHUP_SEC = 2.5
private const val REVEAL_DRAIN_SEC = 3.0
// 把已显示文本写回状态的最小间隔: 每次变更都会重新拆气泡 + 重解析 Markdown, 不必每帧都做
private const val REVEAL_PUBLISH_INTERVAL_NS = 40_000_000L

class RevealedText(
    val text: String,
    /** 还在放字 (流式中或收尾中): 此时气泡别用 animateContentSize, 否则会先裁切再追上 */
    val revealing: Boolean,
)

/** 不把代理对拆开 (emoji 等补充平面字符不会只出半个) */
private fun String.alignToCodePoint(index: Int): Int {
    if (index <= 0) return 0
    if (index >= length) return length
    return if (Character.isHighSurrogate(this[index - 1]) && Character.isLowSurrogate(this[index])) index - 1 else index
}

@Composable
fun rememberSmoothReveal(key: String, fullText: String, streaming: Boolean): RevealedText {
    val store = StreamReveal.revealed
    // 是否逐字放: 第一次组合时正在流式 (或之前放到一半) 才放; 历史消息直接全文
    var tracked by remember(key) { mutableStateOf(streaming || store.containsKey(key)) }
    val fullState = rememberUpdatedState(fullText)
    val streamingState = rememberUpdatedState(streaming)

    // 原本已完整显示的文本又开始流式 (续写同一段): 从当前长度接着放, 不重播已显示的部分
    LaunchedEffect(key, streaming) {
        if (!tracked && streaming) {
            store[key] = fullState.value.length
            tracked = true
        }
    }

    LaunchedEffect(key, tracked) {
        if (!tracked) return@LaunchedEffect
        StreamReveal.begin()
        try {
            var progress = (store[key] ?: 0).toDouble()
            var published = store[key] ?: -1
            var lastFrameNs = 0L
            var lastPublishNs = 0L
            var drainRate: Double? = null
            while (true) {
                val now = withFrameNanos { it }
                val dt = if (lastFrameNs == 0L) 0.0 else (now - lastFrameNs) / 1_000_000_000.0
                lastFrameNs = now
                val full = fullState.value
                val target = full.length
                // 文本变短 (被替换/改写): 直接收到新长度
                if (progress > target) progress = target.toDouble()
                val backlog = target - progress
                val rate = if (streamingState.value) {
                    drainRate = null
                    max(REVEAL_MIN_CHARS_PER_SEC, backlog / REVEAL_STREAMING_CATCHUP_SEC)
                } else {
                    drainRate ?: max(REVEAL_MIN_CHARS_PER_SEC, backlog / REVEAL_DRAIN_SEC).also { drainRate = it }
                }
                progress = min(target.toDouble(), progress + rate * dt)
                val count = full.alignToCodePoint(progress.toInt())
                val done = !streamingState.value && count >= target
                if (done || (count != published && now - lastPublishNs >= REVEAL_PUBLISH_INTERVAL_NS)) {
                    store[key] = count
                    published = count
                    lastPublishNs = now
                }
                if (done) break
            }
            // 放完: 之后按完整消息处理, 条目删掉 (先切 tracked 再删, 同一帧生效, 不会闪空)
            tracked = false
            store.remove(key)
        } finally {
            StreamReveal.end()
        }
    }

    val full = fullText
    if (!tracked) return RevealedText(full, revealing = false)
    val count = (store[key] ?: 0).coerceIn(0, full.length)
    return RevealedText(full.substring(0, full.alignToCodePoint(count)), revealing = true)
}
