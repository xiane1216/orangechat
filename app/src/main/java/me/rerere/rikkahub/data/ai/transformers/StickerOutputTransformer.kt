/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.transformers

import android.util.Log
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.sticker.STICKER_MARKER_REGEX
import me.rerere.rikkahub.data.sticker.StickerItem
import me.rerere.rikkahub.data.sticker.StickerLibraryRepository
import org.koin.core.component.KoinComponent

private const val TAG = "StickerOutputTransformer"

/** 模型抄历史抄出来的错格式: [你发送了表情包:标签（含义）] 或 [宝宝发来表情包:...], 后面可能跟一行"图上的字：..." */
private val ECHO_REGEX = Regex("""\[(?:你发送了|宝宝发来)(?:一张)?表情包[:：]?\s*([^（(\]\n]*?)\s*(?:[（(][^\]\n]*[）)])?\s*](?:\s*\n?\s*图上的字[:：][^\n]*)?""")

/** 把错格式改成 [STICKER:标签], 标签取括号前的部分 */
private fun normalizeEcho(text: String): String =
    ECHO_REGEX.replace(text) { m ->
        val label = m.groupValues[1].trim()
        if (label.isBlank()) "" else "[STICKER:$label]"
    }

/**
 * 表情包输出转换器：把 AI 回复末尾的 [STICKER:标签] 标记变成真正的表情包图片。
 *
 * - 只认 AI 可用的表情包（category = HIS / SHARED）；BABY 类与不存在的标签只删标记不配图
 * - 命中：从 Text part 中删除标记，并在消息末尾追加 UIMessagePart.Image(file://路径)
 * - 未命中：仅删除标记（避免把原始标记展示给宝宝）
 * - 一条回复最多配一张图（第一个有效标记），其余标记一律删除
 *
 * transform() 是幂等的：已转换过的消息再次进入不会重复追加图片。
 * 在 transform() 而不是 onGenerationFinish() 里实现，是为了同时覆盖
 * ChatService 常规聊天路径和 ProactiveMessageService 主动消息路径（后者只调用 transforms()）。
 */
object StickerOutputTransformer : OutputMessageTransformer, KoinComponent {
    override suspend fun transform(
        ctx: TransformerContext,
        messages: List<UIMessage>,
    ): List<UIMessage> {
        // 快路径：整段消息里没有任何标记直接原样返回，避免每个 chunk 都白跑
        val hasMarker = messages.any { message ->
            message.parts.any {
                it is UIMessagePart.Text &&
                    (STICKER_MARKER_REGEX.containsMatchIn(it.text) || ECHO_REGEX.containsMatchIn(it.text))
            }
        }
        if (!hasMarker) return messages

        val repo = StickerLibraryRepository.getInstance()

        return messages.map { original ->
            if (original.role != MessageRole.ASSISTANT) return@map original
            // 先把抄错的格式扶正
            val message = original.copy(parts = original.parts.map { part ->
                if (part is UIMessagePart.Text && ECHO_REGEX.containsMatchIn(part.text)) {
                    part.copy(text = normalizeEcho(part.text))
                } else part
            })

            val fullText = message.parts.filterIsInstance<UIMessagePart.Text>()
                .joinToString("\n") { it.text }
            if (!STICKER_MARKER_REGEX.containsMatchIn(fullText)) return@map message

            // 找第一个可用的表情包（HIS/SHARED），其余标记只删不配
            var hit: StickerItem? = null
            for (match in STICKER_MARKER_REGEX.findAll(fullText)) {
                val label = match.groupValues[1].trim()
                // 标签可能带了空格后的含义词, 整串找不到就试第一个词
                val sticker = runCatching {
                    repo?.findByLabel(label) ?: repo?.findByLabel(label.split(Regex("\\s+")).first())
                }.getOrNull()
                // 图片文件已丢失的表情包不配图 (否则界面上只剩一块空白)
                if (sticker != null && sticker.usableByAi &&
                    runCatching { java.io.File(sticker.filePath).exists() }.getOrDefault(true)
                ) {
                    hit = sticker
                    Log.i(TAG, "Sticker matched: $label -> ${sticker.filePath}")
                    break
                } else {
                    Log.d(TAG, "Sticker marker dropped (no match or not usable): $label")
                }
            }

            // 标记一律从文本中删除
            val newParts = message.parts.map { part ->
                if (part is UIMessagePart.Text && STICKER_MARKER_REGEX.containsMatchIn(part.text)) {
                    part.copy(text = STICKER_MARKER_REGEX.replace(part.text, "").trimEnd())
                } else {
                    part
                }
            }.toMutableList()

            // 命中：把表情包图片追加为最后一个 part
            if (hit != null) {
                newParts.add(UIMessagePart.Image(hit.imageUrl))
            }

            message.copy(parts = newParts)
        }
    }
}
