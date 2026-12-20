/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.main

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.ui.components.ui.CardGroupScope
import me.rerere.rikkahub.ui.context.LocalNavController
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
        @Composable get() = if (LocalDarkMode.current) Color(0xFF0B0B0C) else Color(0xFFEFEFF1)

    val card: Color
        @Composable get() = if (LocalDarkMode.current) Color(0xFF1A1A1C) else Color(0xFFFFFFFF)

    val cardBorder: Color
        @Composable get() = if (LocalDarkMode.current) Color(0xFF232326) else Color(0x00000000)

    val divider: Color
        @Composable get() = if (LocalDarkMode.current) Color(0xFF26262A) else Color(0xFFEDEDEF)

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
        @Composable get() = if (LocalDarkMode.current) Color(0xEB1E1E21) else Color(0xEBFFFFFF)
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
private val WxIconBox = 20.dp
private val WxIconGap = 12.dp
private val WxRowHeight = 52.dp

/** 卡片容器：一张圆角卡片 + 细描边（演示稿 .grp / .mecard） */
fun Modifier.wxCard(color: Color, border: Color, corner: Dp = 20.dp): Modifier = this
    // iOS 风：柔和阴影 + 大圆角，浅色无描边（cardBorder 透明），深色保留极细描边
    .shadow(
        elevation = 6.dp,
        shape = RoundedCornerShape(corner),
        clip = false,
        ambientColor = Color.Black.copy(alpha = 0.05f),
        spotColor = Color.Black.copy(alpha = 0.07f),
    )
    .clip(RoundedCornerShape(corner))
    .background(color)
    .then(if (border.alpha > 0f) Modifier.border(BorderStroke(0.5.dp, border), RoundedCornerShape(corner)) else Modifier)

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
                .wxCard(cardColor, borderColor, corner = 20.dp)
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
                            ProvideTextStyle(WxType.rowTitle) { item.headlineContent() }
                        }
                        item.supportingContent?.takeIf { showSupporting || item.keepSupporting }?.let { supporting ->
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

/** 行尾箭头：Lucide chevron-right 16dp，弱文字色 */
@Composable
fun WxChevron(tint: Color = WxColors.t3) {
    LcIcon(id = R.drawable.ic_lc_chevron_right, tint = tint, size = 16.dp)
}

/** Lucide 线条图标（res/drawable/ic_lc_*.xml，描边 1.5），按 tint 着色 */
@Composable
fun LcIcon(
    id: Int,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    size: Dp = 20.dp,
    contentDescription: String? = null,
) {
    Icon(
        painter = painterResource(id),
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.size(size),
    )
}

/** 设置行前置图标：20dp 占位，19dp 线条图标，次文字色，无底色（演示稿 .ib） */
@Composable
fun RowIcon(id: Int, tint: Color = WxColors.t2) {
    Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
        LcIcon(id = id, tint = tint, size = 19.dp)
    }
}

/** 行尾的值 + 箭头（演示稿 .val + .chev） */
@Composable
fun WxValueChevron(value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = value,
            style = WxType.trailing.copy(fontSize = 13.sp),
            color = WxColors.t2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 180.dp),
        )
        Spacer(Modifier.width(4.dp))
        WxChevron()
    }
}

/**
 * 二级页顶栏（演示稿 .top）：高 52，左侧 Lucide 返回箭头，标题居中 16sp，右侧可放文字按钮（13sp 次文字色）或图标。
 */
@Composable
fun WxSubTopBar(
    title: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val navController = LocalNavController.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .height(52.dp)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 6.dp)
                .size(34.dp)
                .clip(CircleShape)
                .clickable { navController.popBackStack() },
            contentAlignment = Alignment.Center,
        ) {
            LcIcon(id = R.drawable.ic_lc_chevron_left, tint = WxColors.t1, size = 20.dp, contentDescription = "返回")
        }
        Text(
            text = title,
            style = WxType.pageTitle,
            color = WxColors.t1,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth(0.6f),
        )
        CompositionLocalProvider(LocalContentColor provides WxColors.t1) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 14.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (actionText != null) {
                    Text(
                        text = actionText,
                        style = WxType.trailing.copy(fontSize = 13.sp),
                        color = WxColors.t2,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .then(if (onAction != null) Modifier.clickable(onClick = onAction) else Modifier)
                            .padding(horizontal = 2.dp, vertical = 4.dp),
                    )
                }
                actions()
            }
        }
    }
}

/** 搜索框（演示稿 .search）：高 34，圆角 10，卡片底 + 细描边，15dp 放大镜，13sp 弱文字占位 */
@Composable
fun WxSearchBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .wxCard(WxColors.card, WxColors.cardBorder, corner = 19.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LcIcon(id = R.drawable.ic_lc_search, tint = WxColors.t3, size = 15.dp)
        Spacer(Modifier.width(7.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            val textStyle = WxType.rowSubtitle.copy(fontSize = 13.sp, color = WxColors.t1)
            if (value.isEmpty()) {
                Text(text = placeholder, style = textStyle.copy(color = WxColors.t3), maxLines = 1)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = textStyle,
                cursorBrush = SolidColor(WxColors.t2),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            LcIcon(
                id = R.drawable.ic_lc_x,
                tint = WxColors.t3,
                size = 15.dp,
                contentDescription = "清除",
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onValueChange("") },
            )
        }
    }
}

/** 演示稿卡片配色：卡片底 + 主文字色。必须同时给 contentColor，否则深色模式卡片里的文字会变黑 */
val wxCardColors: CardColors
    @Composable get() = CardDefaults.cardColors(containerColor = WxColors.card, contentColor = WxColors.t1)

/** 演示稿卡片细描边 */
val wxCardBorder: BorderStroke
    @Composable get() = BorderStroke(1.dp, WxColors.cardBorder)

/** 提醒色（演示稿 --warn）与红字（演示稿 --red） */
val wxWarn: Color
    @Composable get() = Color(0xFFC9A26B)

val wxRed: Color
    @Composable get() = Color(0xFFD07A72)

/** 状态行：Lucide 对勾 / 三角提醒小图标 + 文字（替代文案里的 ✓ / ⚠） */
@Composable
fun WxStatusLine(
    ok: Boolean,
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        LcIcon(
            id = if (ok) R.drawable.ic_lc_check else R.drawable.ic_lc_triangle_alert,
            tint = if (ok) wxAccent else wxWarn,
            size = 14.dp,
        )
        Spacer(Modifier.width(6.dp))
        Text(text = text, color = color)
    }
}

/** 开关强调色（演示稿 --acc）：深 #6F9E80 / 浅 #5FAE7B */
val wxAccent: Color
    @Composable get() = if (LocalDarkMode.current) Color(0xFF6F9E80) else Color(0xFF5FAE7B)

/** 小开关（演示稿 .sw）：38×22，圆角 11，白色 18dp 圆点；关时底色为分隔线色 */
@Composable
fun WxSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Color = wxAccent,
) {
    val offset by animateDpAsState(if (checked) 18.dp else 2.dp, label = "wxSwitch")
    val track = if (checked) accent else WxColors.divider
    Box(
        modifier = modifier
            .size(width = 38.dp, height = 22.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(if (enabled) track else track.copy(alpha = 0.5f))
            .then(
                if (onCheckedChange != null && enabled) {
                    Modifier.clickable { onCheckedChange(!checked) }
                } else Modifier
            ),
    ) {
        Box(
            modifier = Modifier
                .padding(start = offset, top = 2.dp)
                .size(18.dp)
                .shadow(1.dp, CircleShape)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

/** 分组标题（演示稿 .sh）：12sp 次文字色，左 24（相对屏幕），上 20 下 8 */
@Composable
fun WxSectionHeader(text: String, first: Boolean = false, inset: Dp = 24.dp) {
    // inset：距父容器左边；父容器已有 14 边距时传 10.dp，合计仍是距屏幕 24
    Text(
        text = text,
        style = WxType.sectionTitle,
        color = WxColors.t2,
        modifier = Modifier.padding(start = inset, top = if (first) 6.dp else 20.dp, bottom = 8.dp),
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
