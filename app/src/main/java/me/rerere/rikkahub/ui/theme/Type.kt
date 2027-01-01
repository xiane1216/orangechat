/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.UiFontChoice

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

/**
 * 苹方 PingFang SC（Apple 字体，仅个人自用；社区副本，按 MiSans 同一字表子集化），字重 300/400/500/600；
 * 没有粗体，700 用 Semibold 顶上
 */
val PingFangFamily = FontFamily(
    Font(R.font.pingfang_light, FontWeight.W300),
    Font(R.font.pingfang_regular, FontWeight.W400),
    Font(R.font.pingfang_medium, FontWeight.W500),
    Font(R.font.pingfang_semibold, FontWeight.W600),
    Font(R.font.pingfang_semibold, FontWeight.W700),
)

/** 界面字体选项 -> FontFamily；null = 手机自带（不改 fontFamily） */
fun uiFontFamilyOf(choice: String): FontFamily? = when (choice) {
    UiFontChoice.MISANS -> MiSansFamily
    UiFontChoice.PINGFANG -> PingFangFamily
    else -> null
}

/**
 * 当前界面字体（null = 手机自带）。给写死 TextStyle(...) / BasicTextField 这类不走 MaterialTheme.typography
 * 的地方用：style.withUiFont() 即可。已经指定了字体（比如代码块等宽）的保持不变。
 */
val LocalUiFontFamily = staticCompositionLocalOf<FontFamily?> { null }

/** 没指定字体的 TextStyle 换成当前界面字体；已指定（等宽等）或手机自带时原样返回 */
@Composable
@ReadOnlyComposable
fun TextStyle.withUiFont(): TextStyle {
    val family = LocalUiFontFamily.current ?: return this
    return if (fontFamily == null) copy(fontFamily = family) else this
}

/** 非 Composable 版本：显式传字体 */
fun TextStyle.withFamilyIfUnset(family: FontFamily?): TextStyle =
    if (family == null || fontFamily != null) this else copy(fontFamily = family)

private fun TextStyle.withFamily(family: FontFamily): TextStyle = copy(fontFamily = family)

/** 把整套 Typography 换成指定字体（字号字重不变） */
fun androidx.compose.material3.Typography.withFamily(family: FontFamily) = androidx.compose.material3.Typography(
    displayLarge = displayLarge.withFamily(family),
    displayMedium = displayMedium.withFamily(family),
    displaySmall = displaySmall.withFamily(family),
    headlineLarge = headlineLarge.withFamily(family),
    headlineMedium = headlineMedium.withFamily(family),
    headlineSmall = headlineSmall.withFamily(family),
    titleLarge = titleLarge.withFamily(family),
    titleMedium = titleMedium.withFamily(family),
    titleSmall = titleSmall.withFamily(family),
    bodyLarge = bodyLarge.withFamily(family),
    bodyMedium = bodyMedium.withFamily(family),
    bodySmall = bodySmall.withFamily(family),
    labelLarge = labelLarge.withFamily(family),
    labelMedium = labelMedium.withFamily(family),
    labelSmall = labelSmall.withFamily(family),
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
