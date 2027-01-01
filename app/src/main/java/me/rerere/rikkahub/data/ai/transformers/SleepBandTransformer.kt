/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.transformers

import android.content.Context
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.ui.pages.sleep.SleepRecord
import kotlin.uuid.Uuid

/**
 * 一起睡觉结束后, 手环数据晚到 (他已经先说过「醒了」) 时, 把睡眠数据悄悄给他当背景.
 *
 * 不破坏 prompt 缓存 (宝宝: 动态消息都放在最后):
 * 1. 记录卡「冻结」: 模型第一次在请求里看到「手环同步中」的记录卡时记下原文, 之后记录卡被补全
 *    (界面照常显示完整卡片), 发给模型的仍是当初那版原文 —— 历史里不出现任何后改的字.
 *    记录卡补全前从没进过请求 (比如她还没说话就同步完了) 就不冻结, 他直接从记录卡读到数据.
 * 2. 数据只追加在本轮最后一条 USER 消息末尾 (和 DateContextTransformer 同一位置),
 *    只在「数据到了之后他还没回过话」的那一轮带上; 他回过一次就不再带. 重新生成那一轮会再带上, 内容不变.
 *    他从记录卡/醒来那句的提示里已经能看到数据时不带, 不重复.
 */
object SleepBandTransformer : InputMessageTransformer {
    private const val PREFS = "sleep_band_context"
    private const val KEY_SEEN = "seen_"       // 记录卡 id -> 模型第一次看到的原文
    private const val KEY_ARRIVED = "arrived_" // 记录卡 id -> 晚到数据补全的时间 (毫秒)
    private const val NOTE_TTL_MS = 12 * 60 * 60 * 1000L
    private const val NOTE_OPEN = "<sleep_band>"

    /** notifySleepEnded: 数据补全了但他说「醒了」时没看到数据, 下一轮悄悄给他 */
    fun markArrived(context: Context, recordId: Uuid) {
        prefs(context).edit().putLong(KEY_ARRIVED + recordId, System.currentTimeMillis()).apply()
    }

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun endedBody(m: UIMessage): String? {
        if (m.role != MessageRole.USER) return null
        val body = SleepRecord.parse(m.toText()) ?: return null
        return body.takeIf { it.startsWith(SleepRecord.ENDED) }
    }

    override suspend fun transform(
        ctx: TransformerContext,
        messages: List<UIMessage>,
    ): List<UIMessage> {
        val sp = prefs(ctx.context)

        // 1. 冻结记录卡
        val frozen = messages.map { m ->
            val body = endedBody(m) ?: return@map m
            val raw = m.toText()
            val seen = sp.getString(KEY_SEEN + m.id, null)
            when {
                seen != null -> if (seen == raw) m else m.copy(parts = listOf(UIMessagePart.Text(seen)))
                body.contains(SleepRecord.SYNCING) -> {
                    sp.edit().putString(KEY_SEEN + m.id, raw).apply()
                    m
                }
                else -> m
            }
        }

        // 2. 晚到的数据追加在最后一条 USER 消息末尾
        val ri = frozen.indexOfLast { endedBody(it) != null && sp.contains(KEY_ARRIVED + it.id) }
        if (ri < 0) return frozen
        val recId = frozen[ri].id
        val arrivedAt = sp.getLong(KEY_ARRIVED + recId, 0L)
        if (System.currentTimeMillis() - arrivedAt > NOTE_TTL_MS) {
            sp.edit().remove(KEY_ARRIVED + recId).apply()
            return frozen
        }
        // 他看得到的那版记录卡已经带数据: 不重复
        if (endedBody(frozen[ri])?.contains(SleepRecord.BAND) != false) return frozen
        val real = endedBody(messages[ri])?.takeIf { it.contains(SleepRecord.BAND) } ?: return frozen

        val lastUser = frozen.indexOfLast { it.role == MessageRole.USER && SleepRecord.parse(it.toText()) == null }
        if (lastUser <= ri) return frozen

        val tz = TimeZone.currentSystemDefault()
        fun ms(m: UIMessage) = m.createdAt.toInstant(tz).toEpochMilliseconds()
        // 数据到了之后他已经回过话: 已经给过了
        if ((ri + 1 until lastUser).any { frozen[it].role == MessageRole.ASSISTANT && ms(frozen[it]) >= arrivedAt }) return frozen
        // 本轮生成在数据到之前就开始了 (工具循环跨过到达时刻): 这一轮前后都不带, 保持同一轮请求一致
        if ((lastUser + 1 until frozen.size).any { frozen[it].role == MessageRole.ASSISTANT && ms(frozen[it]) < arrivedAt }) return frozen

        val target = frozen[lastUser]
        if (target.toText().contains(NOTE_OPEN)) return frozen
        val note = "$NOTE_OPEN（背景，不是宝宝发的消息）刚才一起睡觉那次的手环数据同步好了：$real。" +
            "接下来回复时可以顺着话自然带一句她睡得怎么样，不用逐项报数字，也不要提「系统」「同步」这类技术词。</sleep_band>"
        val ti = target.parts.indexOfLast { it is UIMessagePart.Text }
        val newTarget = if (ti >= 0) {
            target.copy(parts = target.parts.mapIndexed { i, p ->
                if (i == ti) (p as UIMessagePart.Text).let { it.copy(text = it.text + "\n\n" + note) } else p
            })
        } else {
            target.copy(parts = target.parts + UIMessagePart.Text(note))
        }
        return frozen.toMutableList().apply { this[lastUser] = newTarget }
    }
}
