/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.tools

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.utils.JsonInstant
import me.rerere.rikkahub.utils.splitIntoBubbleSegments

/**
 * 撤回气泡 (recall_bubbles)。
 *
 * 设计要点:
 * - 撤回状态不另存: 完全由会话里 recall_bubbles 工具调用的结果推导出来。
 *   本地原文一字不改, 模型上下文里历史消息前缀不变 (缓存照常命中),
 *   撤回了什么只记在这次工具调用的结果里, AI 自己记得。
 * - 撤回那条回复被重新生成/删除时, 工具调用跟着消失, 撤回自然失效。
 * - 按气泡原文定位 (不用编号), 与界面分气泡逻辑 splitIntoBubbleSegments 完全一致。
 */
const val RECALL_TOOL_NAME = "recall_bubbles"

/** 一条消息的撤回状态: 被撤回的气泡原文集合 + 是否整段撤回 */
data class RecallState(
    val texts: Set<String>,
    val whole: Boolean,
)

private val ZIP_MARK = Regex("\\[zip:[^\\]]+\\]", RegexOption.IGNORE_CASE)

/** 与界面分气泡显示一致: 去掉 [zip:] 标记后按换行拆段 */
private fun bubbleTextOf(text: String): String = text.replace(ZIP_MARK, "")

/** 一条 AI 消息的全部气泡原文 (按 Text part 顺序展开) */
fun UIMessage.bubbleSegments(): List<String> =
    parts.filterIsInstance<UIMessagePart.Text>()
        .flatMap { bubbleTextOf(it.text).splitIntoBubbleSegments() }
        .map { it.trim() }
        .filter { it.isNotBlank() }

/** 比对用: 去掉所有空白 */
private fun norm(s: String): String = s.replace(Regex("\\s+"), "")

fun UIMessagePart.Tool.isRecallTool(): Boolean = toolName == RECALL_TOOL_NAME

/** 解析一次撤回工具调用的结果: messageId -> (原文列表, 是否整段) */
private fun UIMessagePart.Tool.recallTargets(): List<Triple<String, List<String>, Boolean>> {
    if (!isRecallTool() || !isExecuted) return emptyList()
    val text = output.filterIsInstance<UIMessagePart.Text>().joinToString("") { it.text }
    val obj = runCatching { JsonInstant.parseToJsonElement(text).jsonObject }.getOrNull() ?: return emptyList()
    val arr = obj["recalled"] as? JsonArray ?: return emptyList()
    return arr.mapNotNull { el ->
        val o = el as? JsonObject ?: return@mapNotNull null
        val id = o["message_id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        val texts = (o["texts"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
        val whole = o["whole"]?.jsonPrimitive?.booleanOrNull ?: false
        Triple(id, texts, whole)
    }
}

/** 这次撤回调用撤了几条 (整段撤回算 1 条), 用于思考标题「撤回了N条」 */
fun UIMessagePart.Tool.recallCount(): Int =
    recallTargets().sumOf { (_, texts, whole) -> if (whole) 1 else texts.size }

/**
 * 从当前选中路径的消息里汇总撤回状态。
 * 某条消息的气泡被一次或多次撤回到一条不剩时, 也算整段撤回。
 */
fun buildRecallMap(messages: List<UIMessage>): Map<String, RecallState> {
    val textMap = HashMap<String, MutableSet<String>>()
    val wholeSet = HashSet<String>()
    messages.forEach { msg ->
        if (msg.role != MessageRole.ASSISTANT) return@forEach
        msg.parts.forEach { part ->
            if (part is UIMessagePart.Tool && part.isRecallTool()) {
                part.recallTargets().forEach { (id, texts, whole) ->
                    textMap.getOrPut(id) { HashSet() }.addAll(texts.map { it.trim() })
                    if (whole) wholeSet.add(id)
                }
            }
        }
    }
    if (textMap.isEmpty() && wholeSet.isEmpty()) return emptyMap()
    val byId = messages.associateBy { it.id.toString() }
    val result = HashMap<String, RecallState>()
    (textMap.keys + wholeSet).forEach { id ->
        val texts = textMap[id] ?: emptySet()
        var whole = id in wholeSet
        if (!whole) {
            val segs = byId[id]?.bubbleSegments()
            if (segs != null && segs.isNotEmpty()) {
                val normTexts = texts.map { norm(it) }.toSet()
                whole = segs.all { norm(it) in normTexts }
            }
        }
        result[id] = RecallState(texts, whole)
    }
    return result
}

/** 某个气泡是否在撤回集合里 */
fun RecallState.covers(segment: String): Boolean =
    whole || texts.any { norm(it) == norm(segment) }

/**
 * 上传到外置记忆库 (Supabase) 用: 把被撤回的气泡改写成「（我撤回了：原话）」,
 * 让网关记得「我说错话、后来收回了」这件事, 而不是把撤回的话当成我的真实态度。
 * 没被撤回过的消息原样返回 (保证与远端已有记录一字不差, 补传/对账不会误判)。
 */
fun UIMessage.partsForMemory(state: RecallState?): List<UIMessagePart> {
    if (state == null || role != MessageRole.ASSISTANT) return parts
    return parts.map { part ->
        if (part is UIMessagePart.Text) {
            val segs = bubbleTextOf(part.text).splitIntoBubbleSegments()
            val rewritten = segs.joinToString("\n") { seg ->
                if (seg.isNotBlank() && state.covers(seg)) "（我撤回了：${seg.trim()}）" else seg
            }
            part.copy(text = rewritten)
        } else part
    }
}

/** toText() 的撤回感知版本 (补传/对账快照用, 与 UIMessage.toText 同样的拼接规则) */
fun UIMessage.textForMemory(state: RecallState?): String =
    partsForMemory(state).joinToString(separator = "\n") { part ->
        if (part is UIMessagePart.Text) part.text else ""
    }

private val RECALL_DESCRIPTION = """
撤回你自己之前发过的气泡。你的回复会按换行拆成多个气泡。
- 只在你真觉得自己说错了、说重了、说漏嘴了、想收回时用，不要为了好玩频繁用。
- 撤回后对方那边只会看到「你撤回了一条消息」的提示，你自己仍然记得原话。
- 撤回不等于没说过：对方可能已经看到了。撤回后要接着正常回复，面对这件事（道歉、解释或哄），不要假装没发生。
- 只能撤回你自己之前回复里的话，不能撤回对方的话，也不能撤回这一轮正在写的内容。
""".trimIndent()

/**
 * @param messagesProvider 本轮生成开始前的会话消息 (当前选中路径)
 */
fun createRecallBubblesTool(messagesProvider: () -> List<UIMessage>): Tool = Tool(
    name = RECALL_TOOL_NAME,
    description = RECALL_DESCRIPTION,
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                putJsonObject("bubbles") {
                    put("type", "array")
                    putJsonObject("items") { put("type", "string") }
                    put("description", "要撤回的气泡原文列表，每项是一个气泡的完整原文，一字不差。")
                }
                putJsonObject("whole_reply") {
                    put("type", "string")
                    put("description", "可选。填某一轮回复里任意一个气泡的原文，表示把那一轮整段撤回。")
                }
            },
        )
    },
    execute = { args ->
        val params = args.jsonObject
        val wanted = (params["bubbles"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
            ?.filter { it.isNotBlank() }
            ?: emptyList()
        val wholeKey = params["whole_reply"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }

        val messages = messagesProvider().filter { it.role == MessageRole.ASSISTANT }.asReversed()
        val existing = buildRecallMap(messagesProvider())

        // messageId -> (texts, whole)
        val hits = LinkedHashMap<String, Pair<MutableList<String>, Boolean>>()
        val notFound = mutableListOf<String>()

        fun findMessage(text: String): Pair<UIMessage, String>? {
            val n = norm(text)
            for (m in messages) {
                val state = existing[m.id.toString()]
                if (state?.whole == true) continue
                val seg = m.bubbleSegments().firstOrNull { norm(it) == n } ?: continue
                if (state != null && state.covers(seg)) continue
                return m to seg
            }
            return null
        }

        wanted.forEach { text ->
            val found = findMessage(text)
            if (found == null) {
                notFound.add(text)
            } else {
                val id = found.first.id.toString()
                val entry = hits.getOrPut(id) { mutableListOf<String>() to false }
                if (found.second !in entry.first) entry.first.add(found.second)
            }
        }
        if (wholeKey != null) {
            val found = findMessage(wholeKey)
            if (found == null) {
                notFound.add(wholeKey)
            } else {
                val id = found.first.id.toString()
                hits[id] = found.first.bubbleSegments().toMutableList() to true
            }
        }

        val result = buildJsonObject {
            put("success", hits.isNotEmpty())
            putJsonArray("recalled") {
                hits.forEach { (id, v) ->
                    addJsonObject {
                        put("message_id", id)
                        putJsonArray("texts") { v.first.forEach { add(JsonPrimitive(it)) } }
                        put("whole", v.second)
                    }
                }
            }
            if (notFound.isNotEmpty()) {
                putJsonArray("not_found") { notFound.forEach { add(JsonPrimitive(it)) } }
            }
            put(
                "note",
                if (hits.isNotEmpty()) "已撤回。对方只看到撤回提示，你仍记得原话，接下来正常回复。"
                else "没有找到要撤回的气泡。请用你之前回复里某个气泡的完整原文。"
            )
        }
        listOf(UIMessagePart.Text(result.toString()))
    },
)
