/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.tts.controller

import kotlinx.coroutines.Dispatchers
import android.util.Log
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import me.rerere.tts.model.AudioChunk
import me.rerere.tts.model.AudioFormat
import me.rerere.tts.model.TTSRequest
import me.rerere.tts.model.TTSResponse
import me.rerere.tts.provider.TTSManager
import me.rerere.tts.provider.TTSProviderSetting
import java.io.ByteArrayOutputStream

/**
 * Bridge TTS provider flow to a single audio buffer.
 */
private const val TAG = "TtsSynthesizer"

class TtsSynthesizer(
    private val ttsManager: TTSManager
) {
    suspend fun synthesize(
        setting: TTSProviderSetting,
        chunk: TtsChunk
    ): TTSResponse = withContext(Dispatchers.IO) {
        val first = collectToResponse(
            ttsManager.generateSpeech(setting, TTSRequest(text = chunk.text, emotion = chunk.emotion))
        )
        if (!looksRunaway(chunk.text, first)) return@withContext first
        // 跑飞了 (只有喘气/叹气, 时长远超字数): 去掉语气标签和情绪覆盖, 纯文字再合成一次
        val plain = TtsTextGuard.plain(chunk.text)
        Log.w(TAG, "runaway audio for \"${chunk.text}\", retry plain")
        if (plain.isBlank()) throw SuspiciousTtsAudioException("runaway audio, nothing to retry")
        val second = collectToResponse(
            ttsManager.generateSpeech(setting, TTSRequest(text = plain, emotion = null))
        )
        if (looksRunaway(plain, second)) throw SuspiciousTtsAudioException("runaway audio twice")
        second
    }

    /** MP3 时长远超这段字数该有的时长 → 当作合成跑飞 */
    private fun looksRunaway(text: String, response: TTSResponse): Boolean {
        if (response.format != AudioFormat.MP3 || response.audioData.isEmpty()) return false
        val ms = Mp3Duration.ms(response.audioData) ?: return false
        val limit = TtsTextGuard.maxReasonableMs(text)
        if (ms > limit) {
            Log.w(TAG, "audio ${ms}ms > limit ${limit}ms for ${TtsTextGuard.speakableCount(text)} chars")
            return true
        }
        return false
    }

    private suspend fun collectToResponse(flow: Flow<AudioChunk>): TTSResponse {
        var format: AudioFormat? = null
        var sampleRate: Int? = null
        val output = ByteArrayOutputStream()
        flow.collect { chunk ->
            if (format == null) format = chunk.format
            if (sampleRate == null) sampleRate = chunk.sampleRate
            output.write(chunk.data)
        }
        return TTSResponse(
            audioData = output.toByteArray(),
            format = format ?: AudioFormat.MP3,
            sampleRate = sampleRate
        )
    }
}

