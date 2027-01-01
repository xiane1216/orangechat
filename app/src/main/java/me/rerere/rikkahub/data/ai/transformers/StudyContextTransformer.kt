/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.transformers

import java.time.LocalDate
import java.time.ZoneId
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.study.StudyManager

private const val STUDY_OPEN = "<study_context>"
private const val STUDY_CLOSE = "</study_context>"

/**
 * 今日学习背景注入
 *
 * 每次打卡/改计划都会变, 所以不放 system (会让后面整段历史缓存失效),
 * 和经期背景一样追加在最后一条 USER 消息末尾 (见 appendToLastUser), 排在经期背景之后。
 * 原句不改, 外面包一层标签说明是背景, 不是她发的。今天没计划也没打卡时不注入。
 */
object StudyContextTransformer : InputMessageTransformer {
    override suspend fun transform(
        ctx: TransformerContext,
        messages: List<UIMessage>,
    ): List<UIMessage> {
        val today = LocalDate.now(ZoneId.systemDefault())
        val name = ctx.settings.displaySetting.userNickname.trim().ifEmpty { "宝宝" }
        val card = runCatching { StudyManager.buildContext(name, today) }.getOrNull() ?: return messages
        val note = "$STUDY_OPEN（背景，不是${name}发的消息）$card$STUDY_CLOSE"
        return messages.appendToLastUser(note, STUDY_OPEN)
    }
}
