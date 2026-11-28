/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.voice

import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import me.rerere.rikkahub.data.datastore.VoiceEmotionCloudSetting
import me.rerere.rikkahub.utils.JsonInstant
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.time.Duration

/**
 * 云端语音情绪识别: 把语音条 WAV 发给阿里云百炼 Qwen-Omni (OpenAI 兼容接口),
 * 让模型只听声音, 用一句话描述说话人的情绪/语气.
 *
 * Qwen-Omni 只支持流式输出 (stream=true), 这里按 SSE 逐行读取 delta.content 拼起来.
 * 任何失败都返回空字符串, 由调用方回退到本地 SenseVoice 标签.
 */
object OmniEmotionClient {
    private const val TAG = "OmniEmotion"
    // Base64 后需 < 10MB, 原文件 7MB 以内 (16k 单声道约 3.5 分钟) 才发
    private const val MAX_WAV_BYTES = 7L * 1024 * 1024

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(Duration.ofSeconds(8))
            .readTimeout(Duration.ofSeconds(30))
            .callTimeout(Duration.ofSeconds(30))
            .build()
    }

    suspend fun describe(wavFile: File, setting: VoiceEmotionCloudSetting): String = withContext(Dispatchers.IO) {
        if (!setting.enabled || setting.apiKey.isBlank()) return@withContext ""
        if (!wavFile.exists() || wavFile.length() <= 44 || wavFile.length() > MAX_WAV_BYTES) return@withContext ""
        runCatching {
            val b64 = Base64.encodeToString(wavFile.readBytes(), Base64.NO_WRAP)
            val body = buildJsonObject {
                put("model", setting.model.ifBlank { "qwen3.5-omni-flash" })
                put("stream", true)
                put("modalities", buildJsonArray { add(JsonPrimitive("text")) })
                put("messages", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", buildJsonArray {
                            add(buildJsonObject {
                                put("type", "input_audio")
                                put("input_audio", buildJsonObject {
                                    put("data", "data:;base64,$b64")
                                    put("format", "wav")
                                })
                            })
                            add(buildJsonObject {
                                put("type", "text")
                                put("text", setting.prompt.ifBlank { VoiceEmotionCloudSetting.DEFAULT_PROMPT })
                            })
                        })
                    })
                })
            }.toString()

            val url = setting.baseUrl.trimEnd('/') + "/chat/completions"
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer ${setting.apiKey.trim()}")
                .header("Accept", "text/event-stream")
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()

            val sb = StringBuilder()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "HTTP ${resp.code}: ${resp.body?.string()?.take(300)}")
                    return@withContext ""
                }
                val source = resp.body?.source() ?: return@withContext ""
                while (!source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    val obj = runCatching { JsonInstant.parseToJsonElement(data).jsonObject }.getOrNull() ?: continue
                    val choices = obj["choices"] as? JsonArray ?: continue
                    val delta = choices.firstOrNull()?.jsonObject?.get("delta") as? JsonObject ?: continue
                    val piece = (delta["content"] as? JsonPrimitive)?.contentOrNull
                    if (!piece.isNullOrEmpty()) sb.append(piece)
                }
            }
            clean(sb.toString())
        }.getOrElse {
            Log.w(TAG, "describe failed", it)
            ""
        }
    }

    /** 只留一行, 去掉引号/句号, 限长, "平稳"视为没测出情绪 (保持原来不硬说平静的逻辑). */
    private fun clean(raw: String): String {
        var s = raw.trim().lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: return ""
        s = s.trim('"', '“', '”', '「', '」', '。', ' ')
        if (s.length > 60) s = s.take(60)
        if (s == "平稳" || s.isBlank()) return ""
        return s
    }
}
