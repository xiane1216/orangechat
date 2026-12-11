/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.main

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Comment02
import me.rerere.hugeicons.stroke.User
import me.rerere.hugeicons.stroke.UserList
import org.koin.androidx.compose.koinViewModel

private data class MainTab(val label: String, val icon: ImageVector)

/** 微信式「发现」图标：描边圆 + 斜放的菱形指针（24 视口，描边 1.6，圆头） */
private val WxDiscoverIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "WxDiscover",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        // 外圆
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.6f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(12f, 2.8f)
            arcTo(9.2f, 9.2f, 0f, false, true, 12f, 21.2f)
            arcTo(9.2f, 9.2f, 0f, false, true, 12f, 2.8f)
            close()
        }
        // 斜放的菱形指针（右上 -> 左下）
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.6f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(15.5f, 8.5f)
            lineTo(13.4f, 13.4f)
            lineTo(8.5f, 15.5f)
            lineTo(10.6f, 10.6f)
            close()
        }
    }.build()
}

private val mainTabs = listOf(
    MainTab("聊天", HugeIcons.Comment02),
    MainTab("联系人", HugeIcons.UserList),
    MainTab("发现", WxDiscoverIcon),
    MainTab("我", HugeIcons.User),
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

    // 发现 / 我 用演示稿的页面底色，衬托分组卡片
    val background = if (selectedTab >= 2) {
        WxColors.pageBackground
    } else {
        MaterialTheme.colorScheme.background
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(background)
    ) {
        when (selectedTab) {
            0 -> MainChatsTab(vm = vm, bottomSpace = bottomSpace)
            1 -> MainContactsTab(vm = vm, bottomSpace = bottomSpace)
            2 -> MainDiscoverTab(bottomSpace = bottomSpace)
            else -> MainMeTab(vm = vm, bottomSpace = bottomSpace)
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
        shape = RoundedCornerShape(22.dp),
        color = WxColors.card.copy(alpha = 0.97f),
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, WxColors.cardBorder),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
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
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = 46.dp, height = 28.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    else MaterialTheme.colorScheme.primary.copy(alpha = 0f)
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = tab.icon,
                contentDescription = tab.label,
                tint = color,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = tab.label,
            style = WxType.navLabel,
            color = color,
        )
    }
}

/** 主界面各 tab 的顶栏：标题居中，右侧操作按钮 */
@Composable
fun MainTopBar(
    title: String,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .height(54.dp)
    ) {
        Text(
            text = title,
            style = WxType.pageTitle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.align(Alignment.Center),
        )
        Row(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = actions,
        )
    }
}

/** 列表底部留白，避开悬浮导航栏 */
@Composable
fun BottomBarSpacer(space: Dp) {
    Spacer(Modifier.height(space))
}
