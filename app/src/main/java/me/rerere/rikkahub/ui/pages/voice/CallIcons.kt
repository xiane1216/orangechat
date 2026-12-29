/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.voice

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * 通话界面用的细线图标 (Lucide 风格, 24 视口).
 *
 * 路径已全部换算成绝对坐标 + 显式分隔, 避免依赖解析器对紧凑写法的兼容性.
 * 图标本身画黑色, 由 Icon 的 tint 统一着色.
 */
internal object CallIcons {
    /** 向下箭头 (最小化) */
    val ChevronDown: ImageVector by lazy {
        strokeIcon("CallChevronDown", "M6 9 L12 15 L18 9")
    }

    /** 麦克风 */
    val Mic: ImageVector by lazy {
        strokeIcon(
            "CallMic",
            "M12 19 V22",
            "M19 10 V12 A7 7 0 0 1 5 12 V10",
            "M9 5 A3 3 0 0 1 15 5 V12 A3 3 0 0 1 9 12 Z",
        )
    }

    /** 麦克风关闭 (静音中) */
    val MicOff: ImageVector by lazy {
        strokeIcon(
            "CallMicOff",
            "M12 19 V22",
            "M15 9.34 V5 A3 3 0 0 0 9.32 3.67",
            "M16.95 16.95 A7 7 0 0 1 5 12 V10",
            "M18.89 13.23 A7 7 0 0 0 19 12 V10",
            "M2 2 L22 22",
            "M9 9 V12 A3 3 0 0 0 14.12 14.12",
        )
    }

    /** 翻译 */
    val Languages: ImageVector by lazy {
        strokeIcon(
            "CallLanguages",
            "M5 8 L11 14",
            "M4 14 L10 8 L12 5",
            "M2 5 H14",
            "M7 2 H8",
            "M22 22 L17 12 L12 22",
            "M14 18 H20",
        )
    }

    /** 扬声器 */
    val Volume: ImageVector by lazy {
        strokeIcon(
            "CallVolume",
            "M11 4.702 A0.705 0.705 0 0 0 9.797 4.204 L6.413 7.587 A1.4 1.4 0 0 1 5.416 8 H3 " +
                "A1 1 0 0 0 2 9 V15 A1 1 0 0 0 3 16 H5.416 A1.4 1.4 0 0 1 6.413 16.413 " +
                "L9.796 19.797 A0.705 0.705 0 0 0 11 19.298 Z",
            "M16 9 A5 5 0 0 1 16 15",
            "M19.364 18.364 A9 9 0 0 0 19.364 5.636",
        )
    }

    /** 实心电话 (接听; 旋转 135° 即挂断) */
    val PhoneFilled: ImageVector by lazy {
        fillIcon(
            "CallPhoneFilled",
            "M6.6 10.8 A15.1 15.1 0 0 0 13.2 17.4 L15.4 15.2 A1 1 0 0 1 16.4 14.95 " +
                "A11.4 11.4 0 0 0 20 15.52 A1 1 0 0 1 21 16.52 V20 A1 1 0 0 1 20 21 " +
                "A17 17 0 0 1 3 4 A1 1 0 0 1 4 3 H7.5 A1 1 0 0 1 8.5 4 " +
                "C8.5 5.25 8.7 6.45 9.07 7.6 A1 1 0 0 1 8.82 8.6 Z",
        )
    }

    /** 细线电话 (聊天里的通话记录) */
    val PhoneLine: ImageVector by lazy {
        strokeIcon(
            "CallPhoneLine",
            "M13.832 16.568 A1 1 0 0 0 15.045 16.265 L15.4 15.8 A2 2 0 0 1 17 15 H20 " +
                "A2 2 0 0 1 22 17 V20 A2 2 0 0 1 20 22 A18 18 0 0 1 2 4 A2 2 0 0 1 4 2 H7 " +
                "A2 2 0 0 1 9 4 V7 A2 2 0 0 1 8.2 8.6 L7.732 8.951 A1 1 0 0 0 7.44 10.184 " +
                "A14 14 0 0 0 13.832 16.568",
        )
    }
}

private fun newBuilder(name: String) = ImageVector.Builder(
    name = name,
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
)

private fun strokeIcon(name: String, vararg paths: String): ImageVector {
    val builder = newBuilder(name)
    paths.forEach { d ->
        builder.addPath(
            pathData = PathParser().parsePathString(d).toNodes(),
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.6f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
    return builder.build()
}

private fun fillIcon(name: String, vararg paths: String): ImageVector {
    val builder = newBuilder(name)
    paths.forEach { d ->
        builder.addPath(
            pathData = PathParser().parsePathString(d).toNodes(),
            fill = SolidColor(Color.Black),
            stroke = null,
        )
    }
    return builder.build()
}
