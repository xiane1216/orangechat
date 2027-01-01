/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.components.message

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.ui.components.liquid.GlassBody
import me.rerere.rikkahub.ui.components.liquid.LiquidGlassGeometry

/** 带小尾巴的文字/语音气泡圆角 (定稿预览: 18dp) */
internal val BUBBLE_TAIL_RADIUS = 18.dp

/** 尾巴向外探出的宽度: 气泡形状左(右)侧预留这么宽, 尾巴画在形状边界内, 不会被裁掉 */
internal val BUBBLE_TAIL_OVERHANG = 1.dp

/** 每条气泡旁的头像尺寸与头像-气泡间距 */
internal val BUBBLE_AVATAR_SIZE = 32.dp
internal val BUBBLE_AVATAR_GAP = 12.dp

/** 头像槽位宽度: 无头像的内容 (思考链/工具/图片等) 在头像一侧缩进这么多, 与气泡边缘对齐 */
internal val BUBBLE_AVATAR_SLOT = BUBBLE_AVATAR_SIZE + BUBBLE_AVATAR_GAP

/**
 * iMessage 式小尾巴轮廓, 参考图描出来的多边形.
 * 单位: 气泡高度 = 134 时的坐标, 原点在气泡矩形左缘 & 底边, y 向上为负.
 */
private val TAIL_POINTS: List<Pair<Float, Float>> = listOf(
    11f to -26f,
    10f to -22f,
    9f to -18f,
    8f to -14f,
    5f to -10f,
    2f to -6f,
    -2f to -2f,
    -3f to 0f,
    1f to 0f,
    9f to -1f,
    17f to -2f,
    25f to -4f,
    33f to -6f,
    39f to -7f,
    39f to -26f,
)

/** 1 个参考单位对应的 dp (k = 0.302) */
private const val TAIL_UNIT_DP = 0.302f

/**
 * 圆角矩形 ∪ 小尾巴 的一体形状 (无接缝).
 * tailOnLeft = true: AI 气泡, 尾巴在左下角; false: 用户气泡, 尾巴在右下角 (镜像).
 * 形状在尾巴一侧预留 [BUBBLE_TAIL_OVERHANG], 矩形主体从那里开始, 因此整个形状都在布局边界内.
 */
internal data class BubbleTailShape(
    val cornerRadius: Dp = BUBBLE_TAIL_RADIUS,
    val tailOnLeft: Boolean,
) : Shape, LiquidGlassGeometry {

    /**
     * 液态玻璃用: 主体圆角矩形 (不含尾巴探出去的那 1dp) + 尾巴所在的小方块.
     * 之前玻璃拿整条路径的外接矩形当主体, 右下角那道细高光弧线正好横穿我的气泡尾巴接口.
     */
    override fun glassBody(size: Size, density: Density): GlassBody {
        val overhang = with(density) { BUBBLE_TAIL_OVERHANG.toPx() }
        val unit = with(density) { TAIL_UNIT_DP.dp.toPx() }
        val rectLeft = if (tailOnLeft) overhang else 0f
        val rectRight = if (tailOnLeft) size.width else size.width - overhang
        val rectWidth = (rectRight - rectLeft).coerceAtLeast(0f)
        val radius = with(density) { cornerRadius.toPx() }
            .coerceAtMost(minOf(rectWidth, size.height) / 2f)
            .coerceAtLeast(0f)
        val minX = TAIL_POINTS.minOf { it.first }
        val maxX = TAIL_POINTS.maxOf { it.first }
        val minY = TAIL_POINTS.minOf { it.second }
        val tail = if (tailOnLeft) {
            Rect(rectLeft + minX * unit, size.height + minY * unit, rectLeft + maxX * unit, size.height)
        } else {
            Rect(rectRight - maxX * unit, size.height + minY * unit, rectRight - minX * unit, size.height)
        }
        return GlassBody(
            rect = Rect(rectLeft, 0f, rectRight, size.height),
            tl = radius, tr = radius, br = radius, bl = radius,
            tail = tail,
        )
    }

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val overhang = with(density) { BUBBLE_TAIL_OVERHANG.toPx() }
        val unit = with(density) { TAIL_UNIT_DP.dp.toPx() }
        val rectLeft = if (tailOnLeft) overhang else 0f
        val rectRight = if (tailOnLeft) size.width else size.width - overhang
        val rectWidth = (rectRight - rectLeft).coerceAtLeast(0f)
        val radius = with(density) { cornerRadius.toPx() }
            .coerceAtMost(minOf(rectWidth, size.height) / 2f)
            .coerceAtLeast(0f)

        val rectPath = Path().apply {
            addRoundRect(
                RoundRect(
                    left = rectLeft,
                    top = 0f,
                    right = rectRight,
                    bottom = size.height,
                    cornerRadius = CornerRadius(radius, radius),
                )
            )
        }

        val tailPath = Path().apply {
            TAIL_POINTS.forEachIndexed { i, (ux, uy) ->
                val x = if (tailOnLeft) rectLeft + ux * unit else rectRight - ux * unit
                val y = size.height + uy * unit
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }

        val result = Path()
        result.op(rectPath, tailPath, PathOperation.Union)
        return Outline.Generic(result)
    }
}
