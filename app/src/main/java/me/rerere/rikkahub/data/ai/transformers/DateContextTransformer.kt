/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.transformers

import java.time.LocalDate
import java.time.ZoneId
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.dates.AnniversaryCalendar
import me.rerere.rikkahub.data.period.PeriodLogic

private const val PERIOD_OPEN = "<period_context>"
private const val PERIOD_CLOSE = "</period_context>"

/**
 * 时间感知注入转换器
 *
 * 纪念日/生日/农历/节日/节气卡片 (<date_context>) 和经期背景 (<period_context>) 都追加在
 * 最后一条 USER 消息末尾 (见 appendToLastUser), 不碰 system 消息和更早历史, 保持 prompt 前缀稳定。
 * 顺序固定: 日期卡在前, 经期背景在后。
 */
object DateContextTransformer : InputMessageTransformer {
    override suspend fun transform(
        ctx: TransformerContext,
        messages: List<UIMessage>,
    ): List<UIMessage> {
        val today = LocalDate.now(ZoneId.systemDefault())
        val display = ctx.settings.displaySetting
        // 纪念日卡片 (总开关关闭时不注入)
        val dateCard = if (display.anniversaryEnabled) AnniversaryCalendar.buildDateCard(display, today) else null
        // 经期背景 (只在前后几天有): 原句不改, 外面包一层标签说明是背景, 不是她发的
        val periodCard = PeriodLogic.buildCard(display, today)

        var result = messages
        if (dateCard != null) result = result.appendToLastUser(dateCard, "<date_context>")
        if (periodCard != null) {
            val name = display.userNickname.trim().ifEmpty { "宝宝" }
            val note = "$PERIOD_OPEN（背景，不是${name}发的消息）$periodCard$PERIOD_CLOSE"
            result = result.appendToLastUser(note, PERIOD_OPEN)
        }
        return result
    }
}
