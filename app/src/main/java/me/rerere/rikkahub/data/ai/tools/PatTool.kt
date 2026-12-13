/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.tools

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.getAssistantById
import kotlin.uuid.Uuid

const val PAT_USER_TOOL_NAME = "pat_user"

/** pat_user 成功时工具结果里带的标记字段，界面据此画「XX 拍了拍 我」 */
const val PAT_DONE_KEY = "patted"

/**
 * 拍一拍工具：助手自己决定什么时候拍宝宝。始终注册（聊天与心跳两处装配点同步插入，保持前缀同构）。
 * 工具本身不改会话节点，聊天里的居中灰字由界面根据工具结果渲染。
 */
fun createPatUserTool(settingsStore: SettingsStore, assistantId: Uuid): Tool = Tool(
    name = PAT_USER_TOOL_NAME,
    description = "拍一拍宝宝（微信式轻互动，聊天里会显示你拍了拍她）。想撒娇、逗她或引起她注意时可以用，别频繁。无参数。",
    parameters = {
        InputSchema.Obj(properties = buildJsonObject {})
    },
    execute = {
        val settings = settingsStore.settingsFlow.value
        val userName = settings.contactUserName()
        val suffix = settings.displaySetting.userPatSuffix.trim()
        val me = settings.getAssistantById(assistantId)?.contactName() ?: "你"
        listOf(UIMessagePart.Text(buildJsonObject {
            put("success", true)
            put(PAT_DONE_KEY, true)
            put("message", "你拍了拍${userName}${suffix}。聊天里显示：「$me 拍了拍 我$suffix」")
        }.toString()))
    }
)

/** 这条消息里有几次成功的拍一拍（pat_user） */
fun UIMessage.pattedUserCount(): Int =
    if (role != MessageRole.ASSISTANT) 0
    else parts.count { part ->
        part is UIMessagePart.Tool && part.toolName == PAT_USER_TOOL_NAME && part.isExecuted &&
            part.output.any { out ->
                out is UIMessagePart.Text && out.text.contains("\"$PAT_DONE_KEY\":true")
            }
    }
