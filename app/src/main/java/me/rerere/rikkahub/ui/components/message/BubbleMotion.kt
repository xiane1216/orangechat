/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.components.message

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * 气泡动效 (流式放字 / 撤回) 都只走绘制层或自己算的高度, 不用 AnimatedVisibility:
 * AnimatedVisibility 只要 enter/exit 里带尺寸变化 (shrinkVertically / 默认 shrinkOut),
 * 就会给内容套一层「尺寸弹簧 + 对齐」: 内容在放字中每次变宽, 它先按旧宽度布局、再按
 * BottomCenter/BottomEnd 对齐把新内容往左挪半个 (或整个) 增量, 于是正在长的气泡整体左移,
 * 压住头像 (看着像头像被切掉一半), 并随每次放字左右抖。
 */

/** 新气泡入场进度 0..1: 组合时 animate=true 才从 0 播到 1, 否则直接 1 (历史/已有气泡) */
@Composable
internal fun rememberBubbleEnter(animate: Boolean, from: Float = 0f): Animatable<Float, AnimationVector1D> {
    val progress = remember { Animatable(if (animate) from else 1f) }
    LaunchedEffect(Unit) {
        if (progress.value < 1f) progress.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
    }
    return progress
}

/** 入场: 只淡入 + 轻微上浮 (绘制层, 不影响测量/位置, 不裁切); 只挂在气泡上, 头像不动 */
internal fun Modifier.bubbleEnter(progress: Animatable<Float, AnimationVector1D>, rise: Boolean = true): Modifier =
    this.graphicsLayer {
        val p = progress.value
        alpha = p
        translationY = if (rise) (1f - p) * 6.dp.toPx() else 0f
    }

/**
 * 撤回: 淡出 + 缩到 0.7 (左中为原点), 200ms 后高度 350ms 收拢 (朝下边缘收, 同原 RecallBubbleExit);
 * 可见时高度直接等于内容高度 (不做弹簧, 流式增长时不滞后不裁切)。
 * 初始就被撤回的 (历史) 直接不画; 撤回取消 (重新可见) 时直接出现 (同原 enter = None)。
 */
@Composable
internal fun RecallCollapsible(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val fade = remember { Animatable(if (visible) 1f else 0f) }
    val height = remember { Animatable(if (visible) 1f else 0f) }
    LaunchedEffect(visible) {
        if (visible) {
            fade.snapTo(1f)
            height.snapTo(1f)
        } else if (height.value > 0f) {
            launch { fade.animateTo(0f, tween(300)) }
            delay(200)
            height.animateTo(0f, tween(350))
        }
    }
    val visibleState by rememberUpdatedState(visible)
    val gone by remember { derivedStateOf { !visibleState && height.value <= 0f } }
    if (gone) return
    Box(
        modifier = modifier
            .graphicsLayer { clip = height.value < 1f }
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val f = height.value
                val h = if (f >= 1f) placeable.height else (placeable.height * f).roundToInt()
                layout(placeable.width, h) { placeable.placeRelative(0, h - placeable.height) }
            }
            .graphicsLayer {
                val f = fade.value
                alpha = f
                val s = 0.7f + 0.3f * f
                scaleX = s
                scaleY = s
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
    ) {
        content()
    }
}

/**
 * 放字中的气泡定宽: [fullContent] 是这一段「已收到的完整文本」(只测量, 不画), 气泡宽度从第一个字起
 * 就取它的宽度, [content] (已放出的文字) 在这个宽度里换行, 于是气泡不会随每个字变宽、边缘不抖,
 * 液态玻璃也不用每帧重算形状。高度仍按已放出的文字 (一行一行长)。
 * 已放出的文字是完整文本的前缀, 用同一个最大宽度换行, 断行位置一致, 不会超出这个宽度。
 * [fullContent] 为 null (不在放字 / 已放完) 时就是普通内容。
 */
@Composable
internal fun RevealWidthBox(
    fullContent: (@Composable () -> Unit)?,
    content: @Composable () -> Unit,
) {
    if (fullContent == null) {
        content()
        return
    }
    // 测量用的完整文本不参与文字选择
    val sizer: @Composable () -> Unit = { DisableSelection { fullContent() } }
    Layout(
        contents = listOf(sizer, content),
    ) { (sizerMeasurables, contentMeasurables), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val sizerWidth = sizerMeasurables.maxOfOrNull { it.measure(loose).width } ?: 0
        val width = sizerWidth.coerceIn(constraints.minWidth, constraints.maxWidth)
        val placeables = contentMeasurables.map {
            it.measure(constraints.copy(minWidth = width, minHeight = 0))
        }
        val layoutWidth = max(width, placeables.maxOfOrNull { it.width } ?: 0)
        val layoutHeight = (placeables.maxOfOrNull { it.height } ?: 0)
            .coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(layoutWidth, layoutHeight) {
            placeables.forEach { it.placeRelative(0, 0) }
        }
    }
}
