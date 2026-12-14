/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.main

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.ui.components.ui.Greeting
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.theme.LocalDarkMode

/**
 * 「我」（演示稿 我页收纳）：顶部资料卡（淡封面背景，点进我的资料页）+ 陪伴 + 收藏 / 聊天历史 / 统计数据 + 设置。
 * 显示设置、助手入口在「发现」页，这里不再重复。
 */
@Composable
fun MainMeTab(vm: MainVM, bottomSpace: Dp) {
    val navController = LocalNavController.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val display = settings.displaySetting
    val userName = display.userNickname.ifBlank { stringResource(R.string.rely_default_user_name) }
    val dark = LocalDarkMode.current
    val cardColor = WxColors.card

    Column(modifier = Modifier.fillMaxSize()) {
        MainTopBar(title = stringResource(R.string.rely_tab_me))
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 6.dp, bottom = bottomSpace),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 资料卡：底层淡封面（有封面图用图，没有用粉色渐变），上面一层从卡片色到透明的横向渐变
            item("profile") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp)
                        .wxCard(WxColors.card, WxColors.cardBorder, corner = 12.dp)
                        .clickable { navController.navigate(Screen.MyProfile) },
                ) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .alpha(if (dark) 0.55f else 0.9f)
                            .background(profileCoverBrush())
                    ) {
                        if (display.userCoverPath.isNotBlank()) {
                            AsyncImage(
                                model = display.userCoverPath,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize(),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.horizontalGradient(
                                    0f to cardColor,
                                    0.75f to Color.Transparent,
                                )
                            )
                            .padding(horizontal = 14.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SquareAvatar(
                            avatar = display.userAvatar,
                            name = userName,
                            size = 48.dp,
                            corner = 9.dp,
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 12.dp),
                        ) {
                            Text(
                                text = userName,
                                fontSize = 16.sp,
                                lineHeight = 21.sp,
                                color = WxColors.t1,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(3.dp))
                            if (display.userSignature.isNotBlank()) {
                                Text(
                                    text = display.userSignature,
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.sp,
                                    color = WxColors.t2,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            } else {
                                Greeting(style = WxType.greeting.copy(fontSize = 11.5.sp, color = WxColors.t2))
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        WxChevron()
                    }
                }
            }

            item("companion") {
                WxCardGroup(modifier = Modifier.padding(horizontal = 6.dp), headerTop = 0.dp) {
                    item(
                        onClick = { navController.navigate(Screen.CompanionHub) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_heart_handshake) },
                        headlineContent = { Text(stringResource(R.string.rely_companion)) },
                    )
                }
            }

            item("tools") {
                WxCardGroup(modifier = Modifier.padding(horizontal = 6.dp), headerTop = 0.dp) {
                    item(
                        onClick = { navController.navigate(Screen.Favorite) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_star) },
                        headlineContent = { Text(stringResource(R.string.favorite_page_title)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.History) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_messages_square) },
                        headlineContent = { Text(stringResource(R.string.rely_chat_history)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.Stats) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_chart_no_axes_column) },
                        headlineContent = { Text(stringResource(R.string.rely_stats)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.GatewayConsole) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_server) },
                        headlineContent = { Text(stringResource(R.string.rely_gateway_console)) },
                    )
                }
            }

            item("settings") {
                WxCardGroup(modifier = Modifier.padding(horizontal = 6.dp), headerTop = 0.dp) {
                    item(
                        onClick = { navController.navigate(Screen.MeSettings) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_settings) },
                        headlineContent = { Text(stringResource(R.string.rely_settings)) },
                    )
                }
            }
        }
    }
}
