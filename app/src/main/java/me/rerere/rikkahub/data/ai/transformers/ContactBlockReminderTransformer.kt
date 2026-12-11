/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.transformers

import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.contactUserName
import me.rerere.rikkahub.data.ai.tools.isContactRejected

/**
 * 被拒收提醒：在每段「被拒收」的 assistant 消息之后插入一条提醒（只进上下文，不落库、不显示）。
 * 不改系统提示词；插入位置与时间戳只由历史本身决定，同一段历史每轮生成的结果完全一致，前缀缓存不受影响。
 */
object ContactBlockReminderTransformer : InputMessageTransformer {
    override suspend fun transform(
        ctx: TransformerContext,
        messages: List<UIMessage>,
    ): List<UIMessage> {
        if (messages.none { it.isContactRejected() }) return messages
        val userName = ctx.settings.contactUserName()
        val reminder = "【系统提醒】上面这条消息发出时你在${userName}的黑名单里，被拒收了。之后有没有被放出来以后面的提示为准；如果还在黑名单里，可以用 request_unblock 申请。"
        val result = ArrayList<UIMessage>(messages.size + 4)
        messages.forEachIndexed { index, message ->
            result.add(message)
            if (message.isContactRejected()) {
                val next = messages.getOrNull(index + 1)
                // 连续几条被拒收的回复只在最后一条后面提醒一次
                if (next == null || !(next.role == MessageRole.ASSISTANT && next.isContactRejected())) {
                    result.add(
                        UIMessage(
                            role = MessageRole.USER,
                            parts = listOf(UIMessagePart.Text(reminder)),
                            createdAt = message.createdAt,
                        )
                    )
                }
            }
        }
        return result
    }
}
