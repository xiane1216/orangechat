/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.main

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.ContactFriendRequest
import me.rerere.rikkahub.ui.context.LocalNavController

/**
 * 联系人（演示稿 v13）：搜索框、「新的朋友」一张卡、联系人按首字母分组（英文字母 A-Z，其余归到 #），
 * 星标联系人单独一组放最前；每组一张圆角卡片，头像 36 圆角 8，行高 56，底部显示联系人数量。
 */
@Composable
fun MainContactsTab(vm: MainVM, bottomSpace: Dp) {
    val navController = LocalNavController.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val pendingRequests = settings.assistants.sumOf { a ->
        a.contactRequests.count { it.status == ContactFriendRequest.STATUS_PENDING }
    }

    val all = settings.assistants
    val keyword = query.trim()
    val visible = all.map { it to it.contactDisplayName() }
        .filter { (a, name) ->
            keyword.isEmpty() || name.contains(keyword, ignoreCase = true) || a.name.contains(keyword, ignoreCase = true)
        }
    val starred = visible.filter { it.first.contactStarred }
    val lettered = visible.filterNot { it.first.contactStarred }
        .groupBy { (_, name) -> contactIndexLetter(name) }
        .toSortedMap(compareBy<String> { if (it == "#") "{" else it })

    Column(modifier = Modifier.fillMaxSize()) {
        MainTopBar(
            title = stringResource(R.string.rely_tab_contacts),
            actions = {
                MainTopBarLcIcon(
                    id = R.drawable.ic_lc_user_plus,
                    contentDescription = stringResource(R.string.rely_manage_assistants),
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
            item("search") {
                WxSearchBox(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = stringResource(R.string.rely_search),
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 20.dp, bottom = 10.dp),
                )
            }
            item("new_friends") {
                WxCardGroup(modifier = Modifier.padding(horizontal = 14.dp)) {
                    item(
                        onClick = { navController.navigate(Screen.NewFriends) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_user_plus) },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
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
                                    Spacer(Modifier.width(6.dp))
                                }
                                WxChevron()
                            }
                        },
                        headlineContent = { Text(stringResource(R.string.rely_new_friends)) },
                    )
                }
            }
            if (starred.isNotEmpty()) {
                item("h_star") { WxSectionHeader(stringResource(R.string.rely_starred)) }
                item("g_star") {
                    ContactCard(starred.map { it.first }) { assistant ->
                        navController.navigate(Screen.ContactProfile(assistant.id.toString()))
                    }
                }
            }
            lettered.forEach { (letter, list) ->
                item("h_$letter") { WxSectionHeader(letter) }
                item("g_$letter") {
                    ContactCard(list.map { it.first }) { assistant ->
                        navController.navigate(Screen.ContactProfile(assistant.id.toString()))
                    }
                }
            }
            item("count") {
                Text(
                    text = stringResource(R.string.rely_contact_count, visible.size),
                    style = WxType.greeting,
                    color = WxColors.t3,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp, bottom = 8.dp),
                )
            }
        }
    }
}

/** 首字母索引：英文字母开头归到该字母（大写），其余（中文、符号、表情）归到 # */
private fun contactIndexLetter(name: String): String {
    val c = name.trim().firstOrNull() ?: return "#"
    val upper = c.uppercaseChar()
    return if (upper in 'A'..'Z') upper.toString() else "#"
}

/** 一组联系人：一张圆角卡片，行高 56，头像 36 圆角 8，分隔线从名字起点开始（14 + 36 + 12） */
@Composable
private fun ContactCard(
    contacts: List<Assistant>,
    onClick: (Assistant) -> Unit,
) {
    Column(
        modifier = Modifier
            .padding(horizontal = 14.dp)
            .fillMaxWidth()
            .wxCard(WxColors.card, WxColors.cardBorder, corner = 20.dp)
    ) {
        contacts.forEachIndexed { index, assistant ->
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 62.dp),
                    thickness = 0.5.dp,
                    color = WxColors.divider,
                )
            }
            val displayName = assistant.contactDisplayName()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clickable { onClick(assistant) }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SquareAvatar(
                    avatar = assistant.avatar,
                    name = displayName,
                    size = 40.dp,
                    corner = 20.dp,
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
    }
}
