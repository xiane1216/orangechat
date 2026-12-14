/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.transformers

import java.time.LocalDate
import java.time.ZoneId
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.study.StudyManager

/**
 * 今日学习背景注入
 *
 * 照经期背景（DateContextTransformer 里的 periodCard）的做法：一行陈述追加到 system 末尾，
 * 不贴在她的消息后面，免得他把它当成她刚说的话、每句都提。
 * 今天没计划也没打卡时不注入。
 */
object StudyContextTransformer : InputMessageTransformer {
    override suspend fun transform(
        ctx: TransformerContext,
        messages: List<UIMessage>,
    ): List<UIMessage> {
        val today = LocalDate.now(ZoneId.systemDefault())
        val name = ctx.settings.displaySetting.userNickname.trim().ifEmpty { "宝宝" }
        val card = runCatching { StudyManager.buildContext(name, today) }.getOrNull() ?: return messages
        val si = messages.indexOfFirst { it.role == MessageRole.SYSTEM }
        if (si < 0) return listOf(UIMessage.system(card)) + messages
        val sys = messages[si]
        // 幂等保护：已带上就不重复追加
        if (sys.toText().contains(card)) return messages
        val ti = sys.parts.indexOfLast { it is UIMessagePart.Text }
        val newSys = if (ti >= 0) {
            sys.copy(parts = sys.parts.mapIndexed { i, p ->
                if (i == ti) (p as UIMessagePart.Text).let { it.copy(text = it.text + "\n\n" + card) } else p
            })
        } else {
            sys.copy(parts = sys.parts + UIMessagePart.Text(card))
        }
        return messages.toMutableList().apply { this[si] = newSys }
    }
}
