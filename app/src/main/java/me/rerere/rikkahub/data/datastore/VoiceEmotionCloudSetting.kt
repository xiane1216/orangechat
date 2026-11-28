/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.datastore

import kotlinx.serialization.Serializable

/**
 * 语音条云端情绪识别 (阿里云百炼 Qwen-Omni) 配置.
 *
 * 开启后, 每条语音条除了本地 SenseVoice 外, 还会把录音发给 Omni 模型,
 * 让它用一句话描述说话人的情绪和语气. 云端结果优先, 失败/超时自动回退本地标签.
 *
 *  - [enabled]: 总开关. 关闭 = 完全是原来的本地识别.
 *  - [apiKey]: 百炼 API Key (sk- 开头, 华北2北京地域).
 *  - [baseUrl]: OpenAI 兼容接口地址.
 *  - [model]: 模型名, 默认 qwen3.5-omni-flash.
 *  - [timeoutSec]: 最多等待秒数, 超时用本地结果.
 *  - [prompt]: 给情绪模型的指令.
 */
@Serializable
data class VoiceEmotionCloudSetting(
    val enabled: Boolean = false,
    val apiKey: String = "",
    val baseUrl: String = "https://dashscope.aliyuncs.com/compatible-mode/v1",
    val model: String = "qwen3.5-omni-flash",
    val timeoutSec: Int = 8,
    val prompt: String = DEFAULT_PROMPT,
) {
    companion object {
        const val DEFAULT_PROMPT =
            "你会听到一段中文语音。只根据声音本身（语调、语速、音量、停顿、颤抖、哭腔、笑意、叹气）判断说话人此刻的情绪和语气，不要复述或总结说的内容。\n" +
                "用一句不超过30字的中文描述：先写主要情绪，再写听出来的细节。如果话和语气对不上（比如嘴上说没事但声音委屈），要点出来。\n" +
                "听不出明显情绪就只回：平稳。\n" +
                "只输出这一句，不要任何解释。"
    }
}
