/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import me.rerere.rikkahub.R

// Set of Material typography styles to start with
val Typography = Typography()

/** 常规字重 (Normal / W400 / 未指定) 换成细体 W300；写死的 Medium / SemiBold / Bold 不动 */
private fun TextStyle.toLightWeight(): TextStyle =
    if (fontWeight == null || fontWeight == FontWeight.Normal) copy(fontWeight = FontWeight.W300) else this

/** 字体粗细 300 开关打开时使用的 Typography */
val LightTypography = androidx.compose.material3.Typography(
    displayLarge = Typography.displayLarge.toLightWeight(),
    displayMedium = Typography.displayMedium.toLightWeight(),
    displaySmall = Typography.displaySmall.toLightWeight(),
    headlineLarge = Typography.headlineLarge.toLightWeight(),
    headlineMedium = Typography.headlineMedium.toLightWeight(),
    headlineSmall = Typography.headlineSmall.toLightWeight(),
    titleLarge = Typography.titleLarge.toLightWeight(),
    titleMedium = Typography.titleMedium.toLightWeight(),
    titleSmall = Typography.titleSmall.toLightWeight(),
    bodyLarge = Typography.bodyLarge.toLightWeight(),
    bodyMedium = Typography.bodyMedium.toLightWeight(),
    bodySmall = Typography.bodySmall.toLightWeight(),
    labelLarge = Typography.labelLarge.toLightWeight(),
    labelMedium = Typography.labelMedium.toLightWeight(),
    labelSmall = Typography.labelSmall.toLightWeight(),
)

@OptIn(ExperimentalTextApi::class)
val JetbrainsMono = FontFamily(
    Font(
        resId = R.font.jetbrains_mono,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(FontWeight.Normal.weight),
        )
    )
)
