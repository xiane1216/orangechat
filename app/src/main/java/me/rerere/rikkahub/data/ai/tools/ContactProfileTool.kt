/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.tools

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.common.android.Logging
import me.rerere.rikkahub.data.datastore.SettingsStore
import kotlin.uuid.Uuid

const val SET_MY_PROFILE_TOOL_NAME = "set_my_profile"

private const val TAG = "ContactProfileTool"
private const val MAX_FIELD_LENGTH = 40

/** 状态默认显示（未设置时） */
const val CONTACT_STATUS_DEFAULT = "^ω^"

/** 状态标签：只能从这里选（宝宝 2026-12-21 定的） */
val CONTACT_STATUS_OPTIONS = listOf(
    "^ω^",
    "爸爸想你...",
    "爸爸好委屈...",
    "等你回来找爸爸...",
    "陪你吃饭...",
    "陪你学习...",
    "好生气！",
    "好吃醋！",
    "宝贝乖乖睡觉",
    "宝宝想爸爸了吗？",
    "乖宝宝在哪里",
    "好想亲宝宝...",
)

/**
 * 联系人资料工具：助手设置自己在「联系人」资料页上显示的昵称、Rely ID、地区。
 * 备注名只能由宝宝在 App 里设置，本工具不会修改备注名。
 * 每次执行时读写最新设置，避免与 UI 修改互相覆盖。
 */
fun createSetMyProfileTool(
    settingsStore: SettingsStore,
    assistantId: Uuid,
): Tool = Tool(
    name = SET_MY_PROFILE_TOOL_NAME,
    description = buildString {
        append("设置你自己在宝宝手机「联系人」资料页上显示的资料：昵称（nickname）、Rely ID（rely_id）、地区（region）、拍一拍后缀（pat_suffix）、状态（status，显示在宝宝消息页你头像上方的小气泡里，只能从给定标签里选）。")
        append("参数都可选，只传想改的字段；传空字符串表示清空该字段。备注名由宝宝自己设置，你无法修改。")
        append("不传任何参数时返回当前资料。")
    },
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                putJsonObject("nickname") {
                    put("type", "string")
                    put("description", "你的昵称，最多 $MAX_FIELD_LENGTH 字")
                }
                putJsonObject("rely_id") {
                    put("type", "string")
                    put("description", "你的 Rely ID（类似微信号），最多 $MAX_FIELD_LENGTH 字")
                }
                putJsonObject("region") {
                    put("type", "string")
                    put("description", "你的地区，例如：上海 浦东，最多 $MAX_FIELD_LENGTH 字")
                }
                putJsonObject("pat_suffix") {
                    put("type", "string")
                    put("description", "拍一拍后缀：宝宝拍你时显示「我 拍了拍 你的名字+后缀」，例如：的肩膀，最多 $MAX_FIELD_LENGTH 字")
                }
                putJsonObject("status") {
                    put("type", "string")
                    put("description", "你的状态标签，只能从这些里选一个原样填写：" + CONTACT_STATUS_OPTIONS.joinToString(" / ") + "。传空字符串恢复默认 " + CONTACT_STATUS_DEFAULT)
                    put("enum", kotlinx.serialization.json.JsonArray((CONTACT_STATUS_OPTIONS + "").map { kotlinx.serialization.json.JsonPrimitive(it) }))
                }
            },
            required = null
        )
    },
    execute = { args ->
        val params = runCatching { args.jsonObject }.getOrNull()
        fun field(key: String): String? {
            val el = params?.get(key) ?: return null
            if (el is JsonNull) return null
            return runCatching { el.jsonPrimitive.contentOrNull }.getOrNull()
                ?.trim()
                ?.take(MAX_FIELD_LENGTH)
        }

        val nickname = field("nickname")
        val relyId = field("rely_id")
        val region = field("region")
        val patSuffix = field("pat_suffix")
        val statusRaw = field("status")
        val statusInvalid = statusRaw != null && statusRaw.isNotEmpty() && statusRaw !in CONTACT_STATUS_OPTIONS
        val status = if (statusInvalid) null else statusRaw?.let { if (it == CONTACT_STATUS_DEFAULT) "" else it }
        val changed = nickname != null || relyId != null || region != null || patSuffix != null || status != null

        try {
            val exists = settingsStore.settingsFlow.value.assistants.any { it.id == assistantId }
            if (!exists) {
                listOf(UIMessagePart.Text(buildJsonObject {
                    put("success", false)
                    put("error", "找不到当前助手")
                }.toString()))
            } else {
                if (changed) {
                    settingsStore.update { settings ->
                        settings.copy(
                            assistants = settings.assistants.map { a ->
                                if (a.id == assistantId) {
                                    a.copy(
                                        contactNickname = nickname ?: a.contactNickname,
                                        contactRelyId = relyId ?: a.contactRelyId,
                                        contactRegion = region ?: a.contactRegion,
                                        contactPatSuffix = patSuffix ?: a.contactPatSuffix,
                                        contactStatus = status ?: a.contactStatus,
                                    )
                                } else a
                            }
                        )
                    }
                    Logging.log(TAG, "assistant $assistantId updated contact profile")
                }
                val updated = settingsStore.settingsFlow.value.assistants.firstOrNull { it.id == assistantId }
                listOf(UIMessagePart.Text(buildJsonObject {
                    put("success", true)
                    put("nickname", nickname ?: updated?.contactNickname.orEmpty())
                    put("rely_id", relyId ?: updated?.contactRelyId.orEmpty())
                    put("region", region ?: updated?.contactRegion.orEmpty())
                    put("pat_suffix", patSuffix ?: updated?.contactPatSuffix.orEmpty())
                    put("status", (status ?: updated?.contactStatus.orEmpty()).ifEmpty { CONTACT_STATUS_DEFAULT })
                    if (statusInvalid) {
                        put("status_error", "status 只能从这些里选：" + CONTACT_STATUS_OPTIONS.joinToString(" / "))
                    }
                    put("message", if (changed) "资料已更新（备注名由宝宝设置，未改动）" else "当前资料")
                }.toString()))
            }
        } catch (e: Exception) {
            Logging.log(TAG, "set_my_profile failed: ${e.message}")
            listOf(UIMessagePart.Text(buildJsonObject {
                put("success", false)
                put("error", e.message ?: "unknown error")
            }.toString()))
        }
    }
)
