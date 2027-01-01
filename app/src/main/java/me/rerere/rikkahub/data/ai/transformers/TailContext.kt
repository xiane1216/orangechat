/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.transformers

import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart

/**
 * 动态背景统一追加到请求末尾 (宝宝: 动态消息都放在最后，不能破坏缓存).
 *
 * 目标是列表里最后一条 USER 消息 (和 SleepBandTransformer 同一位置): 追加在它最后一个 Text part 末尾,
 * 没有 Text part 就补一个; 整个列表没有 USER 消息时在末尾加一条 USER 消息.
 * system 消息和更早的历史一个字都不动. 工具循环的后续几步最后一条 USER 不变, 追加结果也不变.
 *
 * 末尾各块的顺序由调用顺序决定 (转换器列表固定 + GenerationHandler 最后追加外置记忆), 同一份历史结果一致:
 * <sleep_band> → <date_context> → <period_context> → <study_context> → <external_memory>
 *
 * [marker] 用来做幂等: 目标消息已含 marker 就不再追加.
 */
internal fun List<UIMessage>.appendToLastUser(note: String, marker: String): List<UIMessage> {
    val idx = indexOfLast { it.role == MessageRole.USER }
    if (idx < 0) return this + UIMessage.user(note)
    val target = this[idx]
    if (target.toText().contains(marker)) return this
    val ti = target.parts.indexOfLast { it is UIMessagePart.Text }
    val newTarget = if (ti >= 0) {
        target.copy(parts = target.parts.mapIndexed { i, p ->
            if (i == ti) (p as UIMessagePart.Text).let { it.copy(text = it.text + "\n\n" + note) } else p
        })
    } else {
        target.copy(parts = target.parts + UIMessagePart.Text(note))
    }
    return toMutableList().apply { this[idx] = newTarget }
}
