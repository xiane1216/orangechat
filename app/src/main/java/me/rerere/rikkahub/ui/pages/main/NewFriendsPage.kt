/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.main

import me.rerere.rikkahub.R
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.rikkahub.data.model.ContactFriendRequest
import me.rerere.rikkahub.ui.components.nav.BackButton
import org.koin.androidx.compose.koinViewModel

/**
 * 「新的朋友」：被拉黑的助手通过 request_unblock 发来的好友申请。
 * 待处理的申请可以「拒绝 / 同意」，处理后显示「已拒绝 / 已同意」。
 */
@Composable
fun NewFriendsPage() {
    val vm: MainVM = koinViewModel()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val requests = settings.assistants
        .flatMap { a -> a.contactRequests.map { a to it } }
        .sortedByDescending { it.second.createdAt }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WxColors.pageBackground)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CompositionLocalProvider(LocalContentColor provides WxColors.t1) { BackButton() }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.rely_new_friends),
                    style = WxType.pageTitle,
                    color = WxColors.t1,
                )
            }

            if (requests.isEmpty()) {
                Text(
                    text = stringResource(R.string.rely_no_friend_requests),
                    style = MaterialTheme.typography.bodySmall,
                    color = WxColors.t2,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                )
                return@Column
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(requests, key = { it.second.id }) { (assistant, request) ->
                    val displayName = assistant.contactDisplayName()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                            .wxCard(WxColors.card, WxColors.cardBorder)
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SquareAvatar(
                            avatar = assistant.avatar,
                            name = displayName,
                            size = 40.dp,
                            corner = 9.dp,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayName,
                                style = WxType.rowTitle,
                                color = WxColors.t1,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = request.reason,
                                style = WxType.rowSubtitle,
                                color = WxColors.t2,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 3.dp),
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        when (request.status) {
                            ContactFriendRequest.STATUS_PENDING -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    RequestButton(
                                        text = stringResource(R.string.rely_reject),
                                        container = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        content = WxColors.t1,
                                        onClick = { vm.respondFriendRequest(assistant.id, request.id, accept = false) },
                                    )
                                    RequestButton(
                                        text = stringResource(R.string.rely_accept),
                                        container = MaterialTheme.colorScheme.primary,
                                        content = MaterialTheme.colorScheme.onPrimary,
                                        onClick = { vm.respondFriendRequest(assistant.id, request.id, accept = true) },
                                    )
                                }
                            }

                            else -> {
                                Text(
                                    text = if (request.status == ContactFriendRequest.STATUS_ACCEPTED) stringResource(R.string.rely_accepted) else stringResource(R.string.rely_rejected),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = WxColors.t2,
                                )
                            }
                        }
                    }
                }

                item("bottom") {
                    Spacer(Modifier.navigationBarsPadding())
                }
            }
        }
    }
}

@Composable
private fun RequestButton(
    text: String,
    container: Color,
    content: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(container)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = WxType.chip,
            color = content,
        )
    }
}
