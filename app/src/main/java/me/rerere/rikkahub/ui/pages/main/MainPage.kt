/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.main

import me.rerere.rikkahub.ui.theme.LocalDarkMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.UserList
import me.rerere.rikkahub.R
import org.koin.androidx.compose.koinViewModel

/**
 * 底部导航项：聊天 / 发现 / 我 用 Lucide 线条图标（选中时换 1.8 粗描边版本）；
 * 联系人保持原来的 HugeIcons.UserList 不变。
 */
private data class MainTab(
    val labelRes: Int,
    val iconRes: Int? = null,
    val iconResSelected: Int? = null,
    val vector: ImageVector? = null,
)

private val mainTabs = listOf(
    MainTab(R.string.rely_tab_chats, R.drawable.ic_lc_message_circle, R.drawable.ic_lc_message_circle_b),
    MainTab(R.string.rely_tab_contacts, vector = HugeIcons.UserList),
    MainTab(R.string.rely_tab_discover, R.drawable.ic_lc_compass, R.drawable.ic_lc_compass_b),
    MainTab(R.string.rely_tab_me, R.drawable.ic_lc_user_round, R.drawable.ic_lc_user_round_b),
)

/**
 * 微信式主界面：聊天 / 联系人 / 发现 / 我。
 * 底部为悬浮圆角导航栏，只在主界面显示；进入聊天页及其它子页面时自然隐藏。
 */
@Composable
fun MainPage() {
    val vm: MainVM = koinViewModel()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    // 非聊天 tab 时返回键先回到聊天 tab
    BackHandler(enabled = selectedTab != 0) {
        selectedTab = 0
    }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomSpace = navBottom + 90.dp

    // 四个 tab 统一用演示稿的页面底色（深 #0C0C0C / 浅 #F5F5F5），不再用主题背景
    val background = WxColors.pageBackground

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(background)
    ) {
        // 根部是普通 Box，没有 Surface 提供内容色；显式给主文字色，避免未指定 tint 的图标在深色下变黑
        CompositionLocalProvider(LocalContentColor provides WxColors.t1) {
            when (selectedTab) {
                0 -> MainChatsTab(vm = vm, bottomSpace = bottomSpace)
                1 -> MainContactsTab(vm = vm, bottomSpace = bottomSpace)
                2 -> MainDiscoverTab(bottomSpace = bottomSpace)
                else -> MainMeTab(vm = vm, bottomSpace = bottomSpace)
            }
        }

        FloatingTabBar(
            selected = selectedTab,
            onSelect = { selectedTab = it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
        )
    }
}

@Composable
private fun FloatingTabBar(
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(62.dp),
        shape = RoundedCornerShape(31.dp),
        color = WxColors.navBackground,
        contentColor = WxColors.t1,
        shadowElevation = 8.dp,
        border = BorderStroke(0.5.dp, WxColors.cardBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            mainTabs.forEachIndexed { index, tab ->
                TabItem(
                    tab = tab,
                    selected = index == selected,
                    onClick = { onSelect(index) },
                )
            }
        }
    }
}

@Composable
private fun RowScope.TabItem(
    tab: MainTab,
    selected: Boolean,
    onClick: () -> Unit,
) {
    // 演示稿 .ni / .ni.on：选中图标与文字为主文字色；未选中图标弱文字色、文字次文字色，不加底色
    val color = if (selected) WxColors.t1 else WxColors.t2
    val iconColor = if (selected) WxColors.t1 else WxColors.t3
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            // 选中项：胶囊浅底（iOS 风）
            .clip(RoundedCornerShape(26.dp))
            .background(
                if (selected) WxColors.t1.copy(alpha = if (LocalDarkMode.current) 0.09f else 0.06f)
                else Color.Transparent
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val label = stringResource(tab.labelRes)
        val res = if (selected) (tab.iconResSelected ?: tab.iconRes) else tab.iconRes
        if (res != null) {
            LcIcon(id = res, tint = iconColor, size = 22.dp, contentDescription = label)
        } else if (tab.vector != null) {
            // 联系人图标保持原样（HugeIcons.UserList，21dp）
            Icon(
                imageVector = tab.vector,
                contentDescription = label,
                tint = color,
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = WxType.navLabel,
            color = color,
        )
    }
}

/**
 * 主界面各 tab 的顶栏：高 52，标题居中 16sp，右侧操作按钮。
 * 主界面根部是普通 Box（没有 Surface / Scaffold），LocalContentColor 仍是默认黑色，
 * 所以这里显式提供主文字色，否则深色模式下右上角图标是黑色，看不见。
 */
@Composable
fun MainTopBar(
    title: String,
    actions: @Composable RowScope.() -> Unit = {},
) {
    // iOS 风大标题：靠左、加粗；长屏手机按屏高多留一点顶部空白，内容不挤在最上面
    val extraTop = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.015f).dp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = extraTop)
            .height(60.dp)
    ) {
        Text(
            text = title,
            style = WxType.pageTitle.copy(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold),
            color = WxColors.t1,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 20.dp),
        )
        CompositionLocalProvider(LocalContentColor provides WxColors.t1) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        }
    }
}

/** 顶栏右侧 Lucide 图标按钮（演示稿 .tr）：22dp，描边 1.5，主文字色 */
@Composable
fun MainTopBarLcIcon(
    id: Int,
    contentDescription: String,
    onClick: () -> Unit,
) {
    LcIcon(
        id = id,
        tint = WxColors.t1,
        size = 22.dp,
        contentDescription = contentDescription,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
    )
}

/** 顶栏右侧小图标按钮：图标 20dp，主文字色，无圆形水波占位（间距由顶栏控制） */
@Composable
fun MainTopBarIcon(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        tint = WxColors.t1,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .size(20.dp),
    )
}

/** 列表底部留白，避开悬浮导航栏 */
@Composable
fun BottomBarSpacer(space: Dp) {
    Spacer(Modifier.height(space))
}
