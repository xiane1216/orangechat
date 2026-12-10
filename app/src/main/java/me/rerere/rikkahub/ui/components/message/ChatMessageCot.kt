/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.components.message

import androidx.compose.ui.util.fastForEachIndexed
import me.rerere.ai.ui.UIMessagePart

/**
 * 思考步骤类型，用于分组 Reasoning 和 Tool
 */
sealed interface ThinkingStep {
    data class ReasoningStep(
        val reasoning: UIMessagePart.Reasoning,
    ) : ThinkingStep

    data class ToolStep(
        val tool: UIMessagePart.Tool,
    ) : ThinkingStep
}

/**
 * 消息部分块类型，用于保持渲染顺序
 */
sealed interface MessagePartBlock {
    data class ThinkingBlock(val steps: List<ThinkingStep>) : MessagePartBlock
    data class ContentBlock(val part: UIMessagePart, val index: Int) : MessagePartBlock
    /** text_to_speech 工具: 语音条作为独立消息渲染 (v4 定稿) */
    data class TtsBlock(val text: String, val index: Int) : MessagePartBlock
}

/**
 * 将 parts 分组成 ThinkingBlock 和 ContentBlock
 * 连续的 Reasoning 和 Tool 会被分组到一个 ThinkingBlock 中
 */
fun List<UIMessagePart>.groupMessageParts(): List<MessagePartBlock> {
    val result = mutableListOf<MessagePartBlock>()
    var currentThinkingSteps = mutableListOf<ThinkingStep>()

    // 夹在思考链中间的撤回工具: 不打断思考链 (否则会拆成「已深度思考」+「又想了想」两块),
    // 先挂起, 思考块结束时再处理
    val pendingRecalls = mutableListOf<MessagePartBlock.ContentBlock>()

    fun flushThinkingSteps() {
        if (currentThinkingSteps.isNotEmpty()) {
            val hasReasoning = currentThinkingSteps.any { it is ThinkingStep.ReasoningStep }
            result.add(MessagePartBlock.ThinkingBlock(currentThinkingSteps.toList()))
            currentThinkingSteps = mutableListOf()
            // 进行中的撤回要显示「正在撤回…」; 已完成且有思考标题的, 数字已并进标题, 不再单独占一块
            pendingRecalls.forEach { b ->
                val executed = (b.part as? UIMessagePart.Tool)?.isExecuted == true
                if (!executed || !hasReasoning) result.add(b)
            }
        } else {
            result.addAll(pendingRecalls)
        }
        pendingRecalls.clear()
    }

    this.fastForEachIndexed { index, part ->
        when (part) {
            is UIMessagePart.Reasoning -> {
                currentThinkingSteps.add(ThinkingStep.ReasoningStep(part))
            }

            is UIMessagePart.Tool -> if (part.toolName == me.rerere.rikkahub.data.ai.tools.RECALL_TOOL_NAME) {
                // 撤回工具不算「动作」: 前面有思考链就挂起 (不打断), 否则单独成一个内容块
                if (currentThinkingSteps.isNotEmpty()) {
                    pendingRecalls.add(MessagePartBlock.ContentBlock(part, index))
                } else {
                    result.add(MessagePartBlock.ContentBlock(part, index))
                }
            } else {
                currentThinkingSteps.add(ThinkingStep.ToolStep(part))
                // v4: text_to_speech 工具 -> 抽出独立语音条 (紧跟工具环节之后)
                if (part.toolName == "text_to_speech") {
                    val ttsText = (part.inputAsJson() as? kotlinx.serialization.json.JsonObject)
                        ?.get("text")
                        ?.let { it as? kotlinx.serialization.json.JsonPrimitive }?.content.orEmpty()
                    if (ttsText.isNotBlank()) {
                        flushThinkingSteps()
                        result.add(MessagePartBlock.TtsBlock(ttsText, -(index * 100 + 1)))
                    }
                }
                // 工具返回的音频文件同样抽出, 作为消息流中的独立语音条
                val audios = part.output.filterIsInstance<UIMessagePart.Audio>()
                if (audios.isNotEmpty()) {
                    flushThinkingSteps()
                    audios.forEachIndexed { audioIdx, audio ->
                        result.add(MessagePartBlock.ContentBlock(audio, -(index * 100 + audioIdx + 10)))
                    }
                }
            }

            else -> {
                flushThinkingSteps()
                result.add(MessagePartBlock.ContentBlock(part, index))
            }
        }
    }
    flushThinkingSteps()
    return result
}

/**
 * 消息当前是否有任何可见输出 (思考 / 工具 / 正文文本 / 媒体附件)。
 * 用于判断正在生成的 assistant 消息是否需要显示等待跳点:
 * 无可见输出时显示三粉点, 一旦有输出立即切换为实际内容渲染。
 * Quote 不算可见输出 (它只渲染在正文气泡内部)。
 */
internal fun List<UIMessagePart>.hasVisibleOutput(): Boolean {
    return any { part ->
        when (part) {
            is UIMessagePart.Reasoning, is UIMessagePart.Tool -> true
            is UIMessagePart.Text -> part.text.isNotBlank()
            is UIMessagePart.Image,
            is UIMessagePart.Video,
            is UIMessagePart.Audio,
            is UIMessagePart.VoiceMessage,
            is UIMessagePart.Document -> true
            else -> false
        }
    }
}

// 动作并进思考标题: 只有动作、没有思考的块 (例如先回复再调语音工具),
// 把它的动作并入前面最近一个带思考的块, 原位置不再单独显示「N个动作」。
// 前面没有带思考的块时保持原样。
fun List<MessagePartBlock>.hoistToolOnlyBlocks(): List<MessagePartBlock> {
    val out = mutableListOf<MessagePartBlock>()
    var lastReasoningIdx = -1
    for (b in this) {
        if (b is MessagePartBlock.ThinkingBlock) {
            val hasReasoning = b.steps.any { it is ThinkingStep.ReasoningStep }
            if (!hasReasoning && lastReasoningIdx >= 0) {
                val target = out[lastReasoningIdx] as MessagePartBlock.ThinkingBlock
                out[lastReasoningIdx] = MessagePartBlock.ThinkingBlock(target.steps + b.steps)
                continue
            }
            out.add(b)
            if (hasReasoning) lastReasoningIdx = out.lastIndex
        } else {
            out.add(b)
        }
    }
    return out
}
