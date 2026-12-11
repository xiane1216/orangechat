/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.main

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.ui.components.ui.CardGroupScope
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 设置项图标的柔和配色 */
object SoftTint {
    val Pink = Color(0xFFE8A3B4)
    val Blue = Color(0xFF9FB4D8)
    val Green = Color(0xFFA7C7A2)
    val Gold = Color(0xFFD8B98F)
    val Purple = Color(0xFFB8A6D9)
    val Grey = Color(0xFFBDBDBD)
    val Teal = Color(0xFF8FCFC8)
    val Coral = Color(0xFFE9A48C)
}

/** 圆角方块底 + 着色图标（底色为同色低透明度，深浅色模式下都柔和） */
@Composable
fun TintedIcon(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    boxSize: Dp = 26.dp,
    iconSize: Dp = 14.dp,
) {
    Box(
        modifier = modifier
            .size(boxSize)
            .clip(RoundedCornerShape(boxSize * 0.27f))
            .background(tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** 演示稿配色（深色 / 浅色）：页面底色、分组卡片、卡片描边、分隔线 */
object WxColors {
    val pageBackground: Color
        @Composable get() = if (LocalDarkMode.current) Color(0xFF0C0C0C) else Color(0xFFF5F5F5)

    val card: Color
        @Composable get() = if (LocalDarkMode.current) Color(0xFF161616) else Color(0xFFFFFFFF)

    val cardBorder: Color
        @Composable get() = if (LocalDarkMode.current) Color(0xFF1D1D1D) else Color(0xFFECECEC)

    val divider: Color
        @Composable get() = if (LocalDarkMode.current) Color(0xFF232323) else Color(0xFFEFEFEF)

    /** 主文字 */
    val t1: Color
        @Composable get() = if (LocalDarkMode.current) Color(0xFFE8E8E8) else Color(0xFF1A1A1A)

    /** 次文字（预览、分组标题、尾部值） */
    val t2: Color
        @Composable get() = if (LocalDarkMode.current) Color(0xFF808080) else Color(0xFF9A9A9A)

    /** 弱文字（时间、箭头） */
    val t3: Color
        @Composable get() = if (LocalDarkMode.current) Color(0xFF5E5E5E) else Color(0xFFB0B0B0)

    /** 悬浮导航栏底色 */
    val navBackground: Color
        @Composable get() = if (LocalDarkMode.current) Color(0xEB161616) else Color(0xF0FFFFFF)
}

/** 主界面小字号（宝宝喜欢小字）：行标题 / 副标题 / 分组标题 / 页面标题 / 导航文字 / 筛选芯片 */
object WxType {
    val rowTitle: TextStyle
        @Composable get() = MaterialTheme.typography.bodyLarge.copy(
            fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.sp,
        )

    val rowSubtitle: TextStyle
        @Composable get() = MaterialTheme.typography.bodyMedium.copy(
            fontSize = 12.5.sp, lineHeight = 17.sp, letterSpacing = 0.sp,
        )

    val sectionTitle: TextStyle
        @Composable get() = MaterialTheme.typography.titleSmallEmphasized.copy(
            fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal,
        )

    val pageTitle: TextStyle
        @Composable get() = MaterialTheme.typography.titleMedium.copy(
            fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium,
        )

    val navLabel: TextStyle
        @Composable get() = MaterialTheme.typography.labelSmall.copy(
            fontSize = 10.5.sp, lineHeight = 13.sp,
        )

    val chip: TextStyle
        @Composable get() = MaterialTheme.typography.labelLarge.copy(
            fontSize = 12.5.sp, lineHeight = 16.sp,
        )

    val trailing: TextStyle
        @Composable get() = MaterialTheme.typography.bodyMedium.copy(
            fontSize = 12.5.sp, lineHeight = 17.sp, letterSpacing = 0.sp,
        )

    val profileName: TextStyle
        @Composable get() = MaterialTheme.typography.titleLarge.copy(
            fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Normal,
        )

    val greeting: TextStyle
        @Composable get() = MaterialTheme.typography.bodySmall.copy(
            fontSize = 12.sp, lineHeight = 16.sp,
        )
}

private val WxRowPaddingH = 14.dp
private val WxIconBox = 26.dp
private val WxIconGap = 12.dp
private val WxRowHeight = 52.dp

/** 卡片容器：一张圆角卡片 + 细描边（演示稿 .grp / .mecard） */
fun Modifier.wxCard(color: Color, border: Color, corner: Dp = 16.dp): Modifier = this
    .clip(RoundedCornerShape(corner))
    .background(color)
    .border(BorderStroke(1.dp, border), RoundedCornerShape(corner))

/**
 * 微信式分组列表：整组一张圆角卡片，行间是从图标之后开始的细分隔线（演示稿 .grp/.cell）。
 * 与 CardGroup 用法相同（item(...) 声明行）。行只显示标题（单行、细字），
 * supportingContent 默认不显示（showSupporting = true 时才显示）；尾部的值 / 开关照常显示。
 */
@Composable
fun WxCardGroup(
    modifier: Modifier = Modifier,
    title: (@Composable () -> Unit)? = null,
    showSupporting: Boolean = false,
    headerTop: Dp = 8.dp,
    content: @Composable CardGroupScope.() -> Unit,
) {
    val scope = CardGroupScope()
    scope.content()
    val items = scope.items.toList()
    val cardColor = WxColors.card
    val borderColor = WxColors.cardBorder
    val dividerColor = WxColors.divider
    val t1 = WxColors.t1
    val t2 = WxColors.t2
    val t3 = WxColors.t3

    Column(modifier = modifier) {
        if (title != null) {
            // 分组标题：12sp 次文字色，距屏幕左 24（外层已有 14 边距），上 20（与列表间距 12 合计）/ 下 8
            CompositionLocalProvider(LocalContentColor provides t2) {
                ProvideTextStyle(WxType.sectionTitle) {
                    Box(modifier = Modifier.padding(start = 10.dp, top = headerTop, bottom = 8.dp)) {
                        title()
                    }
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .wxCard(cardColor, borderColor, corner = 14.dp)
        ) {
            items.forEachIndexed { index, item ->
                if (index > 0) {
                    val inset = if (item.leadingContent != null) WxRowPaddingH + WxIconBox + WxIconGap else WxRowPaddingH
                    HorizontalDivider(
                        modifier = Modifier.padding(start = inset),
                        thickness = 0.5.dp,
                        color = dividerColor,
                    )
                }
                val onClick = item.onClick
                Row(
                    modifier = item.modifier
                        .fillMaxWidth()
                        .heightIn(min = WxRowHeight)
                        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                        .padding(horizontal = WxRowPaddingH, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    item.leadingContent?.let { leading ->
                        leading()
                        Spacer(Modifier.width(WxIconGap))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        item.overlineContent?.let { overline ->
                            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                                ProvideTextStyle(MaterialTheme.typography.labelSmall) { overline() }
                            }
                        }
                        CompositionLocalProvider(LocalContentColor provides t1) {
                            ProvideTextStyle(WxType.rowTitle.copy(fontSize = 14.5.sp)) { item.headlineContent() }
                        }
                        item.supportingContent?.takeIf { showSupporting }?.let { supporting ->
                            Spacer(Modifier.height(2.dp))
                            CompositionLocalProvider(LocalContentColor provides t2) {
                                ProvideTextStyle(WxType.rowSubtitle) { supporting() }
                            }
                        }
                    }
                    val trailing = item.trailingContent
                    if (trailing != null) {
                        Spacer(Modifier.width(8.dp))
                        CompositionLocalProvider(LocalContentColor provides t2) {
                            ProvideTextStyle(WxType.trailing) { trailing() }
                        }
                    } else if (onClick != null) {
                        // 演示稿：可点的行末尾一个 14dp 弱色箭头
                        Spacer(Modifier.width(8.dp))
                        WxChevron(tint = t3)
                    }
                }
            }
        }
    }
}

/** 行尾箭头：14dp，弱文字色 */
@Composable
fun WxChevron(tint: Color = WxColors.t3) {
    Icon(
        imageVector = HugeIcons.ArrowRight01,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(14.dp),
    )
}

/** 圆角方形头像（图片按方形裁切，不做圆形裁剪） */
@Composable
fun SquareAvatar(
    avatar: Avatar,
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    corner: Dp = 11.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        when (avatar) {
            is Avatar.Image -> {
                AsyncImage(
                    model = avatar.url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            is Avatar.Emoji -> {
                Text(
                    text = avatar.content,
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                )
            }

            is Avatar.Dummy -> {
                Text(
                    text = name.trim().firstOrNull()?.toString()?.uppercase() ?: "A",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** 联系人显示名：备注名优先，其次助手名 */
@Composable
fun Assistant.contactDisplayName(): String {
    val base = name.ifBlank { stringResource(R.string.assistant_page_default_assistant) }
    return contactRemark.ifBlank { base }
}

/** 微信式时间：今天 HH:mm，昨天，今年 M月d日，更早 yyyy/M/d */
fun formatChatTime(instant: Instant): String {
    val zone = ZoneId.systemDefault()
    val dateTime = instant.atZone(zone)
    val date = dateTime.toLocalDate()
    val today = LocalDate.now(zone)
    return when {
        date == today -> dateTime.format(DateTimeFormatter.ofPattern("HH:mm"))
        date == today.minusDays(1) -> "昨天"
        date.year == today.year -> "${date.monthValue}月${date.dayOfMonth}日"
        else -> "${date.year}/${date.monthValue}/${date.dayOfMonth}"
    }
}
