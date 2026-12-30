/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.event

sealed class AppEvent {
    data class Speak(
        val text: String,
        // 情绪覆盖 (MiniMax): happy/sad/angry/fearful/disgusted/surprised, null = 用全局设置
        val emotion: String? = null
    ) : AppEvent()
    data class EmojiSelected(val emoji: String) : AppEvent()

    /**
     * AI 在文字聊天中主动请求发起语音通话.
     * 由 request_voice_call 工具发出, RouteActivity 监听后弹出来电小卡片.
     * reason: 工具参数里的来电理由 (可选), 显示在来电卡片名字下方.
     */
    data class RequestVoiceCall(
        val conversationId: String,
        val reason: String? = null,
    ) : AppEvent()

    /**
     * AI 邀请宝宝一起睡觉 (invite_sleep 工具发出), RouteActivity 弹邀请卡 (再玩会 / 去睡觉).
     */
    data class RequestSleep(
        val conversationId: String,
        val text: String? = null,
    ) : AppEvent()

    /** MCP OAuth 授权完成后经 deep link 回传的结果。 */
    data class McpOAuthCallback(
        val state: String?,
        val code: String?,
        val error: String?,
    ) : AppEvent()
}
