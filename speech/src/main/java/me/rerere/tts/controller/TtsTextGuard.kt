/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.tts.controller

/**
 * 送去合成前的文字清洗 + 合成后的「可疑音频」检查.
 *
 * 01-01 宝宝反馈: 通话十几分钟后有一句只出来男声叹气、越来越大声, 没有字, 重播也一样.
 * 这类是合成模型跑飞 (多见于带 (breath)/(sighs) 等语气标签、或只有语气词的文字),
 * 所以: 去掉舞台说明式括号、限制语气标签数量、结尾的标签不要、没有可读的字就不合成;
 * 合成后按字数估算正常时长, 音频长得离谱就当跑飞处理 (去掉标签重合成一次, 还不行就跳过这段).
 */
internal object TtsTextGuard {
    /** MiniMax 支持的语气标签 (speech-2.8 清单), 这些留给引擎 */
    private val EMO_TAG = Regex(
        """\((?:laughs|chuckle|coughs|clear-throat|groans|breath|pant|inhale|exhale|gasps|sniffs|sighs|snorts|burps|lip-smacking|hissing|emm|sneezes)\)""",
        RegexOption.IGNORE_CASE,
    )
    private val PAUSE_TAG = Regex("""<#(\d+(?:\.\d+)?)#>""")
    private val PRON_TAG = Regex("""\([a-zA-Z]{1,8}[1-6]\)""")

    /** 全角括号 / 方括号 / 星号 里的动作描写 (（叹气）【抱紧】*揉揉头*) */
    private val STAGE_FULLWIDTH = Regex("""（[^（）]{0,40}）|【[^【】]{0,40}】|\*[^*\n]{1,40}\*""")

    /** 半角括号里: 含汉字的动作描写 (叹气), 或不在白名单里的英文单词 (sigh) */
    private val STAGE_HALFWIDTH = Regex("""\((?:[^()]*[\u4e00-\u9fff][^()]*|[a-zA-Z][a-zA-Z\- ]{0,15})\)""")

    /** 语气词 (不算「可读的字」) */
    private const val INTERJECTIONS = "嗯唔哼呃啊阿哦噢喔唉哎诶欸嘿哈呵呜嘤咦哇呀嘛吧呢啦咯嗷嘶吁噗"

    /** 每段最多保留的语气标签数 */
    private const val MAX_EMO_TAGS = 2

    /**
     * 清洗一段要合成的文字. 返回 null = 没有可读的字, 这段不要合成.
     */
    fun sanitize(text: String): String? {
        var t = text
        t = STAGE_FULLWIDTH.replace(t, "")
        // 半角括号: 先把白名单标签 / 发音标注保护起来, 其余括号内容当动作描写删掉
        t = STAGE_HALFWIDTH.replace(t) { m ->
            if (EMO_TAG.matches(m.value) || PRON_TAG.matches(m.value)) m.value else ""
        }
        // 连续重复的同一个标签只留一个, 总数最多 MAX_EMO_TAGS 个
        var kept = 0
        var last: String? = null
        var lastEnd = -1
        t = EMO_TAG.replace(t) { m ->
            val v = m.value.lowercase()
            val adjacentDup = v == last && m.range.first == lastEnd
            last = v
            lastEnd = m.range.last + 1
            if (adjacentDup || kept >= MAX_EMO_TAGS) "" else {
                kept++
                m.value
            }
        }
        // 结尾的标签/停顿后面没字了: 去掉 (单独的 (breath) 结尾容易让模型一直喘下去)
        val trailing = Regex("""(?:\s*(?:${EMO_TAG.pattern}|${PAUSE_TAG.pattern}))+\s*$""", RegexOption.IGNORE_CASE)
        t = t.replace(trailing, "")
        t = t.replace(Regex("""[ \t]{2,}"""), " ").trim()
        if (speakableCount(t) == 0) return null
        return t
    }

    /** 去掉所有标签, 用于跑飞后的重合成 */
    fun plain(text: String): String = text
        .replace(EMO_TAG, "")
        .replace(PAUSE_TAG, "")
        .replace(PRON_TAG, "")
        .replace(Regex("""[ \t]{2,}"""), " ")
        .trim()

    /** 可读的字数: 去掉标签、标点、空白、语气词之后剩下的字符 */
    fun speakableCount(text: String): Int {
        val bare = plain(text)
        return bare.count { c -> c.isLetterOrDigit() && !INTERJECTIONS.contains(c) }
    }

    /**
     * 正常朗读的时长上限 (毫秒): 很宽松, 只为抓「几十个字却出来几十秒喘气」这种跑飞.
     * 中文约 4~6 字/秒, 这里按 0.5 秒/字 + 停顿 + 每个标签 1.2 秒 + 3 秒余量.
     */
    fun maxReasonableMs(text: String): Long {
        val chars = speakableCount(text)
        val pauses = PAUSE_TAG.findAll(text).sumOf { (it.groupValues[1].toDoubleOrNull() ?: 0.0) * 1000 }
        val tags = EMO_TAG.findAll(text).count()
        return 3_000L + chars * 500L + pauses.toLong() + tags * 1_200L
    }
}

/** 合成出来的音频明显不对 (时长离谱), 这段跳过不播 */
internal class SuspiciousTtsAudioException(message: String) : Exception(message)

/** 从 MP3 帧头算时长 (毫秒); 解析不了返回 null */
internal object Mp3Duration {
    private val V1L3 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0)
    private val V2L3 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0)
    private val SR = intArrayOf(44100, 48000, 32000)

    fun ms(data: ByteArray): Long? {
        var i = 0
        if (data.size > 10 && data[0] == 'I'.code.toByte() && data[1] == 'D'.code.toByte() && data[2] == '3'.code.toByte()) {
            val size = ((data[6].toInt() and 0x7F) shl 21) or ((data[7].toInt() and 0x7F) shl 14) or
                ((data[8].toInt() and 0x7F) shl 7) or (data[9].toInt() and 0x7F)
            i = 10 + size
        }
        var samples = 0L
        var sampleRate = 0
        var frames = 0
        while (i + 4 <= data.size) {
            val b1 = data[i].toInt() and 0xFF
            val b2 = data[i + 1].toInt() and 0xFF
            if (b1 != 0xFF || (b2 and 0xE0) != 0xE0) { i++; continue }
            val b3 = data[i + 2].toInt() and 0xFF
            val version = (b2 shr 3) and 3 // 3 = MPEG1, 2 = MPEG2, 0 = MPEG2.5
            val layer = (b2 shr 1) and 3 // 1 = Layer III
            val brIdx = (b3 shr 4) and 0xF
            val srIdx = (b3 shr 2) and 3
            val pad = (b3 shr 1) and 1
            if (version == 1 || layer != 1 || brIdx == 0 || brIdx == 15 || srIdx == 3) { i++; continue }
            val bitrate = (if (version == 3) V1L3[brIdx] else V2L3[brIdx]) * 1000
            val sr = when (version) {
                3 -> SR[srIdx]
                2 -> SR[srIdx] / 2
                else -> SR[srIdx] / 4
            }
            val spf = if (version == 3) 1152 else 576
            val frameLen = (spf / 8 * bitrate) / sr + pad
            if (frameLen <= 4) { i++; continue }
            samples += spf
            sampleRate = sr
            frames++
            i += frameLen
        }
        if (frames < 3 || sampleRate == 0) return null
        return samples * 1000L / sampleRate
    }
}
