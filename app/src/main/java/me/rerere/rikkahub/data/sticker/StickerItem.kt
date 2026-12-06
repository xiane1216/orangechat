/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.sticker

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 表情包归属分类
 *
 * [BABY]   宝宝的：只有宝宝（用户）能发，AI 的表情包清单里不出现
 * [HIS]    爸爸的：AI 专用，AI 生气/吃醋/日常都可以发
 * [SHARED] 共用的：两边都能用；AI 发送时与 HIS 同等对待
 */
@Serializable
enum class StickerCategory {
    @SerialName("baby")
    BABY,

    @SerialName("his")
    HIS,

    @SerialName("shared")
    SHARED,
}

/**
 * 一张表情包
 *
 * @param id       唯一 id，格式 "st_" + 短 uuid
 * @param label    标签，2~6 个字左右，全局唯一；发送标记 [STICKER:标签] 用它来索引
 * @param meaning  含义（什么时候用/什么情绪），以发送者第一人称书写：
 *                 BABY/HIS 用这一个；SHARED 表示"宝宝版"含义
 * @param meaningOther 仅 SHARED 用：爸爸版含义（AI 注入清单时优先用它）
 * @param originalText 图上文字逐字照抄（保留标点换行，不改写）；图上无文字则为空
 * @param category 归属（宝宝的/爸爸的/共用的）
 * @param filePath 图片的本地绝对路径（存放在 filesDir/stickers/ 下），
 *                 消息里的 Image part url 为 "file://$filePath"
 * @param createdAt 添加时间（epoch millis）
 */
@Serializable
data class StickerItem(
    val id: String,
    val label: String,
    val meaning: String = "",
    val meaningOther: String = "",
    val originalText: String = "",
    val category: StickerCategory = StickerCategory.SHARED,
    val filePath: String,
    val createdAt: Long = 0L,
) {
    /** 消息里 Image part 使用的 url 形式 */
    val imageUrl: String get() = "file://$filePath"

    /** AI 能否使用这张表情包（HIS / SHARED 可用，BABY 不可） */
    val usableByAi: Boolean
        get() = category == StickerCategory.HIS || category == StickerCategory.SHARED

    /**
     * AI 视角（爸爸）该看到的含义：SHARED 取爸爸版（meaningOther），其余取 meaning。
     * 爸爸版缺失时回退通用含义。
     */
    val meaningForAi: String
        get() = if (category == StickerCategory.SHARED && meaningOther.isNotBlank()) meaningOther else meaning
}
