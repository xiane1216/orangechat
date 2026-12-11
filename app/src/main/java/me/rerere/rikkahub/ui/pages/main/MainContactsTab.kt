/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.main

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import me.rerere.rikkahub.data.model.ContactFriendRequest
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.UserAdd01
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.ui.context.LocalNavController

@Composable
fun MainContactsTab(vm: MainVM, bottomSpace: Dp) {
    val navController = LocalNavController.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    // 星标联系人排在前面，其余保持助手原有顺序
    val contacts = settings.assistants.sortedByDescending { it.contactStarred }
    val pendingRequests = settings.assistants.sumOf { a ->
        a.contactRequests.count { it.status == ContactFriendRequest.STATUS_PENDING }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        MainTopBar(
            title = "联系人",
            actions = {
                MainTopBarIcon(
                    icon = HugeIcons.UserAdd01,
                    contentDescription = "管理助手",
                    onClick = { navController.navigate(Screen.Assistant) },
                )
            }
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(bottom = bottomSpace),
        ) {
            item("new_friends") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clickable { navController.navigate(Screen.NewFriends) }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TintedIcon(
                        icon = HugeIcons.UserAdd01,
                        tint = SoftTint.Coral,
                        boxSize = 38.dp,
                        iconSize = 19.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "新的朋友",
                        style = WxType.rowTitle,
                        color = WxColors.t1,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (pendingRequests > 0) {
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.error)
                                .padding(horizontal = 5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (pendingRequests > 99) "99+" else pendingRequests.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onError,
                            )
                        }
                    }
                }
            }
            items(contacts, key = { it.id.toString() }) { assistant ->
                val displayName = assistant.contactDisplayName()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            navController.navigate(Screen.ContactProfile(assistant.id.toString()))
                        }
                        .height(56.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SquareAvatar(
                        avatar = assistant.avatar,
                        name = displayName,
                        size = 38.dp,
                        corner = 8.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = displayName,
                        style = WxType.rowTitle,
                        color = WxColors.t1,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            item("count") {
                Text(
                    text = "${contacts.size} 位联系人",
                    style = MaterialTheme.typography.bodySmall,
                    color = WxColors.t2,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                )
            }
        }
    }
}
