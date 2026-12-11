/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.tools

import kotlinx.datetime.toJavaLocalDateTime
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.common.android.Logging
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.ContactFriendRequest
import java.time.ZoneId
import kotlin.uuid.Uuid

const val REQUEST_UNBLOCK_TOOL_NAME = "request_unblock"

/** 聊天里居中灰色系统提示：存放在 user 消息首个文本 part 的 metadata 上，文本本身是给 AI 看的提醒 */
const val CONTACT_NOTICE_KEY = "rely_notice"

/** 被拒收标记：存放在 assistant 消息文本/图片 part 的 metadata 上 */
const val CONTACT_REJECTED_KEY = "rely_rejected"

/** request_unblock 成功发出申请时，工具结果里带的标记字段 */
const val CONTACT_REQUEST_SENT_KEY = "request_sent"

private const val TAG = "ContactBlockTool"
private const val MAX_REASON_LENGTH = 300

/** 用户自己的昵称（「我」页设置），未设置时用「宝宝」 */
fun Settings.contactUserName(): String = displaySetting.userNickname.trim().ifBlank { "宝宝" }

/** 助手在联系人里的显示名：备注名优先，其次助手名 */
fun Assistant.contactName(fallback: String = "AI"): String =
    contactRemark.trim().ifBlank { name.trim().ifBlank { fallback } }

private fun UIMessage.createdAtMillis(): Long = runCatching {
    createdAt.toJavaLocalDateTime().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}.getOrDefault(0L)

/** 这条 assistant 消息是否发生在当前拉黑期间（应被拒收） */
fun Assistant.contactRejects(message: UIMessage): Boolean =
    contactBlocked && message.role == MessageRole.ASSISTANT && message.createdAtMillis() >= contactBlockedAt

/** 消息是否已被标记为被拒收 */
fun UIMessage.isContactRejected(): Boolean =
    role == MessageRole.ASSISTANT && parts.any { part ->
        runCatching { part.metadata?.get(CONTACT_REJECTED_KEY)?.jsonPrimitive?.booleanOrNull }
            .getOrNull() == true
    }

private fun JsonObject?.withRejected(): JsonObject = JsonObject(
    (this ?: JsonObject(emptyMap())) + (CONTACT_REJECTED_KEY to JsonPrimitive(true))
)

/** 给消息的文本 / 图片 part 打上被拒收标记（持久化在 part metadata 里，旧数据无此字段 = 未拒收） */
fun UIMessage.markContactRejected(): UIMessage = copy(
    parts = parts.map { part ->
        when (part) {
            is UIMessagePart.Text -> part.copy(metadata = part.metadata.withRejected())
            is UIMessagePart.Image -> part.copy(metadata = part.metadata.withRejected())
            else -> part
        }
    }
)

/** 系统提示消息：以 user 身份进入上下文（文本为给 AI 的提醒），界面上只渲染成一行居中灰字 */
fun buildContactNoticeMessage(notice: String, reminder: String): UIMessage = UIMessage(
    role = MessageRole.USER,
    parts = listOf(
        UIMessagePart.Text(
            text = reminder,
            metadata = buildJsonObject { put(CONTACT_NOTICE_KEY, notice) }
        )
    )
)

/** 若是系统提示消息，返回界面要显示的那行字 */
fun UIMessage.contactNoticeText(): String? {
    if (role != MessageRole.USER) return null
    return parts.firstNotNullOfOrNull { part ->
        if (part !is UIMessagePart.Text) null
        else runCatching { part.metadata?.get(CONTACT_NOTICE_KEY)?.jsonPrimitive?.contentOrNull }.getOrNull()
    }
}

/** 这条消息里是否有一次成功发出的好友申请（request_unblock） */
fun UIMessage.hasSentFriendRequest(): Boolean =
    role == MessageRole.ASSISTANT && parts.any { part ->
        part is UIMessagePart.Tool && part.toolName == REQUEST_UNBLOCK_TOOL_NAME && part.isExecuted &&
            part.output.any { out ->
                out is UIMessagePart.Text && out.text.contains("\"$CONTACT_REQUEST_SENT_KEY\":true")
            }
    }

/**
 * 解除拉黑申请工具：始终注册（工具列表保持稳定，前缀缓存不分叉）。
 * 未被拉黑时直接返回提示；已有待处理申请时返回该申请；否则创建一条待处理申请。
 * 申请成功后调用 [onRequested]（由 ChatService 负责同步记忆库）。
 * 聊天里的「XX 发来了好友申请」提示由界面根据本工具的结果渲染，生成过程中不改动会话节点。
 */
fun createRequestUnblockTool(
    settingsStore: SettingsStore,
    assistantId: Uuid,
    onRequested: suspend (reason: String) -> Unit,
): Tool = Tool(
    name = REQUEST_UNBLOCK_TOOL_NAME,
    description = buildString {
        append("被对方拉黑时，向对方发送好友申请，请求把你移出黑名单。")
        append("参数 reason 写申请理由（对方会看到）。没有被拉黑时调用无效；已有待处理的申请时不会重复发送。")
    },
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                putJsonObject("reason") {
                    put("type", "string")
                    put("description", "申请理由，最多 $MAX_REASON_LENGTH 字")
                }
            },
            required = listOf("reason")
        )
    },
    execute = { args ->
        val params = runCatching { args.jsonObject }.getOrNull()
        val reason = params?.get("reason")
            ?.takeIf { it !is JsonNull }
            ?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
            ?.trim()
            ?.take(MAX_REASON_LENGTH)
            .orEmpty()

        try {
            val settings = settingsStore.settingsFlow.value
            val userName = settings.contactUserName()
            val assistant = settings.assistants.firstOrNull { it.id == assistantId }
            val pending = assistant?.contactRequests?.lastOrNull { it.status == ContactFriendRequest.STATUS_PENDING }
            when {
                assistant == null -> listOf(UIMessagePart.Text(buildJsonObject {
                    put("success", false)
                    put("error", "找不到当前助手")
                }.toString()))

                !assistant.contactBlocked -> listOf(UIMessagePart.Text(buildJsonObject {
                    put("success", false)
                    put("message", "你现在没有被拉黑")
                }.toString()))

                pending != null -> listOf(UIMessagePart.Text(buildJsonObject {
                    put("success", false)
                    put("message", "你已经发过好友申请了，正在等${userName}处理")
                    put("pending_reason", pending.reason)
                }.toString()))

                reason.isBlank() -> listOf(UIMessagePart.Text(buildJsonObject {
                    put("success", false)
                    put("error", "请写上申请理由")
                }.toString()))

                else -> {
                    val request = ContactFriendRequest(
                        reason = reason,
                        createdAt = System.currentTimeMillis(),
                    )
                    settingsStore.update { s ->
                        s.copy(
                            assistants = s.assistants.map { a ->
                                if (a.id == assistantId) a.copy(contactRequests = a.contactRequests + request) else a
                            }
                        )
                    }
                    Logging.log(TAG, "assistant $assistantId sent friend request")
                    runCatching { onRequested(reason) }
                        .onFailure { Logging.log(TAG, "onRequested failed: ${it.message}") }
                    listOf(UIMessagePart.Text(buildJsonObject {
                        put("success", true)
                        put(CONTACT_REQUEST_SENT_KEY, true)
                        put("message", "好友申请已发送，等${userName}处理")
                    }.toString()))
                }
            }
        } catch (e: Exception) {
            Logging.log(TAG, "request_unblock failed: ${e.message}")
            listOf(UIMessagePart.Text(buildJsonObject {
                put("success", false)
                put("error", e.message ?: "unknown error")
            }.toString()))
        }
    }
)
