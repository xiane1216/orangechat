/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.theme

import me.rerere.rikkahub.data.datastore.uiFontChoice
import androidx.compose.material3.LocalTextStyle
import android.app.Activity
import android.os.Build
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import kotlinx.serialization.Serializable
import me.rerere.rikkahub.data.datastore.effectiveColorsFor
import me.rerere.rikkahub.ui.components.ui.toComposeColor
import me.rerere.rikkahub.ui.hooks.rememberAmoledDarkMode
import me.rerere.rikkahub.ui.hooks.rememberColorMode
import me.rerere.rikkahub.ui.hooks.rememberUserSettingsState

private val ExtendLightColors = lightExtendColors()
private val ExtendDarkColors = darkExtendColors()
val LocalExtendColors = compositionLocalOf { ExtendLightColors }

val LocalDarkMode = compositionLocalOf { false }

/**
 * 系统原始 Density（全局字号缩放之前）。聊天页根部用它把 LocalDensity 还原，聊天页不随全局字号缩放。
 * null = 不在 RikkahubTheme 内，直接用当前 LocalDensity。
 */
val LocalBaseDensity = staticCompositionLocalOf<Density?> { null }

/** 全局字号 7 档比例（微信式），下标 1 = 标准 */
val UiScaleSteps = listOf(0.9f, 1.0f, 1.1f, 1.2f, 1.3f, 1.4f, 1.55f)

fun uiScaleOf(level: Int): Float = UiScaleSteps.getOrElse(level) { 1.0f }

private val AMOLED_DARK_BACKGROUND = Color(0xFF000000)

@Serializable
enum class ColorMode {
    SYSTEM,
    LIGHT,
    DARK
}

@Composable
fun RikkahubTheme(
    content: @Composable () -> Unit
) {
    val settings by rememberUserSettingsState()

    val colorMode by rememberColorMode()
    val darkTheme = when (colorMode) {
        ColorMode.SYSTEM -> isSystemInDarkTheme()
        ColorMode.LIGHT -> false
        ColorMode.DARK -> true
    }
    val amoledDarkMode by rememberAmoledDarkMode()

    val colorScheme = when {
        settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        else -> {
            val theme = findThemeById(settings.themeId, settings.customThemes)
                ?: findPresetTheme(settings.themeId)
            theme.getColorScheme(dark = darkTheme)
        }
    }
    val colorSchemeConverted = remember(darkTheme, amoledDarkMode, colorScheme) {
        if (darkTheme && amoledDarkMode) {
            colorScheme.copy(
                background = AMOLED_DARK_BACKGROUND,
                surface = AMOLED_DARK_BACKGROUND,
            )
        } else {
            colorScheme
        }
    }
    val extendColors = if (darkTheme) ExtendDarkColors else ExtendLightColors

    // 颜色自定义覆盖 (深浅色颜色方案生效后的结果)
    val effectiveDisplay = settings.displaySetting.effectiveColorsFor(darkTheme)
    val finalColorScheme = remember(
        colorSchemeConverted,
        effectiveDisplay.primaryColor,
        effectiveDisplay.globalTextColor,
        settings.themeId,
    ) {
        var scheme = colorSchemeConverted
        effectiveDisplay.primaryColor?.let { pc ->
            val primaryColor = pc.toComposeColor()
            val luminance = 0.299f * primaryColor.red + 0.587f * primaryColor.green + 0.114f * primaryColor.blue
            val onPrimary = if (luminance > 0.5f) Color.Black else Color.White
            scheme = scheme.copy(
                primary = primaryColor,
                onPrimary = onPrimary,
            )
        }
        effectiveDisplay.globalTextColor?.let { gtc ->
            val textColor = gtc.toComposeColor()
            scheme = scheme.copy(
                onBackground = textColor,
                onSurface = textColor,
                onSurfaceVariant = textColor,
            )
        }
        if (settings.themeId == "pearltide") {
            // 珍珠潮汐主题专属:统一让默认读取这几个 token 的容器变透明/半透明,
            // 这样 Scaffold、Card、TopAppBar、ModalDrawerSheet、ModalBottomSheet 等
            // 全部自动生效,不需要逐个页面单独改。
            // 这个 if 分支只在 themeId 精确等于 "pearltide" 时才会执行,
            // 其余六个官方预设(id 分别是 ocean/sakura/spring/autumn/black/claude)
            // 以及用户自定义主题(id 是随机 UUID,不会等于这个字符串)完全不受影响。
            val glassAlpha = 0.6f
            scheme = scheme.copy(
                background = scheme.background.copy(alpha = 0f),
                surface = scheme.surface.copy(alpha = glassAlpha),
                surfaceBright = scheme.surfaceBright.copy(alpha = glassAlpha),
                surfaceDim = scheme.surfaceDim.copy(alpha = glassAlpha),
                surfaceContainerLowest = scheme.surfaceContainerLowest.copy(alpha = glassAlpha),
                surfaceContainerLow = scheme.surfaceContainerLow.copy(alpha = glassAlpha),
                surfaceContainer = scheme.surfaceContainer.copy(alpha = glassAlpha),
                surfaceContainerHigh = scheme.surfaceContainerHigh.copy(alpha = glassAlpha),
                surfaceContainerHighest = scheme.surfaceContainerHighest.copy(alpha = glassAlpha),
                surfaceVariant = scheme.surfaceVariant.copy(alpha = glassAlpha),
            )
        }
        scheme
    }

    // 更新状态栏图标颜色
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    // 全局字号：整体放大 density（文字 / 图标 / 头像 / 间距一起缩放）；fontScale 保持系统值，避免文字被放大两次
    // 嵌套使用 RikkahubTheme 时沿用最外层保存的原始 Density，避免重复缩放
    val baseDensity = LocalBaseDensity.current ?: LocalDensity.current
    val uiScale = uiScaleOf(settings.displaySetting.uiScaleLevel)
    val scaledDensity = remember(baseDensity, uiScale) {
        if (uiScale == 1.0f) baseDensity
        else Density(density = baseDensity.density * uiScale, fontScale = baseDensity.fontScale)
    }
    val lightWeight = settings.displaySetting.lightFontWeight
    val uiFont = settings.displaySetting.uiFontChoice
    val uiFontFamily = remember(uiFont) { uiFontFamilyOf(uiFont) }
    val typography = remember(lightWeight, uiFontFamily) {
        val base = if (lightWeight) LightTypography else Typography
        if (uiFontFamily != null) base.withFamily(uiFontFamily) else base
    }

    CompositionLocalProvider(
        LocalDarkMode provides darkTheme,
        LocalExtendColors provides extendColors,
        LocalOverscrollFactory provides null,
        LocalBaseDensity provides baseDensity,
        LocalDensity provides scaledDensity,
        LocalUiFontFamily provides uiFontFamily,
    ) {
        MaterialExpressiveTheme(
            colorScheme = finalColorScheme,
            typography = typography,
            motionScheme = MotionScheme.expressive()
        ) {
            // MaterialTheme 默认 LocalTextStyle = bodyLarge（已带字体）；这里再兜一次底，保证没写 style 的 Text 也用界面字体
            CompositionLocalProvider(
                LocalTextStyle provides LocalTextStyle.current.withFamilyIfUnset(uiFontFamily),
                content = content,
            )
        }
    }
}

val MaterialTheme.extendColors
    @Composable
    @ReadOnlyComposable
    get() = LocalExtendColors.current