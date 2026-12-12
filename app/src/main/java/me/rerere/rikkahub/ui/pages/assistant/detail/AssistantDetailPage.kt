/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.assistant.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.pages.main.RowIcon
import me.rerere.rikkahub.ui.pages.main.SquareAvatar
import me.rerere.rikkahub.ui.pages.main.WxCardGroup
import me.rerere.rikkahub.ui.pages.main.WxColors
import me.rerere.rikkahub.ui.pages.main.WxSubTopBar
import me.rerere.rikkahub.ui.pages.main.WxType
import me.rerere.rikkahub.ui.pages.main.wxCard
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * 助手详情 / 联系人资料里的「更多设置」（演示稿 v13 t-adet）：
 * 顶部一张小资料卡（头像 48、名字、当前聊天模型、「切换」去人设页选模型），下面 助手 / 进阶 两组入口，只留名称。
 */
@Composable
fun AssistantDetailPage(id: String) {
    val vm: AssistantDetailVM = koinViewModel(
        parameters = {
            parametersOf(id)
        }
    )
    val assistant by vm.assistant.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val navController = LocalNavController.current
    val name = assistant.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) }
    val modelName = (assistant.chatModelId ?: settings.chatModelId).let { mid ->
        settings.findModelById(mid)?.let { m -> m.displayName.ifBlank { m.modelId } }
    } ?: "默认"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WxColors.pageBackground)
    ) {
        WxSubTopBar(title = name)
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .wxCard(WxColors.card, WxColors.cardBorder, corner = 16.dp)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SquareAvatar(avatar = assistant.avatar, name = name, size = 48.dp, corner = 9.dp)
                    Spacer(Modifier.width(13.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = name,
                            style = WxType.rowTitle.copy(fontSize = 16.sp),
                            color = WxColors.t1,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "聊天模型 · $modelName",
                            style = WxType.greeting,
                            color = WxColors.t2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 3.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    val pill = RoundedCornerShape(12.dp)
                    Text(
                        text = "切换",
                        style = WxType.greeting,
                        color = WxColors.t2,
                        modifier = Modifier
                            .clip(pill)
                            .border(1.dp, WxColors.cardBorder, pill)
                            .clickable { navController.navigate(Screen.AssistantBasic(id)) }
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                }
            }

            item("assistant") {
                WxCardGroup(title = { Text("助手") }) {
                    item(
                        onClick = { navController.navigate(Screen.AssistantBasic(id)) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_user_round_cog) },
                        headlineContent = { Text(stringResource(R.string.assistant_page_tab_basic)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.AssistantPrompt(id)) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_scroll_text) },
                        headlineContent = { Text(stringResource(R.string.assistant_page_tab_prompt)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.AssistantMemory(id)) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_brain) },
                        headlineContent = { Text(stringResource(R.string.assistant_page_tab_memory)) },
                    )
                }
            }

            item("advanced") {
                WxCardGroup(title = { Text("进阶") }) {
                    item(
                        onClick = { navController.navigate(Screen.AssistantInjections(id)) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_puzzle) },
                        headlineContent = { Text(stringResource(R.string.assistant_page_tab_extensions)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.AssistantRequest(id)) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_braces) },
                        headlineContent = { Text(stringResource(R.string.assistant_page_tab_request)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.AssistantMcp(id)) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_plug) },
                        headlineContent = { Text(stringResource(R.string.assistant_page_tab_mcp)) },
                    )
                    item(
                        onClick = { navController.navigate(Screen.AssistantLocalTool(id)) },
                        leadingContent = { RowIcon(R.drawable.ic_lc_wrench) },
                        headlineContent = { Text(stringResource(R.string.assistant_page_tab_local_tools)) },
                    )
                }
            }

            item("bottom") { Spacer(Modifier.navigationBarsPadding()) }
        }
    }
}
