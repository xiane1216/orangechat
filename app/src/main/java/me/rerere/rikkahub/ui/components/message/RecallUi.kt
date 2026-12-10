/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.components.message

import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.TransformOrigin
import me.rerere.rikkahub.data.ai.tools.RecallState

/** 当前这条消息的撤回状态 (ChatList 按消息提供), null = 没被撤回过 */
val LocalRecallState = compositionLocalOf<RecallState?> { null }

/** 整个会话的撤回表 (messageId -> 状态), 引用条判断「引用内容已撤回」用 */
val LocalRecallMap = compositionLocalOf<Map<String, RecallState>> { emptyMap() }

/** 气泡撤回动画: 缩小淡出 0.3s, 稍后高度收拢 */
val RecallBubbleExit: ExitTransition =
    fadeOut(tween(300)) +
        scaleOut(tween(300), targetScale = 0.7f, transformOrigin = TransformOrigin(0f, 0.5f)) +
        shrinkVertically(tween(350, delayMillis = 200))

const val RECALLED_QUOTE_TEXT = "引用内容已撤回"
