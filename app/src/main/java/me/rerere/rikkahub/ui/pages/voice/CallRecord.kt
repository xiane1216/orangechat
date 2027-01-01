/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.voice

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * 聊天里的通话记录 (类似微信的 "已拒绝" / "通话时长 03:12").
 *
 * 存储方式: 普通文本消息, 内容为 "[通话记录] xxx".
 * - 模型能直接看到这行文字, 知道她拒接了 / 打了多久;
 * - 聊天气泡渲染时识别前缀, 换成 "电话图标 + 文字" 的小样式 (见 ChatMessage).
 */
object VoiceCallRecord {
    const val PREFIX = "[通话记录]"
    const val DECLINED = "已拒绝"
    // AI 来电响了约 30 秒没人接
    const val MISSED = "未接听"

    fun build(text: String): String = "$PREFIX $text"

    fun duration(ms: Long): String = build("通话时长 ${formatCallDuration(ms)}")

    /** 是通话记录则返回去掉前缀后的文字, 否则 null (只认单行) */
    fun parse(raw: String): String? {
        val t = raw.trim()
        if (!t.startsWith(PREFIX)) return null
        val body = t.removePrefix(PREFIX).trim()
        if (body.isEmpty() || body.contains('\n')) return null
        return body
    }
}

/** 气泡内的通话记录: 细线电话图标 + 文字, 颜色跟随气泡文字色 */
@Composable
fun CallRecordLabel(text: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = CallIcons.PhoneLine,
            contentDescription = null,
            tint = LocalContentColor.current,
            modifier = Modifier.size(15.dp),
        )
        Spacer(modifier = Modifier.width(7.dp))
        Text(text = text, style = LocalTextStyle.current)
    }
}
