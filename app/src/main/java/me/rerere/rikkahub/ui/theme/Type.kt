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

/** MiSans（小米免费商用字体，GB2312 常用字 + 符号子集），字重 300/400/500/600/700 */
val MiSansFamily = FontFamily(
    Font(R.font.misans_light, FontWeight.W300),
    Font(R.font.misans_regular, FontWeight.W400),
    Font(R.font.misans_medium, FontWeight.W500),
    Font(R.font.misans_semibold, FontWeight.W600),
    Font(R.font.misans_bold, FontWeight.W700),
)

private fun TextStyle.withMiSans(): TextStyle = copy(fontFamily = MiSansFamily)

/** 把整套 Typography 换成 MiSans（字号字重不变） */
fun androidx.compose.material3.Typography.withMiSans() = androidx.compose.material3.Typography(
    displayLarge = displayLarge.withMiSans(),
    displayMedium = displayMedium.withMiSans(),
    displaySmall = displaySmall.withMiSans(),
    headlineLarge = headlineLarge.withMiSans(),
    headlineMedium = headlineMedium.withMiSans(),
    headlineSmall = headlineSmall.withMiSans(),
    titleLarge = titleLarge.withMiSans(),
    titleMedium = titleMedium.withMiSans(),
    titleSmall = titleSmall.withMiSans(),
    bodyLarge = bodyLarge.withMiSans(),
    bodyMedium = bodyMedium.withMiSans(),
    bodySmall = bodySmall.withMiSans(),
    labelLarge = labelLarge.withMiSans(),
    labelMedium = labelMedium.withMiSans(),
    labelSmall = labelSmall.withMiSans(),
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
